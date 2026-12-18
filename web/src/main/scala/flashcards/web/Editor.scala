package flashcards.web

import com.raquo.laminar.api.L.*
import flashcards.core.*
import org.scalajs.dom

import scala.concurrent.ExecutionContext.Implicits.global
import scala.util.{Failure, Success}

/** Card and deck editors (shown in the modal). */
object Editor:
  def openNew(deckId: Option[String]): Unit =
    val v    = App.current.now
    val last = LocalStore.pref("lastDeck").filter(v.deckById.contains)
    val deck = deckId.orElse(last).orElse(v.decks.headOption.map(_.id))
    deck match
      case None    => Toasts.error("Create a deck first")
      case Some(d) => Modal.open(cardForm(Card("", d, front = "", back = ""), isNew = true))

  def openEdit(card: Card, onSaved: Card => Unit = _ => ()): Unit = Modal.open(cardForm(card, isNew = false, onSaved))

  private def cardForm(initial: Card, isNew: Boolean, onSaved: Card => Unit = _ => ()): HtmlElement =
    val s      = App.current
    val draft  = Var(initial)
    val tagsV  = Var(initial.tags.mkString(" "))
    val errors = Var(List.empty[String])
    val keepOpen = Var(isNew)
    var frontArea: Option[dom.HTMLTextAreaElement] = None
    var backArea: Option[dom.HTMLTextAreaElement]  = None
    var lastArea: Option[dom.HTMLTextAreaElement]  = None

    def addImages(fs: List[dom.File], target: Option[dom.HTMLTextAreaElement]): Unit =
      fs.filter(Images.isImage).foreach { f =>
        Images.toDataUrl(f).onComplete {
          case Success(url) =>
            target.orElse(frontArea).foreach { ta =>
              val alt  = f.name.replaceAll("""\.[^.]+$""", "").replaceAll("""[\[\]()]""", "").take(40)
              val next = Images.insertAtCaret(ta, s"![${if alt.isEmpty then "image" else alt}]($url)")
              if backArea.contains(ta) then draft.update(_.copy(back = next)) else draft.update(_.copy(front = next))
            }
            Toasts.success(s"Image added (${url.length * 3 / 4 / 1024} KB, encrypted with the card)")
          case Failure(e) => Toasts.error(e.getMessage)
        }
      }

    def imageEvents(area: => Option[dom.HTMLTextAreaElement]) = Seq(
      onPaste --> { e =>
        val fs = Images.fromClipboard(e.asInstanceOf[dom.ClipboardEvent])
        if fs.nonEmpty then { e.preventDefault(); addImages(fs, area) }
      },
      onDragOver --> { e => e.preventDefault() },
      onDrop --> { e =>
        val fs = Images.files(e.dataTransfer.files).filter(Images.isImage)
        if fs.nonEmpty then { e.preventDefault(); addImages(fs, area) }
      },
      onFocus --> { _ => lastArea = area }
    )

    def save(): Unit =
      val c   = draft.now().copy(tags = VaultOps.normalizeTags(List(tagsV.now())))
      val err = VaultOps.validate(c)
      errors.set(err)
      if err.isEmpty then
        val t = Ui.now()
        if isNew then
          s.update("add card")(v => VaultOps.addCard(v, c, t))
          LocalStore.setPref("lastDeck", c.deckId)
          Toasts.success("Card added")
          if keepOpen.now() then
            draft.set(Card("", c.deckId, c.kind, "", "", tags = c.tags))
            frontArea.foreach(_.focus())
          else Modal.close()
        else
          s.update("edit card")(v => VaultOps.updateCard(v, c, t))
          onSaved(s.now.cardById.getOrElse(c.id, c))
          Toasts.success("Card saved")
          Modal.close()

    def insertCloze(): Unit = frontArea.foreach { ta =>
      val text  = ta.value
      val (a, b) = (ta.selectionStart, ta.selectionEnd)
      val n     = Cloze.nextNumber(text)
      val sel   = text.substring(a, b)
      val ins   = s"{{c$n::${if sel.isEmpty then "…" else sel}}}"
      val next  = text.substring(0, a) + ins + text.substring(b)
      draft.update(_.copy(front = next, kind = CardKind.Cloze))
      ta.value = next
      ta.focus()
    }

    def wrap(marker: String): Unit = frontArea.foreach { ta =>
      val text = ta.value
      val (a, b) = (ta.selectionStart, ta.selectionEnd)
      val next = text.substring(0, a) + marker + text.substring(a, b) + marker + text.substring(b)
      draft.update(_.copy(front = next))
      ta.value = next
      ta.focus()
    }

    form(
      cls := "editor",
      onSubmit.preventDefault --> { _ => save() },
      onKeyDown.filter(e => (e.ctrlKey || e.metaKey) && e.key == "Enter") --> { e => e.preventDefault(); save() },
      h2(if isNew then "New card" else "Edit card"),
      div(
        cls := "grid2",
        Ui.field("Deck", select(cls := "input", Ui.deckOptions(s.now, initial.deckId), onChange.mapToValue --> { d => draft.update(_.copy(deckId = d)) })),
        Ui.field(
          "Type",
          select(
            cls := "input",
            CardKind.values.toList.map(k => option(value := k.toString, kindLabel(k), selected <-- draft.signal.map(_.kind == k))),
            onChange.mapToValue --> { k => draft.update(_.copy(kind = CardKind.valueOf(k))) }
          )
        )
      ),
      div(
        cls := "toolbar",
        button(tpe := "button", cls := "btn small", "B", title := "Bold", onClick --> { _ => wrap("**") }),
        button(tpe := "button", cls := "btn small", em("I"), title := "Italic", onClick --> { _ => wrap("*") }),
        button(tpe := "button", cls := "btn small", code("</>"), title := "Code", onClick --> { _ => wrap("`") }),
        button(tpe := "button", cls := "btn small", "[…] Cloze", title := "Make selection a cloze deletion", onClick --> { _ => insertCloze() }),
        label(
          cls := "btn small",
          title := "Add an image (or paste / drop one into a field)",
          "🖼 Image",
          input(tpe := "file", accept := "image/*", cls := "visually-hidden",
            onChange --> { e =>
              val el = e.target.asInstanceOf[dom.HTMLInputElement]
              addImages(Images.files(el.files), lastArea)
              el.value = ""
            })
        )
      ),
      Ui.field(
        "Front",
        textArea(
          cls := "input",
          rows := 4,
          placeholder <-- draft.signal.map(c => if c.kind == CardKind.Cloze then "Use {{c1::answer}} or {{c1::answer::hint}}" else "Question (Markdown supported)"),
          controlled(value <-- draft.signal.map(_.front), onInput.mapToValue --> { t => draft.update(_.copy(front = t)) }),
          imageEvents(frontArea),
          onMountCallback { ctx => frontArea = Some(ctx.thisNode.ref); ctx.thisNode.ref.focus() }
        )
      ),
      Ui.field(
        "Back",
        textArea(
          cls := "input",
          rows := 3,
          placeholder <-- draft.signal.map(c => if c.kind == CardKind.Cloze then "Extra info shown with the answer (optional)" else "Answer"),
          controlled(value <-- draft.signal.map(_.back), onInput.mapToValue --> { t => draft.update(_.copy(back = t)) }),
          imageEvents(backArea),
          onMountCallback { ctx => backArea = Some(ctx.thisNode.ref) }
        )
      ),
      div(
        cls := "grid2",
        Ui.field("Tags", input(cls := "input", placeholder := "space separated", controlled(value <-- tagsV, onInput.mapToValue --> tagsV), listId := "tag-list"), ""),
        Ui.field("Notes", input(cls := "input", placeholder := "private notes", controlled(value <-- draft.signal.map(_.notes), onInput.mapToValue --> { t => draft.update(_.copy(notes = t)) })))
      ),
      dataList(idAttr := "tag-list", s.now.allTags.map(t => option(value := t))),
      detailsTag(
        cls := "preview",
        summaryTag("Preview"),
        child <-- draft.signal.map { c =>
          val variants = c.variants
          div(
            variants.take(3).map { variant =>
              val (q, a) = Study.faces(StudyItem(c, variant, Schedule(), QueueKind.New))
              div(cls := "preview-card", Ui.markupStatic(q, "q"), hr(), Ui.markupStatic(a, "a"))
            },
            if variants.size > 3 then small(cls := "muted", s"+${variants.size - 3} more") else emptyNode
          )
        }
      ),
      children <-- errors.signal.map(_.map(e => div(cls := "alert error", e))),
      div(
        cls := "row end",
        if isNew then label(cls := "check", input(tpe := "checkbox", controlled(checked <-- keepOpen, onClick.mapToChecked --> keepOpen)), " Add another") else emptyNode,
        button(tpe := "button", cls := "btn", "Cancel", onClick --> { _ => Modal.close() }),
        button(tpe := "submit", cls := "btn primary", if isNew then "Add (Ctrl+Enter)" else "Save (Ctrl+Enter)")
      )
    )

  def kindLabel(k: CardKind): String = k match
    case CardKind.Basic    => "Basic"
    case CardKind.Reversed => "Basic + reversed"
    case CardKind.Cloze    => "Cloze deletion"
    case CardKind.TypeIn   => "Type the answer"

  val Colors = List("#5b6cff", "#f47230", "#00b894", "#f2a600", "#ee7fac", "#008a17", "#6a4ce2", "#ec4647")

  def openDeck(existing: Option[Deck]): Unit =
    val s     = App.current
    val draft = Var(existing.getOrElse(Deck("", "", color = Colors((s.now.decks.size) % Colors.size))))
    Modal.open(
      form(
        onSubmit.preventDefault --> { _ =>
          val d = draft.now()
          if d.name.trim.isEmpty then Toasts.error("Deck name is required")
          else if s.now.decks.exists(x => x.name.equalsIgnoreCase(d.name.trim) && x.id != d.id) then Toasts.error("A deck with that name already exists")
          else
            existing match
              case None =>
                s.update("add deck") { v =>
                  val (nv, nd) = VaultOps.addDeck(v, d.name, Ui.now(), d.description, d.color)
                  VaultOps.updateDeck(nv, d.copy(id = nd.id, name = d.name.trim, createdAt = nd.createdAt), Ui.now())
                }
              case Some(_) => s.update("edit deck")(v => VaultOps.updateDeck(v, d.copy(name = d.name.trim), Ui.now()))
            Modal.close()
        },
        h2(if existing.isEmpty then "New deck" else "Edit deck"),
        Ui.field("Name", input(cls := "input", controlled(value <-- draft.signal.map(_.name), onInput.mapToValue --> { t => draft.update(_.copy(name = t)) }), onMountCallback(_.thisNode.ref.focus())),
          "Use :: for sub-decks, e.g. Languages::Spanish"),
        Ui.field("Description", input(cls := "input", controlled(value <-- draft.signal.map(_.description), onInput.mapToValue --> { t => draft.update(_.copy(description = t)) }))),
        div(
          cls := "grid2",
          Ui.field("New cards / day", input(cls := "input", tpe := "number", minAttr := "0", maxAttr := "9999",
            controlled(value <-- draft.signal.map(_.newPerDay.toString), onInput.mapToValue --> { t => draft.update(_.copy(newPerDay = t.toIntOption.getOrElse(0))) }))),
          Ui.field("Reviews / day", input(cls := "input", tpe := "number", minAttr := "0", maxAttr := "99999",
            controlled(value <-- draft.signal.map(_.reviewsPerDay.toString), onInput.mapToValue --> { t => draft.update(_.copy(reviewsPerDay = t.toIntOption.getOrElse(0))) })))
        ),
        Ui.field("Speech language", input(cls := "input", placeholder := "e.g. es-ES, ja-JP (blank = browser default)", listId := "lang-list",
          controlled(value <-- draft.signal.map(_.speechLang), onInput.mapToValue --> { t => draft.update(_.copy(speechLang = t.trim)) })),
          "Used by the 🔊 Speak button (key t) while studying"),
        dataList(idAttr := "lang-list", List("en-US", "en-GB", "es-ES", "fr-FR", "de-DE", "it-IT", "pt-BR", "ja-JP", "ko-KR", "zh-CN", "hi-IN", "ru-RU").map(l => option(value := l))),
        div(
          cls := "field",
          span(cls := "field-label", "Colour"),
          div(cls := "swatches", Colors.map { c =>
            button(tpe := "button", cls := "swatch", cls("active") <-- draft.signal.map(_.color == c), backgroundColor := c, aria.label := c, onClick --> { _ => draft.update(_.copy(color = c)) })
          })
        ),
        label(cls := "check", input(tpe := "checkbox", controlled(checked <-- draft.signal.map(_.archived), onClick.mapToChecked --> { b => draft.update(_.copy(archived = b)) })), " Archived (hidden from study)"),
        div(
          cls := "row end",
          existing.map(d =>
            button(tpe := "button", cls := "btn danger", "Delete deck…", onClick --> { _ => confirmDeleteDeck(d) })
          ),
          div(cls := "spacer"),
          button(tpe := "button", cls := "btn", "Cancel", onClick --> { _ => Modal.close() }),
          button(tpe := "submit", cls := "btn primary", "Save")
        )
      )
    )

  private def confirmDeleteDeck(d: Deck): Unit =
    val s      = App.current
    val count  = s.now.cards.count(_.deckId == d.id)
    val others = s.now.decks.filterNot(_.id == d.id)
    val target = Var(others.headOption.map(_.id).getOrElse(""))
    val mode   = Var(if others.nonEmpty then "move" else "delete")
    Modal.open(
      div(
        h2(s"Delete deck '${d.name}'?"),
        p(s"It contains $count card(s)."),
        if count > 0 && others.nonEmpty then
          div(
            label(cls := "check", input(tpe := "radio", nameAttr := "m", checked := true, onClick --> { _ => mode.set("move") }), " Move cards to "),
            select(cls := "input inline", Ui.deckOptions(s.now.copy(decks = others), target.now()), onChange.mapToValue --> target),
            label(cls := "check", input(tpe := "radio", nameAttr := "m", onClick --> { _ => mode.set("delete") }), " Delete the cards too")
          )
        else emptyNode,
        div(
          cls := "row end",
          button(cls := "btn", "Cancel", onClick --> { _ => Modal.close() }),
          button(cls := "btn danger", "Delete", onClick --> { _ =>
            val moveTo = if mode.now() == "move" && target.now().nonEmpty then Some(target.now()) else None
            s.update(s"delete deck ${d.name}")(v => VaultOps.deleteDeck(v, d.id, moveTo, Ui.now()))
            Modal.close()
            Toasts.undoable(s"Deleted deck '${d.name}'", () => s.undo())
          })
        )
      )
    )
