package flashcards.core.ed

import Ed.*

/** `:` commands: `:w`, `:q`, `:wq`, `:e note`, `:b name`, `:ls`, `:bd`, `:s/a/b/g`, `:%s`, `:noh`, `:set`, `:42`. */
object Ex:
  private val Sub = """^s(.)(.*)$""".r

  def run(ed0: Ed, raw: String): Ed =
    val ed = ed0.copy(vs = if ed0.vs == VState.Visual || ed0.vs == VState.VisualLine then VState.Normal else ed0.vs)
    val input = raw.trim
    val t = ed.buf.text
    val lastLine = Text.lineCount(t) - 1
    val cur = ed.buf.line
    // range
    val (range, cmd) =
      if input.startsWith("%") then (Some((0, lastLine)), input.drop(1))
      else if input.startsWith("'<,'>") then
        val m = ed0.buf.mark.getOrElse(ed0.buf.point)
        val a = Text.lineIndex(t, math.min(m, ed0.buf.point))
        val b = Text.lineIndex(t, math.max(m, ed0.buf.point))
        (Some((a, b)), input.drop(5))
      else
        val R = """^(\d+|\.|\$)(?:,(\d+|\.|\$))?(.*)$""".r
        input match
          case R(a, b, rest) =>
            def num(x: String) = x match
              case "." => cur
              case "$" => lastLine
              case n   => (n.toInt - 1).max(0).min(lastLine)
            (Some((num(a), Option(b).map(num).getOrElse(num(a)))), rest)
          case _ => (None, input)
    val ed1 = ed.withBuf(_.copy(mark = None))
    val word = cmd.takeWhile(c => c.isLetter || c == '!')
    val arg = cmd.drop(word.length).trim
    (word, cmd) match
      case ("", "") =>
        range.fold(ed1)((a, _) => moveTo(ed1, Text.firstNonBlank(t, Text.lineOffset(t, a))))
      case ("w" | "write", _) => save(ed1)
      case ("wa" | "wall", _) => saveAll(ed1).msg("Saved all notes")
      case ("q" | "quit" | "x" | "wq" | "xit" | "exit" | "wqa" | "qa" | "xa", _) => saveAll(ed1).emit(Effect.Close)
      case ("q!" | "qa!", _) => ed1.emit(Effect.Close)
      case ("e" | "edit" | "o" | "open" | "find", _) =>
        if arg.isEmpty then Keys.openMini(ed1, MiniKind.FindNote, "Find note: ") else openByName(ed1, if arg.endsWith(".org") || arg.startsWith("*") then arg else arg + ".org")
      case ("new" | "enew" | "vnew", _) => if arg.isEmpty then Keys.openMini(ed1, MiniKind.FindNote, "New note: ") else openByName(ed1, arg.stripSuffix(".org") + ".org")
      case ("b" | "buffer", _) =>
        if arg.isEmpty then Keys.openMini(ed1, MiniKind.SwitchBuffer, "Switch to buffer: ")
        else
          bufferCandidates(ed1).find(Keys.matches(_, arg)).fold(ed1.msg(s"No matching buffer for $arg"))(openByName(ed1, _))
      case ("ls" | "buffers" | "files", _) => Keys.openMini(ed1, MiniKind.SwitchBuffer, "Switch to buffer: ")
      case ("bn" | "bnext", _) => cycleBuffer(ed1, 1)
      case ("bp" | "bprevious" | "bprev" | "bN", _) => cycleBuffer(ed1, -1)
      case ("bd" | "bdelete" | "bw" | "bwipeout" | "bd!", _) => killBuffer(ed1)
      case ("noh" | "nohlsearch", _) => ed1.copy(highlight = false)
      case ("scratch", _) => scratch(ed1)
      case ("help" | "h", _) => Ed.help(ed1)
      case ("delete" | "Delete" | "rm", _) if range.isEmpty => deleteNote(ed1)
      case ("rename" | "saveas" | "sav", _) => if arg.isEmpty then Keys.openMini(ed1, MiniKind.RenameNote, "Rename note to: ") else renameNote(ed1, arg)
      case ("set" | "se", _) =>
        arg match
          case "nu" | "number" | "rnu" | "relativenumber" => ed1.copy(lineNumbers = true)
          case "nonu" | "nonumber" | "nornu" | "norelativenumber" => ed1.copy(lineNumbers = false)
          case "wrap" => ed1.copy(wrap = true)
          case "nowrap" => ed1.copy(wrap = false)
          case "ro" | "readonly" => ed1.withBuf(_.copy(readOnly = true))
          case "noro" | "noreadonly" => if ed1.buf.source == Source.Help then ed1 else ed1.withBuf(_.copy(readOnly = false))
          case other => ed1.msg(s"Unknown option: $other")
      case ("emacs" | "evil", _) => toggleEvil(ed1)
      case ("d" | "delete", _) =>
        val (a, b) = range.getOrElse((cur, cur))
        val s = Text.lineOffset(t, a)
        val e = math.min(t.length, Text.lineEnd(t, Text.lineOffset(t, b)) + 1)
        val (x, y) = if e == t.length && s > 0 && !t.substring(s, e).endsWith("\n") then (s - 1, e) else (s, e)
        setKill(replace(ed1, x, y, "", math.min(x + (if x < s then 1 else 0), t.length - (y - x))), t.substring(s, e), true)
      case ("sort", _) =>
        val (a, b) = range.getOrElse((0, lastLine))
        val ls = Text.lines(t)
        val sorted = ls.slice(a, b + 1).sorted
        val nt = (ls.take(a) ++ sorted ++ ls.drop(b + 1)).mkString("\n")
        edit(ed1, e => (nt, e.point))
      case ("s" | "substitute", _) | (_, Sub(_, _)) =>
        substitute(ed1, range.getOrElse((cur, cur)), cmd)
      case _ => ed1.msg(s"Not an editor command: $input")

  private def substitute(ed: Ed, range: (Int, Int), cmd: String): Ed =
    val body = cmd.dropWhile(_.isLetter)
    if body.isEmpty then ed.msg("E35: No previous regular expression")
    else
      val d = body.head
      val parts = splitUnescaped(body.drop(1), d)
      val pat = parts.headOption.getOrElse("")
      val rep = parts.lift(1).getOrElse("")
      val flags = parts.lift(2).getOrElse("")
      Search.compile(if pat.isEmpty then ed.search.map(_._1).getOrElse("") else pat) match
        case None => ed.msg("E35: No previous regular expression")
        case Some(re0) =>
          val re = if flags.contains("i") then java.util.regex.Pattern.compile(re0.pattern, re0.flags | java.util.regex.Pattern.CASE_INSENSITIVE) else re0
          val t = ed.buf.text
          val ls = Text.lines(t)
          val (a, b) = range
          var count = 0
          val repJava = rep.replace("\\&", "\u0001").replace("$", "\\$").replace("&", "$0").replace("\u0001", "&").replaceAll("""\\(\d)""", "\\$$1")
          val nl = ls.zipWithIndex.map { (l, i) =>
            if i < a || i > b then l
            else
              val m = re.matcher(l)
              if !m.find() then l
              else
                m.reset()
                val sb = new StringBuffer
                var any = true
                var first = true
                while any && m.find() do
                  if first || flags.contains("g") then
                    m.appendReplacement(sb, repJava.replace("\\n", "\n"))
                    count += 1
                  first = false
                  any = flags.contains("g")
                m.appendTail(sb)
                sb.toString
          }
          if count == 0 then ed.msg(s"E486: Pattern not found: $pat")
          else
            val nt = nl.mkString("\n")
            edit(ed, _ => (nt, Text.firstNonBlank(nt, Text.lineOffset(nt, b)))).copy(search = Some((pat, true))).msg(s"$count substitution(s)")

  private def splitUnescaped(s: String, d: Char): List[String] =
    val out = scala.collection.mutable.ListBuffer.empty[String]
    val sb = new StringBuilder
    var i = 0
    while i < s.length do
      val c = s.charAt(i)
      if c == '\\' && i + 1 < s.length && s.charAt(i + 1) == d then { sb.append(d); i += 2 }
      else if c == d then { out += sb.toString; sb.clear(); i += 1 }
      else { sb.append(c); i += 1 }
    out += sb.toString
    out.toList
