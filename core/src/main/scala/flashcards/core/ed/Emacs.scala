package flashcards.core.ed

import Ed.*

/** Commands from the GNU Emacs reference card that go beyond plain editing keys. */
object Emacs:

  private def b(ed: Ed) = ed.buf
  private def t(ed: Ed) = ed.buf.text
  private def p(ed: Ed) = ed.buf.point

  /** The active region (Emacs mark or Vim visual selection), if any. */
  def region(ed: Ed): Option[(Int, Int)] = ed.selection

  private def needRegion(ed: Ed)(f: (Int, Int) => Ed): Ed =
    region(ed).fold(ed.msg("The mark is not set now, so there is no region"))((a, z) => f(a, z).withBuf(_.copy(mark = None)))

  private def isWord(c: Char) = c.isLetterOrDigit || c == '_'

  /** [start, point) of the word just before point. */
  def wordBefore(text: String, pt: Int): (Int, Int) =
    var a = pt
    while a > 0 && isWord(text.charAt(a - 1)) do a -= 1
    (a, pt)

  // ---- motion -------------------------------------------------------------------------------------

  def forwardSentence(ed: Ed): Ed  = moveTo(ed, Fmt.forwardSentence(t(ed), p(ed)))
  def backwardSentence(ed: Ed): Ed = moveTo(ed, Fmt.backwardSentence(t(ed), p(ed)))

  def forwardSexp(ed: Ed): Ed  = Fmt.forwardSexp(t(ed), p(ed)).fold(ed.msg("Containing expression ends prematurely"))(moveTo(ed, _))
  def backwardSexp(ed: Ed): Ed = Fmt.backwardSexp(t(ed), p(ed)).fold(ed.msg("Containing expression ends prematurely"))(moveTo(ed, _))

  /** C-M-a: previous Org heading (the "defun" of a note). */
  def beginningOfDefun(ed: Ed): Ed =
    val ls = b(ed).lines
    val l = b(ed).line
    val here = Text.lineStart(t(ed), p(ed))
    val start = if Org.level(ls(l)) > 0 && p(ed) > here then l else l - 1
    (start to 0 by -1).find(i => Org.level(ls(i)) > 0).fold(moveTo(ed, 0))(i => moveTo(ed, Text.lineOffset(t(ed), i)))

  /** C-M-e: end of this heading's subtree. */
  def endOfDefun(ed: Ed): Ed =
    val ls = b(ed).lines
    val l = b(ed).line
    Org.headingOf(ls, l).orElse((l until ls.length).find(i => Org.level(ls(i)) > 0)) match
      case None => moveTo(ed, t(ed).length)
      case Some(h) =>
        val end = Org.subtreeEnd(ls, h)
        moveTo(ed, if end >= ls.length then t(ed).length else Text.lineOffset(t(ed), end))

  def markDefun(ed: Ed): Ed =
    val ls = b(ed).lines
    Org.headingOf(ls, b(ed).line) match
      case None => ed.msg("Not in an Org entry")
      case Some(h) =>
        val end = Org.subtreeEnd(ls, h)
        val z = if end >= ls.length then t(ed).length else Text.lineOffset(t(ed), end)
        ed.withBuf(x => x.copy(point = Text.lineOffset(x.text, h), mark = Some(z)))

  def forwardPage(ed: Ed): Ed  = moveTo(ed, Fmt.forwardPage(t(ed), p(ed)))
  def backwardPage(ed: Ed): Ed = moveTo(ed, Fmt.backwardPage(t(ed), p(ed)))
  def markPage(ed: Ed): Ed =
    val a = Fmt.backwardPage(t(ed), p(ed) + 1)
    ed.withBuf(_.copy(point = a, mark = Some(Fmt.forwardPage(t(ed), p(ed)))))

  /** C-l: cycle the cursor line through centre, top and bottom of the window. */
  def recenter(ed: Ed): Ed =
    val st = if ed.prevCmd == "C-l" && ed.uarg.isEmpty then (ed.recenter + 1) % 3 else 0
    val to = Vector(ScrollTo.Center, ScrollTo.Top, ScrollTo.Bottom)(st)
    ed.copy(recenter = st).emit(Effect.Scroll(ed.winId, to))

  // ---- killing ------------------------------------------------------------------------------------

  private def killRange(ed: Ed, a: Int, z: Int, append: Boolean = false): Ed =
    if a >= z then ed else setKill(replace(ed, a, z, "", a), t(ed).substring(a, z), false, append = append)

  def killSentence(ed: Ed): Ed         = killRange(ed, p(ed), Fmt.forwardSentence(t(ed), p(ed)))
  def backwardKillSentence(ed: Ed): Ed = killRange(ed, Fmt.backwardSentence(t(ed), p(ed)), p(ed))

  def killSexp(ed: Ed, forward: Boolean): Ed =
    if forward then Fmt.forwardSexp(t(ed), p(ed)).fold(ed.msg("No expression after point"))(z => killRange(ed, p(ed), z))
    else Fmt.backwardSexp(t(ed), p(ed)).fold(ed.msg("No expression before point"))(a => killRange(ed, a, p(ed)))

  /** C-k with a prefix argument: `n` whole lines, 0 back to the line start, negative backwards. */
  def killLines(ed: Ed, n: Int): Ed =
    val text = t(ed)
    val pt = p(ed)
    if n == 0 then killRange(ed, Text.lineStart(text, pt), pt)
    else if n > 0 then
      var z = pt
      (1 to n).foreach(_ => z = math.min(text.length, Text.lineEnd(text, z) + 1))
      killRange(ed, pt, z)
    else
      var a = Text.lineStart(text, pt)
      (1 to -n).foreach(_ => a = if a == 0 then 0 else Text.lineStart(text, a - 1))
      killRange(ed, a, pt)

  /** M-z: kill up to and including the `n`th next `c`. */
  def zapToChar(ed: Ed, c: Char, n: Int): Ed =
    val text = t(ed)
    if n >= 0 then
      var i = p(ed) - 1
      var left = math.max(1, n)
      while left > 0 && i >= -1 do { i = text.indexOf(c, i + 1); if i < 0 then left = -1 else left -= 1 }
      if i < 0 then ed.msg(s"Search failed: \"$c\"") else killRange(ed, p(ed), i + 1)
    else
      val i = text.lastIndexOf(c, p(ed) - 1)
      if i < 0 then ed.msg(s"Search failed: \"$c\"") else killRange(ed, i, p(ed))

  /** C-y: insert the newest kill (or the `n`th with a numeric argument), remembering it for M-y. */
  def yankKill(ed: Ed, n: Int): Ed =
    if ed.ring.isEmpty then ed.msg("Kill ring is empty")
    else
      val i = Math.floorMod(n - 1, ed.ring.length)
      val k = ed.ring(i)
      val start = p(ed)
      val e = insert(ed.withBuf(_.copy(mark = Some(start))), k.text)
      e.copy(yank = Some((start, start + k.text.length, i))).withBuf(_.copy(mark = if ed.emacsKeys then Some(start) else None))

  /** M-y: replace the text just yanked with the next older kill. */
  def yankPop(ed: Ed): Ed =
    ed.yank match
      case Some((a, z, i)) if (ed.prevCmd == "C-y" || ed.prevCmd == "M-y") && ed.ring.nonEmpty =>
        val j = (i + 1) % ed.ring.length
        val k = ed.ring(j).text
        replace(ed, a, z, k, a + k.length).copy(yank = Some((a, a + k.length, j)))
      case _ => ed.msg("Previous command was not a yank")

  // ---- marking ------------------------------------------------------------------------------------

  def setMark(ed: Ed): Ed =
    if ed.uarg.isDefined then
      // C-u C-SPC: back to the previous mark
      b(ed).mark.orElse(b(ed).markRing.headOption) match
        case None => ed.msg("No mark set in this buffer")
        case Some(m) =>
          val ring = b(ed).markRing
          ed.withBuf(x => x.copy(point = math.min(m, x.text.length), mark = None, markRing = (ring.drop(1) :+ x.point).take(16)))
    else ed.withBuf(x => x.copy(mark = Some(x.point), markRing = (x.mark.toList ++ x.markRing).take(16))).msg("Mark set")

  def markWord(ed: Ed): Ed =
    val from = if ed.prevCmd == "M-@" then b(ed).mark.getOrElse(p(ed)) else p(ed)
    ed.withBuf(_.copy(mark = Some(Text.forwardWord(t(ed), from))))

  def markParagraph(ed: Ed): Ed =
    val text = t(ed)
    val z = Text.paragraphForward(text, p(ed))
    val a = Text.paragraphBackward(text, math.min(text.length, p(ed) + 1))
    ed.withBuf(_.copy(point = a, mark = Some(z)))

  def markSexp(ed: Ed): Ed =
    val from = b(ed).mark.filter(_ => ed.prevCmd == "C-M-@" || ed.prevCmd == "C-M-SPC").getOrElse(p(ed))
    Fmt.forwardSexp(t(ed), from).fold(ed.msg("No expression after point"))(z => ed.withBuf(_.copy(mark = Some(z))))

  // ---- transposing --------------------------------------------------------------------------------

  def transposeWords(ed: Ed): Ed =
    val text = t(ed)
    val e2 = Text.forwardWord(text, p(ed))
    val s2 = Text.backwardWord(text, e2)
    val s1 = Text.backwardWord(text, s2)
    val e1 = Text.forwardWord(text, s1)
    if s1 >= s2 || e1 > s2 || e2 <= s2 then ed.msg("Don't have two things to transpose")
    else replace(ed, s1, e2, text.substring(s2, e2) + text.substring(e1, s2) + text.substring(s1, e1), e2)

  def transposeLines(ed: Ed): Ed =
    val ls = b(ed).lines
    val l = b(ed).line
    if l == 0 then ed.msg("Don't have two things to transpose")
    else
      val nl = ls.updated(l - 1, ls(l)).updated(l, ls(l - 1))
      val text = nl.mkString("\n")
      edit(ed, _ => (text, if l + 1 < nl.length then Text.lineOffset(text, l + 1) else text.length))

  def transposeSexps(ed: Ed): Ed =
    val text = t(ed)
    (for
      e2 <- Fmt.forwardSexp(text, p(ed))
      s2 <- Fmt.backwardSexp(text, e2)
      s1 <- Fmt.backwardSexp(text, s2)
      e1 <- Fmt.forwardSexp(text, s1)
      if e1 <= s2
    yield replace(ed, s1, e2, text.substring(s2, e2) + text.substring(e1, s2) + text.substring(s1, e1), e2))
      .getOrElse(ed.msg("Don't have two things to transpose"))

  // ---- case and whitespace ------------------------------------------------------------------------

  def caseRegion(ed: Ed, upper: Boolean): Ed =
    needRegion(ed) { (a, z) =>
      val s = t(ed).substring(a, z)
      replace(ed, a, z, if upper then s.toUpperCase else s.toLowerCase, p(ed))
    }

  def deleteHorizontalSpace(ed: Ed): Ed =
    val text = t(ed)
    var a = p(ed)
    var z = p(ed)
    while a > 0 && (text.charAt(a - 1) == ' ' || text.charAt(a - 1) == '\t') do a -= 1
    while z < text.length && (text.charAt(z) == ' ' || text.charAt(z) == '\t') do z += 1
    replace(ed, a, z, "", a)

  def justOneSpace(ed: Ed): Ed =
    val e = deleteHorizontalSpace(ed)
    insert(e, " ")

  /** M-^: join this line to the previous one. */
  def deleteIndentation(ed: Ed): Ed =
    val text = t(ed)
    val s = Text.lineStart(text, p(ed))
    if s == 0 then ed
    else
      var z = s
      while z < text.length && (text.charAt(z) == ' ' || text.charAt(z) == '\t') do z += 1
      var a = s - 1
      while a > 0 && (text.charAt(a - 1) == ' ' || text.charAt(a - 1) == '\t') do a -= 1
      val prev = if a > 0 then text.charAt(a - 1) else '\n'
      val next = if z < text.length then text.charAt(z) else '\n'
      val sep = if prev == '\n' || prev == '(' || next == ')' || next == '\n' then "" else " "
      replace(ed, a, z, sep, a)

  /** C-x C-o: collapse blank lines around point. */
  def deleteBlankLines(ed: Ed): Ed =
    val ls = b(ed).lines
    val l = b(ed).line
    def blank(i: Int) = i >= 0 && i < ls.length && ls(i).trim.isEmpty
    val (from, until, keep) =
      if blank(l) then
        var a = l
        var z = l
        while blank(a - 1) do a -= 1
        while blank(z + 1) do z += 1
        if a == z then (a, z + 1, 0) else (a, z + 1, 1)
      else
        var z = l + 1
        while blank(z) do z += 1
        (l + 1, z, 0)
    if until <= from then ed
    else
      val nl = ls.take(from) ++ Vector.fill(keep)("") ++ ls.drop(until)
      val text = nl.mkString("\n")
      edit(ed, _ => (text, Text.lineOffset(text, math.min(from, nl.length - 1))))

  /** C-M-o: move the rest of the line down, keeping its column. */
  def splitLine(ed: Ed): Ed =
    val c = Text.col(t(ed), p(ed))
    replace(ed, p(ed), p(ed), "\n" + " " * c, p(ed))

  private def regionLines(ed: Ed): (Int, Int) =
    region(ed) match
      case Some((a, z)) => (Text.lineIndex(t(ed), a), Text.lineIndex(t(ed), math.max(a, z - 1)))
      case None         => (b(ed).line, b(ed).line)

  private def mapLines(ed: Ed, a: Int, z: Int)(f: Vector[String] => Vector[String]): Ed =
    val ls = b(ed).lines
    val nl = ls.take(a) ++ f(ls.slice(a, z + 1)) ++ ls.drop(z + 1)
    val text = nl.mkString("\n")
    edit(ed, _ => (text, math.min(p(ed), text.length)))

  /** C-M-\: reindent the region. */
  def indentRegion(ed: Ed): Ed =
    val (a, z) = regionLines(ed)
    val ls = b(ed).lines
    val nl = if b(ed).lang.isCode then Code.reindent(ls, a, z, b(ed).lang) else Fmt.reindent(ls, a, z)
    val text = nl.mkString("\n")
    edit(ed, _ => (text, Text.firstNonBlank(text, Text.lineOffset(text, b(ed).line)))).withBuf(_.copy(mark = None))

  /** C-x TAB: shift the region's lines by the prefix argument (default 2 columns). */
  def indentRigidly(ed: Ed): Ed =
    val n = ed.uarg.fold(2)(_.value)
    val (a, z) = regionLines(ed)
    mapLines(ed, a, z)(_.map(l => if l.isEmpty then l else if n >= 0 then " " * n + l else l.drop(math.min(-n, l.takeWhile(_ == ' ').length))))

  /** M-q: fill the paragraph (or the region) to the fill column. */
  def fillParagraph(ed: Ed): Ed =
    val ls = b(ed).lines
    val (a, z) = region(ed) match
      case Some(_) => regionLines(ed)
      case None =>
        val l = b(ed).line
        def body(i: Int) = i >= 0 && i < ls.length && ls(i).trim.nonEmpty && Org.level(ls(i)) == 0 && !Org.isTable(ls(i))
        if !body(l) then (l, l - 1)
        else
          var x = l
          var y = l
          while body(x - 1) do x -= 1
          while body(y + 1) do y += 1
          (x, y)
    if z < a then ed
    else
      val filled = Fmt.fill(ls.slice(a, z + 1), ed.fillColumn, ed.fillPrefix)
      val nl = ls.take(a) ++ filled ++ ls.drop(z + 1)
      val text = nl.mkString("\n")
      edit(ed, _ => (text, math.min(p(ed), Text.lineEnd(text, Text.lineOffset(text, a + filled.length - 1))))).withBuf(_.copy(mark = None))

  def setFillColumn(ed: Ed): Ed =
    val n = ed.uarg.map(_.value).getOrElse(Text.col(t(ed), p(ed)))
    ed.copy(fillColumn = math.max(1, n)).msg(s"Fill column set to ${math.max(1, n)}")

  def setFillPrefix(ed: Ed): Ed =
    val pre = t(ed).substring(Text.lineStart(t(ed), p(ed)), p(ed))
    ed.copy(fillPrefix = pre).msg(if pre.isEmpty then "Fill prefix cancelled" else s"Fill prefix: \"$pre\"")

  // ---- inserting ----------------------------------------------------------------------------------

  /** C-q: insert the next key literally (C-q TAB a tab, C-q C-l a page break). */
  def quotedInsert(ed: Ed): Ed =
    ed.copy(await = Some(Await("C-q-", (e, k) =>
      val s = k match
        case "TAB" => "\t"
        case "RET" | "C-m" => "\n"
        case "SPC" => " "
        case "ESC" => "\u001b"
        case "DEL" => "\u007f"
        case c if c.startsWith("C-") && c.length == 3 && c.charAt(2).isLetter => (c.charAt(2).toLower - 'a' + 1).toChar.toString
        case c if c.length == 1 => c
        case _ => ""
      if s.isEmpty then e.msg(s"Can't insert $k") else insert(e, s * math.max(1, ed.argN))
    ))).msg("C-q-")

  def insertNote(ed: Ed, name: String): Ed =
    ed.catalog.notes.find(n => noteName(n) == name || n.title.equalsIgnoreCase(name.stripSuffix(".org"))) match
      case None => ed.msg(s"No note named $name")
      case Some(n) =>
        val at = p(ed)
        insert(ed, n.body).withBuf(_.copy(point = at, mark = Some(at + n.body.length)))

  def revertBuffer(ed: Ed): Ed =
    val bf = b(ed)
    val original = bf.source match
      case Source.NoteSrc(id) => ed.catalog.notes.find(_.id == id).map(_.body)
      case Source.Scratch     => ed.catalog.notes.find(_.id == ScratchId).map(_.body).orElse(Some(bf.saved))
      case Source.Outline(d)  => Some(ed.catalog.outline(d))
      case _                  => None
    original match
      case Some(text) if text != bf.text => edit(ed, x => (text, math.min(x.point, text.length))).withBuf(_.copy(saved = text)).msg(s"Reverted ${bf.name}")
      case Some(_) => ed.msg("Buffer is unchanged")
      case None    => ed.msg("This buffer has nothing to revert to")

  // ---- rectangles ---------------------------------------------------------------------------------

  private def withRect(ed: Ed)(f: (Int, Int, Int, Int) => Ed): Ed =
    b(ed).mark match
      case None => ed.msg("The mark is not set now")
      case Some(m) =>
        val (l1, l2, c1, c2) = Fmt.rect(t(ed), m, p(ed))
        f(l1, l2, c1, c2).withBuf(_.copy(mark = None))

  private val RectReg = '\u0001'

  def killRectangle(ed: Ed, save: Boolean = true): Ed = withRect(ed) { (l1, l2, c1, c2) =>
    val rows = Fmt.extractRect(t(ed), l1, l2, c1, c2)
    val text = Fmt.mapRect(t(ed), l1, l2, c1, c2)(_ => "")
    val e = edit(ed, _ => (text, Text.lineOffset(text, l1) + math.min(c1, Text.lines(text)(l1).length)))
    if save then e.copy(regs = e.regs + (RectReg -> Kill(rows.mkString("\n"), block = true))) else e
  }

  def copyRectangleAsKill(ed: Ed): Ed = withRect(ed) { (l1, l2, c1, c2) =>
    ed.copy(regs = ed.regs + (RectReg -> Kill(Fmt.extractRect(t(ed), l1, l2, c1, c2).mkString("\n"), block = true))).msg("Rectangle copied")
  }

  def yankRectangle(ed: Ed): Ed =
    ed.regs.get(RectReg).fold(ed.msg("No rectangle to yank"))(k => insertBlock(ed, k.text.split("\n", -1).toVector))

  def insertBlock(ed: Ed, rows: Vector[String]): Ed =
    val text = Fmt.insertRect(t(ed), b(ed).line, Text.col(t(ed), p(ed)), rows)
    val endLine = b(ed).line + rows.length - 1
    edit(ed, _ => (text, Text.lineOffset(text, endLine) + Text.col(t(ed), p(ed)) + rows.lastOption.fold(0)(_.length)))

  def openRectangle(ed: Ed): Ed = withRect(ed)((l1, l2, c1, c2) =>
    val text = Fmt.mapRect(t(ed), l1, l2, c1, c1)(_ => " " * (c2 - c1))
    edit(ed, _ => (text, Text.lineOffset(text, l1) + c1)))

  def clearRectangle(ed: Ed): Ed = withRect(ed)((l1, l2, c1, c2) =>
    val text = Fmt.mapRect(t(ed), l1, l2, c1, c2)(_ => " " * (c2 - c1))
    edit(ed, _ => (text, Text.lineOffset(text, l1) + c1)))

  def stringRectangle(ed: Ed, s: String): Ed = withRect(ed)((l1, l2, c1, c2) =>
    val text = Fmt.mapRect(t(ed), l1, l2, c1, c2)(_ => s)
    edit(ed, _ => (text, Text.lineOffset(text, l2) + c1 + s.length)))

  def numberLines(ed: Ed): Ed = withRect(ed)((l1, l2, c1, _) =>
    val w = (l2 - l1 + 1).toString.length
    val text = Fmt.mapRect(t(ed), l1, l2, c1, c1)(i => (i + 1).toString.reverse.padTo(w, ' ').reverse + " ")
    edit(ed, _ => (text, Text.lineOffset(text, l1) + c1)))

  // ---- registers (C-x r) --------------------------------------------------------------------------

  private def regChar(k: String): Option[Char] = if k.length == 1 then Some(k.head) else if k == "SPC" then Some(' ') else None

  def readRegister(ed: Ed, prompt: String)(f: (Ed, Char) => Ed): Ed =
    ed.copy(await = Some(Await(prompt, (e, k) => regChar(k).fold(e.msg("Not a register name"))(c => f(e, c))))).msg(prompt)

  def copyToRegister(ed: Ed): Ed =
    val delete = ed.uarg.isDefined
    readRegister(ed, "Copy to register: ") { (e, c) =>
      region(e) match
        case None => e.msg("The mark is not set now")
        case Some((a, z)) =>
          val e2 = e.copy(regs = e.regs + (c -> Kill(t(e).substring(a, z))), posRegs = e.posRegs - c).withBuf(_.copy(mark = None))
          if delete then replace(e2, a, z, "", a) else e2.msg(s"Copied to register $c")
    }

  def copyRectangleToRegister(ed: Ed): Ed =
    readRegister(ed, "Copy rectangle to register: ") { (e, c) =>
      withRect(e)((l1, l2, c1, c2) => e.copy(regs = e.regs + (c -> Kill(Fmt.extractRect(t(e), l1, l2, c1, c2).mkString("\n"), block = true)), posRegs = e.posRegs - c).msg(s"Rectangle in register $c"))
    }

  def insertRegister(ed: Ed): Ed =
    readRegister(ed, "Insert register: ") { (e, c) =>
      getReg(e, c).orElse(e.regs.get(c)) match
        case Some(k) if k.block => insertBlock(e, k.text.split("\n", -1).toVector)
        case Some(k) =>
          val at = p(e)
          insert(e, k.text).withBuf(_.copy(point = at, mark = Some(at + k.text.length)))
        case None => e.posRegs.get(c).fold(e.msg(s"Register $c is empty"))(_ => e.msg(s"Register $c holds a position: C-x r j $c jumps to it"))
    }

  def pointToRegister(ed: Ed): Ed =
    readRegister(ed, "Point to register: ")((e, c) => e.copy(posRegs = e.posRegs + (c -> (b(e).name, p(e))), regs = e.regs - c).msg(s"Position saved in register $c"))

  def jumpToRegister(ed: Ed): Ed =
    readRegister(ed, "Jump to register: ") { (e, c) =>
      e.posRegs.get(c).fold(e.msg(s"Register $c doesn't contain a position"))((n, q) => goPos(pushJump(e), n, q))
    }

  // ---- abbrevs ------------------------------------------------------------------------------------

  /** C-x a g / C-x a l: define an abbrev for the region or the word(s) before point. */
  def addAbbrev(ed: Ed): Ed =
    val n = ed.uarg.fold(1)(_.value)
    val exp = region(ed).map((a, z) => t(ed).substring(a, z)).getOrElse {
      var a = p(ed)
      (1 to math.max(1, n)).foreach(_ => a = Text.backwardWord(t(ed), a))
      t(ed).substring(a, p(ed))
    }.trim
    if exp.isEmpty then ed.msg("No text before point to abbreviate")
    else Keys.openMini(ed.withBuf(_.copy(mark = None)), MiniKind.Prompt("abbrev"), s"Global abbrev for \"${exp.take(40)}\": ").pipe(withData(_, List(exp)))

  /** C-x a i g: the word before point is a new abbrev; ask for its expansion. */
  def inverseAddAbbrev(ed: Ed): Ed =
    val (a, z) = wordBefore(t(ed), p(ed))
    if a == z then ed.msg("No word before point")
    else Keys.openMini(ed, MiniKind.Prompt("abbrev-inverse"), s"Global expansion for \"${t(ed).substring(a, z)}\": ").pipe(withData(_, List(t(ed).substring(a, z))))

  def defineAbbrev(ed: Ed, name: String, exp: String): Ed =
    if name.trim.isEmpty || name.exists(_.isWhitespace) then ed.msg("An abbrev is one word")
    else
      val e = saveAbbrevs(ed.copy(abbrevs = ed.abbrevs + (name.trim -> exp), abbrevMode = true))
      e.msg(s"\"${name.trim}\" now expands to \"${exp.take(40)}\"${if ed.abbrevMode then "" else " (abbrev-mode on)"}")

  /** Expand the abbrev just before point, if there is one. */
  def expandAbbrev(ed: Ed): Option[Ed] =
    val (a, z) = wordBefore(t(ed), p(ed))
    if a == z then None
    else
      val w = t(ed).substring(a, z)
      ed.abbrevs.get(w).orElse(ed.abbrevs.get(w.toLowerCase)).map { exp =>
        val e = if w.nonEmpty && w.head.isUpper && exp.nonEmpty then s"${exp.head.toUpper}${exp.tail}" else exp
        replace(ed, a, z, e, a + e.length)
      }

  /** Before inserting a non-word character with abbrev-mode on. */
  def autoExpand(ed: Ed, c: String): Ed =
    if ed.abbrevMode && c.nonEmpty && !isWord(c.head) then expandAbbrev(ed).getOrElse(ed) else ed

  /** M-/: complete the word before point from words in this and other buffers; repeat for the next. */
  def dabbrev(ed: Ed): Ed =
    val text = t(ed)
    val again = ed.prevCmd == "M-/" && ed.dabbrev.exists(_._2 == p(ed))
    val (start, prefix, tried) =
      if again then
        val (s, _, pre, tr) = ed.dabbrev.get
        (s, pre, tr)
      else
        val (a, z) = wordBefore(text, p(ed))
        (a, text.substring(a, z), List(text.substring(a, z)))
    if prefix.isEmpty then ed.msg("No dynamic expansion for empty word")
    else
      def wordsIn(s: String): Vector[(Int, String)] =
        val m = java.util.regex.Pattern.compile("\\b" + java.util.regex.Pattern.quote(prefix) + "[\\p{L}\\p{N}_]+").matcher(s)
        Iterator.continually(m.find()).takeWhile(identity).map(_ => (m.start, m.group())).toVector
      val here = wordsIn(text).filter(_._1 != start)
      val before = here.filter(_._1 < start).reverse.map(_._2)
      val after = here.filter(_._1 > start).map(_._2)
      val others = ed.bufs.indices.filter(_ != ed.cur).flatMap(i => wordsIn(ed.bufs(i).text).map(_._2))
      (before ++ after ++ others).distinct.find(w => !tried.contains(w)) match
        case None => ed.msg(s"No ${if again then "further " else ""}dynamic expansion for \"$prefix\" found")
        case Some(w) =>
          val e = replace(ed, start, p(ed), w, start + w.length, snapshot = !again)
          e.copy(dabbrev = Some((start, start + w.length, prefix, tried :+ w)))

  // ---- keyboard macros ----------------------------------------------------------------------------

  def startMacro(ed: Ed): Ed =
    if ed.kmacro.isDefined then ed.msg("Already defining a keyboard macro")
    else if ed.uarg.isDefined && ed.lastKbd.nonEmpty then
      // C-u C-x (: run the last macro, then keep recording onto it
      execute(ed.copy(uarg = None), ed.lastKbd, 1).copy(kmacro = Some((None, ed.lastKbd))).msg("Appending to keyboard macro…")
    else ed.copy(kmacro = Some((None, Vector.empty))).msg("Defining keyboard macro…")

  def endMacro(ed: Ed, drop: Int): Ed =
    ed.kmacro match
      case Some((None, keys)) =>
        val ks = keys.dropRight(drop)
        ed.copy(kmacro = None, lastKbd = ks).msg(if ks.isEmpty then "Ignoring empty keyboard macro" else s"Keyboard macro defined (${ks.length} keys)")
      case Some((Some(_), _)) => ed.msg("Recording a Vim macro: q stops it")
      case None => ed.msg("Not defining a keyboard macro")

  /** C-x e: run the last macro (`n` times); keep pressing e to run it again. */
  def callMacro(ed: Ed, n: Int): Ed =
    if ed.kmacro.isDefined then endMacro(ed, 2).pipe(e => callMacro(e, n))
    else if ed.lastKbd.isEmpty then ed.msg("No keyboard macro defined")
    else execute(ed, ed.lastKbd, math.max(1, n)).msg("(Type e to repeat macro)")

  def execute(ed: Ed, keys: Vector[String], n: Int): Ed =
    if ed.executing > 8 then ed.msg("Keyboard macro nesting too deep")
    else
      val start = ed.copy(executing = ed.executing + 1, pending = Nil)
      val e = (1 to math.min(n, 1000)).foldLeft(start)((e, _) => keys.foldLeft(e)(Keys.press))
      e.copy(executing = ed.executing)

  def keysToText(keys: Seq[String]): String = keys.map {
    case "SPC" => " "
    case "RET" => "\n"
    case "TAB" => "\t"
    case "ESC" => "\u001b"
    case k if k.length == 1 => k
    case k => s"<$k>"
  }.mkString

  def textToKeys(s: String): Vector[String] =
    val out = Vector.newBuilder[String]
    var i = 0
    while i < s.length do
      val c = s.charAt(i)
      if c == '<' && s.indexOf('>', i + 2) > i + 1 && !s.substring(i + 1, s.indexOf('>', i + 2)).exists(_.isWhitespace) then
        val j = s.indexOf('>', i + 2)
        out += s.substring(i + 1, j)
        i = j + 1
      else
        out += (c match
          case ' ' => "SPC"
          case '\n' => "RET"
          case '\t' => "TAB"
          case '\u001b' => "ESC"
          case x => x.toString)
        i += 1
    out.result()

  def insertMacro(ed: Ed, name: String): Ed =
    val keys = if name == "last-kbd-macro" || name.isEmpty then Some(ed.lastKbd) else ed.named.get(name)
    keys.filter(_.nonEmpty).fold(ed.msg(s"No keyboard macro $name")) { ks =>
      insert(ed, s"(defalias '${if name.isEmpty then "last-kbd-macro" else name} (kmacro \"${ks.mkString(" ").replace("\"", "\\\"")}\"))\n")
    }

  // ---- query replace ------------------------------------------------------------------------------

  /** Expand `\&`, `\1`… (and Vim's `&`) in a replacement. */
  def expandReplacement(m: java.util.regex.Matcher, rep: String, vim: Boolean): String =
    val sb = new StringBuilder
    var i = 0
    while i < rep.length do
      val c = rep.charAt(i)
      if c == '\\' && i + 1 < rep.length then
        val d = rep.charAt(i + 1)
        if d.isDigit then { val g = d - '0'; if g <= m.groupCount then sb.append(Option(m.group(g)).getOrElse("")) }
        else if d == '&' then sb.append(if vim then "&" else m.group())
        else if d == 'n' then sb.append('\n')
        else if d == 't' then sb.append('\t')
        else sb.append(d)
        i += 2
      else if c == '&' && vim then { sb.append(m.group()); i += 1 }
      else { sb.append(c); i += 1 }
    sb.toString

  private def findFrom(text: String, q: QR, from: Int): Option[(Int, Int)] =
    Search.compile(q.pat, literal = !q.regex).flatMap { re =>
      val m = re.matcher(text)
      m.region(math.max(0, math.min(from, text.length)), math.max(0, math.min(q.end, text.length)))
      Iterator.continually(if m.find() then Some((m.start, m.end)) else None).takeWhile(_.isDefined).flatten
        .find((a, z) => z > a && (!q.perLine || Text.lineIndex(text, a) != q.lastLine))
    }

  /** Start replacing from point (or within the region / line range). */
  def startQuery(ed0: Ed, pat: String, rep: String, regex: Boolean, range: Option[(Int, Int)] = None, vim: Boolean = false, perLine: Boolean = false): Ed =
    val ed = snapshot(ed0)
    val (from, end) = range.orElse(region(ed)).getOrElse((p(ed), t(ed).length))
    val q0 = QR(pat, rep, regex, end, 0, (from, from), Nil, vim, perLine)
    findFrom(t(ed), q0, from) match
      case None => ed.withBuf(_.copy(mark = None)).msg(if vim then s"E486: Pattern not found: $pat" else "Replaced 0 occurrences")
      case Some(m) => prompt(ed.withBuf(_.copy(mark = None)).copy(qr = Some(q0.copy(cur = m)), search = Some((if regex then pat else java.util.regex.Pattern.quote(pat), true)), highlight = true).pipe(e => moveTo(e, m._1)))

  private def prompt(ed: Ed): Ed =
    ed.qr.fold(ed) { q =>
      ed.msg(if q.vim then s"replace with ${q.rep} (y/n/a/q/l/^E/^Y)?" else s"Query replacing ${q.pat} with ${q.rep}: (? for help)")
    }

  private def replaceCurrent(ed: Ed, q: QR): (Ed, QR) =
    val (a, z) = q.cur
    val text = t(ed)
    val re = Search.compile(q.pat, literal = !q.regex).get
    val m = re.matcher(text)
    m.region(a, text.length)
    val r = if m.lookingAt() && q.regex then expandReplacement(m, q.rep, q.vim) else if q.regex then q.rep else q.rep
    val e = replace(ed, a, z, r, a + r.length, snapshot = false)
    (e, q.copy(end = q.end + r.length - (z - a), count = q.count + 1, cur = (a, a + r.length), back = a :: q.back, lastLine = Text.lineIndex(t(e), a)))

  private def advance(ed: Ed, q: QR, from: Int): Ed =
    findFrom(t(ed), q, from) match
      case None => finish(ed, q)
      case Some(m) => prompt(moveTo(ed.copy(qr = Some(q.copy(cur = m))), m._1))

  private def finish(ed: Ed, q: QR): Ed =
    ed.copy(qr = None, highlight = false).msg(if q.vim then s"${q.count} substitution${if q.count == 1 then "" else "s"}" else s"Replaced ${q.count} occurrence${if q.count == 1 then "" else "s"}")

  def queryKey(ed: Ed, k: String): Ed =
    val q = ed.qr.get
    k match
      case "SPC" | "y" =>
        val (e, q2) = replaceCurrent(ed, q)
        advance(e, q2, q2.cur._2)
      case "," if !q.vim =>
        val (e, q2) = replaceCurrent(ed, q)
        e.copy(qr = Some(q2)).msg("Replaced; SPC or n to go on")
      case "DEL" | "n" => advance(ed, q, q.cur._2.max(q.cur._1 + 1))
      case "!" | "a" =>
        var e = ed
        var cur: Option[QR] = Some(q)
        while cur.isDefined do
          val (e2, q2) = replaceCurrent(e, cur.get)
          e = e2
          cur = findFrom(t(e), q2, q2.cur._2).map(m => q2.copy(cur = m))
          if cur.isEmpty then e = finish(e, q2)
        e
      case "^" if !q.vim =>
        q.back.headOption.fold(ed.msg("No previous match"))(a => moveTo(ed.copy(qr = Some(q.copy(back = q.back.drop(1), cur = (a, a)))), a).msg("Back at the previous match (SPC to go on)"))
      case "." | "l" =>
        val (e, q2) = replaceCurrent(ed, q)
        finish(e, q2)
      case "C-e" => ed.emit(Effect.Scroll(ed.winId, ScrollTo.Lines(1)))
      case "C-y" => ed.emit(Effect.Scroll(ed.winId, ScrollTo.Lines(-1)))
      case "C-l" => ed.emit(Effect.Scroll(ed.winId, ScrollTo.Center))
      case "?" | "C-h" =>
        ed.msg(if q.vim then "y replace · n skip · a all · q quit · l replace this one and quit" else "SPC/y replace · DEL/n skip · , replace & stay · ! all · ^ back · . replace & quit · RET/q quit")
      case "C-r" => ed.msg("Recursive edit isn't available here: RET to stop, then edit")
      case "RET" | "q" | "ESC" | "C-g" | "C-[" => finish(ed, q)
      case other => Keys.press(finish(ed, q), other)

  // ---- built-in shell -----------------------------------------------------------------------------

  def shellCtx(ed: Ed): Shell.Ctx = Shell.Ctx(ed.catalog.notes.map(n => (n.title, n.body)), ed.now, ed.tzMinutes)

  /** Show command output: short output in the echo area, longer in a buffer in another window. */
  def showOutput(ed: Ed, out: String, name: String = "*Shell Command Output*"): Ed =
    if out.isEmpty then ed.msg("(Shell command succeeded with no output)")
    else if !out.contains('\n') && out.length < 120 then ed.msg(out)
    else Windows.display(ed, Buf(name, Source.Help, out, saved = out, readOnly = true))

  def runShell(ed: Ed, cmd: String, mode: String, a: Int, z: Int): Ed =
    val input = if mode.startsWith("region") then t(ed).substring(math.max(0, a), math.min(z, t(ed).length)) else ""
    Shell.run(cmd, input, shellCtx(ed)) match
      case Left(err) => ed.msg(err)
      case Right(out) =>
        mode match
          case "insert" =>
            val at = p(ed)
            insert(ed, out).withBuf(_.copy(point = at, mark = Some(at + out.length)))
          case "region-replace" => replace(ed, a, z, out, a + out.length).withBuf(_.copy(mark = None))
          case _ => showOutput(ed, out)

  val ShellIntro = "# Built-in shell: type a command after $ and press RET. help lists the commands; pipes work.\n$ "

  def shell(ed: Ed): Ed =
    findBuffer(ed, "*shell*") match
      case Some(i) => switchTo(ed, i).pipe(e => moveTo(e, e.buf.text.length))
      case None    => addBuffer(ed, Buf("*shell*", Source.ShellBuf, ShellIntro, point = ShellIntro.length, saved = ShellIntro))

  /** RET in *shell*: run the `$ ` command on this line and append its output. */
  def shellReturn(ed: Ed): Option[Ed] =
    if b(ed).source != Source.ShellBuf then None
    else
      val line = Text.lineText(t(ed), p(ed))
      if !line.startsWith("$") then None
      else
        val cmd = line.drop(1).trim
        val out = if cmd.isEmpty then "" else if cmd == "clear" then "\u0000" else Shell.run(cmd, "", shellCtx(ed)).fold(identity, identity)
        val text =
          if out == "\u0000" then "$ "
          else t(ed).stripSuffix("\n") + (if out.nonEmpty then "\n" + out else "") + "\n$ "
        Some(edit(ed, _ => (text, text.length)).withBuf(x => x.copy(saved = x.text)))

  // ---- calculator (instead of Lisp) ---------------------------------------------------------------

  /** The arithmetic expression ending at point: the longest suffix of the line that evaluates. */
  def exprBefore(ed: Ed): Option[(String, String)] =
    val line = t(ed).substring(Text.lineStart(t(ed), p(ed)), p(ed))
    val starts = 0 +: line.indices.filter(i => i > 0 && " :=\t(".contains(line.charAt(i - 1)))
    starts.view.map(s => line.substring(s)).filter(_.trim.nonEmpty).flatMap(src => Calc.run(src).toOption.map(r => (src.trim, r))).headOption

  def evalLastSexp(ed: Ed): Ed =
    exprBefore(ed) match
      case None => ed.msg("No arithmetic expression before point (this editor has a calculator, not Lisp)")
      case Some((src, r)) =>
        if ed.uarg.isDefined then
          val sep = if p(ed) > 0 && !t(ed).charAt(p(ed) - 1).isWhitespace then " " else ""
          insert(ed, sep + r)
        else ed.msg(s"$src = $r")

  def evalLine(ed: Ed): Ed =
    val line = Text.lineText(t(ed), p(ed)).trim
    Calc.run(line).fold(e => ed.msg(s"Can't evaluate this line: $e"), r => ed.msg(s"$line = $r"))

  def evalRegion(ed: Ed): Ed =
    needRegion(ed) { (a, z) =>
      val rs = t(ed).substring(a, z).split("\n").filter(_.trim.nonEmpty).map(l => Calc.run(l).fold(e => s"error: $e", identity))
      ed.msg(rs.mkString("; "))
    }

  // ---- lists in buffers ---------------------------------------------------------------------------

  private[ed] def menuBuf(name: String, kind: String, header: String, rows: List[String]): Buf =
    val text = (header :: rows).mkString("\n")
    Buf(name, Source.Menu(kind), text, point = text.indexOf('\n', text.indexOf('\n') + 1) + 1, saved = text, readOnly = true)

  def listBuffers(ed0: Ed): Ed =
    val ed = ed0.synced
    val rows = ed.bufs.toList.filterNot(_.source.isInstanceOf[Source.Menu]).map(x => s"  ${if x.readOnly then "%%" else if x.modified then "**" else "--"} ${x.name}")
    val bf = menuBuf("*Buffer List*", "buffers", "#+TITLE: Buffer list\n# RET opens the buffer on this line, q closes this window.  ** modified, %% read-only", rows)
    Windows.inOther(ed, select = true)(e => openMenu(e, bf))

  def dired(ed: Ed, other: Boolean): Ed =
    val rows = ed.catalog.notes.sortBy(-_.updatedAt).map { n =>
      val (y, m, d) = civil(Math.floorDiv(n.updatedAt + ed.tzMinutes * 60000L, 86400000L))
      f"  $y%04d-$m%02d-$d%02d  ${noteName(n)}"
    }
    val bf = menuBuf("*Notes*", "notes", "#+TITLE: Notes\n# RET opens the note on this line, q closes. Notes are stored in your encrypted vault.", rows)
    if other then Windows.inOther(ed, select = true)(e => openMenu(e, bf)) else openMenu(ed, bf)

  private[ed] def openMenu(ed: Ed, bf: Buf): Ed =
    findBuffer(ed, bf.name) match
      case Some(i) => switchTo(ed, i).withBuf(_.copy(text = bf.text, saved = bf.text, point = math.min(bf.point, bf.text.length)))
      case None    => addBuffer(ed, bf)

  /** RET in a list buffer. */
  def menuOpen(ed: Ed): Option[Ed] =
    b(ed).source match
      case Source.Menu(kind) =>
        val line = Text.lineText(t(ed), p(ed))
        val name = kind match
          case "buffers" => line.drop(5).trim
          case "notes"   => line.drop(14).trim
          case _         => line.trim
        Some(
          if name.isEmpty || line.startsWith("#") then ed.msg("Nothing to open on this line")
          else if kind == "problems" then Coding.openProblem(ed, name)
          else if kind == "repo" then Coding.read(ed, name, force = false)
          else openByName(ed, name))
      case _ => None

  /** `q` in a read-only list or help buffer: close it and its window. */
  def quitWindow(ed: Ed): Ed =
    val e = killBuffer(ed)
    if Windows.count(e) > 1 then Windows.delete(e) else e

  /** Show text in a read-only buffer in another window. */
  def showList(ed: Ed, name: String, text: String): Ed = Windows.display(ed, Buf(name, Source.Help, text, saved = text, readOnly = true))

  def showRegisters(ed: Ed): Ed =
    def one(s: String) = s.replace("\n", "^J").take(60)
    val rows = (ed.ring.headOption.map(k => s"  \"\"  ${one(k.text)}").toList ++
      (('0' to '9') ++ ('a' to 'z') :+ '-').flatMap(c => ed.regs.get(c).map(k => s"  \"$c  ${if k.block then "[block] " else ""}${one(k.text)}")) ++
      List('.', ':', '/', '%').flatMap(c => getReg(ed, c).map(k => s"  \"$c  ${one(k.text)}")) ++
      ed.posRegs.toList.sortBy(_._1).map((c, v) => s"  $c   position in ${v._1}") ++
      ed.macros.toList.sortBy(_._1).map((c, ks) => s"  @$c  ${one(ks.mkString(" "))}"))
    showList(ed, "*Registers*", ("#+TITLE: Registers\n# \"x before a Vim command uses register x; C-x r s/i (Emacs) save and insert. q closes." :: rows).mkString("\n"))

  def showMarks(ed: Ed): Ed =
    val bf = b(ed)
    def at(n: String, q: Int) = { val tt = if n == bf.name then bf.text else ed.bufs.find(_.name == n).fold("")(_.text); val c = math.min(q, tt.length); s"line ${Text.lineIndex(tt, c) + 1}, col ${Text.col(tt, c)}  ${Text.lineText(tt, c).trim.take(50)}" }
    val rows = bf.marks.toList.sortBy(_._1).map((c, q) => s"  $c  ${at(bf.name, q)}") ++ ed.gmarks.toList.sortBy(_._1).map((c, v) => s"  $c  ${v._1}: ${at(v._1, v._2)}")
    showList(ed, "*Marks*", ("#+TITLE: Marks\n# m{a-z} sets a mark, `{a-z} jumps to it, '{a-z} to its line. A-Z work across buffers. q closes." :: rows).mkString("\n"))

  def showJumps(ed: Ed): Ed =
    val rows = ed.jumps.zipWithIndex.map((j, i) => s"  ${if i == ed.jumpIdx then ">" else " "} ${j._1}:${j._2}").toList
    showList(ed, "*Jumps*", ("#+TITLE: Jump list\n# C-o goes back, C-i forward. q closes." :: rows).mkString("\n"))

  def showAbbrevs(ed: Ed): Ed =
    val rows = ed.abbrevs.toList.sortBy(_._1).map((k, v) => s"  $k  →  ${v.replace("\n", "^J")}")
    showList(ed, "*Abbrevs*", (s"#+TITLE: Abbrevs (abbrev-mode ${if ed.abbrevMode then "on" else "off"})\n# Saved in the note $AbbrevNote. C-x a g defines one, :ab in Vim." :: rows).mkString("\n"))

  // ---- tags / links -------------------------------------------------------------------------------

  /** M-. and C-]: follow the link at point, or jump to a heading that mentions the word. */
  def findDefinition(ed: Ed): Ed =
    if b(ed).lang.isCode then Coding.gotoDefinition(ed) else orgDefinition(ed)

  private def orgDefinition(ed: Ed): Ed =
    val bf = b(ed)
    val start = (bf.name, bf.point)
    val line = Text.lineText(bf.text, bf.point)
    if Org.linkAt(line, Text.col(bf.text, bf.point)).isDefined then
      val e = openLink(ed)
      if e.buf.name != bf.name then e.copy(tags = start :: ed.tags) else e
    else
      Text.wordAt(bf.text, bf.point) match
        case None => ed.msg("No identifier at point")
        case Some((a, z)) =>
          val w = bf.text.substring(a, z).toLowerCase
          val ls = bf.lines
          ls.indices.find(i => i != bf.line && Org.level(ls(i)) > 0 && ls(i).toLowerCase.contains(w)) match
            case Some(i) => moveTo(pushJump(ed).copy(tags = start :: ed.tags), Text.lineOffset(bf.text, i))
            case None    => ed.msg(s"No definition found for \"$w\"")

  def popTag(ed: Ed): Ed =
    ed.tags match
      case (n, q) :: rest => goPos(ed.copy(tags = rest), n, q)
      case Nil => ed.msg("Tag stack empty")

  private def withData(e: Ed, data: List[String]): Ed = e.copy(mini = e.mini.map(_.copy(data = data)))
