package flashcards.web

import com.raquo.laminar.api.L.*
import flashcards.core.*
import org.scalajs.dom

import scala.scalajs.js

/** Hash routes: `#/dashboard`, `#/study/<deckId|all>/<mode>`, `#/browse?q=…`, … */
enum Page:
  case Dashboard
  case Study(deckId: String, mode: String)
  case Browse(query: String)
  case Stats
  case Outline(deckId: String)
  case MindMap(deckId: String)
  case Data
  case Settings
  case Sync
  case Audit
  case Help

object Router:
  def parse(hash: String): Page =
    val h            = js.URIUtils.decodeURIComponent(hash.stripPrefix("#").stripPrefix("/"))
    val (path, qstr) = h.split("\\?", 2) match
      case Array(p, q) => (p, q)
      case Array(p)    => (p, "")
      case _           => ("", "")
    val parts = path.split("/").filter(_.nonEmpty).toList
    parts match
      case "study" :: deck :: mode :: _ => Page.Study(deck, mode)
      case "study" :: deck :: Nil       => Page.Study(deck, "review")
      case "study" :: Nil               => Page.Study("all", "review")
      case "browse" :: _                => Page.Browse(qstr.stripPrefix("q="))
      case "stats" :: _                 => Page.Stats
      case "outline" :: deck :: _       => Page.Outline(deck)
      case "outline" :: Nil             => Page.Outline("all")
      case "map" :: deck :: _           => Page.MindMap(deck)
      case "map" :: Nil                 => Page.MindMap("all")
      case "data" :: _                  => Page.Data
      case "settings" :: _              => Page.Settings
      case "sync" :: _                  => Page.Sync
      case "audit" :: _                 => Page.Audit
      case "help" :: _                  => Page.Help
      case _                            => Page.Dashboard

  def hash(p: Page): String = p match
    case Page.Dashboard         => "#/dashboard"
    case Page.Study(deck, mode) => s"#/study/$deck/$mode"
    case Page.Browse(q)         => if q.isEmpty then "#/browse" else s"#/browse?q=${js.URIUtils.encodeURIComponent(q)}"
    case Page.Stats             => "#/stats"
    case Page.Outline(deck)     => s"#/outline/$deck"
    case Page.MindMap(deck)     => s"#/map/$deck"
    case Page.Data              => "#/data"
    case Page.Settings          => "#/settings"
    case Page.Sync              => "#/sync"
    case Page.Audit             => "#/audit"
    case Page.Help              => "#/help"

  val page: Var[Page] = Var(parse(dom.window.location.hash))

  def go(p: Page): Unit =
    if dom.window.location.hash != hash(p) then dom.window.location.hash = hash(p)
    page.set(p)

  dom.window.addEventListener("hashchange", (_: dom.Event) => page.set(parse(dom.window.location.hash)))

object Toasts:
  final case class Toast(id: Int, kind: String, text: String, action: Option[(String, () => Unit)])
  val list: Var[List[Toast]] = Var(Nil)
  private var counter        = 0

  def show(kind: String, text: String, action: Option[(String, () => Unit)] = None, ms: Int = 4000): Unit =
    counter += 1
    val t = Toast(counter, kind, text, action)
    list.update(_ :+ t)
    dom.window.setTimeout(() => list.update(_.filterNot(_.id == t.id)), ms)

  def info(text: String): Unit                           = show("info", text)
  def success(text: String): Unit                        = show("success", text)
  def error(text: String): Unit                          = show("error", text, ms = 8000)
  def undoable(text: String, undo: () => Unit): Unit     = show("info", text, Some("Undo" -> undo), 6000)

  def view: HtmlElement =
    div(
      cls := "toasts",
      role := "status",
      aria.live := "polite",
      children <-- list.signal.split(_.id) { (_, t, _) =>
        div(
          cls := s"toast toast-${t.kind}",
          span(t.text),
          t.action.map { case (label, f) => button(cls := "link", label, onClick --> { _ => f(); list.update(_.filterNot(_.id == t.id)) }) },
          button(cls := "icon close", aria.label := "Dismiss", "×", onClick --> { _ => list.update(_.filterNot(_.id == t.id)) })
        )
      }
    )

object Modal:
  val current: Var[Option[HtmlElement]] = Var(None)
  private var returnFocus: Option[dom.HTMLElement] = None

  def open(el: HtmlElement): Unit =
    if current.now().isEmpty then
      returnFocus = Option(dom.document.activeElement).collect { case h: dom.HTMLElement if h != dom.document.body => h }
    current.set(Some(el))

  def close(): Unit =
    if current.now().nonEmpty then
      current.set(None)
      val back = returnFocus
      returnFocus = None
      // give focus back to whatever opened the dialog, once it is gone
      dom.window.setTimeout(() => back.filter(_.isConnected).foreach(_.focus()), 0)

  def isOpen: Boolean = current.now().nonEmpty

  private val Focusable =
    "a[href], button:not([disabled]), input:not([disabled]):not([type=hidden]), select:not([disabled]), textarea:not([disabled]), [tabindex]:not([tabindex='-1'])"

  private def focusables(box: dom.Element): List[dom.HTMLElement] =
    box.querySelectorAll(Focusable).toList.collect { case h: dom.HTMLElement if h.getClientRects().length > 0 => h }

  def view: HtmlElement =
    div(
      child.maybe <-- current.signal.map(_.map { content =>
        div(
          cls := "modal-backdrop",
          onMouseDown.filter(e => e.target == e.currentTarget) --> { _ => close() },
          div(
            cls := "modal",
            role := "dialog",
            htmlAttr("aria-modal", com.raquo.laminar.codecs.StringAsIsCodec) := "true",
            tabIndex := -1,
            // focus the first control unless the content focused one itself
            onMountCallback { ctx =>
              val box = ctx.thisNode.ref
              dom.window.setTimeout(
                () => if !box.contains(dom.document.activeElement) then focusables(box).headOption.getOrElse(box).focus(),
                0
              )
            },
            // keep Tab inside the dialog
            inContext { thisNode =>
              onKeyDown.filter(_.key == "Tab") --> { (e: dom.KeyboardEvent) =>
                val all = focusables(thisNode.ref)
                if all.isEmpty then e.preventDefault()
                else
                  val a = dom.document.activeElement
                  if e.shiftKey && (a == all.head || !thisNode.ref.contains(a)) then { e.preventDefault(); all.last.focus() }
                  else if !e.shiftKey && (a == all.last || !thisNode.ref.contains(a)) then { e.preventDefault(); all.head.focus() }
              }
            },
            content
          )
        )
      })
    )

  /** Simple confirmation dialog. */
  def confirm(title: String, message: String, confirmLabel: String = "Confirm", danger: Boolean = false)(onConfirm: => Unit): Unit =
    open(
      div(
        h2(title),
        p(message),
        div(
          cls := "row end",
          button(cls := "btn", "Cancel", onClick --> { _ => close() }),
          button(cls := (if danger then "btn danger" else "btn primary"), confirmLabel, onClick --> { _ => close(); onConfirm }, onMountCallback(_.thisNode.ref.focus()))
        )
      )
    )

  /** Prompt for a single line of text. */
  def prompt(title: String, label: String, initial: String = "", okLabel: String = "OK")(onOk: String => Unit): Unit =
    val v = Var(initial)
    open(
      form(
        onSubmit.preventDefault --> { _ => close(); onOk(v.now()) },
        h2(title),
        Ui.field(label, input(cls := "input", controlled(value <-- v, onInput.mapToValue --> v), onMountCallback(_.thisNode.ref.focus()))),
        div(cls := "row end", button(tpe := "button", cls := "btn", "Cancel", onClick --> { _ => close() }), button(tpe := "submit", cls := "btn primary", okLabel))
      )
    )

/** Floating tooltip shared by all charts. */
object Tooltip:
  val state: Var[Option[(Double, Double, String)]] = Var(None)


  def on(text: => String): Modifier[SvgElement] =
    Seq(
      onMouseEnter --> { (e: dom.MouseEvent) => state.set(Some((e.clientX, e.clientY, text))) },
      onMouseMove --> { (e: dom.MouseEvent) => state.set(Some((e.clientX, e.clientY, text))) },
      onMouseLeave --> { _ => state.set(None) }
    )

  def view: HtmlElement =
    div(
      cls := "tooltip",
      role := "tooltip",
      display <-- state.signal.map(s => if s.isEmpty then "none" else "block"),
      left <-- state.signal.map(_.map(s => s"${s._1 + 12}px").getOrElse("0")),
      top <-- state.signal.map(_.map(s => s"${s._2 + 12}px").getOrElse("0")),
      child.text <-- state.signal.map(_.map(_._3).getOrElse(""))
    )

object Ui:
  def now(): Long = js.Date.now().toLong

  /** Render trusted (escaped by [[Markup]]) HTML. */
  def markup(src: Signal[String], extraCls: String = ""): HtmlElement =
    div(cls := s"markup $extraCls", inContext(el => src --> (s => el.ref.innerHTML = Markup.toHtml(s))))

  def markupStatic(src: String, extraCls: String = ""): HtmlElement =
    div(cls := s"markup $extraCls", onMountCallback(ctx => ctx.thisNode.ref.innerHTML = Markup.toHtml(src)))

  def field(labelText: String, control: HtmlElement, hint: String = ""): HtmlElement =
    label(cls := "field", span(cls := "field-label", labelText), control, if hint.nonEmpty then small(cls := "hint", hint) else emptyNode)

  def kbd(k: String): HtmlElement = com.raquo.laminar.api.L.kbd(k)

  def icon(name: String): HtmlElement = span(cls := s"ico ico-$name", aria.hidden := true)

  def fmtDate(ms: Long): String = if ms <= 0 then "—" else new js.Date(ms.toDouble).toLocaleDateString()
  def fmtDateTime(ms: Double): String = new js.Date(ms).toLocaleString()

  def relative(due: Long, now: Long): String =
    if due <= now then "due" else "in " + Fsrs.formatInterval(now, due)

  def pct(d: Double): String = f"${d * 100}%.1f%%"

  def download(filename: String, content: String, mime: String): Unit =
    if !DesktopApi.saveFile(filename, mime, content) then browserDownload(filename, content, mime)

  private def browserDownload(filename: String, content: String, mime: String): Unit =
    val blob = new dom.Blob(js.Array(content), new dom.BlobPropertyBag { `type` = mime })
    val url  = dom.URL.createObjectURL(blob)
    val a    = dom.document.createElement("a").asInstanceOf[dom.HTMLAnchorElement]
    a.href = url
    a.setAttribute("download", filename)
    dom.document.body.appendChild(a)
    a.click()
    dom.document.body.removeChild(a)
    dom.window.setTimeout(() => dom.URL.revokeObjectURL(url), 1000)

  def readFile(file: dom.File)(f: String => Unit): Unit =
    val r = new dom.FileReader()
    r.onload = _ => f(r.result.asInstanceOf[String])
    r.readAsText(file)

  def slug(s: String): String = s.toLowerCase.replaceAll("[^a-z0-9]+", "-").stripPrefix("-").stripSuffix("-") match
    case "" => "vault"
    case x  => x

  /** Passphrase strength (same estimate as the Java `PassphrasePolicy`). */
  def strength(p: String): (Int, String) =
    if p.isEmpty then (0, "")
    else
      var pool = 0
      if p.exists(_.isLower) then pool += 26
      if p.exists(_.isUpper) then pool += 26
      if p.exists(_.isDigit) then pool += 10
      if p.exists(c => !c.isLetterOrDigit) then pool += 33
      val eff  = math.min(p.length.toDouble, p.distinct.length * 2.0)
      val bits = eff * (math.log(math.max(pool, 1)) / math.log(2))
      if bits < 40 then (1, "weak") else if bits < 60 then (2, "fair") else if bits < 80 then (3, "good") else (4, "strong")

  def strengthMeter(p: Signal[String]): HtmlElement =
    div(
      cls := "strength",
      div(cls := "strength-bar", div(cls <-- p.map(x => s"strength-fill s${strength(x)._1}"))),
      small(child.text <-- p.map(x => strength(x)._2 match { case "" => ""; case s => s"Strength: $s" }))
    )

  def deckOptions(v: Vault, selected: String): List[HtmlElement] =
    v.decks.sortBy(_.name.toLowerCase).map(d => option(value := d.id, d.name, com.raquo.laminar.api.L.selected := (d.id == selected)))

  def stateLabel(c: Card, now: Long): String =
    val ss = c.variants.map(c.schedule)
    if c.suspended then "suspended"
    else if ss.forall(_.isNew) then "new"
    else if ss.exists(_.isLearning) then "learning"
    else
      val due = ss.filterNot(_.isNew).map(_.due).minOption.getOrElse(0L)
      relative(due, now)

  def flagColor(f: Int): String = f match
    case 1 => "#ec4647"
    case 2 => "#f47230"
    case 3 => "#008a17"
    case 4 => "#257de0"
    case _ => "transparent"
