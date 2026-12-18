package flashcards.core

/**
 * Plain-text outline format for whole decks, compatible with Emacs Org mode.
 *
 * {{{
 * #+TITLE: My vault
 * * Languages                  ← a heading with child headings is a deck
 * ** Spanish
 * *** hola                     ← a leaf heading is a card: the title is the front…
 *     :PROPERTIES:
 *     :ID:       lx2k9…        ← …the ID ties it to an existing card (keeps its schedule)
 *     :END:
 *     hello                    ← …and the body is the back
 * *** {{c1::Madrid}} is the capital of Spain   :geography:   ← cloze, with a tag
 * * Empty deck                                 :deck:       ← :deck: marks a deck with no cards
 * }}}
 *
 * Also understood: `:KIND: reversed|typein` (or the tags `:reversed:`, `:typein:`), a `:NOTES:` drawer,
 * a `-----` line in the body (text above it continues a multi-line front), Org TODO keywords,
 * priorities, comments and other drawers (ignored), and the `:drill:` tag used by org-drill.
 */
object Outline:
  final case class Problem(line: Int, message: String)

  final case class ParsedCard(
      line: Int,
      deckPath: List[String],
      id: Option[String],
      kind: CardKind,
      front: String,
      back: String,
      notes: String,
      tags: List[String]
  )

  final case class Parsed(decks: List[List[String]], cards: List[ParsedCard], problems: List[Problem])

  final case class Summary(
      added: Int,
      updated: Int,
      unchanged: Int,
      missing: Int,
      deleted: Int,
      decksCreated: List[String],
      problems: List[Problem]
  ):
    def changes: Int = added + updated + deleted + decksCreated.size

  private val Heading    = """^(\*+)\s+(.*?)\s*$""".r
  private val TagsSuffix = """^(.*?)\s+(:(?:[\w@#%.-]+:)+)$""".r
  private val Todo       = """^(?:TODO|DONE|NEXT|WAITING|CANCELLED)\s+""".r
  private val Priority   = """^\[#[A-Z]\]\s+""".r
  private val Prop       = """^:([\w-]+):\s*(.*)$""".r
  private val Rule       = """^-{5,}\s*$""".r
  private val Special    = Set("deck", "drill", "reversed", "typein", "type", "basic", "cloze")

  // ---- parsing -----------------------------------------------------------------------------------

  private final case class RawNode(line: Int, level: Int, title: String, tags: List[String], body: List[String])

  def parse(text: String): Parsed =
    val lines = text.replace("\r\n", "\n").split("\n", -1).toList
    val nodes = scala.collection.mutable.ListBuffer.empty[RawNode]
    var cur: Option[RawNode] = None
    lines.zipWithIndex.foreach { case (raw, i) =>
      raw match
        case Heading(stars, rest) =>
          cur.foreach(n => nodes += n.copy(body = n.body.reverse))
          val (title0, tags) = rest match
            case TagsSuffix(t, tg) => (t, tg.split(":").toList.map(_.trim).filter(_.nonEmpty))
            case t                 => (t, Nil)
          val title = Priority.replaceFirstIn(Todo.replaceFirstIn(title0.trim, ""), "").trim
          cur = Some(RawNode(i + 1, stars.length, title, tags, Nil))
        case line => cur = cur.map(n => n.copy(body = line :: n.body))
    }
    cur.foreach(n => nodes += n.copy(body = n.body.reverse))

    val all      = nodes.toVector
    val problems = scala.collection.mutable.ListBuffer.empty[Problem]
    val decks    = scala.collection.mutable.LinkedHashSet.empty[List[String]]
    val cards    = scala.collection.mutable.ListBuffer.empty[ParsedCard]
    // stack of (level, title) for the decks enclosing the current heading
    var stack = List.empty[(Int, String)]

    all.indices.foreach { i =>
      val n           = all(i)
      stack = stack.dropWhile(_._1 >= n.level)
      val hasChildren = all.lift(i + 1).exists(_.level > n.level)
      val path        = stack.reverse.map(_._2)
      val isDeck      = hasChildren || n.tags.exists(_.equalsIgnoreCase("deck"))
      if isDeck then
        if n.title.isEmpty then problems += Problem(n.line, "A deck heading needs a name")
        else
          val p = path :+ n.title.replace("::", ":")
          decks += p
          stack = (n.level, n.title.replace("::", ":")) :: stack
          if bodyText(n.body)._1.trim.nonEmpty then problems += Problem(n.line, s"Text under deck '${n.title}' is ignored (decks have no back side)")
      else if path.isEmpty then problems += Problem(n.line, s"Card '${Markup.toPlain(n.title, 40)}' must be inside a deck heading")
      else
        val (body, props, notes) = bodyText(n.body)
        val (frontMore, back) = body.split("\n", -1).toList.indexWhere(l => Rule.matches(l)) match
          case -1 => ("", body)
          case k  =>
            val ls = body.split("\n", -1).toList
            (ls.take(k).mkString("\n").trim, ls.drop(k + 1).mkString("\n").trim)
        val front = if frontMore.isEmpty then n.title else s"${n.title}\n$frontMore"
        val lowerTags = n.tags.map(_.toLowerCase)
        val kind = props.get("KIND").map(_.trim.toLowerCase).orElse(lowerTags.find(Set("reversed", "typein", "type", "basic", "cloze"))) match
          case Some("reversed")          => CardKind.Reversed
          case Some("typein" | "type")   => CardKind.TypeIn
          case Some("cloze")             => CardKind.Cloze
          case Some("basic")             => CardKind.Basic
          case _ if Cloze.isValid(front) => CardKind.Cloze
          case _                         => CardKind.Basic
        val pc = ParsedCard(n.line, path, props.get("ID").map(_.trim).filter(_.nonEmpty), kind, front.trim, back, notes,
          n.tags.filterNot(t => Special.contains(t.toLowerCase)))
        VaultOps.validate(Card("", "", kind, pc.front, pc.back)) match
          case Nil  => cards += pc
          case errs => problems += Problem(n.line, s"'${Markup.toPlain(n.title, 40)}': ${errs.mkString("; ")}")
    }
    Parsed(decks.toList, cards.toList, problems.toList)

  /** Body text (common indentation removed), properties and the NOTES drawer of one heading. */
  private def bodyText(lines: List[String]): (String, Map[String, String], String) =
    var props  = Map.empty[String, String]
    var notes  = List.empty[String]
    var out    = List.empty[String]
    var drawer = Option.empty[String]
    lines.foreach { l =>
      val t = l.trim
      drawer match
        case Some(d) =>
          if t.equalsIgnoreCase(":END:") then drawer = None
          else if d == "PROPERTIES" then t match
            case Prop(k, v) => props += k.toUpperCase -> v
            case _          => ()
          else if d == "NOTES" then notes = l :: notes
        case None =>
          if t.matches("""^:[A-Za-z_-]+:$""") && !t.equalsIgnoreCase(":END:") then drawer = Some(t.stripPrefix(":").stripSuffix(":").toUpperCase)
          else if t.startsWith("#+") || t == "#" || t.startsWith("# ") then () // keywords and comments
          else out = l :: out
    }
    (dedent(out.reverse), props, dedent(notes.reverse))

  private def dedent(lines: List[String]): String =
    val content = lines.filter(_.trim.nonEmpty)
    val indent  = if content.isEmpty then 0 else content.map(_.takeWhile(c => c == ' ' || c == '\t').length).min
    lines.map(l => if l.trim.isEmpty then "" else l.drop(indent)).mkString("\n").trim

  // ---- rendering ---------------------------------------------------------------------------------

  /** The outline of the given decks (and their sub-decks); all decks when `deckIds` is empty. */
  def render(v: Vault, deckIds: Set[String]): String =
    val scope = scopeDecks(v, deckIds)
    val decks = v.decks.filter(d => scope.contains(d.id))
    val sb    = new StringBuilder
    sb ++= s"#+TITLE: ${v.name}\n"
    sb ++= "#+STARTUP: overview\n"
    sb ++= "# FlashVault outline: decks are headings with children, cards are leaf headings (title = front, text = back).\n"
    sb ++= "# Keep the :ID: lines to keep each card's review history. Lines starting with # are comments.\n\n"
    // a tree of path segments; only the decks in scope get their cards written
    val byPath = decks.map(d => d.path -> d).toMap
    val allPaths = decks.flatMap(d => d.path.indices.map(i => d.path.take(i + 1))).distinct
      .sortBy(_.map(_.toLowerCase).mkString("\u0000"))
    allPaths.foreach { path =>
      val level = path.size
      val deck  = byPath.get(path)
      val cards = deck.toList.flatMap(d => v.cards.filter(_.deckId == d.id)).sortBy(_.createdAt)
      val hasSubdecks = allPaths.exists(p => p.size > level && p.startsWith(path))
      val empty = cards.isEmpty && !hasSubdecks
      sb ++= s"${"*" * level} ${path.last}${if empty then "  :deck:" else ""}\n"
      cards.foreach(c => sb ++= renderCard(c, level + 1))
    }
    sb.toString

  def renderCard(c: Card, level: Int): String =
    val sb     = new StringBuilder
    val indent = " " * (level + 1)
    val (title, frontRest) = c.front.split("\n", 2) match
      case Array(t, rest) => (t.trim, rest.trim)
      case Array(t)       => (t.trim, "")
    val tags = c.tags.filter(_.matches("""[\w@#%.-]+"""))
    sb ++= s"${"*" * level} $title${if tags.nonEmpty then tags.mkString("  :", ":", ":") else ""}\n"
    sb ++= s"$indent:PROPERTIES:\n$indent:ID: ${c.id}\n"
    c.kind match
      case CardKind.Reversed => sb ++= s"$indent:KIND: reversed\n"
      case CardKind.TypeIn   => sb ++= s"$indent:KIND: typein\n"
      case _                 => ()
    sb ++= s"$indent:END:\n"
    if c.notes.trim.nonEmpty then
      sb ++= s"$indent:NOTES:\n"
      c.notes.trim.split("\n").foreach(l => sb ++= s"$indent$l\n")
      sb ++= s"$indent:END:\n"
    if frontRest.nonEmpty then
      frontRest.split("\n").foreach(l => sb ++= (if l.trim.isEmpty then "\n" else s"$indent$l\n"))
      sb ++= s"$indent-----\n"
    if c.back.trim.nonEmpty then c.back.trim.split("\n").foreach(l => sb ++= (if l.trim.isEmpty then "\n" else s"$indent$l\n"))
    sb.toString

  def scopeDecks(v: Vault, deckIds: Set[String]): Set[String] =
    if deckIds.isEmpty then v.decks.map(_.id).toSet else Study.scopeDecks(v, deckIds)

  // ---- applying ----------------------------------------------------------------------------------

  /**
   * Bring the vault in line with an edited outline. Cards with a known `:ID:` are updated in place
   * (their schedules are kept), others are added, missing decks are created. Cards of the decks in
   * scope that are absent from the outline are deleted only when `deleteMissing` is set.
   * Returns the new vault and what changed; call it with the result discarded to preview.
   */
  def applyTo(v: Vault, text: String, deckIds: Set[String], now: Long, deleteMissing: Boolean): (Vault, Summary) =
    val parsed  = parse(text)
    var vault   = v
    var created = List.empty[String]
    val palette = List("#5b6cff", "#f47230", "#00b894", "#f2a600", "#ee7fac", "#008a17", "#6a4ce2", "#ec4647")

    def deckFor(path: List[String]): String =
      val name = path.mkString("::")
      vault.decks.find(_.name.equalsIgnoreCase(name)).map(_.id).getOrElse {
        val (nv, d) = VaultOps.addDeck(vault, name, now, color = palette(vault.decks.size % palette.size))
        vault = nv
        created = created :+ name
        d.id
      }

    // a heading that only groups sub-decks (e.g. "Languages" above "Languages::Spanish") is not a deck of its own
    val withCards = parsed.cards.map(_.deckPath).toSet
    parsed.decks
      .filter(p => withCards.contains(p) || !parsed.decks.exists(q => q.size > p.size && q.startsWith(p)) || v.decks.exists(_.name.equalsIgnoreCase(p.mkString("::"))))
      .foreach(deckFor)
    var added, updated, unchanged = 0
    val seen = scala.collection.mutable.Set.empty[String]
    parsed.cards.foreach { pc =>
      val deckId   = deckFor(pc.deckPath)
      val existing = pc.id.filterNot(seen.contains).flatMap(vault.cardById.get)
      existing match
        case Some(c) =>
          seen += c.id
          val next = c.copy(deckId = deckId, kind = pc.kind, front = pc.front, back = pc.back, notes = pc.notes, tags = VaultOps.normalizeTags(pc.tags))
          if next.deckId == c.deckId && next.kind == c.kind && next.front == c.front && next.back == c.back && next.notes == c.notes && next.tags == c.tags then
            unchanged += 1
          else
            vault = VaultOps.updateCard(vault, next, now)
            updated += 1
        case None =>
          val id = Ids.next()
          seen += id
          vault = VaultOps.addCard(vault, Card(id, deckId, pc.kind, pc.front, pc.back, pc.notes, pc.tags), now)
          added += 1
    }
    val scope   = scopeDecks(v, deckIds)
    val missing = v.cards.filter(c => scope.contains(c.deckId) && !seen.contains(c.id)).map(_.id).toSet
    if deleteMissing && missing.nonEmpty then vault = VaultOps.deleteCards(vault, missing, now)
    val summary = Summary(added, updated, unchanged, missing.size, if deleteMissing then missing.size else 0, created, parsed.problems)
    (if summary.changes > 0 then VaultOps.log(vault, now, "outline.apply", s"+$added ~$updated -${summary.deleted}") else v, summary)
