package flashcards.core.ed

import Ed.*
import Keys.{openMini, prefixed, printable}

/** Vim's normal, visual, visual-block and replace states (evil, as set up in Doom Emacs). */
object Vim:

  private enum P:
    case Inc
    case Bad
    case Ok(n: Int)

  private val simpleMotions = Set(
    "h", "j", "k", "l", "w", "W", "b", "B", "e", "E", "0", "^", "$", "G", "{", "}", "(", ")", "%", "n", "N", ";", ",", "_", "+", "-",
    "H", "M", "L", "|", "C-h", "C-n", "C-j", "C-p", "C-m",
    "<left>", "<right>", "<up>", "<down>", "<home>", "<end>", "DEL", "C-d", "C-u", "C-f", "C-b", "*", "#", "<next>", "<prior>"
  )
  private val objects = Set("w", "W", "s", "\"", "'", "`", "(", ")", "b", "[", "]", "{", "}", "B", "<", ">", "p")
  private val gMotions = Set("g", "e", "E", "_", "j", "k", "0", "$", "m", "M", "o", "<down>", "<up>", "d", "D")
  private val bracketMotions = Set("[", "]", "(", "{", ")", "}")

  private def motionP(ks: List[String], op: Boolean): P = ks match
    case Nil                                                  => P.Inc
    case ("f" | "F" | "t" | "T") :: Nil                       => P.Inc
    case ("f" | "F" | "t" | "T") :: c :: _ if printable(c).isDefined => P.Ok(2)
    case ("`" | "'") :: Nil                                   => P.Inc
    case ("`" | "'") :: c :: _ if printable(c).isDefined      => P.Ok(2)
    case ("[" | "]") :: Nil                                   => P.Inc
    case ("[" | "]") :: c :: _ if bracketMotions(c)           => P.Ok(2)
    case "g" :: Nil                                           => P.Inc
    case "g" :: m :: _ if gMotions(m)                         => P.Ok(2)
    case ("i" | "a") :: Nil if op                             => P.Inc
    case ("i" | "a") :: o :: _ if op && objects(o)            => P.Ok(2)
    case m :: _ if simpleMotions(m)                           => P.Ok(1)
    case _                                                    => P.Bad

  private def splitCount(ks: List[String]): (Option[Int], List[String]) =
    val digits = ks.takeWhile(k => k.length == 1 && k.head.isDigit)
    val ds = if digits.headOption.contains("0") then Nil else digits
    (if ds.isEmpty then None else Some(ds.mkString.toInt.min(9999)), ks.drop(ds.length))

  private def mult(a: Option[Int], b: Option[Int]): Option[Int] = (a, b) match
    case (None, None) => None
    case (x, y)       => Some((x.getOrElse(1) * y.getOrElse(1)).min(9999))

  /** `[count]["x][count]rest`: `None` while the register name is missing. */
  private def parseRegister(seq: List[String]): Option[(Option[Char], Option[Int], List[String])] =
    val (c1, r1) = splitCount(seq)
    r1 match
      case List("\"") => None
      case "\"" :: c :: more =>
        val (c2, r2) = splitCount(more)
        Some((printable(c).map(_.head), mult(c1, c2), r2))
      case _ => Some((None, c1, r1))

  private enum MK:
    case Excl, Incl, Line

  private def roHelp(b: Buf): Boolean = b.readOnly && (b.source == Source.Help || b.source.isInstanceOf[Source.Menu])

  /** The window's first and last visible lines (from the host), or a guess. */
  private def view(ed: Ed): (Int, Int) =
    ed.views.getOrElse(ed.winId, {
      val n = Text.lineCount(ed.buf.text)
      val first = math.max(0, math.min(ed.buf.line - ed.pageLines / 2, n - ed.pageLines))
      (first, math.min(n - 1, first + ed.pageLines - 1))
    })

  private def markPos(ed: Ed, c: Char): Option[Int] =
    val b = ed.buf
    val q = c match
      case '`' | '\'' => b.marks.get('\'')
      case x if x.isUpper => ed.gmarks.get(x).filter(_._1 == b.name).map(_._2)
      case x => b.marks.get(x)
    q.map(x => math.max(0, math.min(x, b.text.length)))

  /** Org headings, or in code the lines that start a definition: what `[[`, `]]` and `]]` jump between. */
  private def headings(ed: Ed): Vector[Int] =
    val ls = ed.buf.lines
    if !ed.buf.isOrg then Coding.defLines(ed.buf)
    else ls.indices.filter(i => Org.level(ls(i)) > 0).toVector

  /** Where a motion lands, and how an operator treats the range. */
  private def motion(ed: Ed, ks0: List[String], count: Option[Int], op: Boolean): Option[(Int, MK)] =
    val b = ed.buf
    val t = b.text
    val p = b.point
    val n = count.getOrElse(1)
    def rep(f: Int => Int): Int = (1 to n).foldLeft(p)((q, _) => f(q))
    def lineTarget(e: Ed) = e.buf.point
    def lineOf(l: Int) = Text.firstNonBlank(t, Text.lineOffset(t, math.max(0, math.min(l, Text.lineCount(t) - 1))))
    val ks = ks0 match
      case List("C-h") => List("h")
      case List("C-n") | List("C-j") => List("j")
      case List("C-p") => List("k")
      case List("C-m") => List("+")
      case other => other
    ks match
      case List("h") | List("<left>") | List("DEL") => Some((math.max(Text.lineStart(t, p), p - n), MK.Excl))
      case List("l") | List("<right>") =>
        val e = Text.lineEnd(t, p)
        Some((math.min(if op then e else math.max(Text.lineStart(t, p), e - 1), p + n), MK.Excl))
      case List("j") | List("<down>") | List("g", "j") | List("g", "<down>") | List("+") =>
        val e = lineMove(ed, n)
        val q = if ks == List("+") then Text.firstNonBlank(t, lineTarget(e)) else lineTarget(e)
        Some((q, MK.Line))
      case List("k") | List("<up>") | List("g", "k") | List("g", "<up>") | List("-") =>
        val e = lineMove(ed, -n)
        val q = if ks == List("-") then Text.firstNonBlank(t, lineTarget(e)) else lineTarget(e)
        Some((q, MK.Line))
      case List("C-d") | List("<next>") | List("C-f") => Some((lineTarget(lineMove(ed, if ks.head == "C-d" then ed.pageLines / 2 else ed.pageLines)), MK.Line))
      case List("C-u") | List("<prior>") | List("C-b") => Some((lineTarget(lineMove(ed, -(if ks.head == "C-u" then ed.pageLines / 2 else ed.pageLines))), MK.Line))
      case List("H") => val (f, l) = view(ed); Some((lineOf(math.min(l, f + n - 1)), MK.Line))
      case List("L") => val (f, l) = view(ed); Some((lineOf(math.max(f, l - n + 1)), MK.Line))
      case List("M") => val (f, l) = view(ed); Some((lineOf(math.min(l, (f + math.min(l, Text.lineCount(t) - 1)) / 2)), MK.Line))
      case List(w @ ("w" | "W")) =>
        var q = rep(Text.nextWordStart(t, _, w == "W"))
        if op && Text.lineIndex(t, q) > Text.lineIndex(t, p) then q = math.max(p, Text.lineEnd(t, math.max(p, q - 1) min Text.lineEnd(t, p)))
        Some((q, MK.Excl))
      case List(w @ ("b" | "B")) => Some((rep(Text.prevWordStart(t, _, w == "B")), MK.Excl))
      case List(w @ ("e" | "E")) => Some((rep(Text.wordEnd(t, _, w == "E")), MK.Incl))
      case List("g", w @ ("e" | "E")) =>
        val q = rep { x =>
          var i = x
          val big = w == "E"
          if i < t.length && i >= 0 then
            val c = Text.cls(t.charAt(math.min(i, t.length - 1)), big)
            while i > 0 && c != 0 && Text.cls(t.charAt(i), big) == c do i -= 1
          while i > 0 && Text.cls(t.charAt(i), big) == 0 do i -= 1
          i
        }
        Some((q, MK.Incl))
      case List("0") | List("<home>") | List("g", "0") => Some((Text.lineStart(t, p), MK.Excl))
      case List("^") | List("_") => Some((Text.firstNonBlank(t, p), if ks.head == "_" then MK.Line else MK.Excl))
      case List("|") => Some((Text.lineStart(t, p) + math.min(n - 1, Text.lineEnd(t, p) - Text.lineStart(t, p)), MK.Excl))
      case List("$") | List("<end>") | List("g", "$") =>
        val e = if n > 1 then lineMove(ed, n - 1).buf.point else p
        val end = Text.lineEnd(t, e)
        Some((if op then math.max(Text.lineStart(t, e), end - 1) else end, MK.Incl))
      case List("g", "_") =>
        val s = Text.lineStart(t, p)
        var e = Text.lineEnd(t, p)
        while e > s && t.charAt(e - 1).isWhitespace do e -= 1
        Some((math.max(s, e - 1), MK.Incl))
      case List("g", "m") | List("g", "M") =>
        val s = Text.lineStart(t, p)
        val len = Text.lineEnd(t, p) - s
        val pct = if ks(1) == "M" && count.isDefined then n.min(100) else 50
        Some((s + len * pct / 100, MK.Excl))
      case List("g", "o") => Some((math.max(0, math.min(t.length, n - 1)), MK.Excl))
      case List("g", "g") => Some((lineOf(count.getOrElse(1) - 1), MK.Line))
      case List("G") => Some((lineOf(count.map(_ - 1).getOrElse(Text.lineCount(t) - 1)), MK.Line))
      case List("}") => Some((rep(Text.paragraphForward(t, _)), MK.Excl))
      case List("{") => Some((rep(Text.paragraphBackward(t, _)), MK.Excl))
      case List(")") => Some((rep(Fmt.nextSentenceStart(t, _)), MK.Excl))
      case List("(") => Some((rep(Fmt.backwardSentence(t, _)), MK.Excl))
      case List("[", "[") | List("]", "]") | List("[", "]") | List("]", "[") =>
        val hs = headings(ed)
        val l = b.line
        val last = Text.lineCount(t) - 1
        val target = ks match
          case List("[", "[") => hs.filter(_ < l).takeRight(n).headOption.getOrElse(0)
          case List("]", "]") => hs.filter(_ > l).drop(n - 1).headOption.getOrElse(last)
          case List("[", "]") => hs.filter(_ <= l).lastOption.map(_ - 1).filter(_ >= 0).getOrElse(0)
          case _              => hs.filter(_ > l).headOption.map(_ - 1).getOrElse(last)
        Some((if ks(1) == "[" && ks.head == "]" || ks == List("[", "]") then Text.lineEnd(t, Text.lineOffset(t, target)) else Text.lineOffset(t, target), MK.Excl))
      case List(d @ ("[" | "]"), c @ ("(" | "{" | ")" | "}")) =>
        val (o, cl) = if c == "(" || c == ")" then ('(', ')') else ('{', '}')
        (1 to n).foldLeft(Option(p))((q, _) => q.flatMap(x => Fmt.unmatched(t, x, o, cl, d == "]"))).map(q => (q, if d == "]" then MK.Incl else MK.Excl))
      case List("%") =>
        if count.isDefined then Some((lineOf((Text.lineCount(t) * n.min(100) + 99) / 100 - 1), MK.Line))
        else Text.matchBracket(t, p).map(q => (q, MK.Incl))
      case List(d @ ("n" | "N")) =>
        ed.search.flatMap { (pat, fwd) =>
          val forward = if d == "n" then fwd else !fwd
          (1 to n).foldLeft(Option(p))((q, _) => q.flatMap(x => Search.next(t, pat, x, forward).map(_._1)))
        }.map((_, MK.Excl))
      case List("*" | "#") | List("g", "*" | "#") =>
        val d = ks.last
        Text.wordAt(t, p).flatMap { (a, z) =>
          val w = wordPattern(t.substring(a, z), ks.length == 1)
          Search.next(t, w, if d == "*" then p else a, d == "*").map(r => (r._1, MK.Excl))
        }
      case List("g", d @ ("d" | "D")) =>
        Text.wordAt(t, p).flatMap { (a, z) =>
          val w = wordPattern(t.substring(a, z), true)
          val from = if d == "d" then Org.headingOf(b.lines, b.line).map(h => Text.lineOffset(t, h)).getOrElse(0) else 0
          Search.next(t, w, from - 1, true).map(r => (r._1, MK.Excl))
        }
      case List("`", c) => markPos(ed, printable(c).get.head).map(q => (q, MK.Excl))
      case List("'", c) => markPos(ed, printable(c).get.head).map(q => (Text.firstNonBlank(t, q), MK.Line))
      case List(f @ ("f" | "F" | "t" | "T"), c0) =>
        find(t, p, f, printable(c0).get.head, n).map(q => (q, if f == "f" || f == "t" then MK.Incl else MK.Excl))
      case List(r @ (";" | ",")) =>
        ed.lastFind.flatMap { (f, c) =>
          val ff = if r == ";" then f else f match
            case "f" => "F"
            case "F" => "f"
            case "t" => "T"
            case _   => "t"
          val start = if (ff == "t" && p + 1 < t.length && t.charAt(p + 1) == c) then p + 1 else if ff == "T" && p > 0 && t.charAt(p - 1) == c then p - 1 else p
          find(t, start, ff, c, n).map(q => (q, if ff == "f" || ff == "t" then MK.Incl else MK.Excl))
        }
      case _ => None

  private def wordPattern(w: String, bounds: Boolean): String =
    val q = java.util.regex.Pattern.quote(w)
    if bounds then "\\b" + q + "\\b" else q

  private def find(t: String, p: Int, f: String, c: Char, n: Int): Option[Int] =
    val s = Text.lineStart(t, p)
    val e = Text.lineEnd(t, p)
    var q = p
    var left = n
    var ok = true
    while left > 0 && ok do
      val i = if f == "f" || f == "t" then t.indexOf(c, q + 1) else t.lastIndexOf(c, q - 1)
      if i < s || i >= e || i < 0 then ok = false else { q = i; left -= 1 }
    if !ok then None
    else Some(f match
      case "t" => q - 1
      case "T" => q + 1
      case _   => q)

  /** Text object range [a, b) and whether it is linewise. */
  private def textObject(ed: Ed, ia: String, o: String): Option[(Int, Int, Boolean)] =
    val t = ed.buf.text
    val p = ed.buf.point
    val inner = ia == "i"
    o match
      case "w" | "W" =>
        if p >= t.length then None
        else
          val big = o == "W"
          val c = Text.cls(t.charAt(p), big)
          var a = p
          var z = p
          while a > 0 && Text.cls(t.charAt(a - 1), big) == c && t.charAt(a - 1) != '\n' do a -= 1
          while z < t.length && Text.cls(t.charAt(z), big) == c && t.charAt(z) != '\n' do z += 1
          if !inner then
            val z0 = z
            while z < t.length && t.charAt(z) == ' ' do z += 1
            if z == z0 then while a > 0 && t.charAt(a - 1) == ' ' do a -= 1
          Some((a, z, false))
      case "s" =>
        val (a, z) = Fmt.sentenceAt(t, p, !inner)
        Some((a, z, false))
      case "\"" | "'" | "`" =>
        Text.quotes(t, p, o.head).map((a, z) => if inner then (a + 1, z, false) else (a, z + 1, false))
      case "p" =>
        val s = Text.paragraphBackward(t, p) match
          case 0 => 0
          case x => x + 1
        val e = math.min(t.length, Text.paragraphForward(t, p))
        Some((s, e, true))
      case _ =>
        val (op, cl) = o match
          case "(" | ")" | "b" => ('(', ')')
          case "[" | "]"       => ('[', ']')
          case "<" | ">"       => ('<', '>')
          case _               => ('{', '}')
        Text.enclosing(t, p, op, cl).map((a, z) => if inner then (a + 1, z, false) else (a, z + 1, false))

  /** Range for operator + motion/object keys. */
  private def opRange(ed: Ed, mk: List[String], count: Option[Int], opKey: String): Option[(Int, Int, Boolean)] =
    val t = ed.buf.text
    val p = ed.buf.point
    mk match
      case List(ia @ ("i" | "a"), o) => textObject(ed, ia, o)
      case _ =>
        val keys = if opKey == "c" && (mk == List("w") || mk == List("W")) && p < t.length && !t.charAt(p).isWhitespace then List(if mk.head == "w" then "e" else "E") else mk
        motion(ed, keys, count, op = true).map { (q, kind) =>
          kind match
            case MK.Line =>
              val a = Text.lineStart(t, math.min(p, q))
              val z = Text.lineEnd(t, math.max(p, q))
              (a, math.min(t.length, z + 1), true)
            case MK.Incl => (math.min(p, q), math.min(t.length, math.max(p, q) + 1), false)
            case MK.Excl => (math.min(p, q), math.max(p, q), false)
        }

  private def linesRange(t: String, p: Int, n: Int): (Int, Int) =
    val a = Text.lineStart(t, p)
    var z = Text.lineEnd(t, p)
    (1 until n).foreach(_ => if z < t.length then z = Text.lineEnd(t, z + 1))
    (a, math.min(t.length, z + 1))

  private def lineSpan(t: String, a: Int, b: Int): (Int, Int) = (Text.lineIndex(t, a), Text.lineIndex(t, math.max(a, b - 1)))

  private def mapLines(ed: Ed, first: Int, last: Int, cursorLine: Int)(f: Vector[String] => Vector[String]): Ed =
    val ls = ed.buf.lines
    val mid = f(ls.slice(first, last + 1))
    val nl = ls.take(first) ++ mid ++ ls.drop(last + 1)
    val nt = nl.mkString("\n")
    edit(ed, _ => (nt, Text.firstNonBlank(nt, Text.lineOffset(nt, math.max(0, math.min(cursorLine, nl.length - 1))))))

  /** Apply an operator to [a, b). */
  private def applyOp(ed0: Ed, op: String, a: Int, b0: Int, linewise: Boolean): Ed =
    val ed = ed0.withBuf(_.copy(mark = None))
    val t = ed.buf.text
    val b = math.min(b0, t.length)
    val chunk = t.substring(a, b)
    val killText = if linewise && !chunk.endsWith("\n") then chunk + "\n" else chunk
    op match
      case "y" =>
        setKill(moveTo(ed, if linewise then math.min(ed.buf.point, a).max(a) else a), killText, linewise, yank = true)
          .msg(if linewise && killText.count(_ == '\n') > 2 then s"${killText.count(_ == '\n')} lines yanked" else "")
      case "d" =>
        // deleting the last lines also removes the newline before them
        val (x, y) = if linewise && b == t.length && !chunk.endsWith("\n") && a > 0 then (a - 1, b) else (a, b)
        val e = setKill(replace(ed, x, y, "", x), killText, linewise)
        if linewise then moveTo(e, Text.firstNonBlank(e.buf.text, math.min(x + (if x < a then 1 else 0), e.buf.text.length)))
        else e
      case "c" =>
        if linewise then
          val ind = t.substring(a, Text.firstNonBlank(t, a))
          val end = if chunk.endsWith("\n") then b - 1 else b
          setKill(replace(ed, a, end, ind, a + ind.length), killText, true).copy(vs = VState.Insert)
        else setKill(replace(ed, a, b, "", a), killText, false).copy(vs = VState.Insert)
      case ">" | "<" =>
        val (first, last) = lineSpan(t, a, b)
        val ls = Text.lines(t)
        val org = ed.buf.isOrg
        val sw = if org then 2 else ed.buf.lang.unit
        val anyHeading = org && (first to last).exists(i => Org.level(ls(i)) > 0)
        mapLines(ed, first, last, first)(_.map { l =>
          if anyHeading then
            if Org.level(l) > 0 then (if op == ">" then "*" + l else if Org.level(l) > 1 then l.drop(1) else l) else l
          else if l.isEmpty then l
          else if op == ">" then " " * sw + l
          else l.drop(math.min(sw, l.takeWhile(_ == ' ').length))
        })
      case "gc" =>
        val (first, last) = lineSpan(t, a, b)
        Coding.toggleComment(ed, first, last)
      case "=" =>
        val (first, last) = lineSpan(t, a, b)
        val nl = if ed.buf.lang.isCode then Code.reindent(Text.lines(t), first, last, ed.buf.lang) else Fmt.reindent(Text.lines(t), first, last)
        val nt = nl.mkString("\n")
        edit(ed, _ => (nt, Text.firstNonBlank(nt, Text.lineOffset(nt, first)))).msg(s"${last - first + 1} lines indented")
      case "q" | "w" =>
        val (first, last) = lineSpan(t, a, b)
        val col = Text.col(t, ed.buf.point)
        val line = ed.buf.line
        val filled = Fmt.fill(Text.lines(t).slice(first, last + 1), ed.fillColumn, ed.fillPrefix)
        val e = mapLines(ed, first, last, first + filled.length - 1)(_ => filled)
        if op == "w" then e.withBuf(x => x.copy(point = Text.atCol(x.text, math.min(line, Text.lineCount(x.text) - 1), col, true)))
        else e
      case "!" =>
        val (first, last) = lineSpan(t, a, b)
        openMini(ed, MiniKind.Ex, ":", if first == last then ".!" else s"${first + 1},${last + 1}!")
      case "~" | "u" | "U" | "?" =>
        val r = op match
          case "u" => chunk.toLowerCase
          case "U" => chunk.toUpperCase
          case "?" => Fmt.rot13(chunk)
          case _   => chunk.map(c => if c.isUpper then c.toLower else c.toUpper)
        replace(ed, a, b, r, a)
      case _ => ed

  /** Commands that change text, for `.` */
  private val changeStarts = Set("d", "c", "x", "X", "s", "S", "D", "C", "p", "P", "r", "R", "J", "~", ">", "<", "=", "!", "o", "O", "i", "a", "I", "A",
    "g~", "gu", "gU", "g?", "gq", "gw", "gc", "gJ", "gp", "gP", "gi", "gI", "g=", "g-", "g+", "C-a", "&", "M-h", "M-l", "M-H", "M-L", "M-k", "M-j", "M-RET", "RET")

  private val jumpMotions = Set("G", "%", "(", ")", "{", "}", "n", "N", "*", "#", "H", "M", "L", "`", "'")

  private def isJump(rest: List[String]): Boolean =
    jumpMotions(rest.head) || rest == List("g", "g") || rest == List("g", "o") || rest == List("g", "d") || rest == List("g", "D") ||
      rest.head == "[" || rest.head == "]" || rest == List("g", "*") || rest == List("g", "#")

  def normalKey(ed: Ed, k: String): Ed =
    val seq = ed.pending :+ k
    if seq == List("q") && ed.kmacro.exists(_._1.isDefined) then stopRecording(ed)
    else
      prefixed(ed, seq).getOrElse {
        parseRegister(seq) match
          case None => ed.copy(pending = seq)
          case Some((reg, count, rest)) =>
            if rest.isEmpty then ed.copy(pending = seq)
            else
              val ed1 = if reg.isDefined then ed.copy(reg = reg) else ed
              normalParse(ed1, rest, count, count.getOrElse(1)) match
                case None => ed.copy(pending = seq)
                case Some(Left(err)) => ed.copy(pending = Nil).msg(err)
                case Some(Right(e)) =>
                  val e2 = e.copy(pending = Nil)
                  if ed.replaying || rest == List(".") || rest == List("u") || rest == List("C-r") || rest.head == "@" || rest.head == "q" then e2
                  else
                    val key0 = if rest.head == "g" && rest.length > 1 then "g" + rest(1) else rest.head
                    val typing = e2.vs == VState.Insert || e2.vs == VState.Replace
                    val changed = changeStarts(key0) && (e2.buf.text != ed.buf.text || typing)
                    if !changed then e2
                    else if typing then e2.copy(recording = Some(seq))
                    else e2.copy(lastChange = seq)
      }

  private def enterInsert(ed: Ed, at: Int): Ed = snapshot(ed).copy(vs = VState.Insert).withBuf(_.copy(point = at, goal = None))

  private def openLine(ed: Ed, below: Boolean, n: Int = 1): Ed =
    val t = ed.buf.text
    val p = ed.buf.point
    val ind =
      if ed.buf.lang.isCode then
        // the indentation an empty line would get there
        val l = ed.buf.line + (if below then 1 else 0)
        val ls = ed.buf.lines
        " " * Code.indentFor(ls.patch(l, Vector(""), 0), l, ed.buf.lang)
      else t.substring(Text.lineStart(t, p), Text.firstNonBlank(t, p))
    val e0 = snapshot(ed)
    if below then
      val e = Text.lineEnd(t, p)
      replace(e0, e, e, "\n" + ind, e + 1 + ind.length, snapshot = false).copy(vs = VState.Insert)
    else
      val s = Text.lineStart(t, p)
      replace(e0, s, s, ind + "\n", s + ind.length, snapshot = false).copy(vs = VState.Insert)

  /** p / P / gp / gP, from the register named with `"x` or the newest kill. */
  private def put(ed: Ed, after: Boolean, n: Int, gp: Boolean = false): Ed =
    ed.reg match
      case Some('+' | '*') => ed.emit(Effect.PasteClipboard(after, n))
      case Some(r) => getReg(ed, r).fold(ed.msg(s"E353: Nothing in register $r"))(putKill(ed, _, after, n, gp))
      case None if ed.sysClip => ed.emit(Effect.PutClipboard((if gp then "g" else "") + (if after then "p" else "P"), n))
      case None => putKill(ed, ed.kill, after, n, gp)

  /** The rest of a `p`/`P`/`gp`/`gP` that waited for the system clipboard. */
  private[ed] def putFromKill(ed: Ed, key: String, n: Int): Ed =
    putKill(ed, ed.kill, after = key.endsWith("p"), n = math.max(1, n), gp = key.startsWith("g"))

  private def putKill(ed: Ed, k: Kill, after: Boolean, n: Int, gp: Boolean): Ed =
    if k.text.isEmpty then ed.msg("Nothing to paste")
    else
      val t = ed.buf.text
      val p = ed.buf.point
      if k.block then
        val rows = k.text.split("\n", -1).toVector
        val col = Text.col(t, p) + (if after && p < Text.lineEnd(t, p) then 1 else 0)
        val wide = rows.map(r => r * n)
        val nt = Fmt.insertRect(t, ed.buf.line, col, wide)
        edit(ed, _ => (nt, Text.lineOffset(nt, ed.buf.line) + col))
      else if k.linewise then
        val s = k.text * n
        val body = if s.endsWith("\n") then s else s + "\n"
        val (e, at) =
          if after then
            val le = Text.lineEnd(t, p)
            if le >= t.length then (replace(ed, le, le, "\n" + body.dropRight(1), le + 1), le + 1)
            else (replace(ed, le + 1, le + 1, body, le + 1), le + 1)
          else
            val st = Text.lineStart(t, p)
            (replace(ed, st, st, body, st), st)
        if gp then moveTo(e, math.min(e.buf.text.length, at + body.length)) else moveTo(e, Text.firstNonBlank(e.buf.text, at))
      else
        val s = k.text * n
        val at = if after && p < t.length && t.charAt(p) != '\n' then p + 1 else p
        replace(ed, at, at, s, if gp then at + s.length else at + s.length - 1)

  // ---- macros, marks, jumps ---------------------------------------------------------------------------

  private def startRecording(ed: Ed, c: String): Ed =
    printable(c).map(_.head).filter(ch => ch.isLetterOrDigit || ch == '"') match
      case None => ed.msg(s"Invalid register name: $c")
      case Some(_) if ed.kmacro.isDefined => ed.msg("Already recording")
      case Some(ch) =>
        val start = if ch.isUpper then ed.macros.getOrElse(ch.toLower, Vector.empty) else Vector.empty
        ed.copy(kmacro = Some((Some(ch.toLower), start))).msg(s"recording @${ch.toLower}")

  private def stopRecording(ed: Ed): Ed =
    ed.kmacro match
      case Some((Some(c), keys)) =>
        val ks = keys.dropRight(1)
        ed.copy(kmacro = None, pending = Nil, macros = ed.macros + (c -> ks), regs = ed.regs + (c -> Kill(Emacs.keysToText(ks)))).msg("")
      case _ => ed

  private def runMacro(ed: Ed, c: String, n: Int): Ed =
    c match
      case "@" => ed.lastAt.fold(ed.msg("E748: No previously used register"))(r => runMacro(ed, r.toString, n))
      case ":" =>
        if ed.lastEx.isEmpty then ed.msg("E30: No previous command line")
        else (1 to n).foldLeft(ed)((e, _) => Ex.run(e, e.lastEx))
      case _ =>
        printable(c).map(_.head.toLower) match
          case None => ed.msg(s"Invalid register name: $c")
          case Some(r) =>
            val fromMacro = ed.macros.get(r).filter(ks => ed.regs.get(r).forall(_.text == Emacs.keysToText(ks)))
            fromMacro.orElse(ed.regs.get(r).map(k => Emacs.textToKeys(k.text))).filter(_.nonEmpty) match
              case None => ed.msg(s"Register $r is empty")
              case Some(keys) => Emacs.execute(ed.copy(lastAt = Some(r), pending = Nil), keys, n)

  private def setMark(ed: Ed, c: String): Ed =
    printable(c).map(_.head) match
      case Some(ch) if ch.isLower || "'`[]<>".contains(ch) =>
        val key = if ch == '`' then '\'' else ch
        ed.withBuf(b => b.copy(marks = b.marks + (key -> b.point)))
      case Some(ch) if ch.isUpper => ed.copy(gmarks = ed.gmarks + (ch -> (ed.buf.name, ed.buf.point)))
      case _ => ed.msg("E191: Argument must be a letter or forward/backward quote")

  private def jumpBack(ed0: Ed, n: Int): Ed =
    val ed = if ed0.jumpIdx >= ed0.jumps.length then pushJump(ed0).pipe(e => e.copy(jumpIdx = e.jumps.length - 1)) else ed0
    val target = ed.jumpIdx - n
    if target < 0 || ed.jumps.isEmpty then ed0.msg("At the start of the jump list")
    else
      val (name, q) = ed.jumps(target)
      goPos(ed, name, q).copy(jumpIdx = target)

  private def jumpForward(ed: Ed, n: Int): Ed =
    val target = ed.jumpIdx + n
    if ed.jumpIdx >= ed.jumps.length - 1 || target >= ed.jumps.length then ed.msg("At the end of the jump list")
    else
      val (name, q) = ed.jumps(target)
      goPos(ed, name, q).copy(jumpIdx = target)

  private def changeJump(ed: Ed, n: Int): Ed =
    val b = ed.buf
    if b.changes.isEmpty then ed.msg("E664: Change list is empty")
    else
      val target = b.changeIdx + n
      if target < 0 then ed.msg("E662: At start of changelist")
      else if target >= b.changes.length then ed.msg("E663: At end of changelist")
      else moveTo(ed.withBuf(_.copy(changeIdx = target)), b.changes(target))

  // ---- small commands -----------------------------------------------------------------------------------

  private def increment(ed: Ed, delta: Long): Ed =
    val t = ed.buf.text
    val p = ed.buf.point
    val s = Text.lineStart(t, p)
    Fmt.numberAt(Text.lineText(t, p), p - s) match
      case None => ed
      case Some((a, z, v)) =>
        val nv = (v + delta).toString
        replace(ed, s + a, s + z, nv, s + a + nv.length - 1)

  private def fileInfo(ed: Ed): Ed =
    val b = ed.buf
    val n = Text.lineCount(b.text)
    ed.msg(s"\"${b.name}\"${if b.modified then " [Modified]" else ""}${if b.readOnly then " [readonly]" else ""} $n line${if n == 1 then "" else "s"} --${(b.line + 1) * 100 / n}%--")

  private def wordCount(ed: Ed): Ed =
    val b = ed.buf
    def words(s: String) = s.split("\\s+").count(_.nonEmpty)
    val col = Text.col(b.text, b.point) + 1
    val cols = Text.lineEnd(b.text, b.point) - Text.lineStart(b.text, b.point)
    ed.msg(s"Col $col of $cols; Line ${b.line + 1} of ${Text.lineCount(b.text)}; Word ${words(b.text.substring(0, math.min(b.text.length, b.point + 1)))} of ${words(b.text)}; Char ${b.point + 1} of ${b.text.length}")

  private def charInfo(ed: Ed, utf8: Boolean): Ed =
    val b = ed.buf
    if b.point >= b.text.length then ed.msg("NUL")
    else
      val cp = b.text.codePointAt(b.point)
      val s = new String(Character.toChars(cp))
      if utf8 then ed.msg(s.getBytes("UTF-8").map(x => f"${x & 0xff}%02x").mkString(" "))
      else ed.msg(f"<$s> $cp, Hex $cp%02x, Oct ${Integer.toOctalString(cp)}")

  private def lineUndo(ed: Ed): Ed =
    val b = ed.buf
    val ls = b.lines
    b.lineUndo match
      case Some((l, old)) if l < ls.length =>
        val now = ls(l)
        val nl = ls.updated(l, old)
        val nt = nl.mkString("\n")
        edit(ed, _ => (nt, Text.lineOffset(nt, l) + math.min(Text.col(b.text, b.point), old.length))).withBuf(_.copy(lineUndo = Some((l, now))))
      case _ => ed.msg("Nothing to undo on this line")

  private def repeatSub(ed: Ed, all: Boolean): Ed =
    ed.lastSub match
      case None => ed.msg("E35: No previous regular expression")
      case Some((pat, rep, flags)) =>
        val d = '\u0002'
        Ex.run(ed, if all then s"%s$d$pat$d$rep$d$flags" else s"s$d$pat$d$rep$d")

  private def lookup(ed: Ed): Ed =
    Text.wordAt(ed.buf.text, ed.buf.point) match
      case None => ed.msg("E349: No identifier under cursor")
      case Some((a, z)) =>
        val w = ed.buf.text.substring(a, z)
        val lw = w.toLowerCase
        val sources = ed.catalog.notes.map(n => (noteName(n), n.body)).filterNot(_._1 == ed.buf.name) :+ (ed.buf.name, ed.buf.text)
        val hits = sources.flatMap((name, body) => body.linesIterator.zipWithIndex.filter(_._1.toLowerCase.contains(lw)).map((l, i) => s"- [[$name]] line ${i + 1}: ${l.trim.take(80)}"))
        if hits.isEmpty then ed.msg(s"No note mentions \"$w\"")
        else Emacs.showList(ed, "*Lookup*", (s"#+TITLE: \"$w\" in your notes\n# RET on a link opens the note. q closes." :: hits.take(200)).mkString("\n"))

  private def gotoFile(ed: Ed): Ed =
    val t = ed.buf.text
    val p = ed.buf.point
    var a = p
    var z = p
    while a > 0 && !t.charAt(a - 1).isWhitespace do a -= 1
    while z < t.length && !t.charAt(z).isWhitespace do z += 1
    val raw = t.substring(a, z).replaceAll("^[\\[(<\"']+|[\\])>\"',.;:!?]+$", "").stripPrefix("file:").stripPrefix("note:")
    val known = ed.catalog.notes.find(n => n.title.equalsIgnoreCase(raw.stripSuffix(".org")) || noteName(n) == raw)
    known.fold(ed.msg(s"E447: Can't find note \"$raw\""))(n => openByName(pushJump(ed), noteName(n)))

  private def foldSubtree(ed: Ed, open: Boolean): Ed =
    val b = ed.buf
    val ls = b.lines
    Org.headingOf(ls, b.line).fold(ed) { h =>
      val end = Org.subtreeEnd(ls, h)
      val inside = (h until end).filter(i => Org.level(ls(i)) > 0).toSet
      if open then ed.withBuf(_.copy(folds = b.folds -- inside))
      else ed.withBuf(x => x.copy(folds = b.folds ++ inside, point = Text.lineOffset(x.text, h)))
    }

  private def foldLevel(ed: Ed, delta: Int): Ed =
    val b = ed.buf
    val ls = b.lines
    val maxLevel = ls.map(Org.level).maxOption.getOrElse(0)
    val from = if b.folds.isEmpty then maxLevel else b.foldLevel
    val l = math.max(0, math.min(maxLevel, from + delta))
    val folds = ls.indices.filter(i => Org.level(ls(i)) == l + 1).toSet
    ed.withBuf(_.copy(foldLevel = l, folds = folds)).pipe(reveal).msg(s"foldlevel=$l")

  private def blankLines(ed: Ed, below: Boolean, n: Int): Ed =
    val t = ed.buf.text
    val p = ed.buf.point
    val nl = "\n" * n
    if below then
      val e = Text.lineEnd(t, p)
      replace(ed, e, e, nl, p)
    else
      val s = Text.lineStart(t, p)
      replace(ed, s, s, nl, p + n)

  private def scroll(ed: Ed, to: ScrollTo, fnb: Boolean = false): Ed =
    val e = ed.emit(Effect.Scroll(ed.winId, to))
    if fnb then moveTo(e, Text.firstNonBlank(e.buf.text, e.buf.point)) else e

  private def searchWord(ed: Ed, forward: Boolean, bounds: Boolean): Ed =
    Text.wordAt(ed.buf.text, ed.buf.point).fold(ed)((a, z) => ed.copy(search = Some((wordPattern(ed.buf.text.substring(a, z), bounds), forward)), highlight = true))

  /** `None` → need more keys; `Left` → error message. */
  private def normalParse(ed: Ed, rest: List[String], count: Option[Int], n: Int): Option[Either[String, Ed]] =
    val b = ed.buf
    val t = b.text
    val p = b.point
    val opKey: Option[(String, Int)] = rest match
      case ("d" | "c" | "y" | ">" | "<" | "=" | "!") :: _          => Some((rest.head, 1))
      case "g" :: "c" :: _                                          => Some(("gc", 2))
      case "g" :: ("~" | "u" | "U" | "?" | "q" | "w") :: _          => Some((rest(1), 2))
      case _                                                        => None
    opKey match
      case Some((op, len)) =>
        val after = rest.drop(len)
        val (c2, mk) = splitCount(after)
        val total = mult(count, c2)
        val lineKey = if len == 2 then List(rest(1)) else List(op)
        // gc is an operator too: gcc this line, gcap a paragraph, 3gcj four lines
        if mk.isEmpty then None
        else if mk == lineKey || (len == 2 && mk == List("g", rest(1))) then
          val (a, z) = linesRange(t, p, total.getOrElse(1))
          Some(Right(applyOp(ed, op, a, z, true)))
        else
          motionP(mk, op = true) match
            case P.Inc => None
            case P.Bad => Some(Left(s"${rest.mkString(" ")} is undefined"))
            case P.Ok(_) =>
              val ed1 = mk match
                case List(f @ ("f" | "F" | "t" | "T"), c) => ed.copy(lastFind = Some((f, printable(c).get.head)))
                case _ => ed
              opRange(ed1, mk, total, op) match
                case Some((a, z, lw)) => Some(Right(applyOp(ed1, op, a, z, lw)))
                case None             => Some(Right(ed1))
      case None =>
        def ok(e: Ed) = Some(Right(e))
        rest match
          // keys that wait for another key
          case List("r") | List("z") | List("Z") | List("[") | List("]") | List("g") | List("m") | List("@") | List("C-w") => None
          case List("q") if roHelp(b) => ok(Emacs.quitWindow(ed))
          case List("q") => None
          case List("C-w", x) => ok(Keys.windowCmd(ed, x, count))
          case List("q", c) => ok(startRecording(ed, c))
          case List("@", c) => ok(runMacro(ed, c, n))
          case List("m", c) => ok(setMark(ed, c))
          case List(("`" | "'"), c) if printable(c).exists(_.head.isUpper) && ed.gmarks.get(printable(c).get.head).exists(_._1 != b.name) =>
            val (name, q) = ed.gmarks(printable(c).get.head)
            ok(goPos(pushJump(ed), name, q).pipe(e => if rest.head == "'" then moveTo(e, Text.firstNonBlank(e.buf.text, e.buf.point)) else e))
          case List("r", c) =>
            printable(c).orElse(if c == "RET" then Some("\n") else None) match
              case Some(ch) if p + n <= Text.lineEnd(t, p) =>
                if ch == "\n" then ok(replace(ed, p, p + n, "\n", p + 1)) else ok(replace(ed, p, p + n, ch * n, p + n - 1))
              case _ => ok(ed)
          // folding and scrolling
          case List("z", "a") => ok(Ed.orgCycle(ed, false))
          case List("z", "A") =>
            Org.headingOf(b.lines, b.line).fold(ok(ed))(h => ok(foldSubtree(ed, open = b.folds.contains(h))))
          case List("z", "c") =>
            Org.headingOf(b.lines, b.line).fold(ok(ed))(h => ok(ed.withBuf(x => x.copy(folds = x.folds + h, point = Text.lineOffset(t, h)))))
          case List("z", "C") => ok(foldSubtree(ed, open = false))
          case List("z", "o") =>
            Org.headingOf(b.lines, b.line).fold(ok(ed))(h => ok(ed.withBuf(x => x.copy(folds = x.folds - h))))
          case List("z", "O") => ok(foldSubtree(ed, open = true))
          case List("z", "v") | List("z", "x") => ok(reveal(ed))
          case List("z", "R") | List("z", "n") => ok(ed.withBuf(_.copy(folds = Set.empty, global = 2)).msg("SHOW ALL"))
          case List("z", "M") => ok(ed.withBuf(_.copy(global = 2)).pipe(Ed.orgGlobalCycle))
          case List("z", "r") => ok(foldLevel(ed, n))
          case List("z", "m") => ok(foldLevel(ed, -n))
          case List("z", "j") =>
            headings(ed).find(_ > b.line).fold(ok(ed))(h => ok(moveTo(ed, Text.lineOffset(t, h))))
          case List("z", "k") =>
            headings(ed).filter(_ < b.line).lastOption.fold(ok(ed))(h => ok(moveTo(ed, Text.lineOffset(t, h))))
          case List("z", "t") => ok(scroll(ed, ScrollTo.Top))
          case List("z", "z") => ok(scroll(ed, ScrollTo.Center))
          case List("z", "b") => ok(scroll(ed, ScrollTo.Bottom))
          case List("z", "RET") => ok(scroll(ed, ScrollTo.Top, fnb = true))
          case List("z", ".") => ok(scroll(ed, ScrollTo.Center, fnb = true))
          case List("z", "-") => ok(scroll(ed, ScrollTo.Bottom, fnb = true))
          case List("z", "h") | List("z", "<left>") => ok(scroll(ed, ScrollTo.Cols(-n)))
          case List("z", "l") | List("z", "<right>") => ok(scroll(ed, ScrollTo.Cols(n)))
          case List("z", "H") => ok(scroll(ed, ScrollTo.Cols(-40)))
          case List("z", "L") => ok(scroll(ed, ScrollTo.Cols(40)))
          case List("z", "s") => ok(scroll(ed, ScrollTo.ColStart))
          case List("z", "e") => ok(scroll(ed, ScrollTo.ColEnd))
          case List("z", _) => Some(Left(s"z${rest(1)} is undefined (Org headings are the folds here)"))
          case List("C-e") => ok(ed.emit(Effect.Scroll(ed.winId, ScrollTo.Lines(n))))
          case List("C-y") => ok(ed.emit(Effect.Scroll(ed.winId, ScrollTo.Lines(-n))))
          // leaving
          case List("Z", "Z") => ok(Keys.quit(ed, save = true))
          case List("Z", "Q") => ok(Keys.quit(ed, save = false))
          case List("Q") | List("g", "Q") =>
            ok(openMini(ed.copy(exMode = true), MiniKind.Ex, ":").msg("Entering Ex mode. Type \"visual\" to go to Normal mode."))
          // brackets
          case List("]", "b") => ok(cycleBuffer(ed, 1))
          case List("[", "b") => ok(cycleBuffer(ed, -1))
          case List("[", "SPC") => ok(blankLines(ed, below = false, n))
          case List("]", "SPC") => ok(blankLines(ed, below = true, n))
          // g commands
          case List("g", "t") => ok(cycleBuffer(ed, 1))
          case List("g", "T") => ok(cycleBuffer(ed, -1))
          case List("g", "x") => ok(openLink(ed))
          case List("g", "f") => ok(gotoFile(ed))
          case List("g", "J") => ok(join(ed, math.max(2, n), spaces = false))
          case List("g", "v") =>
            b.lastVisual.fold(ok(ed.msg("No previous visual selection"))) { (vs, m, q) =>
              ok(ed.copy(vs = vs).withBuf(x => x.copy(mark = Some(math.min(m, x.text.length)), point = math.min(q, x.text.length))))
            }
          case List("g", "i") => ok(enterInsert(ed, b.marks.get('^').map(math.min(_, t.length)).getOrElse(p)))
          case List("g", "I") => ok(enterInsert(ed, Text.lineStart(t, p)))
          case List("g", "p") => ok(put(ed, true, n, gp = true))
          case List("g", "P") => ok(put(ed, false, n, gp = true))
          case List("g", ";") => ok(changeJump(ed, -n))
          case List("g", ",") => ok(changeJump(ed, n))
          case List("g", "a") => ok(charInfo(ed, utf8 = false))
          case List("g", "8") => ok(charInfo(ed, utf8 = true))
          case List("g", "C-g") => ok(wordCount(ed))
          case List("g", "=" | "+") => ok(increment(ed, n))
          case List("g", "-") => ok(increment(ed, -n))
          case List("g", "&") => ok(repeatSub(ed, all = true))
          // single keys
          case List("i") => ok(enterInsert(ed, p))
          case List("a") => ok(enterInsert(ed, if p < Text.lineEnd(t, p) then p + 1 else p))
          case List("I") => ok(enterInsert(ed, Text.firstNonBlank(t, p)))
          case List("A") => ok(enterInsert(ed, Text.lineEnd(t, p)))
          case List("o") => ok(openLine(ed, true))
          case List("O") => ok(openLine(ed, false))
          case List("R") => ok(snapshot(ed).copy(vs = VState.Replace, replaced = Nil))
          case List("v") => ok(ed.copy(vs = VState.Visual).withBuf(_.copy(mark = Some(p))))
          case List("V") => ok(ed.copy(vs = VState.VisualLine).withBuf(_.copy(mark = Some(p))))
          case List("C-v") | List("C-q") => ok(ed.copy(vs = VState.VisualBlock, blockDollar = false).withBuf(_.copy(mark = Some(p))))
          case List("x") | List("<delete>") =>
            val e = math.min(Text.lineEnd(t, p), p + n)
            ok(if e > p then setKill(replace(ed, p, e, "", p), t.substring(p, e), false) else ed)
          case List("X") =>
            val s = math.max(Text.lineStart(t, p), p - n)
            ok(if s < p then setKill(replace(ed, s, p, "", s), t.substring(s, p), false) else ed)
          case List("s") =>
            val e = math.min(Text.lineEnd(t, p), p + n)
            ok(setKill(replace(snapshot(ed), p, e, "", p, snapshot = false), t.substring(p, e), false).copy(vs = VState.Insert))
          case List("S") =>
            val (a, z) = linesRange(t, p, n)
            ok(applyOp(ed, "c", a, z, true))
          case List("D") =>
            val z = if n > 1 then Text.lineEnd(t, lineMove(ed, n - 1).buf.point) else Text.lineEnd(t, p)
            ok(setKill(replace(ed, p, z, "", p), t.substring(p, z), false))
          case List("C") =>
            val z = Text.lineEnd(t, p)
            ok(setKill(replace(snapshot(ed), p, z, "", p, snapshot = false), t.substring(p, z), false).copy(vs = VState.Insert))
          case List("Y") =>
            val z = Text.lineEnd(t, p)
            ok(setKill(ed, t.substring(p, z), false, yank = true))
          case List("p") => ok(put(ed, true, n))
          case List("P") => ok(put(ed, false, n))
          case List("u") => ok((1 to n).foldLeft(ed)((e, _) => Ed.undo(e)))
          case List("C-r") => ok((1 to n).foldLeft(ed)((e, _) => Ed.redo(e)))
          case List("U") => ok(lineUndo(ed))
          case List("J") => ok(join(ed, math.max(2, n), spaces = true))
          case List("~") =>
            val e = math.min(Text.lineEnd(t, p), p + n)
            val s = t.substring(p, e).map(c => if c.isUpper then c.toLower else c.toUpper)
            ok(replace(ed, p, e, s, math.min(e, Text.lineEnd(t, p))))
          case List("&") => ok(repeatSub(ed, all = false))
          case List("C-a") => ok(increment(ed, n))
          case List(".") =>
            if ed.lastChange.isEmpty then ok(ed.msg("No change to repeat"))
            else
              val keys = count.fold(ed.lastChange)(c => c.toString.map(_.toString).toList ++ splitCount(ed.lastChange)._2)
              val replayed = keys.foldLeft(ed.copy(replaying = true, pending = Nil))(Keys.press)
              ok(replayed.copy(replaying = false))
          case List(":") => ok(openMini(ed, MiniKind.Ex, ":", count.fold("")(c => if c == 1 then "." else s".,.+${c - 1}")))
          case List("/") => ok(openMini(ed, MiniKind.Search(true), "/"))
          case List("?") => ok(openMini(ed, MiniKind.Search(false), "?"))
          case List("ESC") => ok(ed.copy(highlight = false))
          case List("C-g") => ok(fileInfo(ed))
          case List("C-l") => ok(ed.msg(""))
          case List("C-o") => ok(jumpBack(ed, n))
          case List("C-i") => ok(jumpForward(ed, n))
          case List("C-]") => ok(Emacs.findDefinition(ed))
          case List("C-t") => ok(Emacs.popTag(ed))
          case List("C-^") | List("C-6") =>
            count match
              case Some(i) if i >= 1 && i <= ed.bufs.length => ok(switchTo(ed, i - 1))
              case Some(i) => Some(Left(s"E86: Buffer $i does not exist"))
              case None => ok(switchTo(ed, ed.prev))
          case List("K") => ok(lookup(ed))
          case List("TAB") if !b.isOrg => normalParse(ed, List("%"), None, 1)
          case List("<backtab>") if !b.isOrg => ok(ed)
          case List("RET") if !b.isOrg && b.source.isInstanceOf[Source.NoteSrc] => ok(lineMove(ed, 1).pipe(e => moveTo(e, Text.firstNonBlank(e.buf.text, e.buf.point), keepGoal = false)))
          case List("g", "d") if b.lang.isCode => ok(Coding.gotoDefinition(ed))
          case List("]", "e") => ok(Coding.nextProblem(ed, 1))
          case List("[", "e") => ok(Coding.nextProblem(ed, -1))
          case List("M-h") | List("M-<left>") | List("M-H") | List("M-S-<left>") if !b.isOrg => ok(Coding.dedent(ed))
          case List("M-l") | List("M-<right>") | List("M-L") | List("M-S-<right>") if !b.isOrg => ok(applyOp(ed, ">", p, p, true))
          case List("TAB") => ok(Ed.orgCycle(ed, false))
          case List("<backtab>") => ok(Ed.orgGlobalCycle(ed))
          case List("RET") if b.source.isInstanceOf[Source.Menu] => ok(Emacs.menuOpen(ed).getOrElse(ed))
          case List("RET") if b.source == Source.ShellBuf => ok(Emacs.shellReturn(ed).getOrElse(Ed.dwim(ed)))
          case List("RET") => ok(Ed.dwim(ed))
          case List("M-RET") => ok(Ed.orgNewEntry(snapshot(ed), false))
          case List("C-RET") => ok(Ed.orgNewEntry(snapshot(ed), true))
          case List("M-h") | List("M-<left>") => ok(Ed.orgShift(ed, -1, false))
          case List("M-l") | List("M-<right>") => ok(Ed.orgShift(ed, 1, false))
          case List("M-H") | List("M-S-<left>") => ok(Ed.orgShift(ed, -1, true))
          case List("M-L") | List("M-S-<right>") => ok(Ed.orgShift(ed, 1, true))
          case List("M-k") | List("M-<up>") => ok(Ed.orgMove(ed, -1))
          case List("M-j") | List("M-<down>") => ok(Ed.orgMove(ed, 1))
          case List("S-<right>") => ok(Ed.orgTodo(ed, 1))
          case List("S-<left>") => ok(Ed.orgTodo(ed, -1))
          case List("S-<up>") => ok(Ed.orgPriority(ed, 1))
          case List("S-<down>") => ok(Ed.orgPriority(ed, -1))
          case List("C-/") | List("C-_") => ok(Ed.undo(ed))
          case List("C-?") => ok(Ed.redo(ed))
          case List("C-s") => ok(openMini(ed, MiniKind.ISearch(true, p), "I-search: "))
          case List("C-M-s") => ok(openMini(ed, MiniKind.ISearch(true, p, regex = true), "Regexp I-search: "))
          case List("M-.") => ok(Emacs.findDefinition(ed))
          case List("M-,") => ok(Emacs.popTag(ed))
          case List("M-x") => ok(Keys.run(ed, "execute-extended-command"))
          case List("M-:") => ok(Keys.run(ed, "eval-expression"))
          case List("M-!") => ok(Keys.run(ed, "shell-command"))
          case List("C-M-v") => ok(Keys.run(ed, "scroll-other-window"))
          case List("<f3>" | "<f4>") => ok(ed)
          case _ =>
            motionP(rest, op = false) match
              case P.Inc => None
              case P.Bad => Some(Left(s"${rest.mkString(" ")} is undefined"))
              case P.Ok(_) =>
                val ed1 = rest match
                  case List(f @ ("f" | "F" | "t" | "T"), c) => ed.copy(lastFind = Some((f, printable(c).get.head)))
                  case _ => ed
                val ed2 = rest match
                  case List(d @ ("*" | "#")) => searchWord(ed1, d == "*", bounds = true)
                  case List("g", d @ ("*" | "#")) => searchWord(ed1, d == "*", bounds = false)
                  case List("g", "d" | "D") => searchWord(ed1, true, bounds = true)
                  case List("n") | List("N") => ed1.copy(highlight = true)
                  case _ => ed1
                motion(ed2, rest, count, false) match
                  case Some((q, MK.Line)) if Set("j", "k", "<down>", "<up>", "C-d", "C-u", "C-f", "C-b", "<next>", "<prior>", "C-n", "C-j", "C-p")(rest.head) || rest == List("g", "j") || rest == List("g", "k") =>
                    val dir = if q >= p then 1 else -1
                    val lines = rest.head match
                      case "C-d" | "C-u" => ed.pageLines / 2
                      case "C-f" | "C-b" | "<next>" | "<prior>" => ed.pageLines
                      case _ => n
                    val moved = lineMove(ed2, dir * lines)
                    val scrolled = rest.head match
                      case "C-d" | "C-u" | "C-f" | "C-b" => moved.emit(Effect.Scroll(ed.winId, ScrollTo.Lines(dir * lines)))
                      case _ => moved
                    ok(scrolled)
                  case Some((q, _)) =>
                    val e = if isJump(rest) && Text.lineIndex(t, math.min(q, t.length)) != b.line then pushJump(ed2) else ed2
                    ok(moveTo(e, q))
                  case None =>
                    ok(ed2.msg(rest.head match
                      case "n" | "N" | "*" | "#" => "Search failed"
                      case "`" | "'" => "E20: Mark not set"
                      case _ => ""))

  private def join(ed: Ed, n: Int, spaces: Boolean): Ed =
    val t = ed.buf.text
    val p = ed.buf.point
    (1 until n).foldLeft(ed) { (e, _) =>
      val tt = e.buf.text
      val end = Text.lineEnd(tt, e.buf.point)
      if end >= tt.length then e
      else
        var z = end + 1
        if spaces then while z < tt.length && (tt.charAt(z) == ' ' || tt.charAt(z) == '\t') do z += 1
        val sep = if !spaces || end == Text.lineStart(tt, end) || z >= tt.length || tt.charAt(z) == ')' then "" else " "
        replace(e, end, z, sep, end)
    }.pipe(e => if e.buf.text == t then e.withBuf(_.copy(point = p)) else e)

  // ---- Vim replace state (R) -----------------------------------------------------------------------

  def replaceKey(ed: Ed, k: String): Ed =
    val rec = ed.recording.map(_ :+ k)
    if (k == "ESC" || k == "C-[") && ed.pending.isEmpty then Keys.leaveInsert(ed, rec)
    else
      val b = ed.buf
      val t = b.text
      val p = b.point
      val e = k match
        case "DEL" | "C-h" =>
          ed.replaced match
            case Some(c) :: more => replace(ed, p - 1, p, c.toString, p - 1, snapshot = false).copy(replaced = more)
            case None :: more    => replace(ed, p - 1, p, "", p - 1, snapshot = false).copy(replaced = more)
            case Nil             => if p > Text.lineStart(t, p) then moveTo(ed, p - 1) else ed
        case "RET" => replace(ed, p, p, "\n", p + 1, snapshot = false).copy(replaced = None :: ed.replaced)
        case "<left>" | "<right>" | "<up>" | "<down>" =>
          val e2 = k match
            case "<left>"  => moveTo(ed, math.max(Text.lineStart(t, p), p - 1))
            case "<right>" => moveTo(ed, math.min(Text.lineEnd(t, p), p + 1))
            case "<up>"    => lineMove(ed, -1)
            case _         => lineMove(ed, 1)
          e2.copy(replaced = Nil)
        case _ =>
          printable(k) match
            case Some(c) =>
              if p < t.length && t.charAt(p) != '\n' then replace(ed, p, p + 1, c, p + 1, snapshot = false).copy(replaced = Some(t.charAt(p)) :: ed.replaced)
              else replace(ed, p, p, c, p + 1, snapshot = false).copy(replaced = None :: ed.replaced)
            case None => prefixed(ed, ed.pending :+ k).getOrElse(ed.msg(s"$k is undefined in replace mode"))
      if ed.replaying then e else e.copy(recording = rec)

  // ---- Vim visual state -----------------------------------------------------------------------------

  def visualKey(ed: Ed, k: String): Ed =
    val seq = ed.pending :+ k
    prefixed(ed, seq).getOrElse {
      parseRegister(seq) match
        case None => ed.copy(pending = seq)
        case Some((reg, count, rest)) =>
          if rest.isEmpty then ed.copy(pending = seq)
          else
            val b = ed.buf
            val m = b.mark.getOrElse(b.point)
            // `'<`, `'>` and gv remember this selection; edits below shift them along
            val ed0 = (if reg.isDefined then ed.copy(reg = reg) else ed).withBuf(x =>
              x.copy(marks = x.marks + ('<' -> math.min(m, b.point)) + ('>' -> math.max(m, b.point)), lastVisual = Some((ed.vs, m, b.point))))
            if ed.vs == VState.VisualBlock then blockKey(ed0, seq, rest, count) else charLineKey(ed0, seq, rest, count)
    }

  private def exitVisual(e: Ed): Ed = e.copy(vs = VState.Normal, pending = Nil, blockDollar = false).withBuf(_.copy(mark = None))

  private def toggleComment(ed: Ed, first: Int, last: Int): Ed = Coding.toggleComment(ed, first, last)

  /** `None`: needs another key; `Some(None)`: not a shared visual key. */
  private def commonVisual(ed: Ed, rest: List[String], count: Option[Int], a: Int, z: Int): Option[Option[Ed]] =
    val b = ed.buf
    val t = b.text
    rest match
      case List("ESC") | List("C-g") | List("C-[") => Some(Some(exitVisual(ed)))
      case List("v") => Some(Some(if ed.vs == VState.Visual then exitVisual(ed) else ed.copy(vs = VState.Visual, pending = Nil, blockDollar = false)))
      case List("V") => Some(Some(if ed.vs == VState.VisualLine then exitVisual(ed) else ed.copy(vs = VState.VisualLine, pending = Nil, blockDollar = false)))
      case List("C-v") | List("C-q") => Some(Some(if ed.vs == VState.VisualBlock then exitVisual(ed) else ed.copy(vs = VState.VisualBlock, pending = Nil)))
      case List(":") => Some(Some(openMini(ed.copy(pending = Nil), MiniKind.Ex, ":", "'<,'>")))
      case List("=") => Some(Some(exitVisual(applyOp(ed, "=", a, z, true))))
      case List("!") => Some(Some(applyOp(ed, "!", a, z, true).copy(vs = VState.Normal, pending = Nil)))
      case List("g", "c") | List("C-c", "C-c") =>
        val (first, last) = lineSpan(t, a, z)
        Some(Some(exitVisual(toggleComment(ed, first, last))))
      case List("g", "q") => Some(Some(exitVisual(applyOp(ed, "q", a, z, true))))
      case List("g", "w") => Some(Some(exitVisual(applyOp(ed, "w", a, z, true))))
      case List("C-a") | List("g", "=" | "-" | "+") | List("g", "C-a") =>
        val delta = count.getOrElse(1).toLong * (if rest == List("g", "-") then -1 else 1)
        val (first, last) = lineSpan(t, a, z)
        val progressive = rest == List("g", "C-a")
        val e = (first to last).foldLeft(ed) { (e, i) =>
          val tt = e.buf.text
          val s = Text.lineOffset(tt, i)
          val col = if i == first && ed.vs != VState.VisualLine then math.max(0, a - Text.lineOffset(t, first)) else 0
          increment(e.withBuf(_.copy(point = math.min(tt.length, s + col))), delta * (if progressive then i - first + 1 else 1))
        }
        Some(Some(exitVisual(moveTo(e, Text.lineOffset(e.buf.text, first) + math.max(0, a - Text.lineOffset(t, first))))))
      case List("TAB") => Some(Some(ed.copy(pending = Nil)))
      case List("g") | List("C-c") | List("r") | List("i") | List("a") => None
      case _ => Some(None)

  private def charLineKey(ed: Ed, seq: List[String], rest: List[String], count: Option[Int]): Ed =
    val b = ed.buf
    val t = b.text
    val m = b.mark.getOrElse(b.point)
    val lineMode = ed.vs == VState.VisualLine
    val (a0, z0) = (math.min(m, b.point), math.max(m, b.point))
    val (a, z) = if lineMode then (Text.lineStart(t, a0), math.min(t.length, Text.lineEnd(t, z0) + 1)) else (a0, math.min(t.length, z0 + 1))
    def exit(e: Ed) = exitVisual(e)
    commonVisual(ed, rest, count, a, z) match
      case None => ed.copy(pending = seq)
      case Some(Some(e)) => e
      case Some(None) =>
        rest match
          case List("o") | List("O") => ed.copy(pending = Nil).withBuf(x => x.copy(mark = Some(x.point), point = m))
          case List("d") | List("x") | List("<delete>") | List("DEL") => exit(applyOp(ed, "d", a, z, lineMode))
          case List("D") | List("X") =>
            val (la, lz) = (Text.lineStart(t, a0), math.min(t.length, Text.lineEnd(t, z0) + 1))
            exit(applyOp(ed, "d", la, lz, true))
          case List("y") => exit(applyOp(ed, "y", a, z, lineMode)).pipe(e => moveTo(e, a))
          case List("Y") => exit(applyOp(ed, "y", Text.lineStart(t, a0), math.min(t.length, Text.lineEnd(t, z0) + 1), true)).pipe(e => moveTo(e, a))
          case List("c") | List("s") => applyOp(ed, "c", a, z, lineMode).copy(pending = Nil).withBuf(_.copy(mark = None))
          case List("C") | List("S") | List("R") =>
            applyOp(ed, "c", Text.lineStart(t, a0), math.min(t.length, Text.lineEnd(t, z0) + 1), true).copy(pending = Nil).withBuf(_.copy(mark = None))
          case List(">") | List("<") => exit(applyOp(ed, rest.head, a, z, true))
          case List("~") | List("u") | List("U") => exit(applyOp(ed, rest.head, a, z, false))
          case List("g", "?") => exit(applyOp(ed, "?", a, z, false))
          case List("g", "~" | "u" | "U") => exit(applyOp(ed, rest(1), a, z, false))
          case List("J") => exit(join(moveTo(ed, a), math.max(2, Text.lineIndex(t, z0) - Text.lineIndex(t, a0) + 1), spaces = true))
          case List("g", "J") => exit(join(moveTo(ed, a), math.max(2, Text.lineIndex(t, z0) - Text.lineIndex(t, a0) + 1), spaces = false))
          case List("r", c) =>
            printable(c).fold(exit(ed)) { ch =>
              val s = t.substring(a, z).map(x => if x == '\n' then x else ch.head)
              exit(replace(ed, a, z, s, a))
            }
          case List("p") | List("P") if ed.sysClip && ed.reg.isEmpty => ed.copy(pending = Nil).emit(Effect.PutClipboard("v" + rest.head, 1))
          case List("p") | List("P") =>
            val kill = ed.reg.filter(r => r != '+' && r != '*').flatMap(getReg(ed, _)).getOrElse(ed.kill)
            val deleted = t.substring(a, z)
            val e1 = replace(ed, a, z, "", a)
            val e2 = if rest.head == "p" then setKill(e1.copy(reg = None), if lineMode && !deleted.endsWith("\n") then deleted + "\n" else deleted, lineMode) else e1
            val e3 = e2.copy(reg = None)
            exit(if kill.linewise then
              if lineMode then putKill(e3.withBuf(_.copy(point = math.max(0, a - 1))), kill, after = a > 0, 1, false)
              else putKill(e3.withBuf(_.copy(point = a)), kill.copy(text = "\n" + kill.text.stripSuffix("\n") + "\n", linewise = false), false, 1, false)
            else insert(e3, kill.text))
          case List("I") =>
            if lineMode then
              val (l1, l2) = (Text.lineIndex(t, a0), Text.lineIndex(t, z0))
              val e = snapshot(ed).copy(vs = VState.Insert, pending = Nil, blockInsert = Some((l1, l2, 0, Text.lines(t)(l1).length, false)))
              e.withBuf(_.copy(mark = None, point = Text.lineOffset(t, l1)))
            else snapshot(ed).copy(vs = VState.Insert, pending = Nil).withBuf(_.copy(mark = None, point = a))
          case List("A") =>
            if lineMode then
              val (l1, l2) = (Text.lineIndex(t, a0), Text.lineIndex(t, z0))
              val e = snapshot(ed).copy(vs = VState.Insert, pending = Nil, blockInsert = Some((l1, l2, -1, Text.lines(t)(l1).length, true)))
              e.withBuf(_.copy(mark = None, point = Text.lineEnd(t, Text.lineOffset(t, l1))))
            else snapshot(ed).copy(vs = VState.Insert, pending = Nil).withBuf(_.copy(mark = None, point = z))
          case List(ia @ ("i" | "a"), o) if objects(o) =>
            textObject(ed, ia, o).fold(ed.copy(pending = Nil))((x, y, _) => ed.copy(pending = Nil).withBuf(_.copy(mark = Some(x), point = math.max(x, y - 1))))
          case List("i" | "a") => ed.copy(pending = seq)
          case _ => visualMotion(ed, seq, rest, count)

  private def visualMotion(ed: Ed, seq: List[String], rest: List[String], count: Option[Int]): Ed =
    motionP(rest, op = false) match
      case P.Inc => ed.copy(pending = seq)
      case P.Bad => ed.copy(pending = Nil).msg(s"${rest.mkString(" ")} is undefined")
      case P.Ok(_) =>
        val ed1 = rest match
          case List(f @ ("f" | "F" | "t" | "T"), c) => ed.copy(lastFind = Some((f, printable(c).get.head)))
          case _ => ed
        motion(ed1, rest, count, false) match
          case Some((_, MK.Line)) if Set("j", "k", "<down>", "<up>", "C-n", "C-p", "C-j")(rest.head) =>
            val down = rest.head == "j" || rest.head == "<down>" || rest.head == "C-n" || rest.head == "C-j"
            lineMove(ed1, if down then count.getOrElse(1) else -count.getOrElse(1)).copy(pending = Nil)
          case Some((q, _)) => moveTo(ed1, q).copy(pending = Nil, blockDollar = ed1.blockDollar && rest.head != "h" && rest.head != "0")
          case None => ed1.copy(pending = Nil)

  // ---- visual block -------------------------------------------------------------------------------

  private def blockKey(ed: Ed, seq: List[String], rest: List[String], count: Option[Int]): Ed =
    val b = ed.buf
    val t = b.text
    val ls = b.lines
    val m = b.mark.getOrElse(b.point)
    val (l1, l2, c1, c2r) = ed.blockRect.getOrElse((b.line, b.line, Text.col(t, b.point), Text.col(t, b.point) + 1))
    val c2 = math.min(c2r, (l1 to l2).map(ls(_).length).maxOption.getOrElse(0).max(c1))
    val (a, z) = (Text.lineOffset(t, l1), math.min(t.length, Text.lineEnd(t, Text.lineOffset(t, l2)) + 1))
    def at(e: Ed, line: Int, col: Int) = e.withBuf(x => x.copy(point = Text.lineOffset(x.text, line) + math.min(col, Text.lines(x.text)(line).length)))
    def exit(e: Ed) = exitVisual(e)
    def rows: Vector[String] = (l1 to l2).toVector.map(i => if ed.blockDollar then ls(i).drop(c1) else ls(i).padTo(c2, ' ').substring(math.min(c1, c2), c2))
    def mapBlock(e: Ed, from: Int, to: Int)(f: String => String): Ed =
      val nl = (l1 to l2).foldLeft(ls) { (acc, i) =>
        val l = acc(i)
        if l.length <= from then acc
        else
          val end = math.min(l.length, to)
          acc.updated(i, l.substring(0, from) + f(l.substring(from, end)) + l.substring(end))
      }
      val nt = nl.mkString("\n")
      edit(e, _ => (nt, Text.lineOffset(nt, l1) + math.min(from, nl(l1).length)))
    commonVisual(ed, rest, count, a, z) match
      case None => ed.copy(pending = seq)
      case Some(Some(e)) => e
      case Some(None) =>
        rest match
          case List("o") => ed.copy(pending = Nil).withBuf(x => x.copy(mark = Some(x.point), point = m))
          case List("O") =>
            val (pl, pc) = (b.line, Text.col(t, b.point))
            val (ml, mc) = (Text.lineIndex(t, m), Text.col(t, m))
            ed.copy(pending = Nil).withBuf(x => x.copy(point = Text.lineOffset(t, pl) + math.min(mc, ls(pl).length), mark = Some(Text.lineOffset(t, ml) + math.min(pc, ls(ml).length))))
          case List("$") => ed.copy(pending = Nil, blockDollar = true).withBuf(x => x.copy(point = Text.lineEnd(x.text, x.point)))
          case List("d") | List("x") | List("<delete>") | List("DEL") =>
            exit(setKill(mapBlock(ed, c1, c2)(_ => ""), rows.mkString("\n"), false, block = true))
          case List("D") | List("X") =>
            exit(setKill(mapBlock(ed, c1, Int.MaxValue)(_ => ""), (l1 to l2).map(i => ls(i).drop(c1)).mkString("\n"), false, block = true))
          case List("y") => exit(at(setKill(ed, rows.mkString("\n"), false, yank = true, block = true), l1, c1))
          case List("Y") => exit(at(setKill(ed, (l1 to l2).map(ls(_)).mkString("\n") + "\n", true, yank = true), l1, c1))
          case List("c") | List("s") | List("C") =>
            val to = if rest.head == "C" || ed.blockDollar then Int.MaxValue else c2
            val e = setKill(mapBlock(snapshot(ed), c1, to)(_ => ""), rows.mkString("\n"), false, block = true)
            val len = Text.lines(e.buf.text)(l1).length
            exitVisual(e).copy(vs = VState.Insert, blockInsert = Some((l1, l2, c1, len, rest.head == "C" || ed.blockDollar))).pipe(at(_, l1, c1))
          case List("I") =>
            val e = snapshot(ed)
            exitVisual(e).copy(vs = VState.Insert, blockInsert = Some((l1, l2, c1, ls(l1).length, false))).pipe(x => at(x, l1, c1))
          case List("A") =>
            if ed.blockDollar then
              exitVisual(snapshot(ed)).copy(vs = VState.Insert, blockInsert = Some((l1, l2, -1, ls(l1).length, true))).withBuf(x => x.copy(point = Text.lineEnd(t, Text.lineOffset(t, l1))))
            else
              val e0 = snapshot(ed)
              val e1 = if ls(l1).length < c2 then
                val nl = ls.updated(l1, ls(l1).padTo(c2, ' '))
                val nt = nl.mkString("\n")
                edit(e0, _ => (nt, Text.lineOffset(nt, l1) + c2), snapshot = false)
              else e0
              val len = Text.lines(e1.buf.text)(l1).length
              exitVisual(e1).copy(vs = VState.Insert, blockInsert = Some((l1, l2, c2, len, true))).pipe(x => at(x, l1, c2))
          case List("r", c) => exit(printable(c).fold(ed)(ch => mapBlock(ed, c1, c2)(_.map(_ => ch.head))))
          case List("~") => exit(mapBlock(ed, c1, c2)(_.map(c => if c.isUpper then c.toLower else c.toUpper)))
          case List("u") => exit(mapBlock(ed, c1, c2)(_.toLowerCase))
          case List("U") => exit(mapBlock(ed, c1, c2)(_.toUpperCase))
          case List("g", "?") => exit(mapBlock(ed, c1, c2)(Fmt.rot13))
          case List(">") => exit(mapBlock(ed, c1, c1)(_ => "  " * count.getOrElse(1)))
          case List("<") =>
            exit(mapBlock(ed, c1, Int.MaxValue)(s => s.drop(math.min(2 * count.getOrElse(1), s.takeWhile(_ == ' ').length))))
          case List("J") => exit(join(at(ed, l1, 0), math.max(2, l2 - l1 + 1), spaces = true))
          case List("p") | List("P") if ed.sysClip && ed.reg.isEmpty => ed.copy(pending = Nil).emit(Effect.PutClipboard("v" + rest.head, 1))
          case List("p") | List("P") =>
            val kill = ed.reg.filter(r => r != '+' && r != '*').flatMap(getReg(ed, _)).getOrElse(ed.kill)
            val e1 = mapBlock(ed, c1, c2)(_ => "")
            val e2 = if kill.block then
              val nt = Fmt.insertRect(e1.buf.text, l1, c1, kill.text.split("\n", -1).toVector)
              edit(e1, _ => (nt, Text.lineOffset(nt, l1) + c1), snapshot = false)
            else at(e1, l1, c1).pipe(x => insert(x, kill.text, snapshot = false))
            exit(e2)
          case _ => visualMotion(ed, seq, rest, count)
