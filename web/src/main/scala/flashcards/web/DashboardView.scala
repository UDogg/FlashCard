package flashcards.web

import com.raquo.laminar.api.L.*
import flashcards.core.*

/** Deck overview with due counts, today's progress and quick actions. */
object DashboardView:
  def apply(): HtmlElement =
    val s = App.current
    // re-evaluate counts every minute so learning cards appear when due
    val tick = EventStream.periodic(60000).toSignal(0)
    val data = s.vault.signal.combineWith(tick).map { case (v, _) =>
      val now   = Ui.now()
      val clock = s.clock
      val stats = Stats.compute(v, Set.empty, now, clock, forecastDays = 2)
      val total = Study.counts(v, Set.empty, now, clock)
      (v, now, clock, stats, total)
    }

    div(
      cls := "page",
      div(
        cls := "page-head",
        h1("Dashboard"),
        div(cls := "spacer"),
        button(cls := "btn", "+ Deck", onClick --> { _ => Editor.openDeck(None) })
      ),
      child <-- data.map { case (v, now, clock, st, total) =>
        div(
          div(
            cls := "tiles",
            tile("Due now", total.total.toString, s"${total.newCount} new · ${total.learning} learning · ${total.review} review"),
            goalTile(st.reviewsToday, v.settings.dailyGoal, st.timeTodayMs),
            tile("Streak", s"${st.streakDays} d", "consecutive study days"),
            tile("Retention (30d)", st.trueRetention30d.map(Ui.pct).getOrElse("—"), "share of reviews remembered"),
            tile("Due tomorrow", st.forecast.lift(1).getOrElse(0).toString, "review cards")
          ),
          if total.total > 0 then
            button(cls := "btn primary big-cta", s"Study now · ${total.total} card${if total.total == 1 then "" else "s"}", onClick --> { _ => Router.go(Page.Study("all", "review")) })
          else div(cls := "congrats", "🎉 All caught up! Nothing is due right now.", if v.cards.isEmpty then button(cls := "btn primary", "Add your first card", onClick --> { _ => Editor.openNew(None) }) else emptyNode),
          deckTable(v, now, clock)
        )
      }
    )

  private def goalTile(done: Int, goal: Int, ms: Long): HtmlElement =
    val pct = if goal <= 0 then 100.0 else math.min(100.0, 100.0 * done / goal)
    div(
      cls := "tile goal",
      div(
        cls := "ring",
        role := "img",
        aria.label := s"$done of $goal reviews today",
        styleAttr := f"--p: $pct%.1f",
        span(if pct >= 100 then "✓" else f"$pct%.0f%%")
      ),
      div(
        div(cls := "tile-label", "Daily goal"),
        div(cls := "tile-value", s"$done / $goal"),
        div(cls := "tile-sub", f"${ms / 60000.0}%.1f min today")
      )
    )

  private def tile(label: String, value: String, sub: String): HtmlElement =
    div(cls := "tile", div(cls := "tile-label", label), div(cls := "tile-value", value), div(cls := "tile-sub", sub))

  private def deckTable(v: Vault, now: Long, clock: DayClock): HtmlElement =
    val decks = v.decks.sortBy(_.name.toLowerCase)
    div(cls := "table-wrap", table(
      cls := "table decks",
      thead(tr(th("Deck"), th(cls := "num opt", "Cards"), th(cls := "num", "New"), th(cls := "num opt", "Learn"), th(cls := "num", "Due"), th(""))),
      tbody(
        decks.map { d =>
          val depth = d.path.size - 1
          val cnt   = Study.counts(v, Set(d.id), now, clock)
          val cards = v.cards.count(c => c.deckId == d.id)
          tr(
            dataAttr("kb-item") := "",
            cls("archived") := d.archived,
            td(
              div(
                cls := "deck-name",
                paddingLeft := s"${depth * 18}px",
                span(cls := "dot", backgroundColor := d.color),
                a(dataAttr("kb-alt") := "", href := Router.hash(Page.Browse(s"\"deck:${d.name}\"")), d.path.lastOption.getOrElse(d.name)),
                if d.archived then span(cls := "badge", "archived") else emptyNode
              ),
              if d.description.nonEmpty then small(cls := "muted deck-desc", paddingLeft := s"${depth * 18 + 18}px", d.description) else emptyNode
            ),
            td(cls := "num opt", cards.toString),
            td(cls := "num new", cnt.newCount.toString),
            td(cls := "num learn opt", cnt.learning.toString),
            td(cls := "num due", cnt.review.toString),
            td(
              cls := "actions",
              button(cls := "btn small primary", dataAttr("kb-open") := "", disabled := (cnt.total == 0), "Study", onClick --> { _ => Router.go(Page.Study(d.id, "review")) }),
              button(cls := "btn small opt", "Cram", title := "Practice every card, ignoring the schedule", onClick --> { _ => Router.go(Page.Study(d.id, "cram")) }),
              button(cls := "btn small opt", "Quiz", title := "Multiple choice practice", onClick --> { _ => Router.go(Page.Study(d.id, "quiz")) }),
              button(cls := "icon opt", title := "Add card to this deck", "+", onClick --> { _ => Editor.openNew(Some(d.id)) }),
              button(cls := "icon", title := "Deck options", "⚙", onClick --> { _ => Editor.openDeck(Some(d)) })
            )
          )
        }
      )
    ))
