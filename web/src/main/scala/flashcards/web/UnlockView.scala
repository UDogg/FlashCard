package flashcards.web

import com.raquo.laminar.api.L.*
import org.scalajs.dom

import scala.concurrent.ExecutionContext.Implicits.global
import scala.scalajs.js
import scala.util.{Failure, Success}

/** Lock screen: open a vault from the repository, this device or a file, or create a new one. */
object UnlockView:
  private enum Source:
    case Repo(file: String)
    case Local(id: String, label: String)
    case Upload(name: String, content: String)

  def apply(): HtmlElement =
    val tab        = Var(if LocalStore.index.nonEmpty then "open" else "open")
    val repoFiles  = Var(List.empty[String])
    val selected   = Var(Option.empty[Source])
    val passphrase = Var("")
    val busy       = Var(false)
    val error      = Var(Option.empty[String])

    dom.fetch("vaults/index.json").toFuture.flatMap(_.text().toFuture).foreach { t =>
      val files = scala.util.Try(js.JSON.parse(t).asInstanceOf[js.Array[String]].toList).getOrElse(Nil)
      repoFiles.set(files)
      if selected.now().isEmpty then
        LocalStore.index.headOption match
          case Some(e) => selected.set(Some(Source.Local(e.id, e.label)))
          case None    => files.headOption.foreach(f => selected.set(Some(Source.Repo(f))))
    }
    LocalStore.index.headOption.foreach(e => selected.set(Some(Source.Local(e.id, e.label))))

    def unlock(): Unit =
      selected.now().foreach { src =>
        busy.set(true)
        error.set(None)
        val content: scala.concurrent.Future[(String, String)] = src match
          case Source.Repo(f) =>
            dom.fetch(s"vaults/$f", new dom.RequestInit { cache = dom.RequestCache.`no-cache` }).toFuture.flatMap { r =>
              if r.ok then r.text().toFuture.map(_ -> s"repo:$f") else scala.concurrent.Future.failed(new Exception(s"Could not load vaults/$f (${r.status})"))
            }
          case Source.Local(id, _) =>
            LocalStore.get(id) match
              case Some(env) => scala.concurrent.Future.successful(flashcards.core.Envelope.toJson(env) -> "local")
              case None      => scala.concurrent.Future.failed(new Exception("That vault is no longer stored on this device"))
          case Source.Upload(name, c) => scala.concurrent.Future.successful(c -> s"file:$name")
        content.flatMap { case (json, origin) => Session.open(json, passphrase.now(), origin) }.onComplete {
          case Success(s) =>
            busy.set(false)
            passphrase.set("")
            App.touch()
            App.applyTheme(s.now.settings.theme)
            App.session.set(Some(s))
            if Router.page.now() == Page.Dashboard then Router.go(Page.Dashboard)
          case Failure(e) =>
            busy.set(false)
            error.set(Some(e match
              case _: WrongPassphrase => "Wrong passphrase — or the file has been tampered with."
              case other              => other.getMessage))
        }
      }

    val sourceList = div(
      cls := "source-list",
      children <-- repoFiles.signal.combineWith(selected.signal).map { case (files, sel) =>
        val local = LocalStore.index
        val repoItems = files.map { f =>
          sourceItem(s"📦 $f", "Encrypted vault in the GitHub repository", sel.contains(Source.Repo(f)), () => selected.set(Some(Source.Repo(f))))
        }
        val localItems = local.map { e =>
          sourceItem(s"💻 ${e.label}", s"On this device · last saved ${Ui.fmtDateTime(e.updatedAt)}", sel.exists { case Source.Local(id, _) => id == e.id; case _ => false },
            () => selected.set(Some(Source.Local(e.id, e.label))),
            Some(() => Modal.confirm("Remove from this device?", s"The encrypted copy of '${e.label}' will be deleted from this browser. Copies on GitHub or in files are not affected.", "Remove", danger = true) {
              LocalStore.remove(e.id); selected.set(None); repoFiles.update(identity)
            }))
        }
        val uploaded = sel.collect { case u: Source.Upload => sourceItem(s"📄 ${u.name}", "Uploaded file", true, () => ()) }.toList
        if repoItems.isEmpty && localItems.isEmpty && uploaded.isEmpty then List(p(cls := "muted", "No vaults yet — create one or open a file."))
        else (localItems ++ repoItems ++ uploaded)
      },
      label(
        cls := "btn ghost file-btn",
        "Open a .vault.json file…",
        input(
          tpe := "file",
          accept := ".json,application/json",
          onChange --> { e =>
            val files = e.target.asInstanceOf[dom.HTMLInputElement].files
            if files.length > 0 then Ui.readFile(files(0))(c => selected.set(Some(Source.Upload(files(0).name, c))))
          }
        )
      )
    )

    val openPane = form(
      onSubmit.preventDefault --> { _ => unlock() },
      sourceList,
      Ui.field(
        "Passphrase",
        input(
          cls := "input",
          tpe := "password",
          autoComplete := "current-password",
          placeholder := "Vault passphrase",
          controlled(value <-- passphrase, onInput.mapToValue --> passphrase),
          onMountCallback(_.thisNode.ref.focus())
        )
      ),
      child.maybe <-- error.signal.map(_.map(e => div(cls := "alert error", e))),
      button(
        tpe := "submit",
        cls := "btn primary block",
        disabled <-- busy.signal.combineWith(selected.signal).map { case (b, s) => b || s.isEmpty },
        child.text <-- busy.signal.map(if _ then "Deriving key & decrypting…" else "Unlock")
      ),
      p(cls := "muted small", "The demo vault's passphrase is ", code("flashcards-demo"), ".")
    )

    div(
      cls := "unlock",
      div(
        cls := "unlock-card",
        div(cls := "brand big", span(cls := "logo", "▦"), " FlashVault"),
        p(cls := "muted", "Encrypted spaced-repetition flashcards. Decryption happens only in your browser."),
        div(
          cls := "tabs",
          button(cls := "tab", cls("active") <-- tab.signal.map(_ == "open"), "Open vault", onClick --> { _ => tab.set("open") }),
          button(cls := "tab", cls("active") <-- tab.signal.map(_ == "create"), "Create new", onClick --> { _ => tab.set("create") })
        ),
        child <-- tab.signal.map {
          case "create" => createPane()
          case _        => openPane
        },
        div(
          cls := "unlock-foot",
          Ui.icon("lock"),
          small(" AES-256-GCM · PBKDF2-SHA256 (600k) · Scala.js + Java · ", a(href := "https://github.com/UDogg/FlashCard", target := "_blank", rel := "noopener", "source"))
        )
      )
    )

  private def sourceItem(heading: String, sub: String, active: Boolean, select: () => Unit, remove: Option[() => Unit] = None): HtmlElement =
    div(
      cls := "source-item",
      cls("active") := active,
      tabIndex := 0,
      role := "button",
      onClick --> { _ => select() },
      onKeyDown.filter(e => e.key == "Enter" || e.key == " ") --> { e => e.preventDefault(); select() },
      div(div(cls := "source-title", heading), small(cls := "muted", sub)),
      remove.map(r => button(tpe := "button", cls := "icon", title := "Remove from this device", "🗑", onClick.stopPropagation --> { _ => r() }))
    )

  private def createPane(): HtmlElement =
    val name    = Var("My Flashcards")
    val pass    = Var("")
    val confirm = Var("")
    val samples = Var(true)
    val busy    = Var(false)
    val error   = Var(Option.empty[String])

    def create(): Unit =
      if pass.now() != confirm.now() then error.set(Some("Passphrases do not match"))
      else if Ui.strength(pass.now())._1 < 2 then error.set(Some("Choose a stronger passphrase: 4+ random words or 12+ mixed characters. The vault may be stored in a public repository."))
      else if name.now().trim.isEmpty then error.set(Some("Give the vault a name"))
      else
        busy.set(true)
        Session.create(name.now().trim, pass.now(), samples.now()).onComplete {
          case Success(s) =>
            busy.set(false)
            App.session.set(Some(s))
            Router.go(Page.Dashboard)
            Toasts.success("Vault created and saved (encrypted) on this device. Set up Sync to store it in GitHub.")
          case Failure(e) =>
            busy.set(false)
            error.set(Some(e.getMessage))
        }

    form(
      onSubmit.preventDefault --> { _ => create() },
      Ui.field("Vault name", input(cls := "input", controlled(value <-- name, onInput.mapToValue --> name))),
      Ui.field("Passphrase", input(cls := "input", tpe := "password", autoComplete := "new-password", controlled(value <-- pass, onInput.mapToValue --> pass)),
        "There is no recovery. If you forget it, the vault cannot be decrypted."),
      Ui.strengthMeter(pass.signal),
      Ui.field("Repeat passphrase", input(cls := "input", tpe := "password", autoComplete := "new-password", controlled(value <-- confirm, onInput.mapToValue --> confirm))),
      label(cls := "check", input(tpe := "checkbox", controlled(checked <-- samples, onClick.mapToChecked --> samples)), " Include sample decks"),
      child.maybe <-- error.signal.map(_.map(e => div(cls := "alert error", e))),
      button(tpe := "submit", cls := "btn primary block", disabled <-- busy.signal, child.text <-- busy.signal.map(if _ then "Creating…" else "Create encrypted vault"))
    )
