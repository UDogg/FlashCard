package flashcards.core

/** `[[Target]]` / `[[Target|label]]` links between cards (and to decks), like a personal wiki. */
object Links:
  val WikiLink = """\[\[([^\[\]|]{1,200})(?:\|([^\[\]]{1,200}))?\]\]""".r

  def targets(text: String): List[String] = WikiLink.findAllMatchIn(text).map(_.group(1).trim).filter(_.nonEmpty).toList

  private def key(s: String) = Markup.toPlain(s, 500).toLowerCase.replaceAll("\\s+", " ").trim

  /** What `[[target]]` refers to: a card id (by id or front text), else a deck id (by name or last path segment). */
  def resolve(v: Vault): String => Option[String] =
    val byFront = v.cards.groupBy(c => key(c.front)).view.mapValues(_.head.id).toMap
    val byDeck  = v.decks.flatMap(d => List(d.name.toLowerCase -> d.id, d.path.lastOption.getOrElse(d.name).toLowerCase -> d.id)).toMap
    t =>
      v.cardById.get(t).map(_.id)
        .orElse(byFront.get(key(t)))
        .orElse(byDeck.get(t.trim.toLowerCase))

  /** Directed links card → card/deck, de-duplicated, without self links. */
  def all(v: Vault): List[(String, String)] =
    val res = resolve(v)
    v.cards.flatMap { c =>
      (targets(c.front) ++ targets(c.back) ++ targets(c.notes)).flatMap(res).filter(_ != c.id).distinct.map(c.id -> _)
    }

  /** Cards linking to `id`. */
  def backlinks(v: Vault, id: String): List[Card] =
    val from = all(v).collect { case (f, t) if t == id => f }.toSet
    v.cards.filter(c => from.contains(c.id))

enum MapNodeKind:
  case Root, Deck, Card, More

final case class MapNode(
    id: String,
    kind: MapNodeKind,
    label: String,
    color: String,
    depth: Int,
    side: Int,   // -1 left, 0 root, 1 right
    x: Double,
    y: Double,
    childCount: Int,        // children hidden because the node is collapsed (decks) or omitted (More)
    strength: Option[Double] // cards: current recall probability, None for new cards
)

final case class MapEdge(from: String, to: String, link: Boolean)

final case class MindMap(nodes: List[MapNode], edges: List[MapEdge]):
  lazy val byId: Map[String, MapNode] = nodes.map(n => n.id -> n).toMap
  def bounds: (Double, Double, Double, Double) =
    if nodes.isEmpty then (0, 0, 0, 0)
    else (nodes.map(_.x).min, nodes.map(_.y).min, nodes.map(_.x).max, nodes.map(_.y).max)

/**
 * A two-sided mind map of a vault: the root in the middle, decks branching to both sides
 * (balanced by size), sub-decks and cards as leaves, and `[[links]]` as extra cross edges.
 */
object MindMap:
  val RowHeight = 30.0
  val ColWidth  = 230.0
  val RootId    = "__root__"

  private final case class T(id: String, kind: MapNodeKind, label: String, color: String, strength: Option[Double], hidden: Int, children: List[T]):
    lazy val leaves: Int = if children.isEmpty then 1 else children.map(_.leaves).sum

  /**
   * @param rootDeck  map a single deck (with its sub-decks), or the whole vault when None
   * @param collapsed deck ids whose children are hidden
   * @param showCards include cards as leaves
   * @param maxCards  at most this many cards per deck; the rest become a "+N more" node
   */
  def build(v: Vault, rootDeck: Option[String], now: Long, collapsed: Set[String] = Set.empty, showCards: Boolean = true, maxCards: Int = 40): MindMap =
    val decks = v.decks.filterNot(_.archived)

    def strengthOf(c: Card): Option[Double] =
      val rs = c.variants.map(c.schedule).filter(_.state != CardState.New).map(s => Fsrs.currentRetrievability(s, now))
      Option.when(rs.nonEmpty)(rs.sum / rs.size)

    def cardsOf(d: Deck): List[T] =
      if !showCards then Nil
      else
        val cs   = v.cards.filter(c => c.deckId == d.id && !c.suspended).sortBy(_.createdAt)
        val shown = cs.take(maxCards).map(c => T(c.id, MapNodeKind.Card, Markup.toPlain(c.front, 48), d.color, strengthOf(c), 0, Nil))
        if cs.size > maxCards then shown :+ T(s"more:${d.id}", MapNodeKind.More, s"+${cs.size - maxCards} more", d.color, None, cs.size - maxCards, Nil)
        else shown

    // children of a deck path: decks whose path extends it by one segment (missing parents are synthesised)
    def deckTree(prefix: List[String], color: String): List[T] =
      val level = prefix.size + 1
      val names = decks.map(_.path).filter(p => p.size >= level && p.startsWith(prefix)).map(_.take(level)).distinct.sortBy(_.last.toLowerCase)
      names.map { path =>
        val deck  = decks.find(_.path == path)
        val id    = deck.map(_.id).getOrElse("path:" + path.mkString("::"))
        val col   = deck.map(_.color).getOrElse(color)
        val kids  = deckTree(path, col) ++ deck.toList.flatMap(cardsOf)
        val label = path.last
        if collapsed.contains(id) then T(id, MapNodeKind.Deck, label, col, None, countLeaves(kids), Nil)
        else T(id, MapNodeKind.Deck, label, col, None, 0, kids)
      }

    def countLeaves(ts: List[T]): Int = ts.map(t => if t.children.isEmpty then math.max(1, t.hidden) else countLeaves(t.children)).sum

    val tree = rootDeck.flatMap(id => decks.find(_.id == id)) match
      case Some(d) =>
        val kids = deckTree(d.path, d.color) ++ cardsOf(d)
        T(d.id, MapNodeKind.Root, d.path.lastOption.getOrElse(d.name), d.color, None, 0, if collapsed.contains(d.id) then Nil else kids)
      case None => T(RootId, MapNodeKind.Root, if v.name.trim.nonEmpty then v.name else "Vault", "#5b6cff", None, 0, deckTree(Nil, "#5b6cff"))

    // split the root's children over both sides, balancing leaf counts (largest first)
    val (right, left) = tree.children.sortBy(-_.leaves).foldLeft((List.empty[T], List.empty[T])) { case ((r, l), t) =>
      if r.map(_.leaves).sum <= l.map(_.leaves).sum then (r :+ t, l) else (r, l :+ t)
    }
    // keep alphabetical order within each side for readability
    def ordered(ts: List[T]) = tree.children.filter(ts.contains)

    val nodes = scala.collection.mutable.ListBuffer.empty[MapNode]
    val edges = scala.collection.mutable.ListBuffer.empty[MapEdge]

    def layoutSide(ts: List[T], side: Int): Unit =
      val total = ts.map(_.leaves).sum
      var cursor = -(total - 1) * RowHeight / 2
      def place(t: T, depth: Int, parent: String): Double =
        val y =
          if t.children.isEmpty then
            val y0 = cursor
            cursor += RowHeight
            y0
          else
            val ys = t.children.map(c => place(c, depth + 1, t.id))
            (ys.head + ys.last) / 2
        nodes += MapNode(t.id, t.kind, t.label, t.color, depth, side, side * depth * ColWidth, y, t.hidden, t.strength)
        edges += MapEdge(parent, t.id, link = false)
        y
      ts.foreach(t => place(t, 1, tree.id))

    layoutSide(ordered(right), 1)
    layoutSide(ordered(left), -1)
    nodes.prepend(MapNode(tree.id, MapNodeKind.Root, tree.label, tree.color, 0, 0, 0, 0, 0, None))

    val shown = nodes.map(_.id).toSet
    val links = Links.all(v).filter { case (a, b) => shown.contains(a) && shown.contains(b) }.distinct
    MindMap(nodes.toList, edges.toList ++ links.map { case (a, b) => MapEdge(a, b, link = true) })
