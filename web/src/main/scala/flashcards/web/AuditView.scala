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
      p("This page is the quick reference. The ", a(href := "https://github.com/UDogg/FlashCard/blob/main/docs/MANUAL.md", target := "_blank", rel := "noopener", "full user manual"), " covers every feature, every shortcut, how the app differs on web, desktop, Android and iPhone, and study tips."),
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
                "t" -> "read the card aloud",
                "s / b" -> "suspend / bury current card",
                "Esc" -> "leave study, close dialogs",
                "n" -> "new card",
                "/" -> "search cards",
                "Shift+L" -> "lock vault",
                "Ctrl/⌘+K" -> "command palette: go anywhere, run anything, find any card",
                "Ctrl+` or Alt+X" -> "scratch editor: Org-mode notes with Vim keys (SPC leader, C-z for Emacs keys) — SPC h inside lists every key",
                "?" -> "this help",
                "Outline: Tab / Shift+Tab" -> "demote / promote the heading under the caret",
                "Outline: Alt+Enter, Ctrl+S" -> "new heading · apply the outline",
                "Mind map: + − 0" -> "zoom in / out / fit (drag to pan)"
              ).map { case (k, d) => tr(td(Ui.kbd(k)), td(d)) }
            )
          ),
          h3(cls := "mt", "Card formatting"),
          p("Cards support a safe Markdown subset: ", code("**bold**"), " ", code("*italic*"), " ", code("`code`"), " ", code("~~strike~~"), " ", code("==highlight=="),
            ", lists, ", code("> quotes"), ", fenced code blocks, ", code("[links](https://…)"), " and ", code("![images](https://…)"), ". Paste or drop an image into the editor to embed it (encrypted with the card)."),
          p("Link cards like a wiki: ", code("[[Photosynthesis]]"), " or ", code("[[Photosynthesis|label]]"), " points to the card with that front (or a deck with that name). Links show up as dashed lines in the mind map."),
          p("Cloze deletions: ", code("{{c1::Paris}} is the capital of {{c2::France::country}}"), " creates two cards; the text after the second ", code("::"), " is a hint.")
        ),
        sectionTag(
          cls := "panel",
          h3("Search syntax"),
          querySyntax,
          h3(cls := "mt", "Outline & mind map"),
          p("The ", a(href := Router.hash(Page.Outline("all")), "Outline"), " page shows a deck as Org-mode text: headings with children are decks, leaf headings are cards (heading = front, text = back). Write or paste many cards at once, reorganise decks by moving headings, and import or export ", code(".org"), " files (Emacs Org mode and org-drill files work)."),
          p("The ", a(href := Router.hash(Page.MindMap("all")), "Mind map"), " draws decks and cards as a tree around your vault, with ", code("[[links]]"), " as cross-links. Filled dots are cards you remember well, pale ones are fading, hollow ones are new."),
          h3(cls := "mt", "Scratch editor"),
          p("Press ", Ui.kbd("Ctrl+`"), " or ", Ui.kbd("Alt+X"), " anywhere (or choose Scratch notes in the menu) for a popup note taker. It behaves like a Vim-keys Emacs: normal and visual state are Vim with a Doom-style ",
            code("SPC"), " leader, insert state types with Emacs keys, ", code("C-z"), " flips the buffer to Emacs keys and ", code("C-c v"), " turns Vim keys off everywhere. Buffers are Org mode: fold headings with ",
            code("TAB"), ", cycle ", code("TODO"), " with ", code("C-c C-t"), ", tick checkboxes with ", code("C-c C-c"), ", align tables with ", code("TAB"), "."),
          p("Notes are saved inside the encrypted vault and synced with it. ", code("SPC ,"), " (or ", code("C-x b"), ") also lists every deck as an ", code("*outline: Deck*"),
            " buffer: edit cards as Org text and ", code(":w"), " to apply. ", code("SPC h"), " in the editor shows every key. Browsers keep Ctrl+W, Ctrl+N and Ctrl+T for themselves: use the arrow keys for C-n and M-x kill-region for C-w. Notes are saved before the page closes."),
          h3(cls := "mt", "Scheduling"),
          p("FlashVault uses the FSRS-4.5 memory model. Each card has a stability (days until recall drops to 90%) and a difficulty. Answering updates both and the next review is scheduled for when recall probability falls to your desired retention. Cards that lapse 8 times are tagged ", code("leech"), "."),
          h3(cls := "mt", "Security model"),
          ul(
            li("The vault is encrypted with AES-256-GCM. Every save gets its own key, combining your passphrase (PBKDF2-HMAC-SHA256, 600,000 iterations) with a fresh shared secret from ML-KEM-768, the post-quantum key exchange standardised by NIST in FIPS 203. The ML-KEM private key is sealed under your passphrase."),
            li("Decryption happens only in your browser (or the Java CLI). The server and the GitHub repository only ever see ciphertext."),
            li("GitHub tokens are encrypted with your vault key and kept in this browser only."),
            li("There is no passphrase recovery. Keep a backup of your passphrase."),
            li("The vault auto-locks after inactivity (configurable in Settings).")
          )
        )
      )
    )
