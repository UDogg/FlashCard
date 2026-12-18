package flashcards.core

/** RFC-4180-ish CSV/TSV reading and writing for bulk import/export. */
object Csv:
  def parse(text: String, delimiter: Char): List[List[String]] =
    val rows  = scala.collection.mutable.ListBuffer.empty[List[String]]
    val row   = scala.collection.mutable.ListBuffer.empty[String]
    val field = new StringBuilder
    var inQ   = false
    var i     = 0
    val s     = text.stripPrefix("\uFEFF")
    def endField(): Unit = { row += field.toString; field.clear() }
    def endRow(): Unit =
      endField()
      if !(row.size == 1 && row.head.isEmpty) then rows += row.toList
      row.clear()
    while i < s.length do
      val c = s.charAt(i)
      if inQ then
        if c == '"' then
          if i + 1 < s.length && s.charAt(i + 1) == '"' then { field += '"'; i += 1 }
          else inQ = false
        else field += c
      else if c == '"' && field.isEmpty then inQ = true
      else if c == delimiter then endField()
      else if c == '\n' then endRow()
      else if c != '\r' then field += c
      i += 1
    if field.nonEmpty || row.nonEmpty then endRow()
    rows.toList

  def detectDelimiter(text: String): Char =
    val firstLine = text.linesIterator.nextOption().getOrElse("")
    if firstLine.count(_ == '\t') > 0 then '\t'
    else if firstLine.count(_ == ';') > firstLine.count(_ == ',') then ';'
    else ','

  def escapeField(f: String, delimiter: Char): String =
    if f.exists(c => c == '"' || c == delimiter || c == '\n' || c == '\r') then "\"" + f.replace("\"", "\"\"") + "\""
    else f

  def write(rows: List[List[String]], delimiter: Char): String =
    rows.map(_.map(escapeField(_, delimiter)).mkString(delimiter.toString)).mkString("\n") + "\n"

  final case class ImportResult(vault: Vault, added: Int, skipped: Int, decksCreated: Int)

  private val HeaderNames = Set("front", "question", "back", "answer", "tags", "deck", "notes", "kind", "type")

  /**
   * Import rows. Columns: front, back, [tags], [deck], [notes], [kind]. A header row with those names
   * (any order) is detected automatically. Duplicates (same front in the same deck) are skipped.
   */
  def importInto(vault: Vault, text: String, defaultDeckId: String, now: Long, extraTags: List[String] = Nil): ImportResult =
    val rows = parse(text, detectDelimiter(text))
    val (header, body) = rows match
      case h :: t if h.map(_.trim.toLowerCase).count(HeaderNames.contains) >= 2 => (h.map(_.trim.toLowerCase), t)
      case _                                                                   => (List("front", "back", "tags", "deck", "notes", "kind"), rows)
    def col(row: List[String], names: String*): String =
      names.iterator.map(header.indexOf).find(_ >= 0).flatMap(row.lift).getOrElse("").trim

    var v        = vault
    var added    = 0
    var skipped  = 0
    var created  = 0
    val existing = scala.collection.mutable.Set.from(vault.cards.map(c => (c.deckId, c.front.trim)))
    body.foreach { row =>
      val front = col(row, "front", "question")
      if front.isEmpty then skipped += 1
      else
        val deckName = col(row, "deck")
        val deckId =
          if deckName.isEmpty then defaultDeckId
          else
            v.decks.find(_.name.equalsIgnoreCase(deckName)).map(_.id).getOrElse {
              val d = Deck(Ids.next(), deckName, createdAt = now)
              v = v.copy(decks = v.decks :+ d)
              created += 1
              d.id
            }
        if existing.contains((deckId, front)) then skipped += 1
        else
          val tags = (col(row, "tags").split("[ ,;]+").map(_.trim).filter(_.nonEmpty).toList ++ extraTags).distinct
          val kind = col(row, "kind", "type").toLowerCase match
            case "reversed" | "basic (and reversed card)" => CardKind.Reversed
            case "cloze"                                   => CardKind.Cloze
            case "typein" | "type-in" | "type"             => CardKind.TypeIn
            case _ => if Cloze.isValid(front) then CardKind.Cloze else CardKind.Basic
          val card = Card(Ids.next(), deckId, kind, front, col(row, "back", "answer"), col(row, "notes"), tags, createdAt = now + added, updatedAt = now)
          v = v.copy(cards = v.cards :+ card)
          existing += ((deckId, front))
          added += 1
    }
    val audited = v.copy(audit = VaultOps.trimAudit(v.audit :+ AuditEntry(now, "cards.import", s"$added added, $skipped skipped")), updatedAt = now)
    ImportResult(audited, added, skipped, created)

  def exportCards(vault: Vault, cards: List[Card], delimiter: Char): String =
    val header = List("front", "back", "tags", "deck", "notes", "kind")
    write(header :: cards.map(c => List(c.front, c.back, c.tags.mkString(" "), vault.deckName(c.deckId), c.notes, c.kind.toString)), delimiter)
