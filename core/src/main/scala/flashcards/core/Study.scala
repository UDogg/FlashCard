package flashcards.core

import scala.math.max

/** Converts instants into "study days" that roll over at a configurable local hour (Anki-style). */
final case class DayClock(tzOffsetMinutes: Int, dayStartHour: Int):
  private def shift: Long = tzOffsetMinutes.toLong * Fsrs.MinuteMs - dayStartHour.toLong * 60 * Fsrs.MinuteMs
  def dayIndex(at: Long): Long  = Math.floorDiv(at + shift, Fsrs.DayMs)
  def dayStart(at: Long): Long  = dayIndex(at) * Fsrs.DayMs - shift
  def nextDayStart(at: Long): Long = dayStart(at) + Fsrs.DayMs

enum QueueKind:
  case New, Learning, Review

final case class StudyItem(card: Card, variant: String, schedule: Schedule, kind: QueueKind):
  def key: String = s"${card.id}/$variant"

final case class QueueCounts(newCount: Int, learning: Int, review: Int):
  def total: Int = newCount + learning + review

object Study:
  val LeechThreshold = 8
  val LeechTag       = "leech"

  /** All deck ids under the given decks (a deck "A" includes "A::B"). Empty input means every active deck. */
  def scopeDecks(vault: Vault, deckIds: Set[String]): Set[String] =
    val active = vault.decks.filterNot(_.archived)
    if deckIds.isEmpty then active.map(_.id).toSet
    else
      val names = vault.decks.filter(d => deckIds.contains(d.id)).map(_.name)
      active.filter(d => names.exists(n => d.name == n || d.name.startsWith(n + "::"))).map(_.id).toSet

  final case class Queue(learning: List[StudyItem], reviews: List[StudyItem], news: List[StudyItem], learnAhead: List[StudyItem]):
    def counts: QueueCounts = QueueCounts(news.size, learning.size + learnAhead.size, reviews.size)

  def buildQueue(vault: Vault, deckIds: Set[String], now: Long, clock: DayClock): Queue =
    val scope    = scopeDecks(vault, deckIds)
    val dayStart = clock.dayStart(now)
    val dayEnd   = clock.nextDayStart(now)
    val ahead    = now + vault.settings.learnAheadMinutes.toLong * Fsrs.MinuteMs
    val today    = vault.reviews.filter(_.at >= dayStart)
    val touched  = today.map(_.cardId).toSet

    val cards = vault.cards.filter(c => scope.contains(c.deckId) && !c.suspended && c.buriedUntil <= now)
    val items = cards.flatMap(c => c.variants.map(v => (c, v, c.schedule(v))))

    val learningAll = items.collect { case (c, v, s) if s.isLearning => StudyItem(c, v, s, QueueKind.Learning) }.sortBy(_.schedule.due)
    val (learnNow, learnLater) = learningAll.partition(_.schedule.due <= now)
    val learnAhead              = learnLater.filter(_.schedule.due <= ahead)

    // siblings of a card already seen today are buried until tomorrow
    def firstPerCard(xs: List[StudyItem]): List[StudyItem] =
      val seen = scala.collection.mutable.Set.empty[String]
      xs.filter(i => !touched.contains(i.card.id) && seen.add(i.card.id))

    val introducedToday = today.filter(_.state == CardState.New).groupBy(r => vault.cardById.get(r.cardId).map(_.deckId).getOrElse("")).view.mapValues(_.size).toMap
    val reviewedToday   = today.filter(_.state == CardState.Review).groupBy(r => vault.cardById.get(r.cardId).map(_.deckId).getOrElse("")).view.mapValues(_.size).toMap

    def limitPerDeck(xs: List[StudyItem], limit: Deck => Int, used: Map[String, Int]): List[StudyItem] =
      xs.groupBy(_.card.deckId).toList.flatMap { case (deckId, group) =>
        val deck = vault.deckById.get(deckId)
        val left = deck.map(d => max(0, limit(d) - used.getOrElse(deckId, 0))).getOrElse(0)
        group.take(left)
      }

    val dueReviews = items.collect { case (c, v, s) if s.state == CardState.Review && s.due < dayEnd => StudyItem(c, v, s, QueueKind.Review) }
    // most at-risk first: lowest current retrievability
    val reviews = limitPerDeck(firstPerCard(dueReviews.sortBy(i => Fsrs.currentRetrievability(i.schedule, now))), _.reviewsPerDay, reviewedToday)
      .sortBy(i => Fsrs.currentRetrievability(i.schedule, now))

    val newItems = items.collect { case (c, v, s) if s.isNew => StudyItem(c, v, s, QueueKind.New) }.sortBy(i => (i.card.createdAt, i.card.id, i.variant))
    val news     = limitPerDeck(firstPerCard(newItems), _.newPerDay, introducedToday).sortBy(i => (i.card.createdAt, i.card.id, i.variant))

    Queue(learnNow, reviews, news, learnAhead)

  def counts(vault: Vault, deckIds: Set[String], now: Long, clock: DayClock): QueueCounts =
    buildQueue(vault, deckIds, now, clock).counts

  /** Choose the next card to show, mixing new cards proportionally among reviews. */
  def next(vault: Vault, deckIds: Set[String], now: Long, clock: DayClock): Option[StudyItem] =
    val q = buildQueue(vault, deckIds, now, clock)
    q.learning.headOption.orElse {
      val dayStart  = clock.dayStart(now)
      val doneToday = vault.reviews.filter(_.at >= dayStart)
      val newsDone  = doneToday.count(_.state == CardState.New)
      val revDone   = doneToday.count(_.state == CardState.Review)
      val pickNew =
        q.news.nonEmpty && (q.reviews.isEmpty ||
          newsDone.toLong * (q.reviews.size + revDone) < revDone.toLong * (q.news.size + newsDone) ||
          (newsDone == 0 && revDone >= max(1, q.reviews.size / (q.news.size + 1))))
      if pickNew then q.news.headOption else q.reviews.headOption.orElse(q.news.headOption)
    }.orElse(q.learnAhead.headOption)

  private def seedFor(cardId: String, variant: String, reps: Int): Long =
    (cardId + "/" + variant).hashCode.toLong * 31L + reps

  /** Preview the schedule for each rating, used to label answer buttons. */
  def preview(vault: Vault, item: StudyItem, now: Long): Map[Rating, Schedule] =
    Fsrs.preview(item.schedule, now, vault.settings, seedFor(item.card.id, item.variant, item.schedule.reps))

  /** Apply an answer: updates the card's schedule, appends a review log and tags leeches. */
  def answer(vault: Vault, item: StudyItem, rating: Rating, now: Long, durationMs: Long): Vault =
    val card   = vault.cardById.getOrElse(item.card.id, item.card)
    val before = card.schedule(item.variant)
    val after  = Fsrs.review(before, rating, now, vault.settings, seedFor(card.id, item.variant, before.reps))
    val elapsed = if before.lastReview == 0L then 0.0 else (now - before.lastReview).toDouble / Fsrs.DayMs
    val isLeech = rating == Rating.Again && before.state == CardState.Review && after.lapses >= LeechThreshold
    val updatedCard = card.copy(
      schedules = card.schedules.updated(item.variant, after),
      tags = if isLeech && !card.tags.contains(LeechTag) then card.tags :+ LeechTag else card.tags,
      updatedAt = now
    )
    val log = ReviewLog(card.id, item.variant, rating.value, now, before.state, elapsed, after.scheduledDays, durationMs)
    vault.copy(
      cards = vault.cards.map(c => if c.id == card.id then updatedCard else c),
      reviews = vault.reviews :+ log,
      updatedAt = now
    )

  /** Cram mode: cards matching a query in a stable shuffled order, without touching the schedule. */
  def cramList(vault: Vault, deckIds: Set[String], query: String, now: Long, clock: DayClock, seed: Long): List[StudyItem] =
    val scope = scopeDecks(vault, deckIds)
    val pred  = Query.compile(query)
    val ctx   = Query.Ctx(vault, now, clock.dayStart(now))
    val items = vault.cards
      .filter(c => scope.contains(c.deckId) && !c.suspended && pred(c, ctx))
      .flatMap(c => c.variants.map(v => StudyItem(c, v, c.schedule(v), QueueKind.Review)))
    new scala.util.Random(seed).shuffle(items)

  /** Question and answer text (still Markdown) for a study item. */
  def faces(item: StudyItem): (String, String) =
    val c = item.card
    c.kind match
      case CardKind.Reversed if item.variant == "1" => (c.back, c.front)
      case CardKind.Cloze =>
        val n = item.variant.stripPrefix("c").toIntOption.getOrElse(1)
        val extra = if c.back.trim.nonEmpty then "\n\n" + c.back else ""
        (Cloze.render(c.front, n, revealed = false), Cloze.render(c.front, n, revealed = true) + extra)
      case _ => (c.front, c.back)

  /** The text the learner is expected to type for a type-in answer. */
  def expectedAnswer(item: StudyItem): String =
    item.card.kind match
      case CardKind.Cloze    => Cloze.answerFor(item.card.front, item.variant.stripPrefix("c").toIntOption.getOrElse(1))
      case CardKind.Reversed if item.variant == "1" => Markup.toPlain(item.card.front, 10000)
      case _                 => Markup.toPlain(item.card.back, 10000)

  /** Multiple-choice options: the correct answer plus distractors from the same deck (or the whole vault). */
  def quizChoices(vault: Vault, item: StudyItem, n: Int, seed: Long): List[String] =
    val correct = expectedAnswer(item)
    val pool = (vault.cards.filter(c => c.deckId == item.card.deckId && c.id != item.card.id) ++
      vault.cards.filter(c => c.deckId != item.card.deckId))
      .filter(_.kind != CardKind.Cloze)
      .map(c => Markup.toPlain(c.back, 10000))
      .filter(a => a.nonEmpty && a != correct)
      .distinct
    val rnd = new scala.util.Random(seed)
    val distractors = rnd.shuffle(pool.take(60)).take(n - 1)
    rnd.shuffle(correct :: distractors)
