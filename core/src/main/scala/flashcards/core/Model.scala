package flashcards.core

import upickle.default.*

/** How a card is presented and how many reviewable "variants" it produces. */
enum CardKind derives ReadWriter:
  /** Front → back. One variant ("0"). */
  case Basic
  /** Front → back and back → front, scheduled independently. Variants "0" and "1". */
  case Reversed
  /** Cloze deletions `{{c1::answer::hint}}` in the front. One variant per cloze number. */
  case Cloze
  /** Front → the learner types the back; answer is diffed. One variant ("0"). */
  case TypeIn

enum CardState derives ReadWriter:
  case New, Learning, Review, Relearning

/** Spaced-repetition memory state of one card variant. Times are epoch millis. */
final case class Schedule(
    state: CardState = CardState.New,
    due: Long = 0L,
    stability: Double = 0.0,
    difficulty: Double = 0.0,
    reps: Int = 0,
    lapses: Int = 0,
    step: Int = 0,
    lastReview: Long = 0L,
    scheduledDays: Double = 0.0
) derives ReadWriter:
  def isNew: Boolean      = state == CardState.New
  def isLearning: Boolean = state == CardState.Learning || state == CardState.Relearning

final case class Card(
    id: String,
    deckId: String,
    kind: CardKind = CardKind.Basic,
    front: String,
    back: String = "",
    notes: String = "",
    tags: List[String] = Nil,
    flag: Int = 0,
    suspended: Boolean = false,
    buriedUntil: Long = 0L,
    createdAt: Long = 0L,
    updatedAt: Long = 0L,
    schedules: Map[String, Schedule] = Map.empty
) derives ReadWriter:
  /** The variant keys this card produces, e.g. `List("0")`, `List("0","1")`, `List("c1","c3")`. */
  def variants: List[String] = kind match
    case CardKind.Basic | CardKind.TypeIn => List("0")
    case CardKind.Reversed                => List("0", "1")
    case CardKind.Cloze =>
      val ns = Cloze.numbers(front)
      if ns.isEmpty then List("0") else ns.map(n => s"c$n")

  def schedule(variant: String): Schedule = schedules.getOrElse(variant, Schedule())

final case class Deck(
    id: String,
    name: String,
    description: String = "",
    color: String = "#5b6cff",
    newPerDay: Int = 20,
    reviewsPerDay: Int = 200,
    archived: Boolean = false,
    createdAt: Long = 0L,
    speechLang: String = ""
) derives ReadWriter:
  /** Decks named `Languages::Spanish::Verbs` are shown as a hierarchy. */
  def path: List[String] = name.split("::").map(_.trim).filter(_.nonEmpty).toList

final case class ReviewLog(
    cardId: String,
    variant: String,
    rating: Int,
    at: Long,
    state: CardState,
    elapsedDays: Double = 0.0,
    scheduledDays: Double = 0.0,
    durationMs: Long = 0L
) derives ReadWriter

/**
 * A note written in the scratch editor: an Org note, or a file such as `hello.py` or `todo.txt`
 * when the title is a file name. Encrypted with the rest of the vault. `repoPath` and `repoSha`
 * remember where it was last pushed to (or read from) the GitHub repository as plain text.
 */
final case class Note(
    id: String,
    title: String,
    body: String = "",
    createdAt: Long = 0L,
    updatedAt: Long = 0L,
    repoPath: String = "",
    repoSha: String = ""
) derives ReadWriter

final case class AuditEntry(at: Long, action: String, detail: String = "", device: String = "") derives ReadWriter

/** Where the encrypted vault lives on GitHub (the token itself is never stored in the vault). */
final case class SyncTarget(
    owner: String = "",
    repo: String = "",
    branch: String = "main",
    path: String = "vaults/my.vault.json",
    autoPush: Boolean = false
) derives ReadWriter:
  def isConfigured: Boolean = owner.nonEmpty && repo.nonEmpty && path.nonEmpty

final case class Settings(
    desiredRetention: Double = 0.9,
    maximumIntervalDays: Int = 36500,
    learningStepsMinutes: List[Int] = List(1, 10),
    relearningStepsMinutes: List[Int] = List(10),
    learnAheadMinutes: Int = 20,
    dayStartHour: Int = 4,
    autoLockMinutes: Int = 15,
    theme: String = "system",
    fuzz: Boolean = true,
    showIntervalsOnButtons: Boolean = true,
    dailyGoal: Int = 50,
    fontScale: Double = 1.0,
    weights: List[Double] = Fsrs.DefaultWeights.toList,
    sync: SyncTarget = SyncTarget()
) derives ReadWriter

final case class Vault(
    schemaVersion: Int = Vault.CurrentSchema,
    id: String,
    name: String,
    decks: List[Deck] = Nil,
    cards: List[Card] = Nil,
    reviews: List[ReviewLog] = Nil,
    audit: List[AuditEntry] = Nil,
    settings: Settings = Settings(),
    deletedIds: List[String] = Nil,
    notes: List[Note] = Nil,
    createdAt: Long = 0L,
    updatedAt: Long = 0L
) derives ReadWriter:
  lazy val deckById: Map[String, Deck] = decks.map(d => d.id -> d).toMap
  lazy val cardById: Map[String, Card] = cards.map(c => c.id -> c).toMap
  def deckName(id: String): String     = deckById.get(id).map(_.name).getOrElse("(no deck)")
  def allTags: List[String]            = cards.flatMap(_.tags).distinct.sorted

object Vault:
  val CurrentSchema = 1

  def empty(name: String, now: Long): Vault =
    val deck = Deck(Ids.next(), "Default", "Your first deck", createdAt = now)
    Vault(
      id = Ids.next(),
      name = name,
      decks = List(deck),
      createdAt = now,
      updatedAt = now,
      audit = List(AuditEntry(now, "vault.create", name))
    )
