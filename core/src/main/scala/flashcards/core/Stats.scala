package flashcards.core

/** Aggregated learning statistics for dashboards and charts. */
final case class StatsSummary(
    totalCards: Int,
    totalItems: Int,
    newItems: Int,
    learningItems: Int,
    reviewItems: Int,
    suspendedCards: Int,
    matureItems: Int,
    reviewsToday: Int,
    timeTodayMs: Long,
    streakDays: Int,
    trueRetention30d: Option[Double],
    averageRetrievability: Option[Double],
    reviewsByDay: Map[Long, Int],
    forecast: Vector[Int],
    ratingCounts: Map[Int, Int],
    intervalBuckets: Vector[(String, Int)]
)

object Stats:
  /** Number of reviews logged since the start of the current study day. */
  def today(vault: Vault, now: Long, clock: DayClock): Int =
    val start = clock.dayStart(now)
    vault.reviews.count(_.at >= start)

  def compute(vault: Vault, deckIds: Set[String], now: Long, clock: DayClock, forecastDays: Int = 30): StatsSummary =
    val scope   = Study.scopeDecks(vault, deckIds) ++ (if deckIds.isEmpty then vault.decks.map(_.id) else Nil)
    val cards   = vault.cards.filter(c => scope.contains(c.deckId))
    val cardIds = cards.map(_.id).toSet
    val active  = cards.filterNot(_.suspended)
    val scheds  = active.flatMap(c => c.variants.map(c.schedule))
    val reviews = vault.reviews.filter(r => cardIds.contains(r.cardId))
    val today   = clock.dayIndex(now)

    val byDay = reviews.groupBy(r => clock.dayIndex(r.at)).view.mapValues(_.size).toMap
    val todays = reviews.filter(r => clock.dayIndex(r.at) == today)

    val streak =
      val start = if byDay.contains(today) then today else today - 1
      Iterator.iterate(start)(_ - 1).takeWhile(byDay.contains).size

    val since30 = clock.dayStart(now) - 29L * Fsrs.DayMs
    val matureReviews = reviews.filter(r => r.at >= since30 && r.state == CardState.Review)
    val retention =
      if matureReviews.isEmpty then None
      else Some(matureReviews.count(_.rating > 1).toDouble / matureReviews.size)

    val reviewed = scheds.filter(s => s.state != CardState.New && s.stability > 0)
    val avgR =
      if reviewed.isEmpty then None else Some(reviewed.map(Fsrs.currentRetrievability(_, now)).sum / reviewed.size)

    val forecast = Vector.tabulate(forecastDays) { d =>
      scheds.count { s =>
        s.state != CardState.New && {
          val due = clock.dayIndex(s.due)
          if d == 0 then due <= today else due == today + d
        }
      }
    }

    val ivl = scheds.filter(_.state == CardState.Review).map(_.scheduledDays)
    val buckets = Vector(
      "1d"      -> ivl.count(_ <= 1),
      "2–7d"    -> ivl.count(i => i > 1 && i <= 7),
      "1–4w"    -> ivl.count(i => i > 7 && i <= 28),
      "1–3mo"   -> ivl.count(i => i > 28 && i <= 90),
      "3–12mo"  -> ivl.count(i => i > 90 && i <= 365),
      ">1y"     -> ivl.count(_ > 365)
    )

    StatsSummary(
      totalCards = cards.size,
      totalItems = scheds.size,
      newItems = scheds.count(_.state == CardState.New),
      learningItems = scheds.count(_.isLearning),
      reviewItems = scheds.count(_.state == CardState.Review),
      suspendedCards = cards.count(_.suspended),
      matureItems = scheds.count(s => s.state == CardState.Review && s.scheduledDays >= 21),
      reviewsToday = todays.size,
      timeTodayMs = todays.map(_.durationMs).sum,
      streakDays = streak,
      trueRetention30d = retention,
      averageRetrievability = avgR,
      reviewsByDay = byDay,
      forecast = forecast,
      ratingCounts = reviews.groupBy(_.rating).view.mapValues(_.size).toMap,
      intervalBuckets = buckets
    )
