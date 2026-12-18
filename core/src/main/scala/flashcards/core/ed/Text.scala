package flashcards.core.ed

/** Pure helpers over a buffer's text: lines, columns, words and brackets. Positions are char offsets. */
object Text:
  def lineStart(t: String, p: Int): Int = if p <= 0 then 0 else t.lastIndexOf('\n', p - 1) + 1
  def lineEnd(t: String, p: Int): Int =
    val i = t.indexOf('\n', math.max(0, p))
    if i < 0 then t.length else i
  def col(t: String, p: Int): Int = p - lineStart(t, p)
  def lineIndex(t: String, p: Int): Int =
    var n = 0
    var i = 0
    val e = math.min(p, t.length)
    while i < e do
      if t.charAt(i) == '\n' then n += 1
      i += 1
    n
  def lineCount(t: String): Int = lineIndex(t, t.length) + 1
  def lines(t: String): Vector[String] = t.split("\n", -1).toVector

  /** Offset of the start of line `idx` (clamped). */
  def lineOffset(t: String, idx: Int): Int =
    if idx <= 0 then 0
    else
      var n = 0
      var i = 0
      while i < t.length && n < idx do
        if t.charAt(i) == '\n' then n += 1
        i += 1
      if n < idx then lineStart(t, t.length) else i

  def lineText(t: String, p: Int): String = t.substring(lineStart(t, p), lineEnd(t, p))

  /** Position at column `c` of line `idx`, clamped to the line's end (minus one in Vim normal state). */
  def atCol(t: String, idx: Int, c: Int, normal: Boolean): Int =
    val s = lineOffset(t, idx)
    val e = lineEnd(t, s)
    val max = if normal && e > s then e - 1 else e
    math.min(s + c, max)

  def firstNonBlank(t: String, p: Int): Int =
    var i = lineStart(t, p)
    val e = lineEnd(t, p)
    while i < e && (t.charAt(i) == ' ' || t.charAt(i) == '\t') do i += 1
    i

  /** Clamp for Vim normal state: the cursor sits on a character, never on the newline of a non-empty line. */
  def clampNormal(t: String, p: Int): Int =
    val q = math.max(0, math.min(p, t.length))
    val s = lineStart(t, q)
    val e = lineEnd(t, q)
    if q >= e && e > s then e - 1 else q

  /** 0 blank, 1 word, 2 punctuation; with `big` every non-blank is a word. */
  def cls(c: Char, big: Boolean): Int =
    if c.isWhitespace then 0
    else if big || c.isLetterOrDigit || c == '_' then 1
    else 2
  private def at(t: String, i: Int, big: Boolean): Int = if i < 0 || i >= t.length then -1 else cls(t.charAt(i), big)

  /** Vim `w`. */
  def nextWordStart(t: String, p: Int, big: Boolean): Int =
    if p >= t.length then t.length
    else
      var i = p
      val c0 = at(t, i, big)
      if c0 != 0 then while i < t.length && at(t, i, big) == c0 && t.charAt(i) != '\n' do i += 1
      // skip blanks; an empty line counts as a word
      var crossed = false
      while i < t.length && at(t, i, big) == 0 && !(crossed && t.charAt(i) == '\n' && i > 0 && t.charAt(i - 1) == '\n') do
        if t.charAt(i) == '\n' then crossed = true
        i += 1
      math.min(i, t.length)

  /** Vim `e`. */
  def wordEnd(t: String, p: Int, big: Boolean): Int =
    var i = p + 1
    while i < t.length && at(t, i, big) == 0 do i += 1
    if i >= t.length then return math.max(0, t.length - 1)
    val c = at(t, i, big)
    while i + 1 < t.length && at(t, i + 1, big) == c do i += 1
    i

  /** Vim `b`. */
  def prevWordStart(t: String, p: Int, big: Boolean): Int =
    var i = p - 1
    while i > 0 && at(t, i, big) == 0 do i -= 1
    if i <= 0 then return 0
    val c = at(t, i, big)
    while i > 0 && at(t, i - 1, big) == c do i -= 1
    i

  /** Emacs `M-f`: to the end of the next word. */
  def forwardWord(t: String, p: Int): Int =
    var i = p
    while i < t.length && cls(t.charAt(i), false) != 1 do i += 1
    while i < t.length && cls(t.charAt(i), false) == 1 do i += 1
    i

  /** Emacs `M-b`: to the start of the previous word. */
  def backwardWord(t: String, p: Int): Int =
    var i = p
    while i > 0 && cls(t.charAt(i - 1), false) != 1 do i -= 1
    while i > 0 && cls(t.charAt(i - 1), false) == 1 do i -= 1
    i

  private def blankLine(t: String, s: Int): Boolean = lineText(t, s).trim.isEmpty

  /** Vim `}` / Emacs `M-}`. */
  def paragraphForward(t: String, p: Int): Int =
    var s = lineEnd(t, p) + 1
    while s <= t.length && s < t.length && blankLine(t, s) do s = lineEnd(t, s) + 1
    while s < t.length && !blankLine(t, s) do s = lineEnd(t, s) + 1
    math.min(s, t.length)

  /** Vim `{` / Emacs `M-{`. */
  def paragraphBackward(t: String, p: Int): Int =
    var s = lineStart(t, p)
    def prev(x: Int) = if x == 0 then -1 else lineStart(t, x - 1)
    var q = prev(s)
    while q >= 0 && blankLine(t, q) do { s = q; q = prev(s) }
    while q >= 0 && !blankLine(t, q) do { s = q; q = prev(s) }
    if q < 0 then 0 else q

  private val pairs = Map('(' -> ')', '[' -> ']', '{' -> '}')
  private val closers = pairs.map(_.swap)

  /** Vim `%`: the matching bracket of the first bracket at or after the cursor on this line. */
  def matchBracket(t: String, p: Int): Option[Int] =
    val e = lineEnd(t, p)
    var i = p
    while i < e && !pairs.contains(t.charAt(i)) && !closers.contains(t.charAt(i)) do i += 1
    if i >= e then None
    else
      val c = t.charAt(i)
      if pairs.contains(c) then
        val close = pairs(c)
        var depth = 0
        var j = i
        while j < t.length do
          val d = t.charAt(j)
          if d == c then depth += 1
          else if d == close then
            depth -= 1
            if depth == 0 then return Some(j)
          j += 1
        None
      else
        val open = closers(c)
        var depth = 0
        var j = i
        while j >= 0 do
          val d = t.charAt(j)
          if d == c then depth += 1
          else if d == open then
            depth -= 1
            if depth == 0 then return Some(j)
          j -= 1
        None

  /** The innermost `open…close` pair around `p`: (openIndex, closeIndex). */
  def enclosing(t: String, p: Int, open: Char, close: Char): Option[(Int, Int)] =
    var depth = 0
    var i = if p < t.length && t.charAt(p) == close then p - 1 else p
    var start = -1
    while i >= 0 && start < 0 do
      val c = t.charAt(i)
      if c == close && i != p then depth += 1
      else if c == open then
        if depth == 0 then start = i else depth -= 1
      i -= 1
    if start < 0 then None
    else
      var d = 0
      var j = start + 1
      while j < t.length do
        val c = t.charAt(j)
        if c == open then d += 1
        else if c == close then
          if d == 0 then return Some((start, j))
          d -= 1
        j += 1
      None

  /** Quotes on this line around `p`. */
  def quotes(t: String, p: Int, q: Char): Option[(Int, Int)] =
    val s = lineStart(t, p)
    val e = lineEnd(t, p)
    val idx = (s until e).filter(i => t.charAt(i) == q && (i == s || t.charAt(i - 1) != '\\')).toVector
    idx.sliding(2, 2).collectFirst { case Vector(a, b) if a <= p && p <= b => (a, b) }
      .orElse(idx.sliding(2, 2).collectFirst { case Vector(a, b) if a > p => (a, b) })

  /** Word under the cursor (for `*` and `#`). */
  def wordAt(t: String, p: Int): Option[(Int, Int)] =
    if p >= t.length || cls(t.charAt(p), false) != 1 then None
    else
      var a = p
      var b = p
      while a > 0 && cls(t.charAt(a - 1), false) == 1 do a -= 1
      while b < t.length && cls(t.charAt(b), false) == 1 do b += 1
      Some((a, b))
