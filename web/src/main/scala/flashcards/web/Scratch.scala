package flashcards.web

import com.raquo.laminar.api.L.*
import flashcards.core.*
import flashcards.core.ed.*
import org.scalajs.dom

import scala.scalajs.js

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
      id => App.session.now().fold("")(s => Outline.render(s.now, if id == "all" then Set.empty else Set(id)))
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
        case Effect.Clipboard(text) =>
          val clip = dom.window.navigator.asInstanceOf[js.Dynamic].clipboard
          if !js.isUndefined(clip) then
            try clip.writeText(text).`catch`((_: js.Any) => ())
            catch case _: Throwable => ()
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

  /** A browser key event in Emacs notation, or None for lone modifiers and keys left to the browser. */
  def keyName(e: dom.KeyboardEvent): Option[String] =
    val k = e.key
    if e.metaKey || Set("Shift", "Control", "Alt", "Meta", "CapsLock", "OS", "Fn", "AltGraph", "Dead", "Unidentified", "Process").contains(k) then None
    else
      val mods = (if e.ctrlKey then "C-" else "") + (if e.altKey then "M-" else "")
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

  private def pageLines: Int = body.map(b => math.max(4, (b.clientHeight / 22.0).toInt - 2)).getOrElse(20)

  private def press(k: String): Unit =
    state.now().foreach { ed0 =>
      val ed = Keys.press(ed0.copy(now = Ui.now(), tzMinutes = tzMinutes, pageLines = pageLines), k)
      commit(ed)
      scheduleAutosave()
    }

  private def scheduleAutosave(): Unit =
    autosave.foreach(dom.window.clearTimeout)
    autosave = Some(dom.window.setTimeout(() => flush(), 1500))

  private def onKey(e: dom.KeyboardEvent): Unit =
    if e.ctrlKey && e.code == "Backquote" then
      e.preventDefault()
      e.stopPropagation()
      close()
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
          onMouseDown --> { e => e.preventDefault(); clickTo(e); focusSoon() },
          child <-- ed.map(renderBuffer)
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
            state.update(_.map(x => Keys.paste(x, text.replace("\r\n", "\n"))))
            scheduleAutosave()
          }
        ),
        div(cls := "sc-modeline", child <-- ed.map(modeLine)),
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

  private def renderBuffer(ed: Ed): HtmlElement =
    val b       = ed.buf
    val ls      = b.lines
    val hid     = Org.hidden(ls, b.folds)
    val blocks  = Org.blockFlags(ls)
    val sel     = ed.selection
    val matches = if ed.highlight then ed.search.map((p, _) => Search.all(b.text, p, 0, b.text.length)).getOrElse(Vector.empty) else Vector.empty
    val curLine = b.line
    val relative = !ed.emacsKeys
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
        rows += renderLine(ls(i), i, start, blocks(i), if i == curLine && ed.mini.forall(_.kind.isInstanceOf[MiniKind.ISearch]) then Some(b.point - start) else None,
          sel, matches, num, b.folds.contains(i) && Org.level(ls(i)) > 0, i == curLine, ed.blockCursor)
      i += 1
    div(
      cls := "sc-lines",
      cls("block-cursor") := ed.blockCursor,
      cls("numbers") := ed.lineNumbers,
      rows.toSeq,
      onMountCallback(_ => scrollToCursor())
    )

  private def scrollToCursor(): Unit =
    dom.window.requestAnimationFrame { _ =>
      body.foreach { b =>
        Option(b.querySelector(".cur")).foreach(_.asInstanceOf[js.Dynamic].scrollIntoView(js.Dynamic.literal(block = "nearest", inline = "nearest")))
      }
    }

  private def renderLine(line: String, idx: Int, start: Int, inBlock: Boolean, cursor: Option[Int], sel: Option[(Int, Int)],
                         matches: Vector[(Int, Int)], num: String, folded: Boolean, current: Boolean, block: Boolean): HtmlElement =
    val n = line.length
    val classes = Array.fill(n)("")
    Org.spans(line, inBlock).foreach(sp => (sp.start until math.min(sp.end, n)).foreach(j => classes(j) = sp.cls))
    def inSel(p: Int)   = sel.exists((a, z) => a <= p && p < z)
    def inMatch(p: Int) = matches.exists((a, z) => a <= p && p < z)
    val runs = scala.collection.mutable.ArrayBuffer.empty[HtmlElement]
    var j = 0
    while j < n do
      val key = (classes(j), inSel(start + j), inMatch(start + j), cursor.contains(j))
      var k = j + 1
      while k < n && (classes(k), inSel(start + k), inMatch(start + k), cursor.contains(k)) == key && !cursor.contains(j) do k += 1
      val (c, s, m, cur) = key
      runs += span(
        cls := ((if c.nonEmpty then List(s"o-$c") else Nil) ++ (if s then List("sel") else Nil) ++ (if m then List("match") else Nil) ++ (if cur then List("cur") else Nil)).mkString(" "),
        dataAttr("o") := (start + j).toString,
        line.substring(j, k)
      )
      j = k
    if cursor.contains(n) then runs += span(cls := "cur eol", dataAttr("o") := (start + n).toString, " ")
    if folded then runs += span(cls := "o-fold", " …")
    val selectedEmpty = n == 0 && inSel(start)
    div(
      cls := "sc-row",
      cls("cur-line") := current,
      span(cls := "sc-num", num),
      div(cls := "sc-text", cls("sel-line") := selectedEmpty, dataAttr("e") := (start + n).toString, runs.toSeq)
    )

  private def modeLine(ed: Ed): HtmlElement =
    val b = ed.buf
    val l = b.line + 1
    val c = Text.col(b.text, b.point)
    val pct =
      val total = Text.lineCount(b.text)
      if total <= 1 then "All" else s"${(b.line * 100) / math.max(1, total - 1)}%"
    div(
      span(cls := s"sc-state st-${ed.stateTag.filter(_.isLetter).toLowerCase}", ed.stateTag),
      span(cls := "sc-mod", if b.readOnly then "%%" else if b.modified then "**" else "--"),
      span(cls := "sc-name", b.name),
      span(cls := "sc-pos", s"L$l:C$c  $pct"),
      span(cls := "sc-major", "Org"),
      if b.source.isInstanceOf[Source.Outline] then span(cls := "sc-hint", "deck outline — C-x C-s / :w applies it") else emptyNode,
      span(cls := "sc-spacer"),
      span(cls := "sc-hint", if !ed.evil then "Emacs keys · C-c v: Vim keys · C-c SPC h: help" else if b.emacsState then "Emacs keys here · C-z: back to Vim" else "SPC h: help · C-z: Emacs keys · C-c v: Vim off")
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
      case r                   => (Keys.global, r)
    map.toList.filter((k, _) => k.length > rest.length && k.startsWith(rest)).groupBy(_._1(rest.length)).toList.sortBy(_._1.toLowerCase).map { (k, xs) =>
      xs.find(_._1.length == rest.length + 1) match
        case Some((_, cmd)) => (k, cmd)
        case None           => (k, "+" + (k match
          case "b" => "buffer"
          case "f" => "file"
          case "m" => "org"
          case "t" => "toggle"
          case "n" => "notes"
          case "s" => "search"
          case "o" => "open"
          case "q" => "quit"
          case "d" => "date"
          case _   => "prefix"))
    }
