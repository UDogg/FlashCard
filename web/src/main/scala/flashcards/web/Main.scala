package flashcards.web

import com.raquo.laminar.api.L.*
import org.scalajs.dom

import scala.scalajs.js

/** Application entry point and global state. */
object App:
  val session: Var[Option[Session]] = Var(None)
  /** Focus mode hides navigation chrome (handy for studying, especially in the desktop window). */
  val focus: Var[Boolean]           = Var(false)
  private var lastActivity          = js.Date.now()

  def current: Session = session.now().getOrElse(throw new IllegalStateException("locked"))

  def lock(reason: String = ""): Unit =
    Scratch.flush()
    Scratch.reset()
    session.now().foreach { s =>
      s.saveNow()
      s.wipe()
    }
    session.set(None)
    Modal.close()
    if reason.nonEmpty then Toasts.info(reason)

  def applyTheme(theme: String): Unit =
    val root = dom.document.documentElement
    if theme == "light" || theme == "dark" then root.setAttribute("data-theme", theme) else root.removeAttribute("data-theme")
    LocalStore.setPref("theme", theme)

  def touch(): Unit = lastActivity = js.Date.now()

  def main(args: Array[String]): Unit =
    applyTheme(LocalStore.pref("theme").getOrElse("system"))
    Seq("keydown", "pointerdown", "touchstart", "wheel").foreach(ev => dom.window.addEventListener(ev, (_: dom.Event) => touch()))
    // auto-lock after inactivity
    dom.window.setInterval(
      () =>
        session.now().foreach { s =>
          val mins = s.now.settings.autoLockMinutes
          if mins > 0 && js.Date.now() - lastActivity > mins * 60000.0 then lock(s"Locked after $mins minutes of inactivity")
        },
      15000
    )
    dom.window.addEventListener("beforeunload", (_: dom.Event) => session.now().foreach(_.saveNow()))
    registerServiceWorker()
    Keyboard.install()
    val root = dom.document.getElementById("app")
    root.innerHTML = ""
    render(
      root,
      div(
        cls := "app-root",
        child <-- session.signal.map(_.isDefined).map {
          case false => UnlockView()
          case true  => Shell()
        },
        Modal.view,
        Scratch.view,
        Toasts.view,
        Tooltip.view
      )
    )

  private def registerServiceWorker(): Unit =
    val nav = dom.window.navigator.asInstanceOf[js.Dynamic]
    // the Android app serves files from its APK, so it needs no offline cache
    if !js.isUndefined(nav.serviceWorker) && dom.window.location.protocol == "https:" && !DesktopApi.isNative then
      nav.serviceWorker.register("sw.js").`catch`((_: js.Any) => ())
