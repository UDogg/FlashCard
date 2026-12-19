package flashcards.core.ed

import Ed.*
import Layout.*

/**
 * Split windows, as in Emacs (`C-x 2`, `C-x 3`, `C-x 0`, `C-x 1`, `C-x o`) and Vim
 * (`C-w s`, `C-w v`, `C-w c`, `C-w o`, `C-w w`, `C-w h/j/k/l`). Each window shows a buffer with its
 * own cursor; the same note in two windows stays in step as you type.
 */
object Windows:

  def count(ed: Ed): Int = ed.wins.length

  private def idx(ed: Ed, id: Int): Int = ed.wins.indexWhere(_.id == id)

  /** Window ids in reading order (left to right, top to bottom). */
  def order(ed: Ed): Vector[Int] = ed.layout.leaves

  /** Select window number `i` (an index into `ed.wins`). */
  def select(ed0: Ed, i: Int): Ed =
    val ed = ed0.synced
    if i == ed.sel || i < 0 || i >= ed.wins.length then ed
    else
      val w = ed.wins(i)
      val vs = if ed.vs == VState.Visual || ed.vs == VState.VisualLine || ed.vs == VState.VisualBlock then VState.Normal else ed.vs
      ed.copy(sel = i, cur = w.buf, prevWin = ed.winId, vs = vs, pending = Nil)
        .withBuf(b => b.copy(point = math.min(w.point, b.text.length), mark = if ed.emacsKeys then b.mark else None))

  def selectId(ed: Ed, id: Int): Ed = select(ed, idx(ed, id))

  // ---- splitting and closing ----------------------------------------------------------------------

  private def replaceLeaf(l: Layout, id: Int, by: Layout): Layout = l match
    case Leaf(i) if i == id => by
    case Split(s, a, b, r)  => Split(s, replaceLeaf(a, id, by), replaceLeaf(b, id, by), r)
    case other              => other

  /**
   * Split the selected window. `side` puts the new window to the right (C-x 3, C-w v), otherwise
   * below (C-x 2, C-w s). Emacs keeps the cursor in the old window; Vim (`focusNew`) moves to the new one.
   */
  def split(ed0: Ed, side: Boolean, focusNew: Boolean): Ed =
    val ed = ed0.synced
    if ed.wins.length >= 8 then ed.msg("Window too small for splitting")
    else
      val id = ed.wins.map(_.id).max + 1
      val w = Win(id, ed.cur, ed.buf.point)
      val e = ed.copy(wins = ed.wins :+ w, layout = replaceLeaf(ed.layout, ed.winId, Split(side, Leaf(ed.winId), Leaf(id))))
      if focusNew then select(e, e.wins.length - 1) else e

  private def remove(l: Layout, id: Int): Option[Layout] = l match
    case Leaf(i) => if i == id then None else Some(l)
    case Split(s, a, b, r) =>
      (remove(a, id), remove(b, id)) match
        case (None, Some(x))    => Some(x)
        case (Some(x), None)    => Some(x)
        case (Some(x), Some(y)) => Some(Split(s, x, y, r))
        case (None, None)       => None

  /** The window that takes over the space when `id` closes. */
  private def heir(l: Layout, id: Int): Option[Int] = l match
    case Leaf(_) => None
    case Split(_, a, b, _) =>
      if a == Leaf(id) then Some(b.leaves.head)
      else if b == Leaf(id) then Some(a.leaves.last)
      else heir(a, id).orElse(heir(b, id))

  /** Close the selected window (C-x 0, C-w c). */
  def delete(ed0: Ed): Ed =
    val ed = ed0.synced
    if ed.wins.length == 1 then ed.msg("Attempt to delete the sole window")
    else
      val gone = ed.winId
      val next = heir(ed.layout, gone).getOrElse(order(ed).find(_ != gone).get)
      val layout = remove(ed.layout, gone).getOrElse(Leaf(next))
      val wins = ed.wins.filterNot(_.id == gone)
      val ni = wins.indexWhere(_.id == next)
      val w = wins(ni)
      ed.copy(wins = wins, layout = layout, sel = ni, cur = w.buf, prevWin = next)
        .withBuf(b => b.copy(point = math.min(w.point, b.text.length)))

  /** Close every other window (C-x 1, C-w o). */
  def only(ed0: Ed): Ed =
    val ed = ed0.synced
    if ed.wins.length == 1 then ed.msg("Only one window")
    else ed.copy(wins = Vector(ed.wins(ed.sel)), sel = 0, layout = Leaf(ed.winId))

  // ---- moving between windows ---------------------------------------------------------------------

  /** `n` windows on in reading order (C-x o, C-w w; negative goes back). */
  def other(ed: Ed, n: Int): Ed =
    val o = order(ed)
    if o.length == 1 then ed.msg("No other window")
    else
      val i = o.indexOf(ed.winId)
      selectId(ed, o(Math.floorMod(i + n, o.length)))

  def previous(ed: Ed): Ed = if ed.wins.exists(_.id == ed.prevWin) && ed.prevWin != ed.winId then selectId(ed, ed.prevWin) else ed.msg("No previous window")

  def first(ed: Ed): Ed = selectId(ed, order(ed).head)
  def last(ed: Ed): Ed  = selectId(ed, order(ed).last)

  /** Each window's rectangle (x, y, w, h) within the unit square. */
  def rects(l: Layout, x: Double = 0, y: Double = 0, w: Double = 1, h: Double = 1): Map[Int, (Double, Double, Double, Double)] = l match
    case Leaf(id) => Map(id -> (x, y, w, h))
    case Split(side, a, b, r) =>
      if side then rects(a, x, y, w * r, h) ++ rects(b, x + w * r, y, w * (1 - r), h)
      else rects(a, x, y, w, h * r) ++ rects(b, x, y + h * r, w, h * (1 - r))

  /** The nearest window in direction `d` (`h`, `j`, `k`, `l`), `n` times (C-w h/j/k/l, SPC w h/j/k/l). */
  def move(ed: Ed, d: String, n: Int = 1): Ed =
    val rs = rects(ed.layout)
    def step(from: Int): Option[Int] =
      val (x, y, w, h) = rs(from)
      val eps = 1e-6
      val cands = rs.toList.filter { (id, r) =>
        val (rx, ry, rw, rh) = r
        id != from && (d match
          case "h" => rx + rw <= x + eps && ry < y + h - eps && ry + rh > y + eps
          case "l" => rx >= x + w - eps && ry < y + h - eps && ry + rh > y + eps
          case "k" => ry + rh <= y + eps && rx < x + w - eps && rx + rw > x + eps
          case _   => ry >= y + h - eps && rx < x + w - eps && rx + rw > x + eps)
      }
      cands.sortBy { (_, r) =>
        val (rx, ry, rw, rh) = r
        d match
          case "h" => (x - (rx + rw), math.abs(ry - y))
          case "l" => (rx - (x + w), math.abs(ry - y))
          case "k" => (y - (ry + rh), math.abs(rx - x))
          case _   => (ry - (y + h), math.abs(rx - x))
      }.headOption.map(_._1)
    val target = (1 to math.max(1, n)).foldLeft(Option(ed.winId))((cur, _) => cur.flatMap(c => step(c).orElse(Some(c))))
    target.filter(_ != ed.winId).fold(ed.msg("No window in that direction"))(selectId(ed, _))

  // ---- sizes --------------------------------------------------------------------------------------

  /** Grow (positive) or shrink the selected window along an axis, as C-w + / C-w > / C-x ^ / C-x }. */
  def resize(ed: Ed, side: Boolean, delta: Double): Ed =
    // only the nearest enclosing split of the right direction changes
    def go(l: Layout): (Layout, Boolean, Boolean) = l match
      case Leaf(id) => (l, id == ed.winId, false)
      case Split(s, a, b, r) =>
        val (na, inA, hA) = go(a)
        val (nb, inB, hB) = go(b)
        if s == side && (inA || inB) && !hA && !hB then
          val nr = if inA then r + delta else r - delta
          (Split(s, na, nb, math.max(0.1, math.min(0.9, nr))), true, true)
        else (Split(s, na, nb, r), inA || inB, hA || hB)
    val (nl, _, _) = go(ed.layout)
    if nl == ed.layout then ed.msg("No window to resize against") else ed.copy(layout = nl)

  /** Make the selected window as large as possible along an axis (C-w _ and C-w |). */
  def maximize(ed: Ed, side: Boolean): Ed = resize(ed, side, 1.0)

  /** Even out window sizes (C-w =, C-x +). */
  def balance(ed: Ed): Ed =
    def count(l: Layout, side: Boolean): Int = l match
      case Leaf(_) => 1
      case Split(s, a, b, _) => if s == side then count(a, side) + count(b, side) else 1
    def go(l: Layout): Layout = l match
      case Leaf(_) => l
      case Split(s, a, b, _) =>
        val (ca, cb) = (count(a, s), count(b, s))
        Split(s, go(a), go(b), ca.toDouble / (ca + cb))
    ed.copy(layout = go(ed.layout))

  // ---- rearranging --------------------------------------------------------------------------------

  /** Swap this window's buffer with the next one's (C-w x). */
  def exchange(ed0: Ed): Ed =
    val ed = ed0.synced
    val o = order(ed)
    if o.length == 1 then ed
    else
      val other = o(Math.floorMod(o.indexOf(ed.winId) + 1, o.length))
      val (i, j) = (ed.sel, idx(ed, other))
      val (a, b) = (ed.wins(i), ed.wins(j))
      val e = ed.copy(wins = ed.wins.updated(i, a.copy(buf = b.buf, point = b.point)).updated(j, b.copy(buf = a.buf, point = a.point)))
      e.copy(cur = b.buf).withBuf(x => x.copy(point = math.min(b.point, x.text.length)))

  /** Rotate buffers through the windows (C-w r forward, C-w R backward); the cursor follows its buffer. */
  def rotate(ed0: Ed, forward: Boolean): Ed =
    val ed = ed0.synced
    val o = order(ed)
    if o.length == 1 then ed
    else
      val contents = o.map(id => ed.wins(idx(ed, id))).map(w => (w.buf, w.point))
      val shifted = if forward then contents.last +: contents.init else contents.tail :+ contents.head
      val wins = o.zip(shifted).foldLeft(ed.wins)((ws, x) => { val j = ws.indexWhere(_.id == x._1); ws.updated(j, ws(j).copy(buf = x._2._1, point = x._2._2)) })
      val pos = o.indexOf(ed.winId)
      val follow = o(Math.floorMod(pos + (if forward then 1 else -1), o.length))
      val e = ed.copy(wins = wins)
      val k = idx(e, follow)
      e.copy(sel = k, cur = e.wins(k).buf).withBuf(b => b.copy(point = math.min(e.wins(k).point, b.text.length)))

  /** Move the selected window to the far left/bottom/top/right, full height or width (C-w H/J/K/L). */
  def toEdge(ed0: Ed, d: String): Ed =
    val ed = ed0.synced
    if ed.wins.length == 1 then ed
    else
      val rest = remove(ed.layout, ed.winId).get
      val me = Leaf(ed.winId)
      val layout = d match
        case "H" => Split(true, me, rest, 0.4)
        case "L" => Split(true, rest, me, 0.6)
        case "K" => Split(false, me, rest, 0.4)
        case _   => Split(false, rest, me, 0.6)
      ed.copy(layout = layout)

  // ---- buffers in other windows -------------------------------------------------------------------

  /** The window `C-x 4 …` uses: the next one, after splitting if there is only one. */
  def otherWindow(ed: Ed): Ed =
    if ed.wins.length == 1 then split(ed, side = false, focusNew = true) else other(ed, 1)

  /** Run `f` in another window: `select` stays there (C-x 4 b), otherwise come back (C-x 4 C-o). */
  def inOther(ed: Ed, select: Boolean)(f: Ed => Ed): Ed =
    val home = ed.synced.winId
    val e = f(otherWindow(ed))
    if select then e else selectId(e, home)

  /** Scroll the next window (C-M-v). */
  def scrollOther(ed: Ed, pages: Int): Ed =
    val o = order(ed)
    if o.length == 1 then ed.msg("There is no other window")
    else ed.emit(Effect.Scroll(o(Math.floorMod(o.indexOf(ed.winId) + 1, o.length)), ScrollTo.Pages(pages)))

  /** Show a buffer in another window (help, apropos, shell output) without leaving this one. */
  def display(ed: Ed, b: Buf): Ed = inOther(ed, select = false)(e => addBuffer(e, b.copy(point = 0)).withBuf(_.copy(text = b.text, saved = b.saved, readOnly = b.readOnly)))
