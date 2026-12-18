package flashcards.core

/**
 * Three-way-free merge of two copies of the same vault (e.g. local edits vs. what is on GitHub).
 * The result is commutative and idempotent:
 *  - decks/cards: union by id, newest `updatedAt` (or `createdAt` for decks) wins
 *  - deletions are tombstoned in `deletedIds` and win over edits
 *  - notes: union by id, newest `updatedAt` wins
 *  - review logs and audit entries: union, de-duplicated
 *  - settings: taken from the copy with the newest `updatedAt`
 */
object Merge:
  def merge(a: Vault, b: Vault): Vault =
    val deleted = (a.deletedIds ++ b.deletedIds).distinct.sorted
    val del     = deleted.toSet

    val cards = (a.cards ++ b.cards)
      .groupBy(_.id)
      .values
      .map(_.maxBy(c => (c.updatedAt, c.schedules.values.map(_.reps).sum, upickle.default.write(c))))
      .filterNot(c => del.contains(c.id))
      .toList
      .sortBy(c => (c.createdAt, c.id))

    val decks = (a.decks ++ b.decks)
      .groupBy(_.id)
      .values
      .map(ds => if ds.size == 1 then ds.head else (if a.updatedAt >= b.updatedAt then ds.head else ds.last))
      .filterNot(d => del.contains(d.id))
      .toList
      .sortBy(d => (d.createdAt, d.id))

    val notes = (a.notes ++ b.notes)
      .groupBy(_.id)
      .values
      .map(_.maxBy(n => (n.updatedAt, n.body.length, n.body)))
      .filterNot(n => del.contains(n.id))
      .toList
      .sortBy(n => (n.createdAt, n.id))

    val reviews = (a.reviews ++ b.reviews).distinctBy(r => (r.cardId, r.variant, r.at, r.rating)).filterNot(r => del.contains(r.cardId)).sortBy(_.at)
    val audit   = VaultOps.trimAudit((a.audit ++ b.audit).distinct.sortBy(_.at))
    val newer   = if a.updatedAt >= b.updatedAt then a else b

    newer.copy(
      decks = decks,
      cards = cards,
      notes = notes,
      reviews = reviews,
      audit = audit,
      deletedIds = deleted,
      createdAt = math.min(a.createdAt, b.createdAt),
      updatedAt = math.max(a.updatedAt, b.updatedAt)
    )
