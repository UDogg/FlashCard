package flashcards.core.ed

import Ed.*

/**
 * `:` commands. Ranges: `%`, `.`, `$`, `42`, `'a`, `'<,'>`, `/pat/`, `?pat?`, with `+N`/`-N` offsets.
 * Commands: files and buffers (`:w`, `:q`, `:e`, `:b`, `:ls`), windows (`:sp`, `:vs`, `:close`,
 * `:only`, `:wincmd`), lines (`:d`, `:y`, `:pu`, `:m`, `:t`, `:j`, `:>`, `:<`, `:sort`, `:normal`,
 * `:g`, `:v`), `:s` (with `c` to confirm), `:&`, marks, registers, abbreviations, `:r`, `:!`, `:echo`.
 */
object Ex:

  final private class ExError(msg: String) extends Exception(msg)

  private def fail(msg: String): Nothing = throw ExError(msg)

  /** Parse one address at `s(i)`; returns the line and where parsing stopped. */
  private def address(ed: Ed, s: String, i0: Int): Option[(Int, Int)] =
    val t = ed.buf.text
    val last = Text.lineCount(t) - 1
    val cur = ed.buf.line
    var i = i0
    def at(k: Int) = if k < s.length then s.charAt(k) else '\u0000'
    def pattern(delim: Char): String =
      val sb = new StringBuilder
      i += 1
      while i < s.length && s.charAt(i) != delim do
        if s.charAt(i) == '\\' && i + 1 < s.length && s.charAt(i + 1) == delim then { sb.append(delim); i += 2 }
        else { sb.append(s.charAt(i)); i += 1 }
      if i < s.length then i += 1
      sb.toString
    val base: Option[Int] = at(i) match
      case c if c.isDigit =>
        val j = i
        while at(i).isDigit do i += 1
        Some(s.substring(j, i).toInt - 1)
      case '.' => i += 1; Some(cur)
      case '$' => i += 1; Some(last)
      case '\'' =>
        val c = at(i + 1)
        i += 2
        val pos = c match
          case '\'' | '`' => ed.buf.marks.get('\'')
          case x if x.isUpper => ed.gmarks.get(x).filter(_._1 == ed.buf.name).map(_._2)
          case x => ed.buf.marks.get(x)
        pos.fold(fail("E20: Mark not set"))(q => Some(Text.lineIndex(t, math.min(q, t.length))))
      case '/' | '?' =>
        val fwd = at(i) == '/'
        val pat0 = pattern(at(i))
        val pat = if pat0.isEmpty then ed.search.map(_._1).getOrElse(fail("E35: No previous regular expression")) else pat0
        val from = if fwd then Text.lineEnd(t, Text.lineOffset(t, cur)) else Text.lineOffset(t, cur) - 1
        Search.next(t, pat, from, fwd).fold(fail(s"E486: Pattern not found: $pat"))(r => Some(Text.lineIndex(t, r._1)))
      case '+' | '-' => Some(cur)
      case _ => None
    base.map { b0 =>
      var b = b0
      while at(i) == '+' || at(i) == '-' do
        val sign = if at(i) == '+' then 1 else -1
        i += 1
        val j = i
        while at(i).isDigit do i += 1
        b += sign * (if i > j then s.substring(j, i).toInt else 1)
      (math.max(0, math.min(last, b)), i)
    }

  /** Range and the rest of the command line. */
  private def range(ed: Ed, s: String): (Option[(Int, Int)], String) =
    val last = Text.lineCount(ed.buf.text) - 1
    if s.startsWith("%") then (Some((0, last)), s.drop(1))
    else
      address(ed, s, 0) match
        case None => (None, s)
        case Some((a, i)) =>
          if i < s.length && (s.charAt(i) == ',' || s.charAt(i) == ';') then
            val ed2 = if s.charAt(i) == ';' then moveTo(ed, Text.lineOffset(ed.buf.text, a)) else ed
            address(ed2, s, i + 1) match
              case Some((b, j)) => (Some((math.min(a, b), math.max(a, b))), s.substring(j))
              case None => (Some((a, a)), s.substring(i + 1))
          else (Some((a, a)), s.substring(i))

  def run(ed0: Ed, raw: String): Ed =
    val ed = ed0.copy(vs = if ed0.vs == VState.Insert || ed0.vs == VState.Replace then ed0.vs else VState.Normal, blockDollar = false)
      .withBuf(_.copy(mark = None))
    try runIn(ed, raw.trim)
    catch case e: ExError => ed.msg(e.getMessage)

  private val Sub = """^(s|substitute)([^A-Za-z0-9\s"|]).*""".r

  private def runIn(ed1: Ed, input: String): Ed =
    val t = ed1.buf.text
    val lastLine = Text.lineCount(t) - 1
    val cur = ed1.buf.line
    val (rng, cmd0) = range(ed1, input)
    val cmd = cmd0.trim
    val word = cmd.takeWhile(_.isLetter) match
      case "" => cmd.takeWhile(c => c == '>' || c == '<').take(1).headOption.fold(cmd.take(1))(_ => cmd.takeWhile(c => c == '>' || c == '<'))
      case w => w
    val bang = cmd.drop(word.length).startsWith("!") && word.nonEmpty && word.head.isLetter
    val arg = cmd.drop(word.length + (if bang then 1 else 0)).trim
    val (a, b) = rng.getOrElse((cur, cur))
    def lineStartOf(l: Int) = Text.lineOffset(t, l)
    def lineEndOf(l: Int) = math.min(t.length, Text.lineEnd(t, Text.lineOffset(t, l)) + 1)
    def setLines(nl: Vector[String], cursorLine: Int): Ed =
      val nt = nl.mkString("\n")
      edit(ed1, _ => (nt, Text.firstNonBlank(nt, Text.lineOffset(nt, math.max(0, math.min(cursorLine, nl.length - 1))))))
    def regArg: (Option[Char], String) =
      if arg.nonEmpty && !arg.head.isDigit then (Some(arg.head), arg.drop(1).trim) else (None, arg)
    (word, cmd) match
      case ("", "") =>
        rng.fold(ed1)((_, l) => moveTo(pushJump(ed1), Text.firstNonBlank(t, lineStartOf(l))))
      case (_, Sub(_, _)) => substitute(ed1, rng.getOrElse((cur, cur)), cmd.dropWhile(_.isLetter))
      case ("s" | "substitute", _) => repeatSub(ed1, rng.getOrElse((cur, cur)), arg, keepFlags = false)
      case ("&", _) => repeatSub(ed1, rng.getOrElse((cur, cur)), cmd.drop(1).trim, keepFlags = cmd.startsWith("&&"))
      // ---- files, buffers, windows ----
      case ("w" | "write", _) if arg.startsWith("!") =>
        val (x, y) = rng.getOrElse((0, lastLine))
        Emacs.runShell(ed1, arg.drop(1).trim, "region-show", lineStartOf(x), lineEndOf(y))
      case ("w" | "write", _) => save(ed1)
      case ("wa" | "wall", _) => saveAll(ed1).msg("Saved all notes")
      // ---- coding mode and the repository ----
      case ("Gw" | "Gwrite" | "Gpush", _) => Coding.push(ed1, arg, bang)
      case ("Gr" | "Gread", _) => if arg.isEmpty then Coding.pull(ed1, bang) else Coding.read(ed1, arg, bang)
      case ("Gls" | "Glist", _) => Coding.list(ed1)
      case ("mak" | "make" | "cope" | "copen" | "cl" | "clist", _) => Coding.listProblems(ed1)
      case ("cn" | "cnext" | "cne", _) => Coding.nextProblem(ed1, 1)
      case ("cp" | "cprevious" | "cN" | "cNext", _) => Coding.nextProblem(ed1, -1)
      case ("Format" | "Fmt", _) => Coding.format(ed1)
      case ("Symbols" | "imenu", _) => Coding.symbolPrompt(ed1)
      case ("q" | "quit" | "clo" | "close", _) if word.startsWith("c") =>
        if Windows.count(ed1) > 1 then Windows.delete(ed1) else ed1.msg("E444: Cannot close last window")
      case ("q" | "quit", _) => Keys.quit(ed1, save = !bang)
      case ("wq" | "x" | "xit" | "exit", _) => Keys.quit(save(ed1, quiet = true), save = true)
      case ("qa" | "qall" | "quita" | "quitall" | "wqa" | "wqall" | "xa" | "xall", _) =>
        (if bang && word.startsWith("q") then ed1 else saveAll(ed1)).emit(Effect.Close)
      case ("on" | "only", _) => Windows.only(ed1)
      case ("sp" | "split", _) =>
        val e = Windows.split(ed1, side = false, focusNew = true)
        if arg.nonEmpty then openByName(e, noteArg(arg)) else e
      case ("vs" | "vsplit", _) =>
        val e = Windows.split(ed1, side = true, focusNew = true)
        if arg.nonEmpty then openByName(e, noteArg(arg)) else e
      case ("winc" | "wincmd", _) => if arg.isEmpty then ed1.msg("E471: Argument required") else Keys.windowCmd(ed1, arg.take(1), None)
      case ("e" | "edit" | "o" | "open" | "find", _) =>
        if bang then Emacs.revertBuffer(ed1)
        else if arg.isEmpty then Keys.openMini(ed1, MiniKind.FindNote, "Find note: ")
        else openByName(ed1, noteArg(arg))
      case ("ene" | "enew" | "new" | "vne" | "vnew", _) => if arg.isEmpty then Keys.openMini(ed1, MiniKind.FindNote, "New note: ") else openByName(ed1, fileName(arg.stripSuffix(".org")))
      case ("b" | "buffer", _) =>
        if arg.isEmpty then Keys.openMini(ed1, MiniKind.SwitchBuffer, "Switch to buffer: ")
        else arg.toIntOption match
          case Some(n) => if n >= 1 && n <= ed1.bufs.length then switchTo(ed1, n - 1) else ed1.msg(s"E86: Buffer $n does not exist")
          case None => bufferCandidates(ed1).find(Keys.matches(_, arg)).fold(ed1.msg(s"E94: No matching buffer for $arg"))(openByName(ed1, _))
      case ("ls" | "buffers" | "files", _) => Keys.openMini(ed1, MiniKind.SwitchBuffer, "Switch to buffer: ")
      case ("bn" | "bnext", _) => cycleBuffer(ed1, 1)
      case ("bp" | "bprevious" | "bprev" | "bN" | "bNext", _) => cycleBuffer(ed1, -1)
      case ("bd" | "bdelete" | "bw" | "bwipeout", _) => killBuffer(ed1)
      case ("noh" | "nohlsearch", _) => ed1.copy(highlight = false)
      case ("scratch", _) => scratch(ed1)
      case ("help" | "h", _) => Ed.help(ed1)
      case ("Delete" | "rm", _) => deleteNote(ed1)
      case ("delete", _) if rng.isEmpty && arg.isEmpty => deleteNote(ed1)
      case ("rename" | "saveas" | "sav", _) => if arg.isEmpty then Keys.openMini(ed1, MiniKind.RenameNote, "Rename note to: ") else renameNote(ed1, arg)
      case ("f" | "file", _) =>
        val bf = ed1.buf
        val n = Text.lineCount(bf.text)
        ed1.msg(s"\"${bf.name}\"${if bf.modified then " [Modified]" else ""} $n lines --${(bf.line + 1) * 100 / n}%--")
      case ("vi" | "visual", _) => ed1.copy(exMode = false).msg("")
      case ("emacs" | "evil", _) => toggleEvil(ed1)
      case ("set" | "se", _) => setOption(ed1, arg)
      case ("u" | "undo", _) => Ed.undo(ed1)
      case ("red" | "redo", _) => Ed.redo(ed1)
      case ("sh" | "shell" | "terminal" | "term", _) => Emacs.shell(ed1)
      case ("echo" | "ec", _) => Calc.run(arg.stripPrefix("\"").stripSuffix("\"")).fold(err => ed1.msg(s"E15: $err"), ed1.msg)
      case ("=", _) => ed1.msg((rng.fold(lastLine)(_._2) + 1).toString)
      // ---- lines ----
      case ("d" | "de" | "del" | "delete", _) =>
        val (r, rest) = regArg
        val n = rest.toIntOption
        val (x0, y0) = n.fold((a, b))(k => (b, math.min(lastLine, b + k - 1)))
        val s = lineStartOf(x0)
        val e = lineEndOf(y0)
        val (x, y) = if e == t.length && s > 0 && !t.substring(s, e).endsWith("\n") then (s - 1, e) else (s, e)
        val killed = t.substring(s, e)
        val e1 = setKill(replace(ed1.copy(reg = r), x, y, "", 0), if killed.endsWith("\n") then killed else killed + "\n", true).copy(reg = None)
        moveTo(e1, Text.firstNonBlank(e1.buf.text, math.min(Text.lineOffset(e1.buf.text, math.min(x0, Text.lineCount(e1.buf.text) - 1)), e1.buf.text.length)))
      case ("y" | "ya" | "yank", _) =>
        val (r, rest) = regArg
        val (x0, y0) = rest.toIntOption.fold((a, b))(k => (b, math.min(lastLine, b + k - 1)))
        val s = t.substring(lineStartOf(x0), lineEndOf(y0))
        setKill(ed1.copy(reg = r), if s.endsWith("\n") then s else s + "\n", true, yank = true).copy(reg = None).msg(s"${y0 - x0 + 1} line(s) yanked")
      case ("pu" | "put", _) =>
        val r = arg.headOption
        val k = r.flatMap(getReg(ed1, _)).orElse(if r.isEmpty then Some(ed1.kill) else None)
        k.filter(_.text.nonEmpty).fold(ed1.msg(s"E353: Nothing in register ${r.getOrElse('"')}")) { kk =>
          val body = kk.text.stripSuffix("\n").split("\n", -1).toVector
          val ls = Text.lines(t)
          val line = if rng.isDefined then b else cur
          val at = if bang then line else line + 1
          setLines(ls.patch(at, body, 0), at + body.length - 1)
        }
      case ("m" | "mo" | "move", _) =>
        val dest = destination(ed1, arg)
        if dest >= a && dest < b then ed1.msg("E134: Cannot move a range of lines into itself")
        else
          val ls = Text.lines(t)
          val block = ls.slice(a, b + 1)
          val without = ls.patch(a, Nil, b - a + 1)
          val at = if dest >= b then dest - block.length + 1 else dest + 1
          setLines(without.patch(at, block, 0), at + block.length - 1)
      case ("t" | "co" | "copy", _) =>
        val dest = destination(ed1, arg)
        val ls = Text.lines(t)
        val block = ls.slice(a, b + 1)
        setLines(ls.patch(dest + 1, block, 0), dest + block.length)
      case ("j" | "join", _) =>
        val (x, y) = if rng.exists((p, q) => p != q) then (a, b) else (a, math.min(lastLine, a + arg.toIntOption.fold(1)(_ - 1).max(1)))
        if x == y then ed1
        else
          val ls = Text.lines(t)
          val joined = (x + 1 to y).foldLeft(ls(x))((acc, i) => if bang then acc + ls(i) else {
            val next = ls(i).dropWhile(c => c == ' ' || c == '\t')
            if acc.isEmpty || next.isEmpty then acc + next else if next.startsWith(")") then acc + next else acc.stripTrailing() + " " + next
          })
          setLines(ls.patch(x, Vector(joined), y - x + 1), x)
      case (w, _) if w.nonEmpty && (w.head == '>' || w.head == '<') =>
        val times = w.length
        val ls = Text.lines(t)
        val (x, y) = arg.toIntOption.fold((a, b))(k => (b, math.min(lastLine, b + k - 1)))
        val nl = (x to y).foldLeft(ls) { (acc, i) =>
          val l = acc(i)
          val sw = if ed1.buf.isOrg then 2 else ed1.buf.lang.unit
          val nl1 = (1 to times).foldLeft(l) { (s, _) =>
            if ed1.buf.isOrg && Org.level(s) > 0 then (if w.head == '>' then "*" + s else if Org.level(s) > 1 then s.drop(1) else s)
            else if s.isEmpty then s
            else if w.head == '>' then " " * sw + s
            else s.drop(math.min(sw, s.takeWhile(_ == ' ').length))
          }
          acc.updated(i, nl1)
        }
        setLines(nl, y)
      case _ if word == "k" || word == "ma" || word == "mark" || (word.length == 2 && word.head == 'k') =>
        val c = if word.length == 2 && word.head == 'k' then Some(word(1)) else arg.headOption
        c match
          case Some(ch) if ch.isLower || ch == '\'' => ed1.withBuf(x => x.copy(marks = x.marks + (ch -> lineStartOf(b))))
          case Some(ch) if ch.isUpper => ed1.copy(gmarks = ed1.gmarks + (ch -> (ed1.buf.name, lineStartOf(b))))
          case _ => ed1.msg("E191: Argument must be a letter or forward/backward quote")
      case ("delm" | "delmarks", _) =>
        if bang then ed1.withBuf(_.copy(marks = ed1.buf.marks.filterNot(_._1.isLower)))
        else
          val names = expandMarks(arg)
          ed1.withBuf(x => x.copy(marks = x.marks -- names)).copy(gmarks = ed1.gmarks -- names)
      case ("marks", _) => Emacs.showMarks(ed1)
      case ("reg" | "registers" | "di" | "display", _) => Emacs.showRegisters(ed1)
      case ("ju" | "jumps", _) => Emacs.showJumps(ed1)
      case ("changes", _) =>
        val bf = ed1.buf
        val rows = bf.changes.zipWithIndex.map((q, i) => s"  ${if i == bf.changeIdx then ">" else " "} line ${Text.lineIndex(bf.text, math.min(q, bf.text.length)) + 1}: ${Text.lineText(bf.text, math.min(q, bf.text.length)).trim.take(60)}").toList
        Emacs.showList(ed1, "*Changes*", ("#+TITLE: Change list\n# g; goes back, g, forward. q closes." :: rows).mkString("\n"))
      case ("ab" | "abbreviate" | "iab" | "iabbrev" | "ca" | "cabbrev", _) =>
        arg.split("\\s+", 2) match
          case Array("") => Emacs.showAbbrevs(ed1)
          case Array(n) => ed1.abbrevs.get(n).fold(ed1.msg("No abbreviation found"))(v => ed1.msg(s"$n  $v"))
          case Array(n, v) => Emacs.defineAbbrev(ed1, n, v)
      case ("una" | "unabbreviate" | "iuna" | "iunabbrev", _) =>
        if ed1.abbrevs.contains(arg) then saveAbbrevs(ed1.copy(abbrevs = ed1.abbrevs - arg)).msg(s"Removed $arg") else ed1.msg("E24: No such abbreviation")
      case ("abc" | "abclear" | "iabc" | "iabclear", _) => saveAbbrevs(ed1.copy(abbrevs = Map.empty)).msg("Abbreviations cleared")
      case ("sor" | "sort", _) => sort(ed1, rng.getOrElse((0, lastLine)), arg, bang)
      case ("norm" | "normal", _) =>
        if arg.isEmpty then ed1.msg("E471: Argument required")
        else perLine(ed1, { val (x, y) = rng.getOrElse((cur, cur)); (x to y).toSet })(e => normal(e, arg))
      case ("g" | "global" | "v" | "vglobal", _) => global(ed1, rng.getOrElse((0, lastLine)), arg, invert = bang || word.startsWith("v"))
      case ("r" | "read", _) =>
        val line = if rng.isDefined then b else cur
        if arg.startsWith("!") then
          Shell.run(arg.drop(1).trim, "", Emacs.shellCtx(ed1)).fold(ed1.msg, out => insertLines(ed1, line, out))
        else if arg.isEmpty then ed1.msg("E32: No file name")
        else ed1.catalog.notes.find(n => n.title.equalsIgnoreCase(arg.stripSuffix(".org")) || noteName(n) == arg)
          .fold(ed1.msg(s"E484: Can't open note $arg"))(n => insertLines(ed1, line, n.body))
      case ("!", _) =>
        val c = cmd.drop(1).trim
        if c.isEmpty then ed1.msg("E471: Argument required")
        else rng match
          case Some((x, y)) =>
            val s = lineStartOf(x)
            val e0 = lineEndOf(y)
            val e = if e0 > s && t.charAt(e0 - 1) == '\n' then e0 - 1 else e0
            Shell.run(c, t.substring(s, e), Emacs.shellCtx(ed1)) match
              case Left(err) => ed1.msg(err)
              case Right(out) => replace(ed1, s, e, out.stripSuffix("\n"), s).msg(s"${y - x + 1} lines filtered")
          case None => Emacs.runShell(ed1, c, "show", 0, 0)
      case _ => ed1.msg(s"E492: Not an editor command: $input")

  private def noteArg(arg: String): String = if arg.startsWith("*") then arg else fileName(arg)

  private def destination(ed: Ed, arg: String): Int =
    val s = arg.trim
    if s == "0" then -1
    else address(ed, s, 0).fold(fail("E14: Invalid address"))(_._1)

  private def expandMarks(arg: String): Set[Char] =
    val out = scala.collection.mutable.Set.empty[Char]
    val s = arg.replace(" ", "")
    var i = 0
    while i < s.length do
      if i + 2 < s.length && s.charAt(i + 1) == '-' then { (s.charAt(i) to s.charAt(i + 2)).foreach(out += _); i += 3 }
      else { out += s.charAt(i); i += 1 }
    out.toSet

  private def insertLines(ed: Ed, line: Int, text: String): Ed =
    val ls = Text.lines(ed.buf.text)
    val body = text.stripSuffix("\n").split("\n", -1).toVector
    val nl = ls.patch(line + 1, body, 0)
    val nt = nl.mkString("\n")
    edit(ed, _ => (nt, Text.lineOffset(nt, line + 1)))

  private def setOption(ed: Ed, arg: String): Ed =
    arg.split("\\s+").filter(_.nonEmpty).foldLeft(ed) { (e, o) =>
      o match
        case "nu" | "number" | "rnu" | "relativenumber" => e.copy(lineNumbers = true)
        case "nonu" | "nonumber" | "nornu" | "norelativenumber" => e.copy(lineNumbers = false)
        case "wrap" => e.copy(wrap = true)
        case "nowrap" => e.copy(wrap = false)
        case "ro" | "readonly" => e.withBuf(_.copy(readOnly = true))
        case "noro" | "noreadonly" => if e.buf.source == Source.Help then e else e.withBuf(_.copy(readOnly = false))
        case "hls" | "hlsearch" => e.copy(highlight = true)
        case "nohls" | "nohlsearch" => e.copy(highlight = false)
        case x if x.startsWith("tw=") || x.startsWith("textwidth=") =>
          x.dropWhile(_ != '=').drop(1).toIntOption.fold(e.msg(s"E521: Number required after =: $x"))(n => e.copy(fillColumn = if n <= 0 then 79 else n))
        case x if x == "tw?" || x == "textwidth?" => e.msg(s"textwidth=${e.fillColumn}")
        case other => e.msg(s"E518: Unknown option: $other")
    }

  private def sort(ed: Ed, rng: (Int, Int), flags: String, reverse: Boolean): Ed =
    val (a, b) = rng
    val ls = Text.lines(ed.buf.text)
    val slice = ls.slice(a, b + 1)
    val ic = flags.contains("i")
    def num(s: String): Double = "-?\\d+(\\.\\d+)?".r.findFirstIn(s).map(_.toDouble).getOrElse(Double.NegativeInfinity)
    val sorted0 =
      if flags.contains("n") then slice.sortBy(num)
      else if ic then slice.sortBy(_.toLowerCase)
      else slice.sorted
    val sorted1 = if reverse then sorted0.reverse else sorted0
    val sorted = if flags.contains("u") then sorted1.distinctBy(s => if ic then s.toLowerCase else s) else sorted1
    val nt = (ls.take(a) ++ sorted ++ ls.drop(b + 1)).mkString("\n")
    edit(ed, e => (nt, math.min(e.point, nt.length)))

  // ---- :s --------------------------------------------------------------------------------------------

  private def splitUnescaped(s: String, d: Char): List[String] =
    val out = scala.collection.mutable.ListBuffer.empty[String]
    val sb = new StringBuilder
    var i = 0
    while i < s.length do
      val c = s.charAt(i)
      if c == '\\' && i + 1 < s.length && s.charAt(i + 1) == d then { sb.append(d); i += 2 }
      else if c == '\\' && i + 1 < s.length then { sb.append(c).append(s.charAt(i + 1)); i += 2 }
      else if c == d then { out += sb.toString; sb.clear(); i += 1 }
      else { sb.append(c); i += 1 }
    out += sb.toString
    out.toList

  /** `body` starts with the delimiter: `/pat/rep/flags`. */
  private def substitute(ed: Ed, rng: (Int, Int), body: String): Ed =
    val d = body.head
    val parts = splitUnescaped(body.drop(1), d)
    val pat0 = parts.headOption.getOrElse("")
    val rep = parts.lift(1).getOrElse("")
    val flags = parts.lift(2).getOrElse("").trim
    val pat = if pat0.isEmpty then ed.search.map(_._1).getOrElse(fail("E35: No previous regular expression")) else pat0
    run3(ed.copy(lastSub = Some((pat, rep, flags))), rng, pat, rep, flags)

  private def repeatSub(ed: Ed, rng: (Int, Int), extra: String, keepFlags: Boolean): Ed =
    ed.lastSub.fold(ed.msg("E35: No previous regular expression")) { (pat, rep, flags) =>
      run3(ed, rng, pat, rep, (if keepFlags then flags else "") + extra.filter(_.isLetter))
    }

  private def run3(ed: Ed, rng: (Int, Int), pat: String, rep: String, flags: String): Ed =
    val p = if flags.contains("i") then "(?i)" + pat else if flags.contains("I") then pat else pat
    val t = ed.buf.text
    val (a, b) = rng
    if flags.contains("c") then
      val s = Text.lineOffset(t, a)
      val e = math.min(t.length, Text.lineEnd(t, Text.lineOffset(t, b)))
      Emacs.startQuery(ed, p, rep, regex = true, range = Some((s, e)), vim = true, perLine = !flags.contains("g")).copy(search = Some((pat, true)))
    else
      Search.compile(p) match
        case None => ed.msg(s"E486: Pattern not found: $pat")
        case Some(re) =>
          val ls = Text.lines(t)
          var count = 0
          var lastChanged = -1
          val all = flags.contains("g")
          val nl = ls.zipWithIndex.map { (l, i) =>
            if i < a || i > b then l
            else
              val m = re.matcher(l)
              val sb = new StringBuilder
              var last = 0
              var any = false
              var go = m.find()
              while go do
                sb.append(l.substring(last, m.start)).append(Emacs.expandReplacement(m, rep, vim = true))
                last = m.end
                count += 1
                any = true
                go = all && (if m.end == m.start then m.end < l.length && m.find(m.end + 1) else m.find())
              if any then { lastChanged = i; sb.append(l.substring(last)).toString } else l
          }
          if count == 0 then ed.msg(s"E486: Pattern not found: $pat")
          else
            val nt = nl.mkString("\n")
            val line = Text.lineOffset(nt, math.min(lastChanged, Text.lineCount(nt) - 1))
            edit(ed, _ => (nt, Text.firstNonBlank(nt, line))).copy(search = Some((pat, true)), highlight = true)
              .msg(if count > 1 then s"$count substitutions" else "")

  // ---- :g and :normal --------------------------------------------------------------------------------

  private val Tag = '\u0000'

  /**
   * Run `f` once on each line in `lines` (cursor at the line's start), top to bottom, even when
   * earlier runs add, delete or move lines; the whole thing is one undo step.
   */
  private def perLine(ed: Ed, lines: Set[Int])(f: Ed => Ed): Ed =
    if lines.isEmpty then ed
    else
      val orig = ed.buf
      val ls = orig.lines
      val tagged = ls.zipWithIndex.map((l, i) => if lines(i) then s"$Tag$l" else l).mkString("\n")
      var e = edit(ed, _ => (tagged, orig.point), snapshot = false)
      var guard = 0
      var next = e.buf.text.indexOf(s"\n$Tag") match
        case -1 => if e.buf.text.startsWith(Tag.toString) then 0 else -1
        case i => if e.buf.text.startsWith(Tag.toString) then 0 else i + 1
      while next >= 0 && guard < 10000 do
        guard += 1
        e = replace(e, next, next + 1, "", next, snapshot = false)
        e = f(e.copy(vs = VState.Normal, mini = None))
        val tt = e.buf.text
        next = if tt.startsWith(Tag.toString) then 0 else tt.indexOf(s"\n$Tag") match
          case -1 => -1
          case i => i + 1
      val clean = e.buf.text.replace(Tag.toString, "")
      val out = if clean != e.buf.text then edit(e, x => (clean, math.min(x.point, clean.length)), snapshot = false) else e
      if out.buf.text == orig.text then out.withBuf(_.copy(undo = orig.undo, redo = orig.redo))
      else out.withBuf(_.copy(undo = (Snap(orig.text, orig.point) :: orig.undo).take(200), redo = Nil))

  private def normal(ed: Ed, keys: String): Ed =
    val ks = Emacs.textToKeys(keys)
    val e = ks.foldLeft(ed.copy(pending = Nil))(Keys.press)
    val e2 = if e.mini.isDefined then e.copy(mini = None) else e
    if e2.vs != VState.Normal && !e2.emacsKeys then Keys.press(e2.copy(pending = Nil), "ESC") else e2.copy(pending = Nil)

  private def global(ed: Ed, rng: (Int, Int), arg: String, invert: Boolean): Ed =
    if arg.isEmpty then fail("E35: No previous regular expression")
    val d = arg.head
    val parts = splitUnescaped(arg.drop(1), d)
    val pat0 = parts.headOption.getOrElse("")
    val cmd = arg.drop(1).drop(pat0.length + 1).trim match
      case "" => "p"
      case c => c
    val pat = if pat0.isEmpty then ed.search.map(_._1).getOrElse(fail("E35: No previous regular expression")) else pat0
    val re = Search.compile(pat).getOrElse(fail(s"E486: Pattern not found: $pat"))
    val ls = ed.buf.lines
    val (a, b) = rng
    val hits = (a to b).filter(i => re.matcher(ls(i)).find() != invert).toSet
    if hits.isEmpty then ed.msg(s"Pattern not found: $pat")
    else if cmd == "p" || cmd == "print" || cmd == "#" || cmd == "nu" then
      Emacs.showList(ed, "*Global*", (s"#+TITLE: Lines matching $pat" :: hits.toList.sorted.map(i => s"${i + 1}: ${ls(i)}")).mkString("\n"))
    else
      val before = Text.lineCount(ed.buf.text)
      val out = perLine(ed, hits)(e => runIn(e, cmd).copy(exMode = ed.exMode))
      val after = Text.lineCount(out.buf.text)
      out.msg(if after < before then s"${before - after} fewer lines" else if after > before then s"${after - before} more lines" else out.message)
