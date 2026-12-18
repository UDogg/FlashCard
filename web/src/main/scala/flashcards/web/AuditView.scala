package flashcards.web

import com.raquo.laminar.api.L.*
import flashcards.core.*

/** Audit trail of changes, plus the help page. */
object AuditView:
  def apply(): HtmlElement =
    val s      = App.current
    val filter = Var("")
    div(
      cls := "page",
      div(cls := "page-head", h1("Audit log"), div(cls := "spacer"),
        input(cls := "input inline", placeholder := "Filter…", controlled(value <-- filter, onInput.mapToValue --> filter)),
        button(cls := "btn", "Export CSV", onClick --> { _ =>
          val rows = s.now.audit.map(a => List(new scalajs.js.Date(a.at.toDouble).toISOString(), a.action, a.detail))
          Ui.download("audit.csv", Csv.write(List("at", "action", "detail") :: rows, ','), "text/csv")
        })),
      p(cls := "muted small", "Every change to the vault is recorded (inside the encrypted vault). The most recent 2,000 entries are kept."),
      div(
        cls := "table-wrap",
        table(
          cls := "table compact",
          thead(tr(th("When"), th("Action"), th("Detail"))),
          tbody(
            children <-- s.vault.signal.combineWith(filter.signal).map { case (v, f) =>
              val lf = f.toLowerCase
              v.audit.reverse.filter(a => lf.isEmpty || a.action.toLowerCase.contains(lf) || a.detail.toLowerCase.contains(lf)).take(500).map { a =>
                tr(td(cls := "nowrap", Ui.fmtDateTime(a.at.toDouble)), td(code(a.action)), td(a.detail))
              }
            }
          )
        )
      ),
      h3(cls := "mt", "Review history"),
      child <-- s.vault.signal.map { v =>
        div(
          cls := "table-wrap",
          table(
            cls := "table compact",
            thead(tr(th("When"), th("Card"), th("Answer"), th("State"), th("Interval"), th("Time"))),
            tbody(v.reviews.reverse.take(200).map { r =>
              tr(
                td(cls := "nowrap", Ui.fmtDateTime(r.at.toDouble)),
                td(cls := "clip", v.cardById.get(r.cardId).map(c => Markup.toPlain(c.front, 50)).getOrElse("(deleted)")),
                td(Rating.fromValue(r.rating).label),
                td(r.state.toString),
                td(if r.scheduledDays > 0 then f"${r.scheduledDays}%.0fd" else "—"),
                td(f"${r.durationMs / 1000.0}%.1fs")
              )
            })
          )
        )
      }
    )

object HelpView:
  val querySyntax: HtmlElement =
    table(
      cls := "table compact",
      tbody(
        List(
          "capital france" -> "cards containing all words (front, back, notes, exact tag)",
          "\"exact phrase\"" -> "quoted phrase",
          "deck:Spanish" -> "deck and its sub-decks (prefix match)",
          "tag:verbs  /  tag:none" -> "tag prefix / untagged cards",
          "is:new is:learning is:review is:due" -> "scheduling state",
          "is:suspended is:flagged is:buried is:leech" -> "card status",
          "flag:1 … flag:4" -> "specific flag colour",
          "kind:cloze  kind:reversed  kind:typein" -> "card type",
          "front:word  back:word" -> "search one side only",
          "created:7  rated:1" -> "added in the last 7 days / reviewed today",
          "-tag:done" -> "negate any term with -",
          "a OR b" -> "alternatives"
        ).map { case (q, d) => tr(td(code(q)), td(d)) }
      )
    )

  def apply(): HtmlElement =
    div(
      cls := "page prose",
      div(cls := "page-head", h1("Help")),
      div(
        cls := "grid2",
        sectionTag(
          cls := "panel",
          h3("Keyboard shortcuts"),
          table(
            cls := "table compact",
            tbody(
              List(
                "Space / Enter" -> "show answer, then answer Good (or the suggested rating)",
                "1 2 3 4" -> "Again / Hard / Good / Easy (quiz: pick choice)",
                "u  or  Ctrl+Z" -> "undo last answer / change",
                "e" -> "edit current card",
                "f" -> "cycle flag",
                "s / b" -> "suspend / bury current card",
                "Esc" -> "leave study, close dialogs",
                "n" -> "new card",
                "/" -> "search cards",
                "Shift+L" -> "lock vault",
                "?" -> "this help"
              ).map { case (k, d) => tr(td(Ui.kbd(k)), td(d)) }
            )
          ),
          h3(cls := "mt", "Card formatting"),
          p("Cards support a safe Markdown subset: ", code("**bold**"), " ", code("*italic*"), " ", code("`code`"), " ", code("~~strike~~"), " ", code("==highlight=="),
            ", lists, ", code("> quotes"), ", fenced code blocks, ", code("[links](https://…)"), " and ", code("![images](https://…)"), "."),
          p("Cloze deletions: ", code("{{c1::Paris}} is the capital of {{c2::France::country}}"), " creates two cards; the text after the second ", code("::"), " is a hint.")
        ),
        sectionTag(
          cls := "panel",
          h3("Search syntax"),
          querySyntax,
          h3(cls := "mt", "Scheduling"),
          p("FlashVault uses the FSRS-4.5 memory model. Each card has a stability (days until recall drops to 90%) and a difficulty. Answering updates both and the next review is scheduled for when recall probability falls to your desired retention. Cards that lapse 8 times are tagged ", code("leech"), "."),
          h3(cls := "mt", "Security model"),
          ul(
            li("The vault is encrypted with AES-256-GCM; the key is derived from your passphrase with PBKDF2-HMAC-SHA256 (600,000 iterations)."),
            li("Decryption happens only in your browser (or the Java CLI). The server and the GitHub repository only ever see ciphertext."),
            li("GitHub tokens are encrypted with your vault key and kept in this browser only."),
            li("There is no passphrase recovery. Keep a backup of your passphrase."),
            li("The vault auto-locks after inactivity (configurable in Settings).")
          )
        )
      )
    )
