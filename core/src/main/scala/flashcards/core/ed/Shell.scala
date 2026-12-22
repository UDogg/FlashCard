package flashcards.core.ed

/**
 * Browsers cannot run programs, so the editor ships a few Unix-style text filters instead. They
 * back Vim's `!` and `:r !`, Emacs's `M-!` and `M-|`, and the `*shell*` buffer. Pipelines with
 * `|` work: `grep -i verb | sort | uniq -c`.
 */
object Shell:
  final case class Ctx(notes: List[(String, String)] = Nil, now: Long = 0L, tzMinutes: Int = 0)

  val help: String =
    """Built-in commands (pipelines with | work):
      |  sort [-r] [-n] [-u] [-f]    uniq [-c] [-d] [-i]     tac  rev  cat [NOTE]  nl
      |  head [-n N]  tail [-n N]   wc [-l|-w|-c]          grep [-v] [-i] [-c] [-n] PATTERN
      |  tr [-d] [-s] SET1 [SET2]    cut -d D -f LIST | -c LIST   column -t [-s SEP]
      |  fmt [-w N]   sed s/a/b/[gi]   seq [FIRST [STEP]] LAST   shuf   bc   echo TEXT
      |  date [+FORMAT]   ls (notes)   help""".stripMargin

  /** Run `cmdline` with `input`; Left is an error message. */
  def run(cmdline: String, input: String, ctx: Ctx = Ctx()): Either[String, String] =
    val stages = splitPipes(cmdline).map(_.trim).filter(_.nonEmpty)
    if stages.isEmpty then Left("No command")
    else stages.foldLeft[Either[String, String]](Right(input))((acc, st) => acc.flatMap(in => stage(st, in, ctx)))

  private def splitPipes(s: String): List[String] =
    val out = scala.collection.mutable.ListBuffer.empty[String]
    val sb = new StringBuilder
    var q: Char = 0
    s.foreach { c =>
      if q != 0 then { if c == q then q = 0; sb.append(c) }
      else if c == '\'' || c == '"' then { q = c; sb.append(c) }
      else if c == '|' then { out += sb.toString; sb.clear() }
      else sb.append(c)
    }
    out += sb.toString
    out.toList

  /** Split words, honouring quotes and backslashes. */
  def words(s: String): List[String] =
    val out = scala.collection.mutable.ListBuffer.empty[String]
    val sb = new StringBuilder
    var q: Char = 0
    var has = false
    var i = 0
    while i < s.length do
      val c = s.charAt(i)
      if q != 0 then
        if c == q then q = 0 else if c == '\\' && q == '"' && i + 1 < s.length then { i += 1; sb.append(s.charAt(i)) } else sb.append(c)
      else if c == '\'' || c == '"' then { q = c; has = true }
      else if c == '\\' && i + 1 < s.length then { i += 1; sb.append(s.charAt(i)); has = true }
      else if c.isWhitespace then { if has || sb.nonEmpty then out += sb.toString; sb.clear(); has = false }
      else { sb.append(c); has = true }
      i += 1
    if has || sb.nonEmpty then out += sb.toString
    out.toList

  private def lines(in: String): Vector[String] =
    if in.isEmpty then Vector.empty else in.stripSuffix("\n").split("\n", -1).toVector
  private def out(ls: Seq[String]): Either[String, String] = Right(ls.mkString("\n"))

  private final case class Opts(flags: Set[Char], vals: Map[Char, String], args: List[String])

  /** Parse `-abc`, `-n 5`, `-n5`; `valued` flags take a value. */
  private def opts(ws: List[String], valued: Set[Char]): Opts =
    var flags = Set.empty[Char]
    var vals = Map.empty[Char, String]
    var rest = ws
    var args = List.empty[String]
    while rest.nonEmpty do
      val w = rest.head
      rest = rest.tail
      if w.startsWith("-") && w.length > 1 && !w.drop(1).forall(_.isDigit) && args.isEmpty then
        var j = 1
        var stop = false
        while j < w.length && !stop do
          val c = w.charAt(j)
          if valued(c) then
            val v = if j + 1 < w.length then w.substring(j + 1) else { val x = rest.headOption.getOrElse(""); rest = rest.drop(1); x }
            vals += c -> v
            stop = true
          else flags += c
          j += 1
      else if w.startsWith("-") && w.drop(1).forall(_.isDigit) && w.length > 1 && args.isEmpty then vals += 'n' -> w.drop(1)
      else args :+= w
    Opts(flags, vals, args)

  private def int(s: String, d: Int): Int = s.toIntOption.getOrElse(d)

  private def stage(cmd: String, in: String, ctx: Ctx): Either[String, String] =
    words(cmd) match
      case Nil => Right(in)
      case name :: ws =>
        val ls = lines(in)
        name match
          case "cat" =>
            if ws.isEmpty then Right(in)
            else
              ws.map(n => ctx.notes.find((t, _) => t.equalsIgnoreCase(n.stripSuffix(".org"))).map(_._2).toRight(s"cat: $n: no such note"))
                .foldLeft[Either[String, List[String]]](Right(Nil))((a, b) => a.flatMap(xs => b.map(xs :+ _))).map(_.mkString("\n"))
          case "ls" => out(ctx.notes.map((t, _) => Ed.fileName(t)).sorted)
          case "echo" => Right(ws.mkString(" "))
          case "help" => Right(help)
          case "tac" => out(ls.reverse)
          case "rev" => out(ls.map(_.reverse))
          case "shuf" => out(scala.util.Random.shuffle(ls))
          case "nl" =>
            val o = opts(ws, Set('w'))
            var n = 0
            out(ls.map(l => if l.trim.isEmpty then l else { n += 1; s"${n.toString.reverse.padTo(int(o.vals.getOrElse('w', "6"), 6), ' ').reverse}\t$l" }))
          case "sort" =>
            val o = opts(ws, Set('k', 't'))
            val key: String => String = o.vals.get('k').flatMap(_.takeWhile(_.isDigit).toIntOption) match
              case Some(k) =>
                val sep = o.vals.get('t')
                l => sep.fold(l.trim.split("\\s+"))(s => l.split(java.util.regex.Pattern.quote(s), -1)).lift(k - 1).getOrElse("")
              case None => identity
            val ord: Ordering[String] =
              if o.flags('n') then Ordering.by((l: String) => key(l).trim.takeWhile(c => c.isDigit || c == '.' || c == '-').toDoubleOption.getOrElse(0.0))
              else if o.flags('f') then Ordering.by((l: String) => key(l).toLowerCase)
              else Ordering.by(key)
            val sorted = ls.sorted(using ord)
            val r = if o.flags('r') then sorted.reverse else sorted
            out(if o.flags('u') then r.distinctBy(l => if o.flags('f') then key(l).toLowerCase else key(l)) else r)
          case "uniq" =>
            val o = opts(ws, Set.empty)
            val norm: String => String = if o.flags('i') then _.toLowerCase else identity
            val groups = ls.foldLeft(Vector.empty[(String, Int)]) { (acc, l) =>
              acc.lastOption match
                case Some((p, n)) if norm(p) == norm(l) => acc.updated(acc.length - 1, (p, n + 1))
                case _ => acc :+ (l, 1)
            }
            val kept = if o.flags('d') then groups.filter(_._2 > 1) else groups
            out(kept.map((l, n) => if o.flags('c') then f"$n%7d $l" else l))
          case "head" | "tail" =>
            val o = opts(ws, Set('n'))
            val n = int(o.vals.getOrElse('n', "10"), 10)
            out(if name == "head" then ls.take(n) else ls.takeRight(n))
          case "wc" =>
            val o = opts(ws, Set.empty)
            val (l, w, c) = (ls.length, ls.map(_.split("\\s+").count(_.nonEmpty)).sum, in.length)
            Right(
              if o.flags('l') then l.toString else if o.flags('w') then w.toString else if o.flags('c') || o.flags('m') then c.toString
              else f"$l%7d $w%7d $c%7d"
            )
          case "grep" =>
            val o = opts(ws, Set('e'))
            val pat = o.vals.get('e').orElse(o.args.headOption)
            pat match
              case None => Left("grep: no pattern")
              case Some(p) =>
                val re =
                  try java.util.regex.Pattern.compile(if o.flags('F') then java.util.regex.Pattern.quote(p) else p, if o.flags('i') then java.util.regex.Pattern.CASE_INSENSITIVE | java.util.regex.Pattern.UNICODE_CASE else 0)
                  catch case _: Throwable => java.util.regex.Pattern.compile(java.util.regex.Pattern.quote(p))
                val hits = ls.zipWithIndex.filter((l, _) => re.matcher(l).find() != o.flags('v'))
                if o.flags('c') then Right(hits.length.toString)
                else if o.flags('o') then out(hits.flatMap((l, _) => { val m = re.matcher(l); Iterator.continually(m.find()).takeWhile(identity).map(_ => m.group()).toVector }))
                else out(hits.map((l, i) => if o.flags('n') then s"${i + 1}:$l" else l))
          case "tr" =>
            val o = opts(ws, Set.empty)
            def expand(set: String): String =
              val s = set.replace("[:upper:]", "A-Z").replace("[:lower:]", "a-z").replace("[:digit:]", "0-9")
                .replace("[:alpha:]", "a-zA-Z").replace("[:alnum:]", "a-zA-Z0-9").replace("[:space:]", " \t\n").replace("[:punct:]", "!-/:-@[-`{-~")
                .replace("\\n", "\n").replace("\\t", "\t")
              val sb = new StringBuilder
              var i = 0
              while i < s.length do
                if i + 2 < s.length && s.charAt(i + 1) == '-' then { (s.charAt(i) to s.charAt(i + 2)).foreach(sb.append); i += 3 }
                else { sb.append(s.charAt(i)); i += 1 }
              sb.toString
            o.args match
              case Nil => Left("tr: missing operand")
              case a :: rest =>
                val s1 = expand(a)
                val mapped =
                  if o.flags('d') then in.filterNot(s1.contains(_))
                  else rest.headOption.map(expand) match
                    case Some(s2) if s2.nonEmpty => in.map(c => s1.indexOf(c) match { case -1 => c; case i => s2.charAt(math.min(i, s2.length - 1)) })
                    case _ => in
                val squeezeSet = if o.flags('s') then (if o.flags('d') then rest.headOption.map(expand).getOrElse("") else rest.headOption.map(expand).getOrElse(s1)) else ""
                Right(if squeezeSet.isEmpty then mapped else mapped.foldLeft(new StringBuilder)((sb, c) => if sb.nonEmpty && sb.last == c && squeezeSet.contains(c) then sb else sb.append(c)).toString)
          case "cut" =>
            val o = opts(ws, Set('d', 'f', 'c'))
            def list(spec: String): Int => Boolean =
              val parts = spec.split(",").toList.map { p =>
                p.split("-", -1) match
                  case Array(a)    => (int(a, 1), int(a, 1))
                  case Array(a, b) => (if a.isEmpty then 1 else int(a, 1), if b.isEmpty then Int.MaxValue else int(b, Int.MaxValue))
                  case _           => (1, 0)
              }
              i => parts.exists((a, b) => i >= a && i <= b)
            (o.vals.get('f'), o.vals.get('c')) match
              case (Some(f), _) =>
                val d = o.vals.getOrElse('d', "\t")
                val keep = list(f)
                out(ls.map(l => l.split(java.util.regex.Pattern.quote(d), -1).zipWithIndex.filter((_, i) => keep(i + 1)).map(_._1).mkString(d)))
              case (None, Some(c)) =>
                val keep = list(c)
                out(ls.map(l => l.zipWithIndex.filter((_, i) => keep(i + 1)).map(_._1).mkString))
              case _ => Left("cut: use -f LIST (with -d) or -c LIST")
          case "column" =>
            val o = opts(ws, Set('s'))
            val split: String => Array[String] = o.vals.get('s') match
              case Some(s) => _.split("[" + java.util.regex.Pattern.quote(s) + "]+")
              case None    => _.trim.split("\\s+")
            val rows = ls.map(l => if l.trim.isEmpty then Array.empty[String] else split(l))
            val widths = rows.foldLeft(Vector.empty[Int])((w, r) => r.indices.foldLeft(w)((w2, i) => if i < w2.length then w2.updated(i, math.max(w2(i), r(i).length)) else w2 :+ r(i).length))
            out(rows.map(r => r.zipWithIndex.map((c, i) => if i == r.length - 1 then c else c.padTo(widths(i), ' ')).mkString("  ")))
          case "fmt" =>
            val o = opts(ws, Set('w'))
            out(Fmt.fill(ls, int(o.vals.getOrElse('w', "70"), 70)))
          case "sed" =>
            ws.headOption match
              case Some(expr) if expr.startsWith("s") && expr.length > 2 =>
                val d = expr.charAt(1)
                val parts = expr.drop(2).split(java.util.regex.Pattern.quote(d.toString), -1)
                if parts.length < 2 then Left("sed: bad s command")
                else
                  val flags = parts.lift(2).getOrElse("")
                  val re = java.util.regex.Pattern.compile(parts(0), if flags.contains("i") || flags.contains("I") then java.util.regex.Pattern.CASE_INSENSITIVE else 0)
                  val rep = parts(1).replace("$", "\\$").replace("&", "$0").replaceAll("""\\(\d)""", "\\$$1")
                  out(ls.map(l => if flags.contains("g") then re.matcher(l).replaceAll(rep) else re.matcher(l).replaceFirst(rep)))
              case _ => Left("sed: only s/PATTERN/REPLACEMENT/[gi] is supported")
          case "seq" =>
            ws.flatMap(_.toDoubleOption) match
              case List(l)       => out((1 to l.toInt).map(_.toString))
              case List(f, l)    => out(BigDecimal(f).to(BigDecimal(l), 1).take(100000).map(x => Calc.show(x.toDouble)))
              case List(f, s, l) if s != 0 => out(BigDecimal(f).to(BigDecimal(l), BigDecimal(s)).take(100000).map(x => Calc.show(x.toDouble)))
              case _             => Left("seq: usage seq [FIRST [STEP]] LAST")
          case "bc" | "calc" =>
            val src = if ws.nonEmpty then Vector(ws.mkString(" ")) else ls
            out(src.filter(_.trim.nonEmpty).map(l => Calc.run(l).fold(e => s"error: $e", identity)))
          case "date" =>
            val local = ctx.now + ctx.tzMinutes * 60000L
            val days = Math.floorDiv(local, 86400000L)
            val secs = Math.floorMod(local, 86400000L) / 1000
            val (y, mo, d) = Ed.civil(days)
            val wd = Vector("Thu", "Fri", "Sat", "Sun", "Mon", "Tue", "Wed")(Math.floorMod(days, 7L).toInt)
            val mon = Vector("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")(mo - 1)
            val (h, mi, s) = (secs / 3600, secs / 60 % 60, secs % 60)
            ws.headOption.filter(_.startsWith("+")) match
              case None => Right(f"$wd $mon $d%2d $h%02d:$mi%02d:$s%02d $y")
              case Some(fmt) =>
                Right(fmt.drop(1).replace("%Y", f"$y%04d").replace("%m", f"$mo%02d").replace("%d", f"$d%02d").replace("%H", f"$h%02d")
                  .replace("%M", f"$mi%02d").replace("%S", f"$s%02d").replace("%a", wd).replace("%b", mon).replace("%F", f"$y%04d-$mo%02d-$d%02d").replace("%T", f"$h%02d:$mi%02d:$s%02d"))
          case other => Left(s"$other: not available (browsers cannot run programs; type help for the built-in commands)")
