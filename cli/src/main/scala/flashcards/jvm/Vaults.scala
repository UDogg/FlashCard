package flashcards.jvm

import flashcards.core.*
import flashcards.crypto.{EncryptedVault, VaultCrypto}

import java.nio.charset.StandardCharsets.UTF_8
import java.nio.file.{Files, Path, StandardCopyOption}
import java.time.ZoneId
import scala.jdk.CollectionConverters.*

/**
 * Java-friendly facade over the Scala core: everything the Java CLI needs, with Java collection types
 * and no default arguments. Static forwarders make these callable as `Vaults.load(...)` from Java.
 */
object Vaults:
  def now(): Long = System.currentTimeMillis()

  def clock(v: Vault): DayClock =
    val offsetSeconds = ZoneId.systemDefault().getRules.getOffset(java.time.Instant.now()).getTotalSeconds
    DayClock(offsetSeconds / 60, v.settings.dayStartHour)

  // ---- files -------------------------------------------------------------------------------------

  /** Decrypt and parse a vault file. Throws WrongPassphraseException on a bad passphrase. */
  @throws[flashcards.crypto.WrongPassphraseException]
  def load(path: Path, passphrase: Array[Char]): Vault =
    val env  = EncryptedVault.fromJson(Files.readString(path, UTF_8))
    val json = new String(VaultCrypto.decrypt(env, passphrase), UTF_8)
    Codec.vaultFromJson(json).fold(err => throw new IllegalArgumentException(err), identity)

  /** Encrypt and atomically write a vault file (write to temp + move). */
  def save(path: Path, vault: Vault, passphrase: Array[Char], iterations: Int): Unit =
    val env = VaultCrypto.encrypt(Codec.vaultToJson(vault).getBytes(UTF_8), passphrase, iterations)
    val parent = Option(path.toAbsolutePath.getParent).getOrElse(Path.of("."))
    Files.createDirectories(parent)
    val tmp = Files.createTempFile(parent, ".vault", ".tmp")
    Files.writeString(tmp, env.toJson, UTF_8)
    Files.move(tmp, path, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)

  def iterationsOf(path: Path): Int = EncryptedVault.fromJson(Files.readString(path, UTF_8)).iterations()

  def toJson(v: Vault, pretty: Boolean): String = Codec.vaultToJson(v, pretty)
  def fromJson(json: String): Vault             = Codec.vaultFromJson(json).fold(e => throw new IllegalArgumentException(e), identity)

  // ---- queries -----------------------------------------------------------------------------------

  def create(name: String): Vault                          = Vault.empty(name, now())
  def createWithSamples(name: String): Vault               = Samples.vault(name, now())
  def decks(v: Vault): java.util.List[Deck]                = v.decks.asJava
  def cards(v: Vault): java.util.List[Card]                = v.cards.asJava
  def search(v: Vault, q: String): java.util.List[Card]    = Query.run(v, q, now(), clock(v).dayStart(now())).asJava
  def deckName(v: Vault, deckId: String): String           = v.deckName(deckId)
  def plain(markdown: String, max: Int): String            = Markup.toPlain(markdown, max)
  def counts(v: Vault, deckId: String): QueueCounts        = Study.counts(v, if deckId == null then Set.empty else Set(deckId), now(), clock(v))
  def stats(v: Vault): StatsSummary                        = Stats.compute(v, Set.empty, now(), clock(v))
  def tags(c: Card): String                                = c.tags.mkString(" ")
  def duplicates(v: Vault): Int                            = VaultOps.findDuplicates(v).size

  def findDeck(v: Vault, nameOrId: String): Deck =
    v.decks.find(d => d.id == nameOrId || d.name.equalsIgnoreCase(nameOrId)).orNull

  // ---- mutations ---------------------------------------------------------------------------------

  def ensureDeck(v: Vault, name: String): Array[AnyRef] =
    Option(findDeck(v, name)) match
      case Some(d) => Array(v, d)
      case None =>
        val (nv, d) = VaultOps.addDeck(v, name, now())
        Array(nv, d)

  /** Returns the new vault, or throws IllegalArgumentException listing validation errors. */
  def addCard(v: Vault, deckId: String, kind: String, front: String, back: String, tags: String): Vault =
    val k = CardKind.values.find(_.toString.equalsIgnoreCase(kind)).getOrElse(throw new IllegalArgumentException(s"Unknown card kind '$kind' (basic, reversed, cloze, typein)"))
    val card = Card("", deckId, k, front, back, tags = VaultOps.normalizeTags(List(tags)))
    val errors = VaultOps.validate(card)
    if errors.nonEmpty then throw new IllegalArgumentException(errors.mkString("; "))
    VaultOps.addCard(v, card, now())

  def importCsv(v: Vault, text: String, deckId: String): Csv.ImportResult = Csv.importInto(v, text, deckId, now())
  def exportCsv(v: Vault, delimiter: Char): String                        = Csv.exportCards(v, v.cards, delimiter)
  def merge(a: Vault, b: Vault): Vault                                    = Merge.merge(a, b)
  def deleteCards(v: Vault, ids: java.util.Collection[String]): Vault     = VaultOps.deleteCards(v, ids.asScala.toSet, now())
  def audit(v: Vault, action: String, detail: String): Vault              = VaultOps.log(v, now(), action, detail)
  def rename(v: Vault, name: String): Vault                               = VaultOps.rename(v, name, now())

  // ---- terminal study ----------------------------------------------------------------------------

  def nextItem(v: Vault, deckId: String): StudyItem =
    Study.next(v, if deckId == null then Set.empty else Set(deckId), now(), clock(v)).orNull

  def faces(item: StudyItem): Array[String] =
    val (q, a) = Study.faces(item)
    Array(Markup.toPlain(q.replace(Markup.ClozeOpen, "[").replace(Markup.ClozeClose, "]"), 10000),
          Markup.toPlain(a.replace(Markup.ClozeOpen, "«").replace(Markup.ClozeClose, "»"), 10000))

  def previewLabels(v: Vault, item: StudyItem): Array[String] =
    val t = now()
    val p = Study.preview(v, item, t)
    Rating.values.map(r => s"${r.key}:${r.label} (${Fsrs.formatInterval(t, p(r).due)})")

  def answer(v: Vault, item: StudyItem, rating: Int, durationMs: Long): Vault =
    Study.answer(v, item, Rating.fromValue(rating), now(), durationMs)
