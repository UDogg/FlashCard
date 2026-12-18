package flashcards.web

import com.raquo.laminar.api.L.*
import org.scalajs.dom

/** The unlocked application frame: top bar, navigation and the routed page. */
object Shell:
  private val navItems = List(
    ("Dashboard", "home", Page.Dashboard),
    ("Study", "play", Page.Study("all", "review")),
    ("Browse", "list", Page.Browse("")),
    ("Outline", "outline", Page.Outline("all")),
    ("Mind map", "map", Page.MindMap("all")),
    ("Statistics", "chart", Page.Stats),
    ("Import / Export", "data", Page.Data),
    ("Sync", "cloud", Page.Sync),
    ("Settings", "gear", Page.Settings),
    ("Audit log", "log", Page.Audit),
    ("Help", "help", Page.Help)
  )

  private def sameSection(a: Page, b: Page): Boolean = (a, b) match
    case (_: Page.Study, _: Page.Study)   => true
    case (_: Page.Browse, _: Page.Browse) => true
    case (_: Page.Outline, _: Page.Outline) => true
    case (_: Page.MindMap, _: Page.MindMap) => true
    case _                                => a == b

  def apply(): HtmlElement =
    val s       = App.current
    val navOpen = Var(false)

    div(
      cls := "shell",
      cls("focus") <-- App.focus.signal,
      s.vault.signal.map(_.settings.fontScale).distinct --> { f => dom.document.documentElement.asInstanceOf[dom.HTMLElement].style.fontSize = s"${(f * 100).round}%" },
      // global shortcuts (study view handles its own keys)
      documentEvents(_.onKeyDown) --> { (e: dom.KeyboardEvent) =>
        val tag    = e.target.asInstanceOf[dom.Element].tagName
        val typing = tag == "INPUT" || tag == "TEXTAREA" || tag == "SELECT"
        if (e.ctrlKey && e.code == "Backquote") || (e.altKey && !e.ctrlKey && !e.metaKey && e.code == "KeyX" && !Scratch.open.now()) then
          e.preventDefault()
          Modal.close()
          Scratch.toggle()
        else if (e.ctrlKey || e.metaKey) && e.key.toLowerCase == "k" then
          e.preventDefault()
          if Modal.isOpen then Modal.close() else Palette.open()
        else if e.key == "Escape" && Modal.isOpen then Modal.close()
        else if e.key == "Escape" && App.focus.now() && !typing then App.focus.set(false)
        else if !typing && !Modal.isOpen && !e.ctrlKey && !e.metaKey && !e.altKey then
          e.key match
            case "n" => e.preventDefault(); Editor.openNew(None)
            case "?" => Router.go(Page.Help)
            case "/" => e.preventDefault(); Router.go(Page.Browse("")); dom.window.setTimeout(() => Option(dom.document.getElementById("search")).foreach(_.asInstanceOf[dom.HTMLElement].focus()), 50)
            case "L" => App.lock("Vault locked")
            case _   => ()
        else if (e.ctrlKey || e.metaKey) && e.key == "z" && !typing && !Modal.isOpen then
          Router.page.now() match
            case _: Page.Study => () // study view handles undo itself
            case _ => s.undo().foreach(l => Toasts.info(s"Undid: $l"))
      },
      headerTag(
        cls := "topbar",
        button(cls := "icon nav-toggle", aria.label := "Menu", "☰", onClick --> { _ => navOpen.update(!_) }),
        a(cls := "brand", href := "#/dashboard", span(cls := "logo", "▦"), " FlashVault"),
        span(cls := "vault-name", child.text <-- s.vault.signal.map(_.name)),
        div(cls := "spacer"),
        saveIndicator(s),
        syncIndicator(s),
        button(cls := "btn small primary nowrap", "+ Card", title := "New card (n)", onClick --> { _ => Editor.openNew(None) }),
        button(cls := "icon scratch-btn", title := "Scratch editor: notes with Vim/Emacs keys and Org mode (Ctrl+` or Alt+X)", "✎", onClick --> { _ => Scratch.toggle() }),
        button(cls := "btn small ghost palette-btn", title := "Command palette (Ctrl+K)", "⌘K", onClick --> { _ => Palette.open() }),
        button(cls := "icon", title := "Toggle theme", "◐", onClick --> { _ => cycleTheme(s) }),
        button(cls := "icon focus-btn", title := "Focus mode (Esc to leave)", "⛶", onClick --> { _ => App.focus.update(!_) }),
        button(cls := "icon", title := "Lock (Shift+L)", "🔒", onClick --> { _ => App.lock("Vault locked") })
      ),
      div(
        cls := "body",
        navTag(
          cls := "sidenav",
          cls("open") <-- navOpen.signal,
          navItems.map { case (label, ico, page) =>
            a(
              cls := "nav-item",
              href := Router.hash(page),
              cls("active") <-- Router.page.signal.map(sameSection(_, page)),
              onClick --> { _ => navOpen.set(false) },
              Ui.icon(ico),
              span(label)
            )
          },
          a(
            cls := "nav-item",
            href := "#",
            title := "Ctrl+` or Alt+X",
            onClick.preventDefault --> { _ => navOpen.set(false); Scratch.show() },
            Ui.icon("note"),
            span("Scratch notes")
          ),
          div(cls := "nav-foot", small(cls := "muted", child.text <-- s.vault.signal.map(v => s"${v.cards.size} cards · ${v.decks.size} decks")))
        ),
        mainTag(
          cls := "content",
          // a tooltip must never outlive the page that showed it
          Router.page.signal --> { _ => Tooltip.state.set(None) },
          child <-- Router.page.signal.map {
            case Page.Dashboard         => DashboardView()
            case Page.Study(deck, mode) => StudyView(deck, mode)
            case Page.Browse(q)         => BrowseView(q)
            case Page.Stats             => StatsView()
            case Page.Outline(deck)     => OutlineView(deck)
            case Page.MindMap(deck)     => MindMapView(deck)
            case Page.Data              => DataView()
            case Page.Settings          => SettingsView()
            case Page.Sync              => SyncView()
            case Page.Audit             => AuditView()
            case Page.Help              => HelpView()
          }
        )
      )
    )

  def cycleTheme(s: Session): Unit =
    val next = s.now.settings.theme match
      case "dark"  => "light"
      case "light" => "system"
      case _       => "dark"
    s.update("theme")(v => v.copy(settings = v.settings.copy(theme = next)))
    App.applyTheme(next)
    Toasts.info(s"Theme: $next")

  private def saveIndicator(s: Session): HtmlElement =
    span(
      cls := "status",
      child <-- s.saveState.signal.combineWith(s.desktopFile.signal).map {
        case (SaveState.Saved, Some(f)) =>
          a(cls := "ok", href := "#", title := s"Encrypted file: ${DesktopApi.dataDir.now().getOrElse("")}/$f — click to show", s"● Saved to $f",
            onClick.preventDefault --> { _ => DesktopApi.reveal() })
        case (SaveState.Saved, None)  => span(cls := "ok", title := "Encrypted and saved on this device", "● Saved")
        case (SaveState.Dirty, _)     => span(cls := "warn", "● Unsaved")
        case (SaveState.Saving, _)    => span(cls := "warn", "● Saving…")
        case (SaveState.Failed(m), _) => span(cls := "err", title := m, "● Save failed")
      }
    )

  private def syncIndicator(s: Session): HtmlElement =
    a(
      cls := "status",
      href := "#/sync",
      child <-- s.syncState.signal.map {
        case SyncState.Off          => span(cls := "muted", title := "GitHub sync not configured", "☁ off")
        case SyncState.Idle         => span(cls := "muted", "☁ ready")
        case SyncState.Busy         => span(cls := "warn", "☁ syncing…")
        case SyncState.Done(at, w)  => span(cls := "ok", title := s"$w at ${Ui.fmtDateTime(at)}", s"☁ $w")
        case SyncState.Failed(m)    => span(cls := "err", title := m, "☁ error")
      }
    )
