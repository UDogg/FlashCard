package flashcards.core

/** Pure, audited mutations of a [[Vault]]. Every operation returns a new vault. */
object VaultOps:
  val MaxAudit = 2000

  def trimAudit(xs: List[AuditEntry]): List[AuditEntry] = if xs.size > MaxAudit then xs.takeRight(MaxAudit) else xs

  private def audited(v: Vault, now: Long, action: String, detail: String): Vault =
    v.copy(audit = trimAudit(v.audit :+ AuditEntry(now, action, detail)), updatedAt = now)

  def normalizeTags(tags: List[String]): List[String] =
    tags.flatMap(_.split("[ ,]+")).map(_.trim).filter(_.nonEmpty).distinct

  // ---- decks -------------------------------------------------------------------------------------

  def addDeck(v: Vault, name: String, now: Long, description: String = "", color: String = "#5b6cff"): (Vault, Deck) =
    val d = Deck(Ids.next(), name.trim, description, color, createdAt = now)
    (audited(v.copy(decks = v.decks :+ d), now, "deck.create", d.name), d)

  def updateDeck(v: Vault, deck: Deck, now: Long): Vault =
    audited(v.copy(decks = v.decks.map(d => if d.id == deck.id then deck else d)), now, "deck.update", deck.name)

  /** Delete a deck; its cards are moved to `moveTo` or deleted when `moveTo` is None. */
  def deleteDeck(v: Vault, deckId: String, moveTo: Option[String], now: Long): Vault =
    val name = v.deckName(deckId)
    val withCards = moveTo match
      case Some(target) => v.copy(cards = v.cards.map(c => if c.deckId == deckId then c.copy(deckId = target, updatedAt = now) else c))
      case None         => deleteCards(v, v.cards.filter(_.deckId == deckId).map(_.id).toSet, now)
    audited(withCards.copy(decks = withCards.decks.filterNot(_.id == deckId), deletedIds = (withCards.deletedIds :+ deckId).distinct), now, "deck.delete", name)

  // ---- cards -------------------------------------------------------------------------------------

  def validate(card: Card): List[String] =
    List(
      Option.when(card.front.trim.isEmpty)("Front cannot be empty"),
      Option.when(card.kind == CardKind.Cloze && !Cloze.isValid(card.front))("Cloze cards need at least one {{c1::…}} deletion"),
      Option.when(card.kind != CardKind.Cloze && card.back.trim.isEmpty)("Back cannot be empty")
    ).flatten

  def addCard(v: Vault, card: Card, now: Long): Vault =
    val c = card.copy(id = if card.id.isEmpty then Ids.next() else card.id, tags = normalizeTags(card.tags), createdAt = now, updatedAt = now)
    audited(v.copy(cards = v.cards :+ c), now, "card.create", Markup.toPlain(c.front, 60))

  def updateCard(v: Vault, card: Card, now: Long): Vault =
    val c = card.copy(tags = normalizeTags(card.tags), updatedAt = now)
    // drop schedules for variants that no longer exist (e.g. a removed cloze)
    val pruned = c.copy(schedules = c.schedules.filter { case (k, _) => c.variants.contains(k) })
    audited(v.copy(cards = v.cards.map(x => if x.id == c.id then pruned else x)), now, "card.update", Markup.toPlain(c.front, 60))

  def deleteCards(v: Vault, ids: Set[String], now: Long): Vault =
    if ids.isEmpty then v
    else
      audited(
        v.copy(
          cards = v.cards.filterNot(c => ids.contains(c.id)),
          reviews = v.reviews.filterNot(r => ids.contains(r.cardId)),
          deletedIds = (v.deletedIds ++ ids).distinct
        ),
        now,
        "cards.delete",
        s"${ids.size} card(s)"
      )

  private def mapCards(v: Vault, ids: Set[String], now: Long, action: String, detail: String)(f: Card => Card): Vault =
    audited(v.copy(cards = v.cards.map(c => if ids.contains(c.id) then f(c).copy(updatedAt = now) else c)), now, action, s"${ids.size} card(s) $detail".trim)

  def moveCards(v: Vault, ids: Set[String], deckId: String, now: Long): Vault =
    mapCards(v, ids, now, "cards.move", s"→ ${v.deckName(deckId)}")(_.copy(deckId = deckId))

  def addTags(v: Vault, ids: Set[String], tags: List[String], now: Long): Vault =
    mapCards(v, ids, now, "cards.tag", normalizeTags(tags).mkString(" "))(c => c.copy(tags = normalizeTags(c.tags ++ tags)))

  def removeTags(v: Vault, ids: Set[String], tags: List[String], now: Long): Vault =
    val rm = normalizeTags(tags).toSet
    mapCards(v, ids, now, "cards.untag", rm.mkString(" "))(c => c.copy(tags = c.tags.filterNot(rm.contains)))

  def setSuspended(v: Vault, ids: Set[String], suspended: Boolean, now: Long): Vault =
    mapCards(v, ids, now, if suspended then "cards.suspend" else "cards.unsuspend", "")(_.copy(suspended = suspended))

  def setFlag(v: Vault, ids: Set[String], flag: Int, now: Long): Vault =
    mapCards(v, ids, now, "cards.flag", s"flag=$flag")(_.copy(flag = flag))

  def bury(v: Vault, ids: Set[String], until: Long, now: Long): Vault =
    mapCards(v, ids, now, "cards.bury", "")(_.copy(buriedUntil = until))

  /** Forget: reset scheduling so the cards are new again. */
  def reset(v: Vault, ids: Set[String], now: Long): Vault =
    mapCards(v, ids, now, "cards.reset", "")(_.copy(schedules = Map.empty))

  /** Reschedule cards to be due on a given instant (keeps memory state). */
  def setDue(v: Vault, ids: Set[String], due: Long, now: Long): Vault =
    mapCards(v, ids, now, "cards.reschedule", "")(c =>
      c.copy(schedules = c.variants.map { k =>
        val s = c.schedule(k)
        k -> (if s.isNew then s else s.copy(due = due))
      }.toMap)
    )

  def findDuplicates(v: Vault): List[List[Card]] =
    v.cards.groupBy(c => (c.deckId, Markup.toPlain(c.front, 10000).toLowerCase)).values.filter(_.size > 1).toList

  def updateSettings(v: Vault, s: Settings, now: Long): Vault = audited(v.copy(settings = s), now, "settings.update", "")

  def rename(v: Vault, name: String, now: Long): Vault = audited(v.copy(name = name.trim), now, "vault.rename", name.trim)

  def log(v: Vault, now: Long, action: String, detail: String): Vault = audited(v, now, action, detail)
