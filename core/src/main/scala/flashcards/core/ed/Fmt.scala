package flashcards.core.ed

/**
 * Text helpers beyond words and lines: sentences, balanced expressions (sexps), pages, numbers,
 * rectangles, filling and reindenting. Positions are char offsets, as in [[Text]].
 */
object Fmt:

  // ---- sentences ----------------------------------------------------------------------------------

  private def blank(t: String, s: Int): Boolean = Text.lineText(t, s).trim.isEmpty
  private val closersAfterDot = Set(')', ']', '"', '\'', '}', '*', '_', '~', '=')

  /** Positions just after each sentence end (`.`, `!` or `?` then a blank) and each paragraph end. */
  def sentenceEnds(t: String): Vector[Int] =
    val out = Vector.newBuilder[Int]
    var i = 0
    while i < t.length do
      val c = t.charAt(i)
      if c == '.' || c == '!' || c == '?' then
        var j = i + 1
        while j < t.length && closersAfterDot(t.charAt(j)) do j += 1
        if j >= t.length || t.charAt(j).isWhitespace then out += j
        i = j
      else if c == '\n' && i > 0 && t.charAt(i - 1) != '\n' && (i + 1 >= t.length || blank(t, i + 1)) then
        out += i
        i += 1
      else i += 1
    out += t.length
    out.result().distinct

  /** Where sentences start: after a sentence end and its blanks, and at each paragraph start. */
  def sentenceStarts(t: String): Vector[Int] =
    val starts = sentenceEnds(t).map { e =>
      var j = e
      while j < t.length && t.charAt(j).isWhitespace do j += 1
      j
    }
    // empty lines are boundaries of their own
    val empties = Text.lines(t).indices.map(i => Text.lineOffset(t, i)).filter(s => blank(t, s) && Text.lineEnd(t, s) == s)
    (Vector(firstNonWhite(t, 0)) ++ starts ++ empties).filter(_ <= t.length).distinct.sorted

  private def firstNonWhite(t: String, p: Int): Int =
    var j = p
    while j < t.length && t.charAt(j).isWhitespace do j += 1
    j

  /** Emacs `M-e`. */
  def forwardSentence(t: String, p: Int): Int = sentenceEnds(t).find(_ > p).getOrElse(t.length)

  /** Emacs `M-a`, Vim `(`. */
  def backwardSentence(t: String, p: Int): Int = sentenceStarts(t).filter(_ < p).lastOption.getOrElse(0)

  /** Vim `)`. */
  def nextSentenceStart(t: String, p: Int): Int = sentenceStarts(t).find(_ > p).getOrElse(t.length)

  /** Vim `is` / `as`: [start, end) of the sentence around `p`. */
  def sentenceAt(t: String, p: Int, around: Boolean): (Int, Int) =
    val a = sentenceStarts(t).filter(_ <= p).lastOption.getOrElse(0)
    val next = sentenceStarts(t).find(_ > p).getOrElse(t.length)
    if around then (a, next)
    else
      var z = next
      while z > a && t.charAt(z - 1).isWhitespace do z -= 1
      (a, z)

  // ---- balanced expressions (C-M-f, C-M-b, C-M-k, C-M-t) ----------------------------------------

  private val opens  = Map('(' -> ')', '[' -> ']', '{' -> '}')
  private val closes = opens.map(_.swap)
  private def symbolChar(c: Char): Boolean = !c.isWhitespace && !opens.contains(c) && !closes.contains(c) && c != '"'

  def forwardSexp(t: String, p: Int): Option[Int] =
    val i = firstNonWhite(t, p)
    if i >= t.length then None
    else
      val c = t.charAt(i)
      if opens.contains(c) then Text.matchBracket(t, i).map(_ + 1)
      else if c == '"' then
        val j = t.indexOf('"', i + 1)
        if j < 0 then None else Some(j + 1)
      else if closes.contains(c) then None
      else
        var j = i
        while j < t.length && symbolChar(t.charAt(j)) do j += 1
        Some(j)

  def backwardSexp(t: String, p: Int): Option[Int] =
    var i = p
    while i > 0 && t.charAt(i - 1).isWhitespace do i -= 1
    if i <= 0 then None
    else
      val c = t.charAt(i - 1)
      if closes.contains(c) then Text.matchBracket(t, i - 1).filter(_ < i - 1).orElse(matchBack(t, i - 1))
      else if c == '"' then
        val j = t.lastIndexOf('"', i - 2)
        if j < 0 then None else Some(j)
      else if opens.contains(c) then None
      else
        var j = i
        while j > 0 && symbolChar(t.charAt(j - 1)) do j -= 1
        Some(j)

  private def matchBack(t: String, close: Int): Option[Int] =
    val c = t.charAt(close)
    val o = closes(c)
    var depth = 0
    var j = close
    while j >= 0 do
      val d = t.charAt(j)
      if d == c then depth += 1
      else if d == o then
        depth -= 1
        if depth == 0 then return Some(j)
      j -= 1
    None

  /** Vim `[(` and `])` (and the brace forms): the unmatched bracket before / after `p`. */
  def unmatched(t: String, p: Int, open: Char, close: Char, forward: Boolean): Option[Int] =
    var depth = 0
    if forward then
      var j = p + 1
      while j < t.length do
        val c = t.charAt(j)
        if c == open then depth += 1
        else if c == close then
          if depth == 0 then return Some(j)
          depth -= 1
        j += 1
      None
    else
      var j = p - 1
      while j >= 0 do
        val c = t.charAt(j)
        if c == close then depth += 1
        else if c == open then
          if depth == 0 then return Some(j)
          depth -= 1
        j -= 1
      None

  // ---- pages (C-x [ and C-x ]) --------------------------------------------------------------------

  def forwardPage(t: String, p: Int): Int =
    val i = t.indexOf('\f', p)
    if i < 0 then t.length else i + 1

  def backwardPage(t: String, p: Int): Int =
    val i = if p <= 1 then -1 else t.lastIndexOf('\f', p - 2)
    if i < 0 then 0 else i + 1

  // ---- numbers (Vim C-a / C-x) --------------------------------------------------------------------

  /** The first number at or after column `c` on `line`: (start, end, value). */
  def numberAt(line: String, c: Int): Option[(Int, Int, Long)] =
    var i = math.max(0, math.min(c, line.length))
    // back up to the start of a number the cursor sits on
    if i < line.length && line.charAt(i).isDigit then while i > 0 && line.charAt(i - 1).isDigit do i -= 1
    while i < line.length && !line.charAt(i).isDigit do i += 1
    if i >= line.length then None
    else
      var z = i
      while z < line.length && line.charAt(z).isDigit && z - i < 18 do z += 1
      val neg = i > 0 && line.charAt(i - 1) == '-' && (i < 2 || !line.charAt(i - 2).isLetterOrDigit)
      val a = if neg then i - 1 else i
      Some((a, z, line.substring(a, z).toLong))

  // ---- rectangles ---------------------------------------------------------------------------------

  /** Lines l1..l2 and columns [c1, c2) of the rectangle between two positions. */
  def rect(t: String, p: Int, q: Int): (Int, Int, Int, Int) =
    val (l1, l2) = (Text.lineIndex(t, math.min(p, q)), Text.lineIndex(t, math.max(p, q)))
    val (cp, cq) = (Text.col(t, p), Text.col(t, q))
    (l1, l2, math.min(cp, cq), math.max(cp, cq))

  /** Text of a rectangle, short lines padded with spaces. */
  def extractRect(t: String, l1: Int, l2: Int, c1: Int, c2: Int): Vector[String] =
    Text.lines(t).slice(l1, l2 + 1).map(l => l.padTo(c2, ' ').substring(c1, c2))

  /** Replace each line's [c1, c2) with `f(row index)`; short lines are padded only when something is inserted. */
  def mapRect(t: String, l1: Int, l2: Int, c1: Int, c2: Int)(f: Int => String): String =
    val ls = Text.lines(t)
    ls.zipWithIndex.map { (l, i) =>
      if i < l1 || i > l2 then l
      else
        val ins = f(i - l1)
        if l.length < c1 && ins.isEmpty then l
        else
          val padded = if l.length < c1 then l.padTo(c1, ' ') else l
          val tail = if padded.length > c2 then padded.substring(c2) else ""
          val res = padded.substring(0, c1) + ins + tail
          if tail.isEmpty then res.reverse.dropWhile(_ == ' ').reverse else res
    }.mkString("\n")

  /** Insert `rows` as a block at (line, col), padding and adding lines as needed. */
  def insertRect(t: String, line: Int, col: Int, rows: Vector[String]): String =
    val ls0 = Text.lines(t)
    val ls = if ls0.length < line + rows.length then ls0 ++ Vector.fill(line + rows.length - ls0.length)("") else ls0
    val width = rows.map(_.length).maxOption.getOrElse(0)
    rows.zipWithIndex.foldLeft(ls) { (acc, ri) =>
      val (row, i) = ri
      val l = acc(line + i)
      val padded = if l.length < col then l.padTo(col, ' ') else l
      val rest = padded.substring(col)
      acc.updated(line + i, padded.substring(0, col) + (if rest.nonEmpty then row.padTo(width, ' ') else row) + rest)
    }.mkString("\n")

  // ---- filling (M-q, gq) --------------------------------------------------------------------------

  private val Bullet = """^(\s*)([-+*]|\d+[.)])\s+(\[[ X-]\]\s+)?""".r

  /** Fill lines into paragraphs no wider than `width`, keeping list bullets, indentation and a fill prefix. */
  def fill(lines: Vector[String], width: Int, prefix: String = ""): Vector[String] =
    def para(group: Vector[String]): Vector[String] =
      if group.isEmpty then group
      else
        val first = group.head
        val (lead, cont) =
          if prefix.nonEmpty && group.forall(_.startsWith(prefix)) then (prefix, prefix)
          else
            Bullet.findPrefixMatchOf(first) match
              case Some(m) => (m.matched, " " * m.matched.length)
              case None    => val ind = first.takeWhile(_ == ' '); (ind, ind)
        val words = group.zipWithIndex.flatMap { (l, i) =>
          val body = if i == 0 then l.drop(lead.length) else if l.startsWith(cont) then l.drop(cont.length) else l.dropWhile(_ == ' ')
          body.split("\\s+").filter(_.nonEmpty)
        }
        val out = Vector.newBuilder[String]
        var cur = new StringBuilder(lead)
        var curHasWord = false
        words.foreach { w =>
          if curHasWord && cur.length + 1 + w.length > width then
            out += cur.toString
            cur = new StringBuilder(cont)
            curHasWord = false
          if curHasWord then cur.append(' ')
          cur.append(w)
          curHasWord = true
        }
        out += cur.toString
        out.result()
    // paragraphs end at blank lines, headings, tables, keywords and new list items
    val result = Vector.newBuilder[String]
    var group = Vector.empty[String]
    def flush(): Unit = { result ++= para(group); group = Vector.empty }
    lines.foreach { l =>
      val special = l.trim.isEmpty || Org.level(l) > 0 || Org.isTable(l) || l.trim.startsWith("#")
      if special then { flush(); result += l }
      else
        if group.nonEmpty && Bullet.findPrefixMatchOf(l).isDefined then flush()
        group :+= l
    }
    flush()
    result.result()

  // ---- reindenting (= and C-M-\) --------------------------------------------------------------------

  /** Indent lines `a..b` to match the lines around them; headings go to column 0, list nesting is kept. */
  def reindent(lines: Vector[String], a: Int, b: Int): Vector[String] =
    var ls = lines
    def indentOf(s: String) = s.takeWhile(_ == ' ').length
    def prevNonBlank(i: Int): Option[String] = (i - 1 to 0 by -1).map(ls(_)).find(_.trim.nonEmpty)
    (a to math.min(b, ls.length - 1)).foreach { i =>
      val l = ls(i)
      val body = l.dropWhile(c => c == ' ' || c == '\t')
      val nl =
        if body.isEmpty then ""
        else if Org.level(l) > 0 then body
        else
          prevNonBlank(i) match
            case None => body
            case Some(p) if Org.level(p) > 0 => body
            case Some(p) =>
              val pi = indentOf(p)
              val pBullet = Bullet.findPrefixMatchOf(p)
              if Bullet.findPrefixMatchOf(body).isDefined then
                // keep nesting, at most one level deeper than the item above, in steps of two
                val own = indentOf(l)
                val target = if pBullet.isDefined && own > pi then pi + 2 else if own >= pi then pi else (own / 2) * 2
                " " * target + body
              else if pBullet.isDefined then
                if indentOf(l) > 0 then " " * pBullet.get.matched.length + body else body
              else " " * pi + body
      ls = ls.updated(i, nl)
    }
    ls

  /** ROT13, for `g?`. */
  def rot13(s: String): String = s.map { c =>
    if c >= 'a' && c <= 'z' then ((c - 'a' + 13) % 26 + 'a').toChar
    else if c >= 'A' && c <= 'Z' then ((c - 'A' + 13) % 26 + 'A').toChar
    else c
  }
