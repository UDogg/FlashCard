package flashcards.core

/**
 * Search query language for the card browser.
 *
 * {{{
 *   capital france          free text (all words must match front/back/notes)
 *   "exact phrase"          quoted phrase
 *   deck:Spanish            deck name (prefix match, includes sub-decks)
 *   tag:verbs  tag:none     tag (prefix match) / untagged
 *   is:new is:due is:learning is:review is:suspended is:flagged is:buried is:leech
 *   flag:1..4  kind:cloze   created:7  (created in the last 7 days)  rated:1  (reviewed today)
 *   -tag:done               any term can be negated with a leading '-'
 *   a OR b                  alternatives
 * }}}
 */
object Query:
  final case class Ctx(vault: Vault, now: Long, dayStart: Long)

  type Pred = (Card, Ctx) => Boolean

  def tokenize(q: String): List[String] =
    val tokens = scala.collection.mutable.ListBuffer.empty[String]
    val sb     = new StringBuilder
    var inQ    = false
    q.foreach { c =>
      if c == '"' then inQ = !inQ
      else if c.isWhitespace && !inQ then
        if sb.nonEmpty then { tokens += sb.toString; sb.clear() }
      else sb += c
    }
    if sb.nonEmpty then tokens += sb.toString
    tokens.toList

  private def lc(s: String) = s.toLowerCase

  private def term(tok: String): Pred =
    val (neg, body) = if tok.startsWith("-") && tok.length > 1 then (true, tok.drop(1)) else (false, tok)
    val p: Pred = body.split(":", 2) match
      case Array(k, v) if Set("deck", "tag", "is", "flag", "kind", "created", "rated", "front", "back").contains(lc(k)) =>
        val value = lc(v)
        lc(k) match
          case "deck" =>
            (c, ctx) =>
              val name = lc(ctx.vault.deckName(c.deckId))
              name == value || name.startsWith(value) || name.startsWith(value + "::")
          case "tag" =>
            if value == "none" then (c, _) => c.tags.isEmpty
            else (c, _) => c.tags.exists(t => lc(t).startsWith(value))
          case "flag" => (c, _) => value.toIntOption.contains(c.flag) || (value == "any" && c.flag > 0)
          case "kind" => (c, _) => lc(c.kind.toString) == value
          case "front" => (c, _) => lc(c.front).contains(value)
          case "back"  => (c, _) => lc(c.back).contains(value)
          case "created" =>
            val days = value.toIntOption.getOrElse(1)
            (c, ctx) => c.createdAt >= ctx.dayStart - (days - 1).toLong * Fsrs.DayMs
          case "rated" =>
            val days = value.toIntOption.getOrElse(1)
            (c, ctx) =>
              val since = ctx.dayStart - (days - 1).toLong * Fsrs.DayMs
              ctx.vault.reviews.exists(r => r.cardId == c.id && r.at >= since)
          case _ => // is:
            value match
              case "new"       => (c, _) => c.variants.exists(v => c.schedule(v).isNew)
              case "learning"  => (c, _) => c.variants.exists(v => c.schedule(v).isLearning)
              case "review"    => (c, _) => c.variants.exists(v => c.schedule(v).state == CardState.Review)
              case "due"       => (c, ctx) => !c.suspended && c.variants.exists { v => val s = c.schedule(v); !s.isNew && s.due <= ctx.now }
              case "suspended" => (c, _) => c.suspended
              case "flagged"   => (c, _) => c.flag > 0
              case "buried"    => (c, ctx) => c.buriedUntil > ctx.now
              case "leech"     => (c, _) => c.tags.contains(Study.LeechTag) || c.variants.exists(v => c.schedule(v).lapses >= Study.LeechThreshold)
              case _           => (_, _) => false
      case _ =>
        val needle = lc(body)
        (c, _) => lc(c.front).contains(needle) || lc(c.back).contains(needle) || lc(c.notes).contains(needle) || c.tags.exists(t => lc(t) == needle)
    if neg then (c, ctx) => !p(c, ctx) else p

  /** Compile a query into a predicate. Terms are AND-ed; `OR` between terms creates alternatives. */
  def compile(q: String): Pred =
    val groups = splitOr(tokenize(q))
    if groups.isEmpty then (_, _) => true
    else
      val compiled = groups.map(_.map(term))
      (c, ctx) => compiled.exists(g => g.forall(_(c, ctx)))

  private def splitOr(tokens: List[String]): List[List[String]] =
    tokens.foldRight(List(List.empty[String])) { (t, acc) =>
      if t == "OR" then Nil :: acc else (t :: acc.head) :: acc.tail
    }.filter(_.nonEmpty)

  def run(vault: Vault, q: String, now: Long, dayStart: Long): List[Card] =
    val p   = compile(q)
    val ctx = Ctx(vault, now, dayStart)
    vault.cards.filter(p(_, ctx))
