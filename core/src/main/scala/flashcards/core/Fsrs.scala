package flashcards.core

import scala.math.{exp, pow, max, min, round}

enum Rating(val value: Int, val label: String, val key: String):
  case Again extends Rating(1, "Again", "1")
  case Hard  extends Rating(2, "Hard", "2")
  case Good  extends Rating(3, "Good", "3")
  case Easy  extends Rating(4, "Easy", "4")

object Rating:
  def fromValue(v: Int): Rating = Rating.values.find(_.value == v).getOrElse(Rating.Good)

/**
 * Free Spaced Repetition Scheduler (FSRS-4.5 memory model) with Anki-style learning steps.
 *
 *  - Retrievability: R(t, S) = (1 + F·t/S)^DECAY
 *  - Interval for desired retention r: I = S/F · (r^(1/DECAY) − 1)
 *
 * All functions are pure: they take the current time and return a new [[Schedule]].
 */
object Fsrs:
  val DefaultWeights: Vector[Double] = Vector(
    0.4872, 1.4003, 3.7145, 13.8206, 5.1618, 1.2298, 0.8975, 0.031, 1.6474, 0.1367, 1.0461, 2.1072, 0.0793, 0.3246,
    1.587, 0.2272, 2.8755
  )
  val Decay: Double  = -0.5
  val Factor: Double = pow(0.9, 1.0 / Decay) - 1.0 // = 19/81

  val MinuteMs: Long = 60L * 1000L
  val DayMs: Long    = 24L * 60L * MinuteMs

  private def w(settings: Settings): Vector[Double] =
    if settings.weights.length >= 17 then settings.weights.toVector else DefaultWeights

  def retrievability(elapsedDays: Double, stability: Double): Double =
    if stability <= 0 then 0.0 else pow(1.0 + Factor * elapsedDays / stability, Decay)

  /** Probability of recall right now, or 1.0 for cards never reviewed. */
  def currentRetrievability(s: Schedule, now: Long): Double =
    if s.state == CardState.New || s.lastReview == 0L then 1.0
    else retrievability(max(0.0, (now - s.lastReview).toDouble / DayMs), s.stability)

  def intervalDays(stability: Double, settings: Settings): Double =
    val raw = stability / Factor * (pow(settings.desiredRetention, 1.0 / Decay) - 1.0)
    min(max(1.0, round(raw).toDouble), settings.maximumIntervalDays.toDouble)

  private def clampD(d: Double): Double = min(max(d, 1.0), 10.0)

  def initStability(r: Rating, ws: Vector[Double]): Double  = max(ws(r.value - 1), 0.1)
  def initDifficulty(r: Rating, ws: Vector[Double]): Double = clampD(ws(4) - (r.value - 3) * ws(5))

  def nextDifficulty(d: Double, r: Rating, ws: Vector[Double]): Double =
    val next = d - ws(6) * (r.value - 3)
    clampD(ws(7) * initDifficulty(Rating.Easy, ws) + (1 - ws(7)) * next)

  def recallStability(d: Double, s: Double, ret: Double, r: Rating, ws: Vector[Double]): Double =
    val hardPenalty = if r == Rating.Hard then ws(15) else 1.0
    val easyBonus   = if r == Rating.Easy then ws(16) else 1.0
    s * (1 + exp(ws(8)) * (11 - d) * pow(s, -ws(9)) * (exp((1 - ret) * ws(10)) - 1) * hardPenalty * easyBonus)

  def forgetStability(d: Double, s: Double, ret: Double, ws: Vector[Double]): Double =
    min(s, ws(11) * pow(d, -ws(12)) * (pow(s + 1, ws(13)) - 1) * exp((1 - ret) * ws(14)))

  /** Deterministic "fuzz" so cards introduced together don't stay clumped together. */
  private def fuzzed(days: Double, seed: Long, settings: Settings): Double =
    if !settings.fuzz || days < 2.5 then days
    else
      val range = max(1.0, days * 0.05)
      val unit  = ((seed * 6364136223846793005L + 1442695040888963407L) >>> 11).toDouble / (1L << 53).toDouble
      min(settings.maximumIntervalDays.toDouble, max(2.0, round(days - range + unit * 2 * range).toDouble))

  private def stepMs(steps: List[Int], i: Int): Long = steps.lift(i).getOrElse(steps.lastOption.getOrElse(10)).toLong * MinuteMs

  /** All four possible outcomes for the given schedule (used for button previews). */
  def preview(s: Schedule, now: Long, settings: Settings, seed: Long = 0L): Map[Rating, Schedule] =
    Rating.values.map(r => r -> review(s, r, now, settings, seed)).toMap

  def review(s: Schedule, rating: Rating, now: Long, settings: Settings, seed: Long = 0L): Schedule =
    val ws = w(settings)
    s.state match
      case CardState.New =>
        val d0 = initDifficulty(rating, ws)
        val s0 = initStability(rating, ws)
        val base = s.copy(difficulty = d0, stability = s0, reps = 1, lastReview = now)
        learningStep(base, rating, now, settings, settings.learningStepsMinutes, fromNew = true, seed)

      case CardState.Learning | CardState.Relearning =>
        val d    = nextDifficulty(s.difficulty, rating, ws)
        val base = s.copy(difficulty = d, reps = s.reps + 1, lastReview = now)
        val steps =
          if s.state == CardState.Learning then settings.learningStepsMinutes else settings.relearningStepsMinutes
        learningStep(base, rating, now, settings, steps, fromNew = false, seed)

      case CardState.Review =>
        val elapsed = max(0.0, (now - s.lastReview).toDouble / DayMs)
        val ret     = retrievability(elapsed, s.stability)
        val d       = nextDifficulty(s.difficulty, rating, ws)
        if rating == Rating.Again then
          val ns = forgetStability(s.difficulty, s.stability, ret, ws)
          val base = s.copy(difficulty = d, stability = ns, reps = s.reps + 1, lapses = s.lapses + 1, lastReview = now)
          if settings.relearningStepsMinutes.isEmpty then graduate(base, now, settings, seed, minDays = 1)
          else base.copy(state = CardState.Relearning, step = 0, due = now + stepMs(settings.relearningStepsMinutes, 0), scheduledDays = 0)
        else
          // compute all three so that intervals are strictly ordered hard < good < easy
          def stab(r: Rating) = recallStability(s.difficulty, s.stability, ret, r, ws)
          val hardI = fuzzed(intervalDays(stab(Rating.Hard), settings), seed, settings)
          val goodI = max(fuzzed(intervalDays(stab(Rating.Good), settings), seed, settings), hardI + 1)
          val easyI = max(fuzzed(intervalDays(stab(Rating.Easy), settings), seed, settings), goodI + 1)
          val days = rating match
            case Rating.Hard => hardI
            case Rating.Good => goodI
            case _           => easyI
          s.copy(
            state = CardState.Review,
            difficulty = d,
            stability = stab(rating),
            reps = s.reps + 1,
            lastReview = now,
            scheduledDays = days,
            due = now + (days * DayMs).toLong,
            step = 0
          )

  private def graduate(s: Schedule, now: Long, settings: Settings, seed: Long, minDays: Double): Schedule =
    val days = max(minDays, fuzzed(intervalDays(s.stability, settings), seed, settings))
    s.copy(state = CardState.Review, step = 0, scheduledDays = days, due = now + (days * DayMs).toLong)

  private def learningStep(
      s: Schedule,
      rating: Rating,
      now: Long,
      settings: Settings,
      steps: List[Int],
      fromNew: Boolean,
      seed: Long
  ): Schedule =
    val state = if s.state == CardState.Relearning then CardState.Relearning else CardState.Learning
    if steps.isEmpty then graduate(s, now, settings, seed, minDays = if rating == Rating.Easy then 2 else 1)
    else
      rating match
        case Rating.Again =>
          s.copy(state = state, step = 0, due = now + stepMs(steps, 0), scheduledDays = 0)
        case Rating.Hard =>
          val cur = if fromNew then 0 else s.step
          val delay =
            if cur == 0 && steps.length > 1 then (stepMs(steps, 0) + stepMs(steps, 1)) / 2
            else if cur == 0 then (stepMs(steps, 0) * 3) / 2
            else stepMs(steps, cur)
          s.copy(state = state, step = cur, due = now + delay, scheduledDays = 0)
        case Rating.Good =>
          val nextStep = if fromNew then 1 else s.step + 1
          if nextStep >= steps.length then graduate(s, now, settings, seed, minDays = 1)
          else s.copy(state = state, step = nextStep, due = now + stepMs(steps, nextStep), scheduledDays = 0)
        case Rating.Easy =>
          val goodDays = if fromNew then 1.0 else intervalDays(s.stability, settings)
          graduate(s, now, settings, seed, minDays = max(2.0, goodDays + 1))

  /** Human-friendly interval label: "<1m", "10m", "3h", "4d", "2.1mo", "1.4y". */
  def formatInterval(fromMs: Long, toMs: Long): String =
    val mins = max(0L, toMs - fromMs).toDouble / MinuteMs
    if mins < 1 then "<1m"
    else if mins < 60 then s"${round(mins)}m"
    else if mins < 60 * 24 then s"${round(mins / 60)}h"
    else
      val days = mins / (60 * 24)
      if days < 30 then s"${round(days)}d"
      else if days < 365 then f"${days / 30}%.1fmo"
      else f"${days / 365}%.1fy"
