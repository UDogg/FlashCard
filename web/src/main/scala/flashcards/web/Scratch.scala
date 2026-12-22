package flashcards.web

import com.raquo.laminar.api.L.*
import flashcards.core.*
import flashcards.core.ed.*
import org.scalajs.dom

import scala.scalajs.js
import scala.concurrent.ExecutionContext.Implicits.global
import scala.util.{Failure, Success}

/**
 * The scratch editor: a popup note taker and buffer reader with Vim keys (evil, Doom-style `SPC`
 * leader) or Emacs keys, and Org mode. Opened from anywhere with Ctrl+` or Alt+X. The editing
 * itself lives in `flashcards.core.ed` and is unit-tested; this file draws it and saves notes
 * into the encrypted vault.
 */
object Scratch:
  val open: Var[Boolean]      = Var(false)
  val state: Var[Option[Ed]]  = Var(None)
  private var autosave: Option[Int] = None
  private var input: Option[dom.html.TextArea] = None
  private var body: Option[dom.html.Element]   = None

  private def evilPref: Boolean = LocalStore.pref("scratch.evil").forall(_ != "off")

  /** Forget everything (on lock). */
  def reset(): Unit =
    autosave.foreach(dom.window.clearTimeout)
    state.set(None)
    open.set(false)

  private def catalog(v: Vault): Catalog =
    Catalog(
      v.notes,
      ("all", "All decks") :: v.decks.sortBy(_.name.toLowerCase).map(d => (d.id, d.name)),
      id => App.session.now().fold("")(s => Outline.render(s.now, if id == "all" then Set.empty else Set(id))),
      repo = App.session.now().flatMap(_.repoLabel),
      repoFiles = state.now().fold(Nil)(_.catalog.repoFiles)
    )

  def toggle(): Unit = if open.now() then close() else show()

  def show(): Unit =
    App.session.now().foreach { s =>
      val ed = state.now().map(_.copy(catalog = catalog(s.now))).getOrElse(Ed.initial(catalog(s.now), evilPref, Ui.now()))
      state.set(Some(ed.copy(mini = None, pending = Nil)))
      open.set(true)
      focusSoon()
    }

  /** Open the editor on one note. */
  def openNote(n: Note): Unit =
    show()
    state.update(_.map(Ed.openByName(_, Ed.noteName(n))))

  def close(): Unit =
    flush()
    open.set(false)

  /** Save every modified note now. */
  def flush(): Unit =
    autosave.foreach(dom.window.clearTimeout)
    autosave = None
    state.now().foreach(ed => if ed.bufs.exists(b => b.modified && !b.source.isInstanceOf[Source.Outline]) then commit(Ed.saveAll(ed)))

  private def focusSoon(): Unit = dom.window.setTimeout(() => input.foreach(_.focus()), 30)

  // ---- effects ------------------------------------------------------------------------------------

  private def commit(ed: Ed): Unit =
    val (e, fx) = ed.drain
    state.set(Some(e))
    LocalStore.setPref("scratch.evil", if e.evil then "on" else "off")
    fx.foreach(run)

  private def run(fx: Effect): Unit =
    App.session.now().foreach { s =>
      fx match
        case Effect.Close => open.set(false)
        case Effect.SaveNote(id, title, text) =>
          s.updateQuiet { v =>
            val now = Ui.now()
            v.notes.find(_.id == id) match
              case Some(n) if n.body == text && n.title == title => v
              case Some(_) => v.copy(notes = v.notes.map(n => if n.id == id then n.copy(title = title, body = text, updatedAt = now) else n), updatedAt = now)
              case None    => VaultOps.log(v.copy(notes = v.notes :+ Note(id, title, text, now, now)), now, "note.create", title)
          }
        case Effect.DeleteNote(id) =>
          s.update("note delete") { v =>
            val now = Ui.now()
            VaultOps.log(v.copy(notes = v.notes.filterNot(_.id == id), deletedIds = (v.deletedIds :+ id).distinct), now, "note.delete", v.notes.find(_.id == id).fold(id)(_.title))
          }
        case Effect.ApplyOutline(deckId, text) =>
          val scope = if deckId == "all" then Set.empty[String] else Set(deckId)
          val (nv, sum) = Outline.applyTo(s.now, text, scope, Ui.now(), deleteMissing = false)
          if sum.problems.nonEmpty then
            state.update(_.map(_.withBuf(_.copy(saved = "")).msg(s"Not applied: line ${sum.problems.head.line}: ${sum.problems.head.message}")))
          else
            s.update("apply outline")(_ => nv)
            val fresh = Outline.render(s.now, scope)
            state.update(_.map(e => Ed.reloadOutline(e.copy(catalog = catalog(s.now)), deckId, fresh)
              .msg(s"Applied: ${sum.added} added, ${sum.updated} updated, ${sum.decksCreated.size} deck(s) created")))
        case Effect.OpenLink(target) =>
          if target.startsWith("http://") || target.startsWith("https://") then dom.window.open(target, "_blank", "noopener")
          else
            close()
            Router.go(Page.Browse("\"" + target + "\""))
        case Effect.Scroll(win, to) => scroll(win, to)
        case Effect.PasteClipboard(after, count) =>
          val clip = dom.window.navigator.asInstanceOf[js.Dynamic].clipboard
          if js.isUndefined(clip) || js.isUndefined(clip.readText) then state.update(_.map(_.msg("The browser won't share the clipboard here: paste with Ctrl+V")))
          else
            clip.readText().`then`({ (text: String) =>
              state.update(_.map { e =>
                val b = e.buf
                val e1 = if after && b.point < Text.lineEnd(b.text, b.point) then Ed.moveTo(e, b.point + 1) else e
                Keys.paste(e1, text.replace("\r\n", "\n") * math.max(1, count))
              })
              scheduleAutosave()
            }, { (_: js.Any) => state.update(_.map(_.msg("Clipboard access was refused: paste with Ctrl+V"))) })
        case Effect.PutClipboard(key, count) =>
          // p / P / C-y: paste what was copied in another app; if the browser won't say, paste the kill ring
          val clip = dom.window.navigator.asInstanceOf[js.Dynamic].clipboard
          val read: js.Promise[String] =
            try clip.readText().asInstanceOf[js.Promise[String]]
            catch case t: Throwable => js.Promise.reject(t)
          read.`then`[Unit](
            (text: String) => after(e => Ed.putNow(Ed.adoptClipboard(e, text), key, count)),
            js.defined((_: Any) => after(e => Ed.putNow(e, key, count)))
          )
        case Effect.PushFile(id, path, text, sha, force) =>
          s.pushPlain(path, text, sha, force).onComplete {
            case Success((blob, commit)) =>
              recordRepo(s, id, path, blob)
              if commit == "unchanged" then
                after(e => Coding.pushed(e, id, path, blob, "").msg(s"$path on GitHub already matches this file"))
              else after(Coding.pushed(_, id, path, blob, commit))
            case Failure(err) => after(Coding.failed(_, s"Not pushed: ${err.getMessage}"))
          }
        case Effect.FetchFile(path, force) =>
          s.fetchPlain(path).onComplete {
            case Success(f)   => after(Coding.fetched(_, path, f.content, f.sha, force))
            case Failure(err) => after(Coding.failed(_, s"Not read: ${err.getMessage}"))
          }
        case Effect.ListRepo(show) =>
          s.listPlain().onComplete {
            case Success(paths) => after(Coding.listed(_, paths, show))
            case Failure(err)   => if show then after(Coding.failed(_, s"Couldn't list the repository: ${err.getMessage}"))
          }
        case Effect.NoteRepo(id, path, sha) => recordRepo(s, id, path, sha)
        case Effect.Clipboard(text) =>
          val clip = dom.window.navigator.asInstanceOf[js.Dynamic].clipboard
          if !js.isUndefined(clip) then
            try clip.writeText(text).`catch`((_: js.Any) => ())
            catch case _: Throwable => ()
    }

  /** Apply an answer from GitHub to the editor, then run whatever it asks for next. */
  private def after(f: Ed => Ed): Unit =
    state.now().foreach(ed => commit(f(ed.copy(now = Ui.now()))))
    scheduleAutosave()

  /** Remember in the vault where a note lives in the repository (so the next push can spot changes). */
  private def recordRepo(s: Session, id: String, path: String, sha: String): Unit =
    s.updateQuiet { v =>
      if v.notes.exists(n => n.id == id && (n.repoPath != path || n.repoSha != sha)) then
        val now = Ui.now()
        v.copy(notes = v.notes.map(n => if n.id == id then n.copy(repoPath = path, repoSha = sha, updatedAt = math.max(n.updatedAt, now)) else n), updatedAt = now)
      else v
    }

  private def scroll(win: Int, to: ScrollTo): Unit =
    winBody(win).foreach { el =>
      to match
        case ScrollTo.Lines(n) => el.scrollTop = el.scrollTop + n * lineH
        case ScrollTo.Pages(n) => el.scrollTop = el.scrollTop + n * math.max(lineH, el.clientHeight - 2 * lineH)
        case ScrollTo.Top | ScrollTo.Center | ScrollTo.Bottom =>
          Option(el.querySelector(".sc-row.cur-line")).map(_.asInstanceOf[dom.html.Element]).foreach { r =>
            el.scrollTop = to match
              case ScrollTo.Top    => r.offsetTop - 6
              case ScrollTo.Center => r.offsetTop - el.clientHeight / 2 + r.offsetHeight / 2
              case _               => r.offsetTop - el.clientHeight + r.offsetHeight + 6
          }
        case ScrollTo.Cols(n) => el.scrollLeft = el.scrollLeft + n * 8.4
        case ScrollTo.ColStart => el.scrollLeft = 0
        case ScrollTo.ColEnd => el.scrollLeft = el.scrollWidth.toDouble
      scrolls(win) = (el.scrollTop, el.scrollLeft)
      val selected = state.now().exists(_.winId == win)
      if selected && !to.isInstanceOf[ScrollTo.Pages] then skipAutoScroll = true
    }

  // ---- keys ---------------------------------------------------------------------------------------

  private val specials = Map(
    "Enter" -> "RET", "Escape" -> "ESC", "Backspace" -> "DEL", "Delete" -> "<delete>", "Tab" -> "TAB",
    "ArrowLeft" -> "<left>", "ArrowRight" -> "<right>", "ArrowUp" -> "<up>", "ArrowDown" -> "<down>",
    "Home" -> "<home>", "End" -> "<end>", "PageUp" -> "<prior>", "PageDown" -> "<next>", " " -> "SPC"
  )
  private val punct = Map(
    "Comma" -> (",", "<"), "Period" -> (".", ">"), "Slash" -> ("/", "?"), "Semicolon" -> (";", ":"), "Quote" -> ("'", "\""),
    "BracketLeft" -> ("[", "{"), "BracketRight" -> ("]", "}"), "Backslash" -> ("\\", "|"), "Minus" -> ("-", "_"),
    "Equal" -> ("=", "+"), "Backquote" -> ("`", "~"), "Space" -> ("SPC", "SPC")
  )

  /** Ctrl+V and friends paste, unless they finish a key sequence such as C-x C-v. */
  private def browserPaste(e: dom.KeyboardEvent): Boolean =
    keyName(e).exists(k => k == "C-v" || k == "C-S-v" || k == "S-<insert>") &&
      state.now().forall(ed => ed.pending.isEmpty && ed.await.isEmpty && ed.describing.isEmpty)

  /** A browser key event in Emacs notation, or None for lone modifiers and keys left to the browser. */
  def keyName(e: dom.KeyboardEvent): Option[String] =
    val k = e.key
    if e.metaKey || Set("Shift", "Control", "Alt", "Meta", "CapsLock", "OS", "Fn", "AltGraph", "Dead", "Unidentified", "Process").contains(k) then None
    else
      val mods = (if e.ctrlKey then "C-" else "") + (if e.altKey then "M-" else "")
      if k.length >= 2 && k.length <= 3 && k.head == 'F' && k.tail.forall(_.isDigit) then return Some(mods + (if e.shiftKey then "S-" else "") + s"<f${k.tail}>")
      specials.get(k) match
        case Some("TAB") if e.shiftKey => Some(mods + "<backtab>")
        case Some(s) =>
          val shift = e.shiftKey && s.startsWith("<")
          Some(mods + (if shift then "S-" else "") + s)
        case None if mods.isEmpty => Option.when(k.length == 1 || k.codePointCount(0, k.length) == 1)(k)
        case None =>
          val code = e.code
          if code.startsWith("Key") && code.length == 4 then
            val c = code.charAt(3).toLower.toString
            if e.shiftKey then Some(if e.ctrlKey then mods + "S-" + c else mods + c.toUpperCase) else Some(mods + c)
          else if code.startsWith("Digit") then Some(mods + code.drop(5))
          else punct.get(code).map((a, b) => mods + (if e.shiftKey then b else a)).orElse(Option.when(k.length == 1)(mods + k))

  private def tzMinutes: Int = -new js.Date().getTimezoneOffset().toInt

  private val lineH = 22.0

  /** Scroll offsets per window id: windows are redrawn on every key, so their scroll is kept here. */
  private val scrolls = scala.collection.mutable.Map.empty[Int, (Double, Double)]
  private var skipAutoScroll = false

  private def winBodies: Seq[dom.html.Element] =
    body.toSeq.flatMap { b =>
      val ns = b.querySelectorAll(".sc-wbody")
      (0 until ns.length).map(i => ns(i).asInstanceOf[dom.html.Element])
    }

  private def winBody(id: Int): Option[dom.html.Element] = winBodies.find(_.getAttribute("data-win") == id.toString)

  private def selectedBody: Option[dom.html.Element] =
    body.flatMap(b => Option(b.querySelector(".sc-win.sel .sc-wbody")).map(_.asInstanceOf[dom.html.Element]))

  private def pageLines: Int = selectedBody.orElse(body).map(b => math.max(4, (b.clientHeight / lineH).toInt - 2)).getOrElse(20)

  /** First and last visible line of every window, for H, M and L. */
  private def views(): Map[Int, (Int, Int)] =
    winBodies.flatMap { el =>
      val rows = el.querySelectorAll(".sc-row")
      val top = el.scrollTop
      val bottom = top + el.clientHeight
      var first = -1
      var last = -1
      (0 until rows.length).foreach { i =>
        val r = rows(i).asInstanceOf[dom.html.Element]
        if r.offsetTop + r.offsetHeight > top + 1 && r.offsetTop < bottom - 1 then
          val l = r.getAttribute("data-l").toInt
          if first < 0 then first = l
          last = l
      }
      Option.when(first >= 0)(el.getAttribute("data-win").toInt -> (first, last))
    }.toMap

  private def press(k: String): Unit =
    state.now().foreach { ed0 =>
      val ed = Keys.press(ed0.copy(now = Ui.now(), tzMinutes = tzMinutes, pageLines = pageLines, views = views(), sysClip = canReadClipboard), k)
      commit(ed)
      scheduleAutosave()
    }

  /** Whether the browser offers `navigator.clipboard.readText` (it may still ask, or refuse, when called). */
  private def canReadClipboard: Boolean =
    val clip = dom.window.navigator.asInstanceOf[js.Dynamic].clipboard
    !js.isUndefined(clip) && clip != null && !js.isUndefined(clip.readText)

  private def scheduleAutosave(): Unit =
    autosave.foreach(dom.window.clearTimeout)
    autosave = Some(dom.window.setTimeout(() => flush(), 1500))

  private def onKey(e: dom.KeyboardEvent): Unit =
    if e.ctrlKey && e.code == "Backquote" then
      e.preventDefault()
      e.stopPropagation()
      close()
    else if browserPaste(e) then
      // leave Ctrl+V (Ctrl+Shift+V, Shift+Insert) to the browser: its paste event lands in onPaste
      e.stopPropagation()
    else
      keyName(e).foreach { k =>
        e.preventDefault()
        e.stopPropagation()
        press(k)
      }

  // ---- view ---------------------------------------------------------------------------------------

  val view: HtmlElement =
    div(child.maybe <-- open.signal.map(o => Option.when(o)(panel())))

  private def panel(): HtmlElement =
    val ed = state.signal.map(_.getOrElse(Ed(Vector(Buf("*scratch*", Source.Scratch, "")))))
    div(
      cls := "scratch-backdrop",
      onMouseDown --> { e => if e.target == e.currentTarget then close() },
      App.session.now().fold(emptyMod)(s => s.vault.signal --> { v => state.update(_.map(_.copy(catalog = catalog(v)))) }),
      windowEvents(_.onBeforeUnload) --> { e => if state.now().exists(_.bufs.exists(_.modified)) then { flush(); e.preventDefault() } },
      div(
        cls := "scratch",
        role := "dialog",
        aria.label := "Scratch editor",
        cls("nowrap") <-- ed.map(!_.wrap),
        div(
          cls := "sc-tabs",
          children <-- ed.map(e =>
            e.bufs.zipWithIndex.toList.map { (b, i) =>
              button(
                cls := "sc-tab",
                cls("on") := i == e.cur,
                title := b.name,
                (if b.modified then "● " else "") + b.name,
                onMouseDown.preventDefault --> { _ => state.update(_.map(Ed.switchTo(_, i))); focusSoon() }
              )
            }
          ),
          div(cls := "spacer"),
          List("ESC" -> "Esc", "TAB" -> "Tab", "C-z" -> "C-z").map((k, l) =>
            button(cls := "sc-tab touch-only", l, onMouseDown.preventDefault --> { _ => press(k); focusSoon() })),
          button(cls := "sc-tab", title := "Key reference", "?", onMouseDown.preventDefault --> { _ => state.update(_.map(Ed.help)); focusSoon() }),
          button(cls := "sc-tab", title := "Save and close (Ctrl+`)", "✕", onMouseDown.preventDefault --> { _ => close() })
        ),
        div(
          cls := "sc-body",
          onMountCallback(c => body = Some(c.thisNode.ref)),
          child <-- ed.map(renderLayout)
        ),
        textArea(
          cls := "sc-input",
          aria.label := "Editor input",
          autoComplete := "off",
          spellCheck := false,
          onMountCallback { c =>
            input = Some(c.thisNode.ref)
            c.thisNode.ref.focus()
          },
          onKeyDown --> onKey,
          inContext { el =>
            onInput --> { _ =>
              val v = el.ref.value
              el.ref.value = ""
              v.foreach(ch => press(if ch == '\n' then "RET" else if ch == ' ' then "SPC" else ch.toString))
            }
          },
          onPaste --> { e =>
            e.preventDefault()
            val text = e.clipboardData.getData("text/plain")
            state.now().foreach(x => commit(Keys.paste(x.copy(now = Ui.now(), sysClip = canReadClipboard), text.replace("\r\n", "\n"))))
            scheduleAutosave()
          }
        ),
        div(cls := "sc-echo", child <-- ed.map(echo))
      )
    )

  /** Put the cursor where the user clicked (each text run carries its buffer offset). */
  private def clickTo(e: dom.MouseEvent): Unit =
    val doc = dom.document.asInstanceOf[js.Dynamic]
    val (node, offset) =
      if !js.isUndefined(doc.caretPositionFromPoint) then
        val p = doc.caretPositionFromPoint(e.clientX, e.clientY)
        if p == null then (null, 0) else (p.offsetNode, p.offset.asInstanceOf[Int])
      else if !js.isUndefined(doc.caretRangeFromPoint) then
        val r = doc.caretRangeFromPoint(e.clientX, e.clientY)
        if r == null then (null, 0) else (r.startContainer, r.startOffset.asInstanceOf[Int])
      else (null, 0)
    if node != null then
      val n = node.asInstanceOf[dom.Node]
      val el = if n.nodeType == 3 then n.parentNode.asInstanceOf[dom.Element] else n.asInstanceOf[dom.Element]
      val pos =
        if el.hasAttribute("data-o") then Some(el.getAttribute("data-o").toInt + offset)
        else Option(el.closest("[data-e]")).map(_.getAttribute("data-e").toInt)
      pos.foreach { p =>
        state.update(_.map { x =>
          val y = Ed.moveTo(x.copy(mini = None, pending = Nil), p)
          if y.emacsKeys || y.vs == VState.Insert then y else y.withBuf(b => b.copy(point = Text.clampNormal(b.text, b.point)))
        })
      }

  /** The window tree: splits side by side or stacked, each window with its own mode line. */
  private def renderLayout(ed0: Ed): HtmlElement =
    val ed = ed0.synced
    def go(l: Layout): HtmlElement = l match
      case Layout.Leaf(id) => renderWindow(ed, id)
      case Layout.Split(side, a, b, r) =>
        div(
          cls := (if side then "sc-split sc-h" else "sc-split sc-v"),
          div(cls := "sc-pane", styleAttr := f"flex: ${r}%.4f 1 0", go(a)),
          div(cls := "sc-pane", styleAttr := f"flex: ${1 - r}%.4f 1 0", go(b))
        )
    div(cls := "sc-layout", go(ed.layout), onMountCallback(_ => scrollToCursor()))

  private def renderWindow(ed: Ed, id: Int): HtmlElement =
    val i = ed.wins.indexWhere(_.id == id)
    val w = ed.wins(i)
    val selected = i == ed.sel
    val b0 = ed.bufs(math.min(w.buf, ed.bufs.length - 1))
    val b = if selected then ed.buf else b0.copy(point = math.min(w.point, b0.text.length))
    div(
      cls := "sc-win",
      cls("sel") := selected,
      div(
        cls := "sc-wbody",
        dataAttr("win") := id.toString,
        onMountCallback { c =>
          scrolls.get(id).foreach { (top, left) =>
            c.thisNode.ref.scrollTop = top
            c.thisNode.ref.scrollLeft = left
          }
        },
        inContext(el => onScroll --> { _ => scrolls(id) = (el.ref.scrollTop, el.ref.scrollLeft) }),
        onMouseDown --> { e =>
          e.preventDefault()
          if !selected then state.update(_.map(x => Windows.selectId(x.copy(mini = None, pending = Nil), id)))
          clickTo(e)
          focusSoon()
        },
        renderBuffer(ed, b, selected)
      ),
      div(cls := "sc-modeline", modeLine(ed, b, selected))
    )

  /** Colours and problems of the last text seen per buffer, so a cursor move doesn't redo them. */
  private val codeCache = scala.collection.mutable.Map.empty[String, (String, Lang, Vector[List[Org.Span]], Map[Int, List[Problem]])]

  private def codeInfo(b: Buf): (Vector[List[Org.Span]], Map[Int, List[Problem]]) =
    codeCache.get(b.name) match
      case Some((t, l, spans, probs)) if (t eq b.text) || (t == b.text && l == b.lang) => (spans, probs)
      case _ =>
        val spans = Code.highlight(b.lines, b.lang)
        val probs = Coding.problems(b).groupBy(_.line)
        if codeCache.size > 40 then codeCache.clear()
        codeCache(b.name) = (b.text, b.lang, spans, probs)
        (spans, probs)

  private def renderBuffer(ed: Ed, b: Buf, selected: Boolean): HtmlElement =
    val ls      = b.lines
    val org     = b.isOrg
    val hid     = if org then Org.hidden(ls, b.folds) else Vector.fill(ls.length)(false)
    val blocks  = if org then Org.blockFlags(ls) else Vector.fill(ls.length)(false)
    val (codeSpans, probs) = if org || b.lang == Lang.Text then (Vector.empty, Map.empty[Int, List[Problem]]) else codeInfo(b)
    // the bracket at (or just before) the cursor and its partner
    val brackets: Set[Int] =
      if !selected || org || b.lang == Lang.Text then Set.empty
      else Code.bracketPair(b.text, b.point, b.lang).orElse(Option.when(b.point > 0)(b.point - 1).flatMap(Code.bracketPair(b.text, _, b.lang)))
        .fold(Set.empty[Int])((x, y) => Set(x, y))
    val sel     = if selected then ed.selRanges else Vector.empty
    val matches = if ed.highlight then ed.search.map((p, _) => Search.all(b.text, p, 0, b.text.length)).getOrElse(Vector.empty) else Vector.empty
    val curLine = b.line
    val relative = !ed.emacsKeys
    val showCursor = !selected || ed.mini.forall(_.kind.isInstanceOf[MiniKind.ISearch])
    val rows = scala.collection.mutable.ArrayBuffer.empty[HtmlElement]
    var off = 0
    var i = 0
    while i < ls.length do
      val start = off
      off += ls(i).length + 1
      if !hid(i) then
        val num =
          if !ed.lineNumbers then ""
          else if relative && i != curLine then math.abs(i - curLine).toString
          else (i + 1).toString
        rows += renderLine(ls(i), i, start, blocks(i), if i == curLine && showCursor then Some(b.point - start) else None,
          sel, matches, num, org && b.folds.contains(i) && Org.level(ls(i)) > 0, i == curLine,
          if org then None else Some(codeSpans.lift(i).getOrElse(Nil)), brackets, probs.getOrElse(i, Nil))
      i += 1
    div(
      cls := "sc-lines",
      cls("block-cursor") := !selected || ed.blockCursor,
      cls("replace-cursor") := selected && !ed.emacsKeys && ed.vs == VState.Replace,
      cls("numbers") := ed.lineNumbers,
      rows.toSeq
    )

  private def scrollToCursor(): Unit =
    dom.window.requestAnimationFrame { _ =>
      if skipAutoScroll then skipAutoScroll = false
      else
        selectedBody.foreach { b =>
          Option(b.querySelector(".cur")).foreach(_.asInstanceOf[js.Dynamic].scrollIntoView(js.Dynamic.literal(block = "nearest", inline = "nearest")))
          state.now().foreach(e => scrolls(e.winId) = (b.scrollTop, b.scrollLeft))
        }
    }

  private def ctl(c: Char): Boolean = c < ' ' && c != '\t' || c == '\u007f'

  private def renderLine(line: String, idx: Int, start: Int, inBlock: Boolean, cursor: Option[Int], sel: Vector[(Int, Int)],
                         matches: Vector[(Int, Int)], num: String, folded: Boolean, current: Boolean,
                         code: Option[List[Org.Span]] = None, brackets: Set[Int] = Set.empty, problems: List[Problem] = Nil): HtmlElement =
    val n = line.length
    val classes = Array.fill(n)("")
    code.getOrElse(Org.spans(line, inBlock)).foreach(sp => (math.max(0, sp.start) until math.min(sp.end, n)).foreach(j => classes(j) = sp.cls))
    def add(j: Int, c: String) = if j >= 0 && j < n && !classes(j).split(' ').contains(c) then classes(j) = (classes(j) + " " + c).trim
    brackets.foreach(p => add(p - start, "mb"))
    problems.foreach(pr => add(pr.col, if pr.error then "perr" else "pwarn"))
    def inSel(p: Int)   = sel.exists((a, z) => a <= p && p < z)
    def inMatch(p: Int) = matches.exists((a, z) => a <= p && p < z)
    val runs = scala.collection.mutable.ArrayBuffer.empty[HtmlElement]
    var j = 0
    while j < n do
      val key = (classes(j), inSel(start + j), inMatch(start + j), cursor.contains(j))
      var k = j + 1
      while k < n && (classes(k), inSel(start + k), inMatch(start + k), cursor.contains(k)) == key && !cursor.contains(j) && !ctl(line.charAt(k)) && !ctl(line.charAt(j)) do k += 1
      val (c, s, m, cur) = key
      val isCtl = ctl(line.charAt(j))
      runs += span(
        cls := (c.split(' ').toList.filter(_.nonEmpty).map(x => s"o-$x") ++ (if s then List("sel") else Nil) ++ (if m then List("match") else Nil) ++
          (if cur then List("cur") else Nil) ++ (if isCtl then List("ctl") else Nil)).mkString(" "),
        dataAttr("o") := (start + j).toString,
        if isCtl then (if line.charAt(j) == '\u007f' then "^?" else s"^${(line.charAt(j) + 64).toChar}") else line.substring(j, k)
      )
      j = k
    if cursor.contains(n) then runs += span(cls := "cur eol", dataAttr("o") := (start + n).toString, " ")
    if folded then runs += span(cls := "o-fold", " …")
    val selectedEmpty = n == 0 && inSel(start)
    div(
      cls := "sc-row",
      cls("cur-line") := current,
      cls("has-error") := problems.exists(_.error),
      cls("has-warning") := problems.nonEmpty && !problems.exists(_.error),
      dataAttr("l") := idx.toString,
      if problems.nonEmpty then title := problems.map(p => s"${if p.error then "error" else "warning"}: ${p.message}").mkString("\n") else emptyMod,
      span(cls := "sc-num", num),
      div(cls := "sc-text", cls("sel-line") := selectedEmpty, dataAttr("e") := (start + n).toString, runs.toSeq)
    )

  /** Problem count, and where the file lives on GitHub. */
  private def codeStatus(b: Buf): Modifier[HtmlElement] =
    if !b.lang.isCode && b.lang != Lang.Markdown then emptyMod
    else
      val probs = codeInfo(b)._2.values.flatten.toList
      val errs = probs.count(_.error)
      val warns = probs.size - errs
      val repoPath = b.source match
        case Source.NoteSrc(id) => state.now().flatMap(_.catalog.notes.find(_.id == id)).map(_.repoPath).filter(_.nonEmpty)
        case _ => None
      Seq[Modifier[HtmlElement]](
        if b.lang.isCode then
          span(cls := "sc-check", cls("bad") := errs > 0, cls("warn") := errs == 0 && warns > 0,
            title := "Problems: ]e / [e or M-g n / M-g p step through them; SPC c x lists them",
            if errs + warns == 0 then "✓" else List(Option.when(errs > 0)(s"✗ $errs"), Option.when(warns > 0)(s"⚠ $warns")).flatten.mkString(" "))
        else emptyNode,
        repoPath.fold(emptyNode)(p => span(cls := "sc-repo", title := "Pushed to GitHub as plain text (SPC g w pushes again)", s"⎇ $p"))
      )

  private def modeLine(ed: Ed, b: Buf, selected: Boolean): HtmlElement =
    val l = b.line + 1
    val c = Text.col(b.text, b.point)
    val pct =
      val total = Text.lineCount(b.text)
      if total <= 1 then "All" else s"${(b.line * 100) / math.max(1, total - 1)}%"
    val tag = if selected then ed.stateTag else if !ed.evil then "Emacs" else if b.emacsState then "<E>" else "<N>"
    val rec = ed.kmacro match
      case Some((Some(r), _)) => s"recording @$r"
      case Some((None, _))    => "Def"
      case None               => ""
    div(
      span(cls := s"sc-state st-${tag.filter(_.isLetter).toLowerCase}", cls("dim") := !selected, tag),
      span(cls := "sc-mod", if b.readOnly then "%%" else if b.modified then "**" else "--"),
      span(cls := "sc-name", b.name),
      span(cls := "sc-pos", s"L$l:C$c  $pct"),
      span(cls := "sc-major", (if b.lang == Lang.Org && b.source == Source.ShellBuf then "Shell" else b.lang.label) + (if ed.abbrevMode then " Abbrev" else "")),
      codeStatus(b),
      if selected && rec.nonEmpty then span(cls := "sc-rec", rec) else emptyNode,
      if selected && ed.uarg.isDefined then span(cls := "sc-rec", ed.uarg.get.label) else emptyNode,
      if b.source.isInstanceOf[Source.Outline] then span(cls := "sc-hint", "deck outline — C-x C-s / :w applies it") else emptyNode,
      span(cls := "sc-spacer"),
      if selected && Windows.count(ed) == 1 then
        span(cls := "sc-hint", if !ed.evil then "Emacs keys · F1 k: what is this key? · C-x 3: split · C-c v: Vim keys" else if b.emacsState then "Emacs keys here · C-z: back to Vim" else "SPC h: help · SPC H k: describe key · C-w v: split · C-z: Emacs keys")
      else emptyNode
    )

  /** Minibuffer with completions, which-key hints for a pending prefix, or the last message. */
  private def echo(ed: Ed): HtmlElement =
    ed.mini match
      case Some(m) =>
        val cands = Keys.candidates(ed)
        div(
          cls := "sc-mini",
          div(cls := "sc-prompt", span(cls := "p", m.prompt), span(m.input), span(cls := "cur eol mini-cur", " ")),
          if cands.isEmpty then emptyNode
          else
            div(
              cls := "sc-cands",
              cands.zipWithIndex.slice(math.max(0, m.sel - 8), math.max(0, m.sel - 8) + 10).map { (c, i) =>
                div(cls := "sc-cand", cls("on") := i == m.sel, c,
                  Keys.commands.get(c).filter(_ => m.kind == MiniKind.MX).map(cmd => span(cls := "doc", cmd.doc)).getOrElse(emptyNode))
              }
            )
        )
      case None if ed.pending.nonEmpty =>
        val hints = whichKey(ed.pending)
        div(
          cls := "sc-which",
          div(cls := "sc-prompt", ed.pending.mkString(" ") + "-"),
          if hints.isEmpty then emptyNode else div(cls := "sc-grid", hints.map((k, d) => div(span(cls := "k", k), " ", span(cls := (if d.startsWith("+") then "pre" else "d"), d))))
        )
      case None => div(cls := "sc-msg", if ed.message.nonEmpty then ed.message else "\u00a0")

  private def whichKey(pending: List[String]): List[(String, String)] =
    val (map, rest) = pending match
      case "SPC" :: r          => (Keys.leader, r)
      case "M-SPC" :: r        => (Keys.leader, r)
      case "C-c" :: "SPC" :: r => (Keys.leader, r)
      case List("C-w")         => (Keys.windowKeys.map((k, c) => List(k) -> c), Nil)
      case r                   => (Keys.global, r)
    map.toList.filter((k, _) => k.length > rest.length && k.startsWith(rest)).groupBy(_._1(rest.length)).toList.sortBy(_._1.toLowerCase).map { (k, xs) =>
      xs.find(_._1.length == rest.length + 1) match
        case Some((_, cmd)) => (k, cmd)
        case None           => (k, "+" + (k match
          case "b" => "buffer"
          case "H" | "<f1>" => "help"
          case "w" => "window"
          case "i" if rest.isEmpty => "insert"
          case "i" => "inverse"
          case "4" => "other window"
          case "5" => "frame"
          case "r" => "rectangle / register"
          case "a" => "abbrev"
          case "ESC" => "repeat"
          case "f" => "file"
          case "m" => "org"
          case "t" => "toggle"
          case "n" => "notes"
          case "s" if rest == List("m") => "subtree"
          case "s" => "search"
          case "o" => "open"
          case "q" => "quit"
          case "d" => "date"
          case _   => "prefix"))
    }
