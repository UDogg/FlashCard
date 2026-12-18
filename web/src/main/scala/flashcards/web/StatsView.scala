package flashcards.web

import com.raquo.laminar.api.L.*
import flashcards.core.*

import scala.scalajs.js

/** Statistics: tiles, review heatmap, due forecast, card states, interval and answer distributions. */
object StatsView:
  def apply(): HtmlElement =
    val s       = App.current
    val deck    = Var("")
    val asTable = Var(false)

    val data = s.vault.signal.combineWith(deck.signal).map { case (v, d) =>
      val now = Ui.now()
      (v, now, Stats.compute(v, if d.isEmpty then Set.empty else Set(d), now, s.clock, forecastDays = 30))
    }

    div(
      cls := "page stats viz-root",
      div(
        cls := "page-head",
        h1("Statistics"),
        div(cls := "spacer"),
        select(
          cls := "input inline",
          aria.label := "Deck",
          option(value := "", "All decks"),
          children <-- s.vault.signal.map(_.decks.sortBy(_.name).map(d => option(value := d.id, d.name))),
          onChange.mapToValue --> deck
        ),
        label(cls := "check", input(tpe := "checkbox", onClick.mapToChecked --> asTable), " Table view")
      ),
      child <-- data.combineWith(asTable.signal).map { case (v, now, st, tbl) =>
        div(
          div(
            cls := "tiles",
            tile("Cards", st.totalCards.toString, s"${st.suspendedCards} suspended"),
            tile("Mature", st.matureItems.toString, "interval ≥ 21 days"),
            tile("Reviews today", st.reviewsToday.toString, f"${st.timeTodayMs / 60000.0}%.1f min"),
            tile("Retention (30d)", st.trueRetention30d.map(Ui.pct).getOrElse("—"), s"target ${Ui.pct(v.settings.desiredRetention)}"),
            tile("Recall now", st.averageRetrievability.map(Ui.pct).getOrElse("—"), "avg. predicted recall probability"),
            tile("Streak", s"${st.streakDays} d", s"${st.reviewsByDay.size} study days total")
          ),
          sectionTag(cls := "panel", h3("Reviews per day · last 12 months"), heatmap(st, now, s.clock, tbl)),
          div(
            cls := "grid2",
            sectionTag(cls := "panel", h3("Due forecast · next 30 days"), bars(st.forecast.zipWithIndex.map { case (n, i) => (if i == 0 then "Today" else s"+${i}d", n) }.toList, tbl, "cards due", labelEvery = 5)),
            sectionTag(cls := "panel", h3("Review items by state"), states(st, tbl))
          ),
          div(
            cls := "grid2",
            sectionTag(cls := "panel", h3("Review intervals"), bars(st.intervalBuckets.toList, tbl, "cards", labelEvery = 1)),
            sectionTag(cls := "panel", h3("Answer buttons (all time)"), ratings(st, tbl))
          )
        )
      }
    )

  private def tile(label: String, value: String, sub: String): HtmlElement =
    div(cls := "tile", div(cls := "tile-label", label), div(cls := "tile-value", value), div(cls := "tile-sub", sub))

  private def dataTable(headers: List[String], rows: List[List[String]]): HtmlElement =
    div(cls := "table-wrap", table(cls := "table compact", thead(tr(headers.map(h => th(h)))), tbody(rows.map(r => tr(r.map(c => td(c)))))))

  private def heatmap(st: StatsSummary, now: Long, clock: DayClock, tbl: Boolean): HtmlElement =
    val today = clock.dayIndex(now)
    val weeks = 53
    // align columns to weeks ending today
    val todayDow = new js.Date(now.toDouble).getDay().toInt
    val start    = today - (weeks - 1) * 7 - todayDow
    val max      = math.max(1, st.reviewsByDay.filter(_._1 >= start).values.maxOption.getOrElse(1))
    def level(n: Int): Int = if n == 0 then 0 else math.min(4, 1 + (n * 4 - 1) / max)
    if tbl then
      dataTable(List("Date", "Reviews"), st.reviewsByDay.toList.filter(_._1 >= start).sortBy(-_._1).take(120).map { case (d, n) =>
        List(Ui.fmtDate(clock.dayStart(now) - (today - d) * Fsrs.DayMs), n.toString)
      })
    else
      val cell = 12
      val gap  = 2
      div(
        cls := "chart-scroll",
        svg.svg(
          svg.cls := "heatmap",
          svg.viewBox := s"0 0 ${weeks * (cell + gap) + 30} ${7 * (cell + gap) + 20}",
          svg.width := s"${weeks * (cell + gap) + 30}",
          (0 until weeks).flatMap { w =>
            (0 until 7).flatMap { dow =>
              val day = start + w * 7 + dow
              Option.when(day <= today) {
                val n    = st.reviewsByDay.getOrElse(day, 0)
                val date = Ui.fmtDate(clock.dayStart(now) - (today - day) * Fsrs.DayMs)
                svg.rect(
                  svg.x := s"${30 + w * (cell + gap)}",
                  svg.y := s"${dow * (cell + gap)}",
                  svg.width := cell.toString,
                  svg.height := cell.toString,
                  svg.rx := "2",
                  svg.cls := s"heat heat-${level(n)}",
                  Tooltip.on(s"$date: $n review${if n == 1 then "" else "s"}")
                )
              }
            }
          },
          List(1 -> "Mon", 3 -> "Wed", 5 -> "Fri").map { case (d, l) =>
            svg.text(svg.x := "0", svg.y := s"${d * (cell + gap) + 10}", svg.cls := "axis-label", l)
          },
          List(0 -> "Less", 1 -> "", 2 -> "", 3 -> "", 4 -> "More").zipWithIndex.map { case ((lv, _), i) =>
            svg.rect(svg.x := s"${weeks * (cell + gap) - 70 + i * (cell + gap)}", svg.y := s"${7 * (cell + gap) + 6}", svg.width := "10", svg.height := "10", svg.rx := "2", svg.cls := s"heat heat-$lv")
          },
          svg.text(svg.x := s"${weeks * (cell + gap) - 104}", svg.y := s"${7 * (cell + gap) + 15}", svg.cls := "axis-label", "Less"),
          svg.text(svg.x := s"${weeks * (cell + gap) + 2}", svg.y := s"${7 * (cell + gap) + 15}", svg.cls := "axis-label", "More")
        )
      )

  private def bars(points: List[(String, Int)], tbl: Boolean, unit: String, labelEvery: Int): HtmlElement =
    if tbl then dataTable(List("", unit.capitalize), points.map { case (l, n) => List(l, n.toString) })
    else
      val w    = 560
      val h    = 180
      val padB = 22
      val padL = 32
      val max  = math.max(1, points.map(_._2).maxOption.getOrElse(1))
      val niceMax = if max <= 5 then max else ((max + 4) / 5) * 5
      val bw   = (w - padL).toDouble / math.max(1, points.size)
      val barW = math.min(36.0, math.max(2.0, bw - 2))
      div(cls := "chart", svg.svg(
        svg.cls := "bars",
        svg.viewBox := s"0 0 $w $h",
        svg.preserveAspectRatio := "none",
        // recessive grid: baseline + max
        List(0, niceMax / 2, niceMax).distinct.map { gv =>
          val y = (h - padB) - (gv.toDouble / niceMax) * (h - padB - 8)
          svg.g(
            svg.line(svg.x1 := padL.toString, svg.x2 := w.toString, svg.y1 := y.toString, svg.y2 := y.toString, svg.cls := (if gv == 0 then "baseline" else "grid")),
            svg.text(svg.x := (padL - 4).toString, svg.y := (y + 4).toString, svg.textAnchor := "end", svg.cls := "axis-label", gv.toString)
          )
        },
        points.zipWithIndex.map { case ((label, n), i) =>
          val bh = (n.toDouble / niceMax) * (h - padB - 8)
          val x  = padL + i * bw + (bw - barW) / 2
          val y  = (h - padB) - bh
          svg.g(
            // generous hit target
            svg.rect(svg.x := (padL + i * bw).toString, svg.y := "0", svg.width := bw.toString, svg.height := (h - padB).toString, svg.cls := "hit", Tooltip.on(s"$label: $n $unit")),
            if n > 0 then svg.path(svg.d := roundedTop(x, y, barW, bh, math.min(4.0, barW / 2)), svg.cls := "bar", Tooltip.on(s"$label: $n $unit")) else svg.g(),
            if i % labelEvery == 0 then svg.text(svg.x := (x + barW / 2).toString, svg.y := (h - 6).toString, svg.textAnchor := "middle", svg.cls := "axis-label", label) else svg.g()
          )
        }
      ))

  /** Bar path with rounded top corners, square at the baseline. */
  private def roundedTop(x: Double, y: Double, w: Double, h: Double, r0: Double): String =
    val r = math.min(r0, h)
    s"M$x,${y + h} L$x,${y + r} Q$x,$y ${x + r},$y L${x + w - r},$y Q${x + w},$y ${x + w},${y + r} L${x + w},${y + h} Z"

  private def stacked(parts: List[(String, Int, String)], tbl: Boolean): HtmlElement =
    val total = math.max(1, parts.map(_._2).sum)
    if tbl then dataTable(List("", "Count", "Share"), parts.map { case (l, n, _) => List(l, n.toString, Ui.pct(n.toDouble / total)) })
    else
      div(
        div(
          cls := "stackbar",
          parts.filter(_._2 > 0).map { case (l, n, color) =>
            svg.svg(
              svg.cls := "stack-seg",
              svg.style := s"flex: $n 1 0",
              svg.viewBox := "0 0 10 10",
              svg.preserveAspectRatio := "none",
              svg.rect(svg.x := "0", svg.y := "0", svg.width := "10", svg.height := "10", svg.fill := s"var($color)"),
              Tooltip.on(s"$l: $n (${Ui.pct(n.toDouble / total)})")
            )
          }
        ),
        div(
          cls := "legend",
          parts.map { case (l, n, color) =>
            span(cls := "legend-item", span(cls := "swatch-sm", backgroundColor := s"var($color)"), s"$l ", strong(n.toString), span(cls := "muted", s" ${Ui.pct(n.toDouble / total)}"))
          }
        )
      )

  private def states(st: StatsSummary, tbl: Boolean): HtmlElement =
    stacked(
      List(
        ("New", st.newItems, "--series-1"),
        ("Learning", st.learningItems, "--series-2"),
        ("Young", st.reviewItems - st.matureItems, "--series-3"),
        ("Mature", st.matureItems, "--series-4")
      ),
      tbl
    )

  private def ratings(st: StatsSummary, tbl: Boolean): HtmlElement =
    stacked(
      List(
        ("Again", st.ratingCounts.getOrElse(1, 0), "--series-1"),
        ("Hard", st.ratingCounts.getOrElse(2, 0), "--series-2"),
        ("Good", st.ratingCounts.getOrElse(3, 0), "--series-3"),
        ("Easy", st.ratingCounts.getOrElse(4, 0), "--series-4")
      ),
      tbl
    )
