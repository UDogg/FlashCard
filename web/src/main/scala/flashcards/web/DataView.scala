package flashcards.web

import com.raquo.laminar.api.L.*
import flashcards.core.*
import org.scalajs.dom

import scala.concurrent.ExecutionContext.Implicits.global
import scala.util.{Failure, Success}

/** Import (CSV/TSV, JSON, encrypted vault) and export (CSV/TSV, JSON, encrypted file). */
object DataView:
  def apply(): HtmlElement =
    val s      = App.current
    val text   = Var("")
    val deck   = Var(s.now.decks.headOption.map(_.id).getOrElse(""))
    val tagAll = Var("")
    val preview = text.signal.map { t =>
      if t.trim.isEmpty then Nil else Csv.parse(t, Csv.detectDelimiter(t)).take(6)
    }

    def doImport(): Unit =
      if deck.now().isEmpty then Toasts.error("Choose a deck")
      else
        val t = text.now()
        var result: Option[Csv.ImportResult] = None
        s.update("import") { v =>
          val r = Csv.importInto(v, t, deck.now(), Ui.now(), VaultOps.normalizeTags(List(tagAll.now())))
          result = Some(r)
          r.vault
        }
        result.foreach(r => Toasts.undoable(s"Imported ${r.added} card(s), skipped ${r.skipped}${if r.decksCreated > 0 then s", created ${r.decksCreated} deck(s)" else ""}", () => s.undo()))
        text.set("")

    def onFile(e: dom.Event)(f: (String, String) => Unit): Unit =
      val files = e.target.asInstanceOf[dom.HTMLInputElement].files
      if files.length > 0 then
        val file = files(0)
        Ui.readFile(file)(c => f(file.name, c))
      e.target.asInstanceOf[dom.HTMLInputElement].value = ""

    def importJsonOrVault(name: String, content: String): Unit =
      if content.contains("\"format\"") && content.contains("flashvault") then
        s.mergeEncrypted(content, name).onComplete {
          case Success((added, total)) => Toasts.success(s"Merged $name ($total cards; $added new here)")
          case Failure(e)              => Toasts.error(e.getMessage)
        }
      else
        Codec.vaultFromJson(content) match
          case Left(err) => Toasts.error(err)
          case Right(other) =>
            Modal.confirm("Import plaintext vault?", s"'${other.name}' has ${other.cards.size} cards in ${other.decks.size} decks. They will be merged into this vault.", "Merge") {
              s.update("import json")(v => VaultOps.log(Merge.merge(v, other.copy(id = v.id)), Ui.now(), "vault.import", name))
              Toasts.undoable(s"Merged ${other.cards.size} cards", () => s.undo())
            }

    div(
      cls := "page",
      div(cls := "page-head", h1("Import / Export")),
      div(
        cls := "grid2",
        sectionTag(
          cls := "panel",
          h3("Import CSV / TSV"),
          p(cls := "muted small", "Columns: ", code("front, back, tags, deck, notes, kind"), ". A header row is detected automatically; Anki/Quizlet text exports work. Rows with a ", code("deck"), " column create decks as needed; duplicates are skipped."),
          div(
            cls := "grid2",
            Ui.field("Default deck", select(cls := "input", children <-- s.vault.signal.map(v => Ui.deckOptions(v, deck.now())), onChange.mapToValue --> deck)),
            Ui.field("Add tags", input(cls := "input", placeholder := "e.g. imported", controlled(value <-- tagAll, onInput.mapToValue --> tagAll)))
          ),
          textArea(cls := "input mono", rows := 7, placeholder := "front,back,tags\nWhat is 2+2?,4,math\n…or paste tab-separated rows", controlled(value <-- text, onInput.mapToValue --> text)),
          child <-- preview.map { rows =>
            if rows.isEmpty then emptyNode
            else div(cls := "table-wrap", table(cls := "table compact", tbody(rows.map(r => tr(r.map(c => td(Markup.toPlain(c, 40))))))))
          },
          div(
            cls := "row",
            label(cls := "btn file-btn", "Choose file…", input(tpe := "file", accept := ".csv,.tsv,.txt", onChange --> { e => onFile(e)((_, c) => text.set(c)) })),
            div(cls := "spacer"),
            button(cls := "btn primary", disabled <-- text.signal.map(_.trim.isEmpty), "Import", onClick --> { _ => doImport() })
          )
        ),
        sectionTag(
          cls := "panel",
          h3("Merge a vault"),
          p(cls := "muted small", "Merge another copy of this vault (an encrypted ", code(".vault.json"), " with the same passphrase) or a plaintext JSON export. Newest edits win, deletions are respected and review history is combined."),
          label(cls := "btn file-btn", "Choose vault or JSON file…", input(tpe := "file", accept := ".json", onChange --> { e => onFile(e)(importJsonOrVault) })),
          h3(cls := "mt", "Export"),
          div(
            cls := "stack",
            button(cls := "btn", "⬇ Encrypted vault file (.vault.json)", onClick --> { _ =>
              s.encryptedFile().foreach(c => Ui.download(s"${Ui.slug(s.now.name)}.vault.json", c, "application/json"))
            }),
            button(cls := "btn", "⬇ Cards as CSV", onClick --> { _ =>
              Ui.download(s"${Ui.slug(s.now.name)}.csv", Csv.exportCards(s.now, s.now.cards, ','), "text/csv"); Toasts.info("CSV export is NOT encrypted")
            }),
            button(cls := "btn", "⬇ Cards as TSV (Anki-compatible)", onClick --> { _ =>
              Ui.download(s"${Ui.slug(s.now.name)}.tsv", Csv.exportCards(s.now, s.now.cards, '\t'), "text/tab-separated-values"); Toasts.info("TSV export is NOT encrypted")
            }),
            button(cls := "btn", "⬇ Outline as Org mode (.org)", onClick --> { _ =>
              Ui.download(s"${Ui.slug(s.now.name)}.org", Outline.render(s.now, Set.empty), "text/plain"); Toasts.info("The .org export is NOT encrypted")
            }),
            a(cls := "small", href := Router.hash(Page.Outline("all")), "Import an .org file in the Outline editor →"),
            button(cls := "btn", "⬇ Full backup as plaintext JSON", onClick --> { _ =>
              Modal.confirm("Export unencrypted?", "The JSON file contains all cards and history in plain text. Don't commit it or share it.", "Export") {
                Ui.download(s"${Ui.slug(s.now.name)}.plain.json", Codec.vaultToJson(s.now, pretty = true), "application/json")
              }
            })
          ),
          h3(cls := "mt", "Maintenance"),
          child <-- s.vault.signal.map { v =>
            val dupes = VaultOps.findDuplicates(v)
            div(
              p(cls := "small", s"${dupes.size} group(s) of duplicate cards. "),
              if dupes.nonEmpty then
                button(cls := "btn small", "Delete newer duplicates", onClick --> { _ =>
                  val ids = dupes.flatMap(_.sortBy(_.createdAt).drop(1).map(_.id)).toSet
                  s.update("remove duplicates")(vv => VaultOps.deleteCards(vv, ids, Ui.now()))
                  Toasts.undoable(s"Deleted ${ids.size} duplicate(s)", () => s.undo())
                })
              else emptyNode
            )
          }
        )
      )
    )
