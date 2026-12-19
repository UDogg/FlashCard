package flashcards.web

import com.raquo.laminar.api.L.*
import flashcards.core.*

import scala.concurrent.ExecutionContext.Implicits.global
import scala.util.{Failure, Success}

/** Scheduler, study, security and vault settings. */
object SettingsView:
  private def steps(s: String): Option[List[Int]] =
    val parts = s.split("[ ,]+").map(_.trim).filter(_.nonEmpty).toList
    val ints  = parts.flatMap(_.stripSuffix("m").toIntOption)
    Option.when(ints.size == parts.size && ints.forall(_ > 0))(ints)

  def apply(): HtmlElement =
    val s     = App.current
    val draft = Var(s.now.settings)
    val name  = Var(s.now.name)
    val learn = Var(s.now.settings.learningStepsMinutes.mkString(" "))
    val relearn = Var(s.now.settings.relearningStepsMinutes.mkString(" "))

    def save(): Unit =
      (steps(learn.now()), steps(relearn.now()) .orElse(Option.when(relearn.now().trim.isEmpty)(Nil))) match
        case (Some(l), Some(r)) =>
          val st = draft.now().copy(learningStepsMinutes = l, relearningStepsMinutes = r)
          s.update("settings") { v =>
            val renamed = if name.now().trim.nonEmpty && name.now().trim != v.name then VaultOps.rename(v, name.now(), Ui.now()) else v
            VaultOps.updateSettings(renamed, st.copy(sync = renamed.settings.sync), Ui.now())
          }
          App.applyTheme(st.theme)
          Toasts.success("Settings saved")
        case _ => Toasts.error("Steps must be positive whole minutes, e.g. \"1 10\"")

    def num(label: String, get: Settings => Double, set: (Settings, Double) => Settings, min: Double, max: Double, step: Double, hint: String = ""): HtmlElement =
      Ui.field(label, input(cls := "input", tpe := "number", minAttr := min.toString, maxAttr := max.toString, stepAttr := step.toString,
        controlled(value <-- draft.signal.map(x => { val d = get(x); if d == d.floor then d.toLong.toString else d.toString }),
          onInput.mapToValue --> { t => t.toDoubleOption.foreach(d => draft.update(x => set(x, math.max(min, math.min(max, d))))) })), hint)

    div(
      cls := "page",
      div(cls := "page-head", h1("Settings"), div(cls := "spacer"), button(cls := "btn primary", "Save settings", onClick --> { _ => save() })),
      div(
        cls := "grid2",
        sectionTag(
          cls := "panel",
          h3("Scheduler (FSRS)"),
          Ui.field(
            "Desired retention",
            div(
              cls := "row",
              input(tpe := "range", minAttr := "0.70", maxAttr := "0.97", stepAttr := "0.01",
                controlled(value <-- draft.signal.map(_.desiredRetention.toString), onInput.mapToValue --> { t => t.toDoubleOption.foreach(d => draft.update(_.copy(desiredRetention = d))) })),
              strong(child.text <-- draft.signal.map(x => Ui.pct(x.desiredRetention)))
            ),
            "Probability of remembering a card when it comes due. Higher = more reviews. 85–92% is typical."
          ),
          Ui.field("Learning steps (minutes)", input(cls := "input", controlled(value <-- learn, onInput.mapToValue --> learn)), "Steps for new cards before they graduate, e.g. 1 10"),
          Ui.field("Relearning steps (minutes)", input(cls := "input", controlled(value <-- relearn, onInput.mapToValue --> relearn)), "Steps after forgetting a review card"),
          num("Maximum interval (days)", _.maximumIntervalDays, (x, d) => x.copy(maximumIntervalDays = d.toInt), 1, 36500, 1),
          num("Learn-ahead limit (minutes)", _.learnAheadMinutes, (x, d) => x.copy(learnAheadMinutes = d.toInt), 0, 240, 1, "Show learning cards early when nothing else is due"),
          label(cls := "check", input(tpe := "checkbox", controlled(checked <-- draft.signal.map(_.fuzz), onClick.mapToChecked --> { b => draft.update(_.copy(fuzz = b)) })), " Interval fuzz (spread out cards added together)"),
          detailsTag(
            summaryTag("Advanced: FSRS weights"),
            textArea(cls := "input mono", rows := 3,
              controlled(value <-- draft.signal.map(_.weights.mkString(", ")), onInput.mapToValue --> { t =>
                val ws = t.split("[ ,]+").flatMap(_.toDoubleOption).toList
                if ws.size >= 17 then draft.update(_.copy(weights = ws))
              })),
            button(cls := "btn small", "Reset to defaults", onClick --> { _ => draft.update(_.copy(weights = Fsrs.DefaultWeights.toList)) })
          )
        ),
        sectionTag(
          cls := "panel",
          h3("General"),
          Ui.field("Vault name", input(cls := "input", controlled(value <-- name, onInput.mapToValue --> name))),
          num("Next day starts at (hour)", _.dayStartHour, (x, d) => x.copy(dayStartHour = d.toInt), 0, 23, 1),
          Ui.field("Theme", select(cls := "input", List("system", "light", "dark").map(t => option(value := t, t.capitalize, selected := (t == draft.now().theme))), onChange.mapToValue --> { t => draft.update(_.copy(theme = t)) })),
          num("Daily goal (reviews)", _.dailyGoal, (x, d) => x.copy(dailyGoal = d.toInt), 0, 5000, 5, "Shown as a progress ring on the dashboard"),
          Ui.field(
            "Text size",
            div(
              cls := "row",
              input(tpe := "range", minAttr := "0.85", maxAttr := "1.4", stepAttr := "0.05",
                controlled(value <-- draft.signal.map(_.fontScale.toString), onInput.mapToValue --> { t => t.toDoubleOption.foreach(d => draft.update(_.copy(fontScale = d))) })),
              strong(child.text <-- draft.signal.map(x => Ui.pct(x.fontScale)))
            )
          ),
          label(cls := "check", input(tpe := "checkbox", controlled(checked <-- draft.signal.map(_.showIntervalsOnButtons), onClick.mapToChecked --> { b => draft.update(_.copy(showIntervalsOnButtons = b)) })), " Show next intervals on answer buttons"),
          h3(cls := "mt", "Storage"),
          storage(s),
          h3(cls := "mt", "Security"),
          num("Auto-lock after (minutes, 0 = never)", _.autoLockMinutes, (x, d) => x.copy(autoLockMinutes = d.toInt), 0, 1440, 1),
          p(cls := "small muted", s"Encryption: AES-256-GCM. Each save's key combines your passphrase (PBKDF2-HMAC-SHA256, ${"%,d".format(s.iterations)} iterations) with a fresh ML-KEM-768 (NIST FIPS 203, post-quantum) shared secret through HKDF-SHA256."),
          button(cls := "btn", "Change passphrase…", onClick --> { _ => changePassphrase(s) }),
          h3(cls := "mt", "Danger zone"),
          div(
            cls := "stack",
            button(cls := "btn danger", "Reset all review progress…", onClick --> { _ =>
              Modal.confirm("Reset all progress?", "Every card becomes new and the review history is cleared. You can undo right after.", "Reset everything", danger = true) {
                s.update("reset all")(v => VaultOps.reset(v, v.cards.map(_.id).toSet, Ui.now()).copy(reviews = Nil))
                Toasts.undoable("All progress reset", () => s.undo())
              }
            }),
            button(cls := "btn danger", "Remove this vault from this device…", onClick --> { _ =>
              Modal.confirm("Remove from this device?", "The encrypted local copy (and saved GitHub token) will be deleted from this browser. Make sure it is synced or exported first.", "Remove", danger = true) {
                LocalStore.remove(s.id)
                App.lock("Vault removed from this device")
              }
            })
          )
        )
      )
    )

  private def storage(s: Session): HtmlElement =
    div(
      cls := "stack",
      child <-- s.desktopFile.signal.combineWith(DesktopApi.dataDir.signal).map {
        case (Some(f), dir) =>
          div(
            p(cls := "small", if DesktopApi.isNative then "Android app: this vault is saved as an encrypted file in the app's private storage." else "Desktop app: this vault is saved as an encrypted file on disk."),
            p(cls := "small mono", dir.map(d => s"$d/$f").getOrElse(f)),
            button(cls := "btn small", DesktopApi.revealLabel, onClick --> { _ => DesktopApi.reveal() })
          )
        case (None, _) =>
          div(
            p(cls := "small", "Saved encrypted in this browser's local storage. Sync to GitHub or download an encrypted backup to keep a copy elsewhere."),
            a(cls := "small", href := "https://github.com/UDogg/FlashCard/releases/latest", target := "_blank", rel := "noopener", "Get the desktop app (saves vault files on disk) ↗")
          )
      }
    )

  private def changePassphrase(s: Session): Unit =
    val cur  = Var("")
    val next = Var("")
    val rep  = Var("")
    val busy = Var(false)
    Modal.open(
      form(
        onSubmit.preventDefault --> { _ =>
          if !s.checkPassphrase(cur.now()) then Toasts.error("Current passphrase is wrong")
          else if next.now() != rep.now() then Toasts.error("New passphrases do not match")
          else if Ui.strength(next.now())._1 < 2 then Toasts.error("Choose a stronger passphrase")
          else
            busy.set(true)
            s.changePassphrase(next.now()).onComplete {
              case Success(_) =>
                Modal.close()
                Toasts.success(if s.now.settings.sync.isConfigured then "Passphrase changed. Push to GitHub to update the repository copy." else "Passphrase changed")
              case Failure(e) => busy.set(false); Toasts.error(e.getMessage)
            }
        },
        h2("Change passphrase"),
        Ui.field("Current passphrase", input(cls := "input", tpe := "password", autoComplete := "current-password", controlled(value <-- cur, onInput.mapToValue --> cur), onMountCallback(_.thisNode.ref.focus()))),
        Ui.field("New passphrase", input(cls := "input", tpe := "password", autoComplete := "new-password", controlled(value <-- next, onInput.mapToValue --> next))),
        Ui.strengthMeter(next.signal),
        Ui.field("Repeat new passphrase", input(cls := "input", tpe := "password", autoComplete := "new-password", controlled(value <-- rep, onInput.mapToValue --> rep))),
        div(cls := "row end", button(tpe := "button", cls := "btn", "Cancel", onClick --> { _ => Modal.close() }),
          button(tpe := "submit", cls := "btn primary", disabled <-- busy.signal, child.text <-- busy.signal.map(if _ then "Re-encrypting…" else "Change passphrase")))
      )
    )
