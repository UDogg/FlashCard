package flashcards.web

import com.raquo.laminar.api.L.*
import flashcards.core.*

import scala.concurrent.ExecutionContext.Implicits.global
import scala.util.{Failure, Success}

/** GitHub sync: store the encrypted vault in a repository through the Contents API. */
object SyncView:
  def apply(): HtmlElement =
    val s      = App.current
    val guess  = GitHub.guessFromLocation()
    val cur    = s.now.settings.sync
    val draft  = Var(
      if cur.isConfigured then cur
      else cur.copy(owner = guess.map(_._1).getOrElse(""), repo = guess.map(_._2).getOrElse(""), path = s"vaults/${Ui.slug(s.now.name)}.vault.json")
    )
    val token  = Var("")
    val access = Var(Option.empty[String])

    def saveTarget(quiet: Boolean = false): Boolean =
      val t = draft.now()
      if !t.isConfigured then { Toasts.error("Owner, repository and path are required"); false }
      else if !t.path.endsWith(".vault.json") then { Toasts.error("Use a path ending in .vault.json so the web app can list it"); false }
      else
        if s.now.settings.sync != t then
          s.update("sync settings")(v => VaultOps.updateSettings(v, v.settings.copy(sync = t), Ui.now()))
          if !quiet then Toasts.success("Sync settings saved")
        if s.syncState.now() == SyncState.Off then s.syncState.set(SyncState.Idle)
        true

    def run(label: String)(f: => scala.concurrent.Future[Unit]): Unit =
      if saveTarget(quiet = true) then f.onComplete {
        case Success(_) => Toasts.success(s"$label complete")
        case Failure(e) => Toasts.error(e.getMessage)
      }

    def field(label: String, get: SyncTarget => String, set: (SyncTarget, String) => SyncTarget, hint: String = "") =
      Ui.field(label, input(cls := "input", controlled(value <-- draft.signal.map(get), onInput.mapToValue --> { t => draft.update(x => set(x, t.trim)) })), hint)

    div(
      cls := "page",
      div(cls := "page-head", h1("Sync with GitHub")),
      div(
        cls := "grid2",
        sectionTag(
          cls := "panel",
          h3("Repository"),
          div(cls := "grid2", field("Owner", _.owner, (x, t) => x.copy(owner = t)), field("Repository", _.repo, (x, t) => x.copy(repo = t))),
          div(cls := "grid2", field("Branch", _.branch, (x, t) => x.copy(branch = t)), field("File path", _.path, (x, t) => x.copy(path = t), "e.g. vaults/my.vault.json")),
          label(cls := "check", input(tpe := "checkbox", controlled(checked <-- draft.signal.map(_.autoPush), onClick.mapToChecked --> { b => draft.update(_.copy(autoPush = b)) })),
            " Auto-push changes (a few seconds after you stop editing)"),
          div(cls := "row", button(cls := "btn", "Save", onClick --> { _ => if saveTarget() then () })),
          h3(cls := "mt", "Access token"),
          child <-- s.hasToken.signal.map {
            case true =>
              div(
                p(cls := "ok", "✓ A token is saved on this device, encrypted with your vault key."),
                div(
                  cls := "row",
                  button(cls := "btn small", "Test access", onClick --> { _ =>
                    val t = draft.now()
                    GitHub.checkAccess(t.owner, t.repo, s.tokenValue).onComplete {
                      case Success(push) => access.set(Some(if push then "✓ Token can push to this repository" else "⚠ Token can read but NOT push"))
                      case Failure(e)    => access.set(Some(e.getMessage))
                    }
                  }),
                  button(cls := "btn small danger", "Forget token", onClick --> { _ => s.setToken(""); Toasts.info("Token removed from this device") })
                ),
                child.maybe <-- access.signal.map(_.map(m => p(cls := "small", m)))
              )
            case false =>
              form(
                onSubmit.preventDefault --> { _ => s.setToken(token.now()); token.set(""); Toasts.success("Token saved (encrypted)") },
                Ui.field("Fine-grained personal access token", input(cls := "input", tpe := "password", autoComplete := "off", placeholder := "github_pat_…", controlled(value <-- token, onInput.mapToValue --> token)),
                  "Stored only in this browser, encrypted with your vault key. Never written into the vault or the repository."),
                button(tpe := "submit", cls := "btn", disabled <-- token.signal.map(_.trim.isEmpty), "Save token")
              )
          },
          h3(cls := "mt", "Actions"),
          div(
            cls := "row",
            button(cls := "btn", "⬇ Pull & merge", title := "Fetch the repository copy and merge it into this vault", onClick --> { _ => run("Pull")(s.pull()) }),
            button(cls := "btn primary", disabled <-- s.hasToken.signal.map(!_), "⬆ Push", title := "Merge with the repository copy, then commit the encrypted vault", onClick --> { _ => run("Push")(s.push()) })
          ),
          p(cls := "small", child <-- s.syncState.signal.map {
            case SyncState.Off          => span(cls := "muted", "Not configured")
            case SyncState.Idle         => span(cls := "muted", "Ready")
            case SyncState.Busy         => span("Working…")
            case SyncState.Done(at, w)  => span(cls := "ok", s"Last $w at ${Ui.fmtDateTime(at)}")
            case SyncState.Failed(m)    => span(cls := "err", m)
          })
        ),
        sectionTag(
          cls := "panel prose",
          h3("How it works"),
          ol(
            li("Your vault is encrypted in the browser (AES-256-GCM, keyed by your passphrase and post-quantum ML-KEM-768). Only ciphertext is committed — the repository can be public."),
            li("Push first pulls the current file; if someone (another device, the CLI) changed it, the two copies are merged: newest edits win, deletions are kept, review histories are combined."),
            li("Each push is a normal commit, so you get full version history and can roll back with git."),
            li("Pushing to the default branch also redeploys GitHub Pages, so the newest vault is served to every device.")
          ),
          h3("Create a token"),
          ol(
            li("GitHub → Settings → Developer settings → Fine-grained tokens → Generate new token."),
            li("Repository access: Only select repositories → this repository."),
            li("Permissions → Repository → Contents: Read and write. Nothing else is needed."),
            li("Pick a sensible expiry; paste the token here.")
          ),
          p(cls := "small muted", "Prefer the terminal? The Java CLI reads and writes the same file: ", code("flashcards study vaults/my.vault.json"), ".")
        )
      )
    )
