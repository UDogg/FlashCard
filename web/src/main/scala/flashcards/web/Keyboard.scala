package flashcards.web

import com.raquo.laminar.api.L.*
import org.scalajs.dom

import scala.scalajs.js

/** App-wide mouse-free navigation, layered on top of the page and study shortcuts.
  *
  *   - `g` then a letter jumps to a page (`g d` dashboard, `g b` browse, ...), `[` / `]` step through
  *     the pages in menu order.
  *   - `f` (or `F`, which also works in study, where `f` flags the card) labels every clickable thing on
  *     screen with a few letters; typing a label clicks it, or focuses it if it is a text box.
  *   - In lists (the dashboard decks, the browse table) `j` / `k` move a cursor, `Enter` / `o` open the
  *     row, `x` ticks its checkbox; `<` / `>` turn pages.
  *   - `Esc` leaves a text box; `Ctrl+/` (or `g ?`) shows every shortcut.
  *
  * The listener runs on the window in the capture phase, so it sees keys before the page handlers and
  * can swallow the ones it uses: a key typed as a hint label never also reaches the study view.
  */
object Keyboard:
  private var hints: List[(String, dom.Element)] = Nil
  private var typed                              = ""
  private var overlay: Option[dom.HTMLElement]   = None
  private var gPending                           = false
  private var gTimer                             = 0
  private var installed                          = false

  /** True while a hint or a `g` sequence is waiting for its next key: page handlers then keep quiet. */
  def busy: Boolean = hints.nonEmpty || gPending

  private val pages: List[(String, String, Page)] = List(
    ("d", "Dashboard", Page.Dashboard),
    ("s", "Study", Page.Study("all", "review")),
    ("b", "Browse", Page.Browse("")),
    ("o", "Outline", Page.Outline("all")),
    ("m", "Mind map", Page.MindMap("all")),
    ("t", "Statistics", Page.Stats),
    ("i", "Import / Export", Page.Data),
    ("y", "Sync", Page.Sync),
    (",", "Settings", Page.Settings),
    ("a", "Audit log", Page.Audit),
    ("h", "Help", Page.Help)
  )

  private def section(p: Page): Int = pages.indexWhere { case (_, _, q) =>
    (p, q) match
      case (_: Page.Study, _: Page.Study)     => true
      case (_: Page.Browse, _: Page.Browse)   => true
      case (_: Page.Outline, _: Page.Outline) => true
      case (_: Page.MindMap, _: Page.MindMap) => true
      case _                                  => p == q
  }

  /** Every shortcut outside the scratch editor, grouped; shown by `Ctrl+/` and on the help page. */
  val sections: List[(String, List[(String, String)])] = List(
    "Anywhere" -> List(
      "Ctrl+/  or  g ?" -> "this shortcut sheet",
      "Ctrl/⌘+K" -> "command palette: go anywhere, run anything, find any card",
      "f" -> "link hints: label everything clickable, type a label to click it (Backspace / Esc)",
      "F" -> "link hints, also in study (where f flags)",
      "n" -> "new card",
      "/" -> "search cards",
      "?" -> "help page",
      "Ctrl+Z" -> "undo the last change",
      "Ctrl+` or Alt+X" -> "scratch editor (SPC h inside lists its keys)",
      "Shift+L" -> "lock the vault",
      "Esc" -> "close a dialog · leave a text box · leave focus mode",
      "Tab / Shift+Tab" -> "move between buttons and fields (dialogs keep focus inside)"
    ),
    "Go to" -> (pages.map { case (k, name, _) => s"g $k" -> name } ++ List(
      "g n" -> "Scratch notes",
      "g g  /  G" -> "top / bottom of the page (or first / last row)",
      "[  /  ]" -> "previous / next page in the menu"
    )),
    "Lists (dashboard, browse)" -> List(
      "j / k  or  ↓ / ↑" -> "next / previous row",
      "Enter  or  o" -> "open the row: study the deck, edit the card",
      "O" -> "browse the deck's cards (dashboard)",
      "x" -> "tick the row's checkbox (browse)",
      "<  /  >" -> "previous / next page of results"
    ),
    "Study" -> List(
      "Space / Enter" -> "show answer, then answer Good (or the suggested rating)",
      "1 2 3 4" -> "Again / Hard / Good / Easy (quiz: pick choice)",
      "u  or  z" -> "undo last answer",
      "e" -> "edit current card",
      "f" -> "cycle flag",
      "t" -> "read the card aloud",
      "s / b" -> "suspend / bury current card",
      "Esc" -> "leave study"
    ),
    "Mind map" -> List(
      "h j k l  or  arrows" -> "jump to the nearest node left / down / up / right",
      "Space" -> "expand / collapse the selected deck",
      "Enter" -> "study the selected deck, edit the selected card",
      "e" -> "edit the selected card",
      "+ − 0" -> "zoom in / out / fit (drag to pan)",
      "Esc" -> "clear the selection"
    ),
    "Outline" -> List(
      "Tab / Shift+Tab" -> "demote / promote the heading under the caret",
      "Alt+Enter" -> "new heading",
      "Ctrl+S  or  Ctrl+Enter" -> "apply the outline"
    ),
    "Dialogs" -> List(
      "Ctrl+Enter" -> "save the card being edited",
      "↑ / ↓, Enter" -> "move and run in the command palette",
      "Esc" -> "close"
    )
  )

  def sheetTables: HtmlElement =
    div(
      cls := "kb-sheet",
      sections.map { case (title, rows) =>
        sectionTag(
          h3(title),
          table(cls := "table compact", tbody(rows.map { case (k, d) => tr(td(cls := "nowrap", Ui.kbd(k)), td(d)) }))
        )
      }
    )

  def showSheet(): Unit =
    Modal.open(
      div(
        cls := "kb-sheet-modal",
        div(cls := "row", h2("Keyboard shortcuts"), div(cls := "spacer"), button(cls := "btn", "Close", onClick --> { _ => Modal.close() })),
        p(cls := "muted", "Inside the scratch editor press SPC h (Vim keys) or F1 ? (Emacs keys) for its own list."),
        sheetTables
      )
    )

  def install(): Unit =
    if !installed then
      installed = true
      dom.window.addEventListener("keydown", (e: dom.KeyboardEvent) => onKey(e), useCapture = true)
      Seq("resize", "hashchange").foreach(ev => dom.window.addEventListener(ev, (_: dom.Event) => cancelHints()))
      dom.window.addEventListener("scroll", (_: dom.Event) => if hints.nonEmpty then cancelHints(), useCapture = true)

  private def swallow(e: dom.KeyboardEvent): Unit =
    e.preventDefault()
    e.stopPropagation()

  private def unlocked: Boolean = App.session.now().nonEmpty

  private def typingIn(el: dom.Element): Boolean =
    el != null && {
      val tag = el.tagName
      tag == "INPUT" || tag == "TEXTAREA" || tag == "SELECT" || el.asInstanceOf[js.Dynamic].isContentEditable.asInstanceOf[js.UndefOr[Boolean]].getOrElse(false)
    }

  private def onKey(e: dom.KeyboardEvent): Unit =
    if hints.nonEmpty then hintKey(e)
    else if gPending then gKey(e)
    else if Scratch.open.now() then ()
    else
      val target = e.target.asInstanceOf[dom.Element]
      val typing = typingIn(target)
      val plain  = !e.ctrlKey && !e.metaKey && !e.altKey
      if (e.ctrlKey || e.metaKey) && !e.altKey && (e.key == "/" || e.code == "Slash") then
        swallow(e)
        if Modal.isOpen then Modal.close()
        showSheet()
      else if e.key == "Escape" && typing && !Modal.isOpen then
        swallow(e)
        target.asInstanceOf[dom.HTMLElement].blur()
      else if !typing && plain then
        val page = Router.page.now()
        e.key match
          case "f" if !page.isInstanceOf[Page.Study] || Modal.isOpen => swallow(e); showHints()
          case "F"                                                   => swallow(e); showHints()
          case _ if Modal.isOpen || !unlocked                        => ()
          case "g" =>
            swallow(e)
            gPending = true
            dom.window.clearTimeout(gTimer)
            gTimer = dom.window.setTimeout(() => gPending = false, 1500)
          case "G" => swallow(e); toEdge(last = true)
          case "[" | "]" =>
            swallow(e)
            val i = section(page).max(0)
            val n = pages.size
            val j = if e.key == "]" then (i + 1) % n else (i - 1 + n) % n
            Router.go(pages(j)._3)
          case "j" | "k" | "ArrowDown" | "ArrowUp" if listActive(page, e.key) =>
            swallow(e)
            moveCursor(if e.key == "j" || e.key == "ArrowDown" then 1 else -1)
          case "Enter" | "o" | "O" if cursor.nonEmpty && atRest =>
            swallow(e)
            cursor.foreach(openItem(_, alt = e.key == "O"))
          case "x" if cursor.nonEmpty =>
            cursor.flatMap(r => Option(r.querySelector("input[type=checkbox]"))).foreach { cb =>
              swallow(e)
              click(cb)
            }
          case "<" => clickFirst("[data-kb-prev]", e)
          case ">" => clickFirst("[data-kb-next]", e)
          case _   => ()

  // ---- g sequences -------------------------------------------------------------------------------

  private def gKey(e: dom.KeyboardEvent): Unit =
    if Set("Shift", "Control", "Alt", "Meta").contains(e.key) then ()
    else
      swallow(e)
      gPending = false
      dom.window.clearTimeout(gTimer)
      e.key match
        case "g" => toEdge(last = false)
        case "n" => Scratch.toggle()
        case "?" => showSheet()
        case k   => pages.find(_._1 == k).foreach(p => Router.go(p._3))

  private def toEdge(last: Boolean): Unit =
    val rows = items
    if rows.nonEmpty then setCursor(if last then rows.last else rows.head)
    else
      val top = if last then 1e9 else 0.0
      Option(dom.document.querySelector(".content")).foreach(_.asInstanceOf[js.Dynamic].scrollTo(js.Dynamic.literal(top = top, behavior = "smooth")))
      dom.window.asInstanceOf[js.Dynamic].scrollTo(js.Dynamic.literal(top = top, behavior = "smooth"))

  // ---- list cursor -------------------------------------------------------------------------------

  private def items: List[dom.Element] =
    dom.document.querySelectorAll("[data-kb-item]").toList.filter(visible)

  private def cursor: Option[dom.Element] =
    Option(dom.document.querySelector("[data-kb-item].kb-cur")).filter(_.isConnected)

  private def listActive(page: Page, key: String): Boolean =
    !page.isInstanceOf[Page.MindMap] && !page.isInstanceOf[Page.Study] && items.nonEmpty &&
      (key == "j" || key == "k" || cursor.nonEmpty) // arrows scroll until a row is picked

  /** Enter keeps its usual meaning on a focused button or link. */
  private def atRest: Boolean =
    val a = dom.document.activeElement
    a == null || a == dom.document.body || a.hasAttribute("data-kb-item")

  private def setCursor(el: dom.Element): Unit =
    dom.document.querySelectorAll("[data-kb-item].kb-cur").foreach(_.classList.remove("kb-cur"))
    el.classList.add("kb-cur")
    el.asInstanceOf[js.Dynamic].scrollIntoView(js.Dynamic.literal(block = "nearest"))

  private def moveCursor(d: Int): Unit =
    val rows = items
    val i    = cursor.map(c => rows.indexOf(c)).getOrElse(-1)
    val j    = if i < 0 then (if d > 0 then 0 else rows.size - 1) else (i + d).max(0).min(rows.size - 1)
    rows.lift(j).foreach(setCursor)

  private def openItem(row: dom.Element, alt: Boolean): Unit =
    def enabled(sel: String) = Option(row.querySelector(sel)).filterNot(_.hasAttribute("disabled"))
    val target =
      if alt then enabled("[data-kb-alt]")
      else enabled("[data-kb-open]").orElse(enabled("[data-kb-alt]"))
    click(target.getOrElse(row))

  private def clickFirst(sel: String, e: dom.KeyboardEvent): Unit =
    Option(dom.document.querySelector(sel)).filter(visible).foreach { b =>
      swallow(e)
      if !b.hasAttribute("disabled") then click(b)
    }

  // ---- link hints --------------------------------------------------------------------------------

  private val Semantic =
    "a[href], button, input:not([type=hidden]), select, textarea, summary, label[for], [role=button], [role=tab], [role=option], [role=link], [tabindex]:not([tabindex='-1'])"
  private val Alphabet = "asdfjklghqwertyuiopzxcvbnm"

  private def visible(el: dom.Element): Boolean =
    val r = el.getBoundingClientRect()
    r.width > 0 && r.height > 0 && r.bottom > 0 && r.right > 0 && r.top < dom.window.innerHeight && r.left < dom.window.innerWidth &&
      dom.window.getComputedStyle(el).visibility != "hidden"

  private def reachable(el: dom.Element): Boolean =
    val r  = el.getBoundingClientRect()
    val cx = (r.left + r.right) / 2 max 1
    val cy = (r.top + r.bottom) / 2 max 1
    val at = dom.document.elementFromPoint(cx min (dom.window.innerWidth - 1), cy min (dom.window.innerHeight - 1))
    at != null && (at == el || el.contains(at) || at.contains(el) || Option(at.closest("label")).exists(_.contains(el)))

  private def candidates(): List[dom.Element] =
    val root  = Option(dom.document.querySelector(".modal")).getOrElse(dom.document.body)
    val sem   = root.querySelectorAll(Semantic).toList.filter(el => !el.hasAttribute("disabled") && visible(el))
    val semSet = sem.toSet
    def pointer(el: dom.Element) = dom.window.getComputedStyle(el).cursor == "pointer"
    val extra = root.querySelectorAll("*").toList.filter { el =>
      !semSet.contains(el) && pointer(el) && visible(el) && el.tagName != "LABEL" &&
      Option(el.parentNode).collect { case p: dom.Element => p }.forall(p => !pointer(p)) &&
      Option(el.parentNode).collect { case p: dom.Element => p.closest(Semantic) }.forall(_ == null)
    }
    (sem ++ extra).filter(reachable).sortBy { el =>
      val r = el.getBoundingClientRect(); (r.top.round, r.left.round)
    }

  private def labels(n: Int): List[String] =
    val a = Alphabet.map(_.toString).toList
    if n <= a.size then a.take(n)
    else (for x <- a; y <- a yield x + y).take(n)

  private def showHints(): Unit =
    val els = candidates()
    if els.isEmpty then Toasts.info("Nothing to click here")
    else
      hints = labels(els.size).zip(els)
      typed = ""
      val box = dom.document.createElement("div").asInstanceOf[dom.HTMLElement]
      box.className = "kb-hints"
      box.setAttribute("aria-hidden", "true")
      hints.foreach { case (l, el) =>
        val r    = el.getBoundingClientRect()
        val span = dom.document.createElement("span").asInstanceOf[dom.HTMLElement]
        span.className = "kb-hint"
        span.setAttribute("data-label", l)
        span.textContent = l
        span.style.left = s"${r.left.max(0)}px"
        span.style.top = s"${r.top.max(0)}px"
        box.appendChild(span)
      }
      dom.document.body.appendChild(box)
      overlay = Some(box)

  private def cancelHints(): Unit =
    hints = Nil
    typed = ""
    overlay.foreach(o => if o.parentNode != null then o.parentNode.removeChild(o))
    overlay = None

  private def hintKey(e: dom.KeyboardEvent): Unit =
    if Set("Shift", "Control", "Alt", "Meta").contains(e.key) then ()
    else
      swallow(e)
      e.key match
        case "Escape" => cancelHints()
        case "Backspace" =>
          typed = typed.dropRight(1)
          refresh()
        case k if k.length == 1 && Alphabet.contains(k.toLowerCase) =>
          typed += k.toLowerCase
          val left = hints.filter(_._1.startsWith(typed))
          left match
            case List((l, el)) if l == typed => cancelHints(); activate(el)
            case Nil                         => cancelHints()
            case _                           => refresh()
        case _ => cancelHints()

  private def refresh(): Unit =
    overlay.foreach { box =>
      box.querySelectorAll(".kb-hint").foreach { n =>
        val s = n.asInstanceOf[dom.HTMLElement]
        val l = s.getAttribute("data-label")
        s.style.display = if l.startsWith(typed) then "" else "none"
        s.innerHTML = s"<b>${l.take(typed.length)}</b>${l.drop(typed.length)}"
      }
    }

  private def activate(el: dom.Element): Unit =
    val tag  = el.tagName
    val kind = Option(el.getAttribute("type")).getOrElse("").toLowerCase
    val textual =
      tag == "TEXTAREA" || tag == "SELECT" ||
        (tag == "INPUT" && !Set("checkbox", "radio", "button", "submit", "reset", "file", "color", "range").contains(kind))
    if textual then el.asInstanceOf[dom.HTMLElement].focus()
    else
      el match
        case h: dom.HTMLElement => h.focus()
        case _                  => ()
      el.closest("[data-kb-item]") match
        case null => ()
        case row  => setCursor(row)
      click(el)

  private def click(el: dom.Element): Unit =
    el match
      case h: dom.HTMLElement => h.click()
      case _ =>
        val init = js.Dynamic.literal(bubbles = true, cancelable = true, view = dom.window).asInstanceOf[dom.MouseEventInit]
        Seq("mousedown", "mouseup").foreach(t => el.dispatchEvent(new dom.MouseEvent(t, init)))
        el.dispatchEvent(new dom.MouseEvent("click", init))
