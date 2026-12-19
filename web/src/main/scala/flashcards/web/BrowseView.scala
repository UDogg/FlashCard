package flashcards.web

import com.raquo.laminar.api.L.*
import flashcards.core.*

/** Card browser: search, sort, paginate and bulk-edit. */
object BrowseView:
  private val PageSize = 100

  def apply(initialQuery: String): HtmlElement =
    val s        = App.current
    val query    = Var(initialQuery)
    val sortBy   = Var(LocalStore.pref("browse.sort").getOrElse("created-desc"))
    val selected = Var(Set.empty[String])
    val pageNo   = Var(0)

    val debounced = query.signal.changes.debounce(200).toSignal(initialQuery)

    val results = s.vault.signal.combineWith(debounced, sortBy.signal).map { case (v, q, sort) =>
      val now = Ui.now()
      val res = Query.run(v, q, now, s.clock.dayStart(now))
      def due(c: Card) = c.variants.map(c.schedule).filterNot(_.isNew).map(_.due).minOption.getOrElse(Long.MaxValue)
      val sorted = sort match
        case "created-asc"  => res.sortBy(_.createdAt)
        case "updated-desc" => res.sortBy(-_.updatedAt)
        case "due-asc"      => res.sortBy(due)
        case "front-asc"    => res.sortBy(c => Markup.toPlain(c.front).toLowerCase)
        case "deck-asc"     => res.sortBy(c => (v.deckName(c.deckId).toLowerCase, c.createdAt))
        case "lapses-desc"  => res.sortBy(c => -c.variants.map(c.schedule(_).lapses).sum)
        case _              => res.sortBy(-_.createdAt)
      (v, sorted, now)
    }

    def selIds = selected.now()

    def bulk(label: String)(f: (Vault, Set[String]) => Vault): Unit =
      val ids = selIds
      if ids.isEmpty then Toasts.info("Select some cards first")
      else
        s.update(label)(v => f(v, ids))
        Toasts.undoable(s"${label.capitalize}: ${ids.size} card(s)", () => s.undo())

    div(
      cls := "page",
      div(
        cls := "page-head",
        h1("Browse"),
        div(cls := "spacer"),
        button(cls := "btn primary", "+ Card", onClick --> { _ => Editor.openNew(None) })
      ),
      div(
        cls := "searchbar",
        input(
          idAttr := "search",
          cls := "input search",
          placeholder := "Search…  e.g.  deck:Spanish tag:verbs is:due -is:suspended",
          controlled(value <-- query, onInput.mapToValue --> query),
          onInput --> { _ => pageNo.set(0); selected.set(Set.empty) }
        ),
        select(
          cls := "input inline",
          aria.label := "Sort",
          List(
            "created-desc" -> "Newest", "created-asc" -> "Oldest", "updated-desc" -> "Recently edited",
            "due-asc" -> "Due date", "front-asc" -> "Front A–Z", "deck-asc" -> "Deck", "lapses-desc" -> "Most lapses"
          ).map { case (k, l) => option(value := k, l, com.raquo.laminar.api.L.selected := (k == sortBy.now())) },
          onChange.mapToValue --> { v => sortBy.set(v); LocalStore.setPref("browse.sort", v) }
        )
      ),
      div(
        cls := "chips",
        List("is:due", "is:new", "is:learning", "is:flagged", "is:suspended", "is:leech", "created:7", "rated:1").map { q =>
          button(cls := "chip", q, onClick --> { _ => query.update(cur => if cur.contains(q) then cur.replace(q, "").trim else (cur + " " + q).trim) })
        },
        child.maybe <-- s.vault.signal.map(v => Option.when(v.allTags.nonEmpty)(
          select(cls := "chip", option(value := "", "tag…"), v.allTags.map(t => option(value := t, t)), onChange.mapToValue.filter(_.nonEmpty) --> { t => query.update(c => (c + s" tag:$t").trim) })
        ))
      ),
      // bulk action bar
      div(
        cls := "bulkbar",
        cls("active") <-- selected.signal.map(_.nonEmpty),
        span(child.text <-- selected.signal.map(sel => s"${sel.size} selected")),
        select(
          cls := "input inline",
          option(value := "", "Move to deck…"),
          children <-- s.vault.signal.map(v => v.decks.sortBy(_.name).map(d => option(value := d.id, d.name))),
          onChange.mapToValue.filter(_.nonEmpty) --> { d => bulk("move")((v, ids) => VaultOps.moveCards(v, ids, d, Ui.now())) }
        ),
        button(cls := "btn small", "Add tag", onClick --> { _ => Modal.prompt("Add tags", "Tags (space separated)") { t => bulk("tag")((v, ids) => VaultOps.addTags(v, ids, List(t), Ui.now())) } }),
        button(cls := "btn small", "Remove tag", onClick --> { _ => Modal.prompt("Remove tags", "Tags (space separated)") { t => bulk("untag")((v, ids) => VaultOps.removeTags(v, ids, List(t), Ui.now())) } }),
        button(cls := "btn small", "Suspend", onClick --> { _ => bulk("suspend")((v, ids) => VaultOps.setSuspended(v, ids, true, Ui.now())) }),
        button(cls := "btn small", "Unsuspend", onClick --> { _ => bulk("unsuspend")((v, ids) => VaultOps.setSuspended(v, ids, false, Ui.now())) }),
        select(
          cls := "input inline",
          option(value := "", "Flag…"),
          (0 to 4).map(f => option(value := f.toString, if f == 0 then "No flag" else s"Flag $f")),
          onChange.mapToValue.filter(_.nonEmpty) --> { f => bulk("flag")((v, ids) => VaultOps.setFlag(v, ids, f.toInt, Ui.now())) }
        ),
        button(cls := "btn small", "Due today", title := "Reschedule to today (keeps memory state)", onClick --> { _ => bulk("reschedule")((v, ids) => VaultOps.setDue(v, ids, Ui.now(), Ui.now())) }),
        button(cls := "btn small", "Forget", title := "Reset progress — cards become new", onClick --> { _ =>
          Modal.confirm("Reset progress?", s"${selIds.size} card(s) will become new again. Review history is kept.", "Reset", danger = true)(bulk("reset")((v, ids) => VaultOps.reset(v, ids, Ui.now())))
        }),
        button(cls := "btn small", "Export CSV", onClick --> { _ =>
          val v = s.now
          Ui.download("cards.csv", Csv.exportCards(v, v.cards.filter(c => selIds.contains(c.id)), ','), "text/csv")
          Toasts.info("Exported (unencrypted) CSV")
        }),
        button(cls := "btn small danger", "Delete", onClick --> { _ =>
          Modal.confirm("Delete cards?", s"Delete ${selIds.size} card(s) and their review history?", "Delete", danger = true) {
            bulk("delete")((v, ids) => VaultOps.deleteCards(v, ids, Ui.now())); selected.set(Set.empty)
          }
        }),
        button(cls := "btn small ghost", "Clear", onClick --> { _ => selected.set(Set.empty) })
      ),
      child <-- results.combineWith(pageNo.signal).map { case (v, cards, now, pg) =>
        val pages   = math.max(1, (cards.size + PageSize - 1) / PageSize)
        val p       = math.min(pg, pages - 1)
        val visible = cards.slice(p * PageSize, (p + 1) * PageSize)
        div(
          div(
            cls := "row",
            small(cls := "muted", s"${cards.size} card(s)"),
            div(cls := "spacer"),
            if pages > 1 then
              div(
                cls := "pager",
                button(cls := "btn small", dataAttr("kb-prev") := "", title := "Previous page (<)", disabled := p == 0, "‹", onClick --> { _ => pageNo.set(p - 1) }),
                span(s" ${p + 1} / $pages "),
                button(cls := "btn small", dataAttr("kb-next") := "", title := "Next page (>)", disabled := p >= pages - 1, "›", onClick --> { _ => pageNo.set(p + 1) })
              )
            else emptyNode
          ),
          div(
            cls := "table-wrap",
            table(
              cls := "table cards",
              thead(
                tr(
                  th(
                    input(
                      tpe := "checkbox",
                      aria.label := "Select all",
                      checked <-- selected.signal.map(sel => visible.nonEmpty && visible.forall(c => sel.contains(c.id))),
                      onClick.mapToChecked --> { b => selected.update(sel => if b then sel ++ cards.map(_.id) else Set.empty) }
                    )
                  ),
                  th("Front"), th("Back"), th("Deck"), th("Tags"), th("Status")
                )
              ),
              tbody(
                if visible.isEmpty then tr(td(colSpan := 6, cls := "empty", "No cards match."))
                else
                  visible.map { c =>
                    tr(
                      dataAttr("kb-item") := "",
                      cls("suspended") := c.suspended,
                      cls("selected") <-- selected.signal.map(_.contains(c.id)),
                      td(
                        input(
                          tpe := "checkbox",
                          aria.label := "Select card",
                          checked <-- selected.signal.map(_.contains(c.id)),
                          onClick.stopPropagation.mapToChecked --> { b => selected.update(sel => if b then sel + c.id else sel - c.id) }
                        )
                      ),
                      td(cls := "clip", dataAttr("kb-open") := "", onClick --> { _ => Editor.openEdit(c) }, if c.flag > 0 then span(cls := "flag", backgroundColor := Ui.flagColor(c.flag)) else emptyNode, Markup.toPlain(c.front, 90)),
                      td(cls := "clip muted", onClick --> { _ => Editor.openEdit(c) }, Markup.toPlain(c.back, 60)),
                      td(cls := "nowrap", span(cls := "dot", backgroundColor := v.deckById.get(c.deckId).map(_.color).getOrElse("#888")), v.deckName(c.deckId)),
                      td(c.tags.map(t => span(cls := "tag", onClick --> { _ => query.set(s"tag:$t") }, t))),
                      td(cls := "nowrap", span(cls := "kind", Editor.kindLabel(c.kind).take(1)), " ", Ui.stateLabel(c, now))
                    )
                  }
              )
            )
          )
        )
      },
      detailsTag(
        cls := "help-box",
        summaryTag("Search syntax"),
        HelpView.querySyntax
      )
    )
