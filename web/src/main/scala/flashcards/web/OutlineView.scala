package flashcards.web

import com.raquo.laminar.api.L.*
import flashcards.core.*
import org.scalajs.dom

/**
 * Edit a whole deck as an Org-mode style outline: headings with children are decks, leaf headings
 * are cards (title = front, text below = back). Changes are previewed live and applied in one step.
 */
object OutlineView:
  def apply(deckParam: String): HtmlElement =
    val s       = App.current
    val scope   = if deckParam == "all" || !s.now.deckById.contains(deckParam) then Set.empty[String] else Set(deckParam)
    val title   = scope.headOption.map(s.now.deckName).getOrElse("All decks")
    val text    = Var(Outline.render(s.now, scope))
    val base    = Var(text.now())
    val delete  = Var(false)
    val preview = Var(Outline.applyTo(s.now, text.now(), scope, Ui.now(), deleteMissing = false)._2)
    var area: Option[dom.HTMLTextAreaElement] = None
    var timer: Option[Int] = None

    def recompute(): Unit =
      preview.set(Outline.applyTo(s.now, text.now(), scope, Ui.now(), delete.now())._2)

    def changed(t: String): Unit =
      text.set(t)
      timer.foreach(dom.window.clearTimeout)
      timer = Some(dom.window.setTimeout(() => recompute(), 250))

    def applyNow(): Unit =
      val (nv, sum) = Outline.applyTo(s.now, text.now(), scope, Ui.now(), delete.now())
      if sum.changes == 0 then Toasts.info("Nothing to apply: the outline matches your cards")
      else
        s.update("apply outline")(_ => nv)
        // re-render so new cards get their :ID: lines and the editor shows the canonical form
        val fresh = Outline.render(s.now, scope)
        text.set(fresh); base.set(fresh)
        recompute()
        Toasts.undoable(describe(sum), () => { s.undo(); val t = Outline.render(s.now, scope); text.set(t); base.set(t); recompute() })

    def revert(): Unit =
      val t = Outline.render(s.now, scope)
      text.set(t); base.set(t); recompute()

    // Org-style editing keys
    def onKey(e: dom.KeyboardEvent): Unit = area.foreach { ta =>
      val v         = ta.value
      val pos       = ta.selectionStart
      val lineStart = v.lastIndexOf('\n', pos - 1) + 1
      val lineEnd   = v.indexOf('\n', pos) match { case -1 => v.length; case i => i }
      val line      = v.substring(lineStart, lineEnd)
      def replaceLine(next: String, caretDelta: Int): Unit =
        val nv = v.substring(0, lineStart) + next + v.substring(lineEnd)
        ta.value = nv
        ta.selectionStart = math.max(lineStart, pos + caretDelta); ta.selectionEnd = ta.selectionStart
        changed(nv)
      if (e.ctrlKey || e.metaKey) && (e.key == "s" || e.key == "Enter") then { e.preventDefault(); applyNow() }
      else if e.key == "Tab" && line.startsWith("*") then
        e.preventDefault()
        if e.shiftKey then { if line.startsWith("**") then replaceLine(line.drop(1), -1) }
        else replaceLine("*" + line, 1)
      else if e.key == "Tab" then
        e.preventDefault()
        val nv = v.substring(0, pos) + "  " + v.substring(ta.selectionEnd)
        ta.value = nv; ta.selectionStart = pos + 2; ta.selectionEnd = pos + 2
        changed(nv)
      else if e.key == "Enter" && e.altKey then
        // new heading at the level of the heading above the caret
        e.preventDefault()
        val above = v.substring(0, lineEnd).split("\n").reverse.find(_.startsWith("*")).getOrElse("*")
        val stars = above.takeWhile(_ == '*')
        val ins   = s"\n$stars "
        val nv    = v.substring(0, lineEnd) + ins + v.substring(lineEnd)
        ta.value = nv; ta.selectionStart = lineEnd + ins.length; ta.selectionEnd = ta.selectionStart
        changed(nv)
    }

    div(
      cls := "page outline-page",
      div(
        cls := "page-head",
        h1("Outline"),
        select(
          cls := "input inline",
          aria.label := "Deck",
          option(value := "all", "All decks", selected := scope.isEmpty),
          s.now.decks.sortBy(_.name.toLowerCase).map(d => option(value := d.id, d.name, selected := scope.contains(d.id))),
          onChange.mapToValue --> { d => Router.go(Page.Outline(d)) }
        ),
        div(cls := "spacer"),
        label(
          cls := "btn small ghost",
          "Import .org…",
          input(tpe := "file", accept := ".org,.txt,text/plain", cls := "visually-hidden", onChange --> { e =>
            val el = e.target.asInstanceOf[dom.HTMLInputElement]
            Images.files(el.files).headOption.foreach(f => Ui.readFile(f) { c =>
              changed(text.now().stripSuffix("\n") + "\n\n" + c)
              recompute()
              Toasts.info(s"Added ${f.name} to the outline. Review the changes, then Apply.")
            })
            el.value = ""
          })
        ),
        button(cls := "btn small ghost", "Export .org", onClick --> { _ =>
          Ui.download(s"${Ui.slug(title)}.org", text.now(), "text/plain")
          Toasts.info("The .org export is NOT encrypted")
        }),
        button(cls := "btn small", "Revert", disabled <-- text.signal.combineWith(base.signal).map(_ == _), onClick --> { _ => revert() }),
        button(cls := "btn primary", "Apply", span(cls := "key", "Ctrl+S"), onClick --> { _ => applyNow() })
      ),
      div(
        cls := "outline-grid",
        div(
          cls := "outline-editor",
          textArea(
            cls := "input mono outline-text",
            spellCheck := false,
            aria.label := s"Outline of $title",
            controlled(value <-- text.signal, onInput.mapToValue --> { t => changed(t) }),
            onKeyDown --> { e => onKey(e) },
            onMountCallback(ctx => area = Some(ctx.thisNode.ref))
          ),
          small(cls := "muted", "Tab / Shift+Tab on a heading: demote / promote · Alt+Enter: new heading · Ctrl+S: apply")
        ),
        div(
          cls := "outline-side",
          sectionTag(
            cls := "panel",
            h3("Changes"),
            child <-- preview.signal.map(summaryView),
            label(cls := "check", input(tpe := "checkbox", controlled(checked <-- delete.signal, onClick.mapToChecked --> { b => delete.set(b); recompute() })),
              " Delete cards that are not in the outline")
          ),
          sectionTag(
            cls := "panel",
            h3("Structure"),
            child <-- text.signal.map(structure)
          ),
          detailsTag(
            cls := "panel help-box",
            summaryTag("How the outline works"),
            ul(
              cls := "prose small",
              li("A heading with headings under it is a ", strong("deck"), ". ", code("* Languages"), " → ", code("** Spanish"), " makes ", code("Languages::Spanish"), "."),
              li("A heading with nothing under it is a ", strong("card"), ": the heading is the front, the text below it is the back."),
              li("Cloze cards just use ", code("{{c1::…}}"), " in the heading. Tags go at the end: ", code(":verbs:spanish:"), "."),
              li("Keep the ", code(":ID:"), " lines: they link a heading to its card and its review history."),
              li("A ", code("-----"), " line splits a long front from its back. ", code(":KIND: reversed"), " or ", code(":KIND: typein"), " in the properties change the card type."),
              li("Empty decks carry the ", code(":deck:"), " tag. Files from Emacs Org mode and org-drill import as they are.")
            )
          )
        )
      )
    )

  def describe(s: Outline.Summary): String =
    List(
      Option.when(s.added > 0)(s"${s.added} added"),
      Option.when(s.updated > 0)(s"${s.updated} updated"),
      Option.when(s.deleted > 0)(s"${s.deleted} deleted"),
      Option.when(s.decksCreated.nonEmpty)(s"${s.decksCreated.size} deck(s) created")
    ).flatten.mkString(", ") match
      case "" => "No changes"
      case t  => s"Outline applied: $t"

  private def summaryView(s: Outline.Summary): HtmlElement =
    div(
      cls := "outline-summary",
      div(
        cls := "chips",
        chip(s"${s.added} new", "ok", s.added > 0),
        chip(s"${s.updated} changed", "warn", s.updated > 0),
        chip(s"${s.unchanged} unchanged", "", false),
        chip(if s.deleted > 0 then s"${s.deleted} to delete" else s"${s.missing} not in outline", "err", s.missing > 0)
      ),
      if s.decksCreated.nonEmpty then p(cls := "small", "New decks: ", s.decksCreated.mkString(", ")) else emptyNode,
      if s.problems.isEmpty then emptyNode
      else
        ul(
          cls := "outline-problems",
          s.problems.take(20).map(pr => li(span(cls := "badge", s"line ${pr.line}"), " ", pr.message))
        ),
      if s.missing > 0 && s.deleted == 0 then p(cls := "small muted", s"${s.missing} card(s) of this scope are missing from the outline and will be kept.") else emptyNode
    )

  private def chip(text: String, tone: String, strong: Boolean): HtmlElement =
    span(cls := s"stat-chip $tone", cls("on") := strong, text)

  /** A compact tree of the decks in the outline with their card counts. */
  private def structure(t: String): HtmlElement =
    val parsed = Outline.parse(t)
    val counts = parsed.cards.groupBy(_.deckPath).view.mapValues(_.size).toMap
    if parsed.decks.isEmpty then p(cls := "muted small", "No headings yet. Start a line with ", code("* "), " to add a deck.")
    else
      ul(
        cls := "outline-tree",
        parsed.decks.map { path =>
          li(
            paddingLeft := s"${(path.size - 1) * 14}px",
            span(cls := "dot-sm"),
            path.last,
            small(cls := "muted", s"  ${counts.getOrElse(path, 0)}")
          )
        }
      )
