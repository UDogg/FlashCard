package flashcards.core.ed

/**
 * The Org-mode part of the scratch editor: syntax spans for highlighting, folding, TODO keywords,
 * checkboxes with progress cookies, structure editing and tables. Works on plain text and line
 * indices so it can be tested without a browser.
 */
object Org:
  private val Heading   = """^(\*+)(\s+.*)?$""".r
  private val Todo      = """^(\*+\s+)(TODO|DONE|STRT|WAIT|HOLD|NEXT|KILL)\b""".r
  private val Item      = """^(\s*)([-+]|\d+[.)])\s+(\[[ Xx-]\]\s+)?""".r
  private val Checkbox  = """^(\s*(?:[-+]|\d+[.)])\s+)\[([ Xx-])\]""".r
  private val Cookie    = """\[(\d*)/(\d*)\]|\[(\d*)%\]""".r
  private val TagsEnd   = """\s+(:[\w@#%:]+:)\s*$""".r
  private val LinkRe    = """\[\[([^\]\n]+)\](?:\[([^\]\n]*)\])?\]|https?://[^\s\]>)"']+""".r
  private val Inline    = """(?<=^|[\s({'"])([*/=~+_])([^\s*/=~+_](?:[^\n]*?[^\s])?)\1(?=[\s.,;:!?'")}\]]|$)""".r
  private val Stamp     = """[<\[]\d{4}-\d{2}-\d{2}(?: [A-Za-z]{2,3})?(?: \d{1,2}:\d{2})?[>\]]""".r
  private val Priority  = """\[#[A-C]\]""".r

  val Keywords: List[String] = List("TODO", "DONE")

  def level(line: String): Int = line match
    case Heading(stars, _) => stars.length
    case _                 => 0

  // ---- highlighting -------------------------------------------------------------------------------

  /** A styled range of one line: [start, end) and a CSS class suffix. */
  final case class Span(start: Int, end: Int, cls: String)

  /** Spans for one line; `inBlock` is true between `#+begin_…` and `#+end_…`. */
  def spans(line: String, inBlock: Boolean): List[Span] =
    val lv = level(line)
    val lower = line.trim.toLowerCase
    if lower.startsWith("#+begin_") || lower.startsWith("#+end_") then List(Span(0, line.length, "block"))
    else if inBlock then List(Span(0, line.length, "src"))
    else if lv > 0 then
      val base = Span(0, line.length, s"h${((lv - 1) % 4) + 1}")
      val todo = Todo.findPrefixMatchOf(line).map(m => Span(m.start(2), m.end(2), if m.group(2) == "DONE" || m.group(2) == "KILL" then "done" else "todo")).toList
      val tags = TagsEnd.findFirstMatchIn(line).map(m => Span(m.start(1), m.end(1), "tag")).toList
      val prio = Priority.findAllMatchIn(line).map(m => Span(m.start, m.end, "prio")).toList
      val cook = Cookie.findAllMatchIn(line).map(m => Span(m.start, m.end, "cookie")).toList
      base :: Span(0, lv, "stars") :: (todo ++ tags ++ prio ++ cook ++ inline(line))
    else if line.startsWith("#+") then
      val colon = line.indexOf(':')
      if colon > 0 then List(Span(0, colon + 1, "kw"), Span(colon + 1, line.length, if lower.startsWith("#+title") then "title" else "kwval"))
      else List(Span(0, line.length, "kw"))
    else if line.startsWith("# ") || line == "#" then List(Span(0, line.length, "comment"))
    else if lower.matches("""\s*:[a-z_-]+:.*""") then List(Span(0, line.length, "meta"))
    else if line.trim.startsWith("|") then List(Span(0, line.length, "table"))
    else
      val item = Item.findPrefixMatchOf(line).toList.flatMap { m =>
        val bullet = Span(m.start(2), m.end(2), "bullet")
        val box = Option(m.group(3)).map { b =>
          val s = m.start(3)
          Span(s, s + 3, if b.contains("X") || b.contains("x") then "cbdone" else "cb")
        }
        bullet :: box.toList
      }
      item ++ inline(line) ++ Cookie.findAllMatchIn(line).map(m => Span(m.start, m.end, "cookie"))

  private def inline(line: String): List[Span] =
    val links = LinkRe.findAllMatchIn(line).map(m => Span(m.start, m.end, "link")).toList
    def inLink(i: Int) = links.exists(l => l.start <= i && i < l.end)
    val marks = Inline.findAllMatchIn(line).filterNot(m => inLink(m.start)).map { m =>
      val c = m.group(1) match
        case "*" => "bold"
        case "/" => "ital"
        case "=" => "verb"
        case "~" => "code"
        case "+" => "strike"
        case _   => "under"
      Span(m.start, m.end, c)
    }.toList
    val stamps = Stamp.findAllMatchIn(line).map(m => Span(m.start, m.end, "stamp")).toList
    marks ++ stamps ++ links

  /** Per-line block state, so `#+begin_src` … `#+end_src` is shown as code. */
  def blockFlags(lines: Vector[String]): Vector[Boolean] =
    var in = false
    lines.map { l =>
      val lower = l.trim.toLowerCase
      val r = in
      if lower.startsWith("#+begin_") then in = true
      else if lower.startsWith("#+end_") then in = false
      r
    }

  // ---- folding ------------------------------------------------------------------------------------

  /** Index of the first line after heading `i`'s subtree. */
  def subtreeEnd(lines: Vector[String], i: Int): Int =
    val lv = level(lines(i))
    if lv == 0 then i + 1
    else
      var j = i + 1
      while j < lines.length && { val l = level(lines(j)); l == 0 || l > lv } do j += 1
      j

  /** The heading whose section contains line `i` (itself if it is a heading). */
  def headingOf(lines: Vector[String], i: Int): Option[Int] =
    var j = math.min(i, lines.length - 1)
    while j >= 0 && level(lines(j)) == 0 do j -= 1
    if j >= 0 then Some(j) else None

  def childHeadings(lines: Vector[String], i: Int): List[Int] =
    val lv  = level(lines(i))
    val end = subtreeEnd(lines, i)
    var min = Int.MaxValue
    (i + 1 until end).foreach { j => val l = level(lines(j)); if l > lv && l < min then min = l }
    (i + 1 until end).filter(j => level(lines(j)) == min).toList

  /** Which lines are hidden by the folded headings. */
  def hidden(lines: Vector[String], folds: Set[Int]): Vector[Boolean] =
    val h = Array.fill(lines.length)(false)
    folds.toList.sorted.foreach { f =>
      if f < lines.length && !h(f) && level(lines(f)) > 0 then
        (f + 1 until subtreeEnd(lines, f)).foreach(h(_) = true)
    }
    h.toVector

  /** TAB on a heading: folded → children → subtree → folded. Returns the new folds and a message. */
  def cycle(lines: Vector[String], i: Int, folds: Set[Int]): (Set[Int], String) =
    val end = subtreeEnd(lines, i)
    if end == i + 1 then (folds, "EMPTY ENTRY")
    else
      val inner    = (i + 1 until end).filter(j => level(lines(j)) > 0).toSet
      val children = childHeadings(lines, i)
      if folds.contains(i) then
        if children.isEmpty then (folds - i, "SUBTREE")
        else ((folds - i) -- inner ++ children.filter(c => subtreeEnd(lines, c) > c + 1), "CHILDREN")
      else if inner.exists(folds.contains) then (folds -- inner, "SUBTREE")
      else (folds + i, "FOLDED")

  /** S-TAB: overview → contents → show all. `state` 0 overview, 1 contents, 2 all. */
  def globalCycle(lines: Vector[String], state: Int): (Set[Int], Int, String) =
    val heads = lines.indices.filter(j => level(lines(j)) > 0)
    (state + 1) % 3 match
      case 0 =>
        val top = if heads.isEmpty then 0 else heads.map(j => level(lines(j))).min
        (heads.filter(j => level(lines(j)) == top).toSet, 0, "OVERVIEW")
      case 1 =>
        (heads.filter(j => subtreeEnd(lines, j) > j + 1 && childHeadings(lines, j).isEmpty).toSet, 1, "CONTENTS")
      case _ => (Set.empty, 2, "SHOW ALL")

  // ---- editing --------------------------------------------------------------------------------------

  /** Replace line `i`. */
  def setLine(lines: Vector[String], i: Int, s: String): Vector[String] = lines.updated(i, s)

  /** Cycle the TODO keyword of heading `i`: none → TODO → DONE → none (`dir` -1 goes backwards). */
  def cycleTodo(line: String, dir: Int = 1): String =
    val lv = level(line)
    if lv == 0 then line
    else
      val rest = line.drop(lv).dropWhile(_ == ' ')
      val cur = Keywords.find(k => rest == k || rest.startsWith(k + " "))
      val states = "" :: Keywords
      val idx = cur.map(k => states.indexOf(k)).getOrElse(0)
      val next = states((idx + dir + states.length) % states.length)
      val body = cur.fold(rest)(k => rest.drop(k.length).dropWhile(_ == ' '))
      "*" * lv + " " + (if next.isEmpty then body else if body.isEmpty then next else s"$next $body")

  /** Cycle `[#A]`/`[#B]`/`[#C]` on a heading. */
  def cyclePriority(line: String, dir: Int): String =
    val lv = level(line)
    if lv == 0 then line
    else
      val states = List("", "A", "B", "C")
      val cur = Priority.findFirstIn(line).map(_.charAt(2).toString).getOrElse("")
      val next = states((states.indexOf(cur) - dir + states.length) % states.length)
      val stripped = Priority.replaceFirstIn(line, "").replaceAll("  +", " ")
      if next.isEmpty then stripped.stripTrailing()
      else
        val m = Todo.findPrefixMatchOf(stripped)
        val at = m.map(_.end).getOrElse(lv)
        val (a, b) = stripped.splitAt(at)
        (a.stripTrailing() + s" [#$next] " + b.dropWhile(_ == ' ')).stripTrailing()

  def isCheckbox(line: String): Boolean = Checkbox.findPrefixMatchOf(line).isDefined
  def isItem(line: String): Boolean = Item.findPrefixMatchOf(line).isDefined

  /** Toggle `[ ]` ↔ `[X]` on line `i`, then refresh the `[n/m]` / `[%]` cookie of its heading. */
  def toggleCheckbox(lines: Vector[String], i: Int): Option[Vector[String]] =
    Checkbox.findPrefixMatchOf(lines(i)).map { m =>
      val done = m.group(2).trim.nonEmpty && m.group(2) != "-"
      val updated = lines(i).substring(0, m.start(2)) + (if done then " " else "X") + lines(i).substring(m.end(2))
      updateCookies(lines.updated(i, updated), i)
    }

  /** Recount the checkboxes under the heading that owns line `i`. */
  def updateCookies(lines: Vector[String], i: Int): Vector[String] =
    headingOf(lines, i) match
      case None => lines
      case Some(h) =>
        val end   = subtreeEnd(lines, h)
        val first = (h + 1 until end).find(j => level(lines(j)) > 0).getOrElse(end)
        val boxes = (h + 1 until first).flatMap(j => Checkbox.findPrefixMatchOf(lines(j)).map(_.group(2)))
        val done  = boxes.count(b => b == "X" || b == "x")
        val line  = Cookie.replaceAllIn(lines(h), m =>
          if m.group(3) != null || (m.group(1) == null && m.group(2) == null) then
            java.util.regex.Matcher.quoteReplacement(s"[${if boxes.isEmpty then 0 else done * 100 / boxes.size}%]")
          else java.util.regex.Matcher.quoteReplacement(s"[$done/${boxes.size}]"))
        lines.updated(h, line)

  /** Promote (`delta` -1) or demote (+1) heading `i`, or its whole subtree. */
  def shiftLevel(lines: Vector[String], i: Int, delta: Int, subtree: Boolean): Option[Vector[String]] =
    val lv = level(lines(i))
    if lv == 0 then
      // list items indent instead
      if isItem(lines(i)) then
        val l = lines(i)
        Some(lines.updated(i, if delta > 0 then "  " + l else if l.startsWith("  ") then l.drop(2) else l))
      else None
    else if lv + delta < 1 then None
    else
      val range = if subtree then i until subtreeEnd(lines, i) else i to i
      if subtree && range.exists(j => level(lines(j)) > 0 && level(lines(j)) + delta < 1) then None
      else
        Some(range.foldLeft(lines) { (ls, j) =>
          val l = level(ls(j))
          if l == 0 then ls
          else ls.updated(j, if delta > 0 then "*" * delta + ls(j) else ls(j).drop(-delta))
        })

  /** Swap heading `i`'s subtree with its previous (`dir` -1) or next (+1) sibling. Returns new lines and the new heading index. */
  def moveSubtree(lines: Vector[String], i: Int, dir: Int): Option[(Vector[String], Int)] =
    val lv = level(lines(i))
    if lv == 0 then None
    else
      val end = subtreeEnd(lines, i)
      if dir > 0 then
        if end >= lines.length || level(lines(end)) != lv then None
        else
          val end2 = subtreeEnd(lines, end)
          val a = lines.slice(i, end)
          val b = lines.slice(end, end2)
          Some((lines.take(i) ++ b ++ a ++ lines.drop(end2), i + b.length))
      else
        var j = i - 1
        while j >= 0 && (level(lines(j)) == 0 || level(lines(j)) > lv) do j -= 1
        if j < 0 || level(lines(j)) != lv then None
        else
          val a = lines.slice(j, i)
          val b = lines.slice(i, end)
          Some((lines.take(j) ++ b ++ a ++ lines.drop(end), j))

  /** What M-RET inserts after line `i`: a list item, a heading of the same level, or nothing special. */
  def newEntryPrefix(lines: Vector[String], i: Int): String =
    val l = lines(i)
    Item.findPrefixMatchOf(l) match
      case Some(m) =>
        val bullet = m.group(2) match
          case b if b.head.isDigit => s"${b.init.toInt + 1}${b.last}"
          case b => b
        m.group(1) + bullet + " " + (if m.group(3) != null then "[ ] " else "")
      case None =>
        val lv = headingOf(lines, i).map(h => level(lines(h))).getOrElse(1)
        "*" * lv + " "

  /** The link under column `c` of a line: `[[target][desc]]`, `[[target]]` or a bare URL. */
  def linkAt(line: String, c: Int): Option[String] =
    LinkRe.findAllMatchIn(line).find(m => m.start <= c && c < m.end).map { m =>
      if m.group(1) != null then m.group(1) else m.matched
    }

  def timestamp(year: Int, month: Int, day: Int, weekday: String): String = f"<$year%04d-$month%02d-$day%02d $weekday>"

  // ---- tables ---------------------------------------------------------------------------------------

  def isTable(line: String): Boolean = line.trim.startsWith("|")

  /** Lines [a, b) of the table around line `i`. */
  def tableRange(lines: Vector[String], i: Int): (Int, Int) =
    var a = i
    while a > 0 && isTable(lines(a - 1)) do a -= 1
    var b = i + 1
    while b < lines.length && isTable(lines(b)) do b += 1
    (a, b)

  private def cells(line: String): Vector[String] =
    val t = line.trim.stripPrefix("|")
    val u = if t.endsWith("|") then t.dropRight(1) else t
    u.split("\\|", -1).toVector.map(_.trim)

  private def isRule(line: String): Boolean = line.trim.startsWith("|-")

  /** Align the table around line `i`. */
  def alignTable(lines: Vector[String], i: Int): Vector[String] =
    val (a, b) = tableRange(lines, i)
    val indent = lines(a).takeWhile(_ == ' ')
    val rows = (a until b).map(j => if isRule(lines(j)) then None else Some(cells(lines(j))))
    val n = rows.flatten.map(_.length).maxOption.getOrElse(1)
    val widths = (0 until n).map(k => rows.flatten.map(r => r.lift(k).getOrElse("").length).maxOption.getOrElse(0).max(1))
    val rendered = rows.map {
      case None => indent + "|" + widths.map(w => "-" * (w + 2)).mkString("+") + "|"
      case Some(r) =>
        indent + "|" + widths.indices.map { k =>
          val c = r.lift(k).getOrElse("")
          val numeric = c.nonEmpty && c.matches("""-?[\d.,%$€£]+""")
          " " + (if numeric then " " * (widths(k) - c.length) + c else c + " " * (widths(k) - c.length)) + " "
        }.mkString("|") + "|"
    }
    lines.take(a) ++ rendered ++ lines.drop(b)

  /** Column offsets where each cell's text starts on an aligned row. */
  def cellStarts(line: String): Vector[Int] =
    line.zipWithIndex.collect { case ('|', i) if i + 2 <= line.length => i + 2 }.toVector.filter(_ < line.length)
