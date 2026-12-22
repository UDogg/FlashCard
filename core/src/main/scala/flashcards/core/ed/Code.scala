package flashcards.core.ed

import flashcards.core.ed.Org.Span

import scala.collection.mutable.ListBuffer

/** What a buffer holds, judged by its name: an Org note, plain text, or source code. */
enum Lang(val label: String, val comment: String, val unit: Int):
  case Org      extends Lang("Org", "# ", 2)
  case Text     extends Lang("Text", "", 4)
  case Markdown extends Lang("Markdown", "", 4)
  case Python   extends Lang("Python", "# ", 4)
  case Java     extends Lang("Java", "// ", 4)
  case Cpp      extends Lang("C++", "// ", 4)
  case C        extends Lang("C", "// ", 4)

  def isOrg: Boolean  = this == Lang.Org
  def cLike: Boolean  = this == Lang.Java || this == Lang.Cpp || this == Lang.C
  def isCode: Boolean = this == Lang.Python || cLike
  /** Plain text and Markdown: no Org keys, no code keys. */
  def plain: Boolean  = this == Lang.Text || this == Lang.Markdown

object Lang:
  private val codeExts: Map[String, Lang] = Map(
    "py" -> Python, "pyw" -> Python, "pyi" -> Python,
    "java" -> Java,
    "cpp" -> Cpp, "cc" -> Cpp, "cxx" -> Cpp, "c++" -> Cpp, "hpp" -> Cpp, "hh" -> Cpp, "hxx" -> Cpp, "h" -> Cpp, "ipp" -> Cpp, "tpp" -> Cpp, "ino" -> Cpp,
    "c" -> C,
    "md" -> Markdown, "markdown" -> Markdown
  )

  /** Other extensions that make a note a plain-text file. */
  val textExts: Set[String] = Set(
    "txt", "text", "log", "csv", "tsv", "json", "yaml", "yml", "toml", "ini", "cfg", "conf", "env", "sh", "bash", "zsh", "bat", "ps1",
    "xml", "html", "htm", "css", "js", "mjs", "ts", "scala", "sbt", "sc", "kt", "go", "rs", "rb", "pl", "r", "lua", "swift", "sql",
    "rst", "tex", "bib", "gradle", "properties", "make", "mk", "cmake", "diff", "patch", "srt", "vtt"
  )

  private val FileName = """^[^\s/\\*][^/\\]*\.([A-Za-z0-9+]{1,10})$""".r

  def ext(name: String): Option[String] = name match
    case FileName(e) => Some(e.toLowerCase)
    case _           => None

  /** A note title that is a file name (`hello.py`, `todo.txt`): shown as is, with no `.org` added. */
  def isFileName(name: String): Boolean = ext(name).exists(e => codeExts.contains(e) || textExts.contains(e))

  def of(name: String): Lang =
    if name.startsWith("*") then Org
    else ext(name).flatMap(e => codeExts.get(e).orElse(if textExts.contains(e) then Some(Text) else None)).getOrElse(Org)

  /** Languages for `:setf`-style display and the manual. */
  val coding: List[Lang] = List(Python, Java, Cpp, C)

/** One problem found by [[Code.check]]: 0-based line and column. */
final case class Problem(line: Int, col: Int, message: String, error: Boolean = true)

/**
 * The coding mode of the scratch editor: syntax colours, smart indentation, comments, brackets,
 * a symbol list and a quick checker for Python, Java, C and C++. Everything here is pure and
 * works line by line, so it runs on every key press in the browser.
 */
object Code:

  // ---- words ---------------------------------------------------------------------------------------

  private val pyKeywords = Set("and", "as", "assert", "async", "await", "break", "class", "continue", "def", "del", "elif", "else", "except",
    "finally", "for", "from", "global", "if", "import", "in", "is", "lambda", "nonlocal", "not", "or", "pass", "raise", "return", "try",
    "while", "with", "yield")
  private val pySoft     = Set("match", "case", "type")
  private val pyConsts   = Set("True", "False", "None", "Ellipsis", "NotImplemented", "__name__", "__file__", "__main__")
  private val pyBuiltins = Set("self", "cls", "int", "float", "str", "bool", "list", "dict", "set", "tuple", "bytes", "bytearray", "object",
    "type", "len", "range", "print", "input", "open", "enumerate", "zip", "map", "filter", "sorted", "reversed", "min", "max", "sum", "abs",
    "round", "isinstance", "issubclass", "super", "iter", "next", "any", "all", "repr", "hash", "id", "chr", "ord", "hex", "bin", "oct",
    "divmod", "pow", "frozenset", "complex", "getattr", "setattr", "hasattr", "delattr", "vars", "dir", "help", "callable", "format",
    "property", "staticmethod", "classmethod", "Exception", "ValueError", "TypeError", "KeyError", "IndexError", "RuntimeError",
    "StopIteration", "AttributeError", "ZeroDivisionError", "NotImplementedError", "OSError", "FileNotFoundError", "ImportError")

  private val javaKeywords = Set("abstract", "assert", "break", "case", "catch", "class", "continue", "default", "do", "else", "enum",
    "extends", "final", "finally", "for", "if", "implements", "import", "instanceof", "interface", "native", "new", "package", "private",
    "protected", "public", "return", "static", "strictfp", "super", "switch", "synchronized", "this", "throw", "throws", "transient", "try",
    "volatile", "while", "var", "record", "yield", "sealed", "permits", "non-sealed", "module", "requires", "exports")
  private val javaTypes = Set("boolean", "byte", "char", "double", "float", "int", "long", "short", "void")

  private val cKeywords = Set("auto", "break", "case", "const", "continue", "default", "do", "else", "enum", "extern", "for", "goto", "if",
    "inline", "register", "restrict", "return", "sizeof", "static", "struct", "switch", "typedef", "union", "volatile", "while", "_Bool",
    "_Static_assert", "_Alignas", "_Alignof", "_Noreturn", "_Thread_local")
  private val cppKeywords = cKeywords ++ Set("alignas", "alignof", "and", "asm", "catch", "class", "constexpr", "consteval", "constinit",
    "const_cast", "co_await", "co_return", "co_yield", "decltype", "delete", "dynamic_cast", "explicit", "export", "friend", "mutable",
    "namespace", "new", "noexcept", "not", "operator", "or", "private", "protected", "public", "reinterpret_cast", "requires",
    "static_assert", "static_cast", "template", "this", "thread_local", "throw", "try", "typeid", "typename", "using", "virtual",
    "concept", "override", "final", "import", "module")
  private val cTypes = Set("bool", "char", "char8_t", "char16_t", "char32_t", "double", "float", "int", "long", "short", "signed",
    "unsigned", "void", "wchar_t", "size_t", "ssize_t", "ptrdiff_t", "FILE", "std", "string", "string_view", "vector", "map", "set",
    "unordered_map", "unordered_set", "pair", "tuple", "array", "deque", "list", "queue", "stack", "priority_queue", "optional",
    "variant", "unique_ptr", "shared_ptr", "weak_ptr", "function", "cout", "cin", "cerr", "endl")
  private val cConsts = Set("true", "false", "nullptr", "NULL", "EOF", "stdin", "stdout", "stderr")

  private def keywords(lang: Lang): Set[String] = lang match
    case Lang.Python => pyKeywords
    case Lang.Java   => javaKeywords
    case Lang.Cpp    => cppKeywords
    case Lang.C      => cKeywords
    case _           => Set.empty

  // ---- lexing --------------------------------------------------------------------------------------

  /** Lexer state carried from one line to the next. */
  object St:
    val Code    = 0
    val Comment = 1 // inside /* … */
    val Triple2 = 2 // inside """ … """ (Python strings, Java text blocks)
    val Triple1 = 3 // inside ''' … '''

  /** One line lexed: coloured spans, the state at its end, and where an unterminated string starts. */
  final case class Lexed(spans: List[Span], end: Int, openString: Option[Int])

  private def isIdStart(c: Char, lang: Lang) = c.isLetter || c == '_' || (c == '$' && lang == Lang.Java)
  private def isId(c: Char, lang: Lang)      = c.isLetterOrDigit || c == '_' || (c == '$' && lang == Lang.Java)

  /** Index of `q` at or after `from`, skipping backslash escapes unless `raw`; -1 when absent. */
  private def closeAt(line: String, from: Int, q: String, raw: Boolean): Int =
    var k = from
    while k < line.length do
      if !raw && line.charAt(k) == '\\' then k += 2
      else if line.startsWith(q, k) then return k
      else k += 1
    -1

  private def classify(w: String, prev: String, next: Char, lang: Lang, firstWord: Boolean): String =
    lang match
      case Lang.Python =>
        if pyKeywords(w) then "xkw"
        else if pySoft(w) && firstWord && next != '(' && next != '=' && next != '.' && next != ')' then "xkw"
        else if pyConsts(w) then "xconst"
        else if prev == "def" then "xfn"
        else if prev == "class" then "xtype"
        else if next == '(' then (if pyBuiltins(w) then "xbi" else "xfn")
        else if pyBuiltins(w) then "xbi"
        else ""
      case Lang.Java =>
        if javaKeywords(w) then "xkw"
        else if javaTypes(w) then "xtype"
        else if w == "true" || w == "false" || w == "null" then "xconst"
        else if Set("class", "interface", "enum", "record", "extends", "implements", "new", "throws", "@interface")(prev) then "xtype"
        else if next == '(' then "xfn"
        else if w.length > 1 && w.forall(c => c.isUpper || c.isDigit || c == '_') && w.exists(_.isLetter) then "xconst"
        else if w.head.isUpper then "xtype"
        else ""
      case _ =>
        val kws = keywords(lang)
        if kws(w) then "xkw"
        else if cTypes(w) || w.endsWith("_t") then "xtype"
        else if cConsts(w) then "xconst"
        else if Set("class", "struct", "enum", "union", "namespace", "typename", "concept")(prev) then "xtype"
        else if next == '(' then "xfn"
        else if w.length > 1 && w.forall(c => c.isUpper || c.isDigit || c == '_') && w.exists(_.isLetter) then "xconst"
        else ""

  /** Lex one line of code starting in state `st0`. */
  def lex(line: String, st0: Int, lang: Lang): Lexed =
    val out = ListBuffer.empty[Span]
    val n = line.length
    var i = 0
    var st = st0
    var bad: Option[Int] = None
    def add(a: Int, b: Int, c: String): Unit = if b > a then out += Span(a, b, c)

    // finish a construct left open on an earlier line
    if st == St.Comment then
      val e = line.indexOf("*/")
      if e < 0 then { add(0, n, "xcom"); i = n }
      else { add(0, e + 2, "xcom"); i = e + 2; st = St.Code }
    else if st == St.Triple2 || st == St.Triple1 then
      val q = if st == St.Triple2 then "\"\"\"" else "'''"
      val e = closeAt(line, 0, q, raw = false)
      if e < 0 then { add(0, n, "xstr"); i = n }
      else { add(0, e + 3, "xstr"); i = e + 3; st = St.Code }

    // C preprocessor lines
    val lead = line.indexWhere(!_.isWhitespace)
    if i == 0 && st == St.Code && (lang == Lang.Cpp || lang == Lang.C) && lead >= 0 && line.charAt(lead) == '#' then
      var j = lead + 1
      while j < n && line.charAt(j).isWhitespace do j += 1
      while j < n && line.charAt(j).isLetter do j += 1
      add(lead, j, "xpre")
      val word = line.substring(lead, j).filterNot(_.isWhitespace)
      if word == "#include" || word == "#import" then
        val a = line.indexOf('<', j)
        val z = if a >= 0 then line.indexOf('>', a) else -1
        if a >= 0 && z > a then { add(a, z + 1, "xstr"); i = z + 1 } else i = j
      else i = j

    var prev = ""
    var firstWord = true
    while i < n do
      val c = line.charAt(i)
      if c.isWhitespace then i += 1
      else if lang == Lang.Python && c == '#' then { add(i, n, "xcom"); i = n }
      else if lang.cLike && line.startsWith("//", i) then { add(i, n, "xcom"); i = n }
      else if lang.cLike && line.startsWith("/*", i) then
        val e = line.indexOf("*/", i + 2)
        if e < 0 then { add(i, n, "xcom"); st = St.Comment; i = n }
        else { add(i, e + 2, "xcom"); i = e + 2 }
      else
        // string prefixes: Python r"", f'', b"", rb''…; C++ u8"", L'', R"(…)"
        var j = i
        while j < n && j - i < 3 && line.charAt(j).isLetter do j += 1
        val prefix = line.substring(i, j)
        val quoteAt =
          if j < n && (line.charAt(j) == '"' || line.charAt(j) == '\'') && (prefix.isEmpty ||
            (lang == Lang.Python && prefix.toLowerCase.forall("rbuf".contains(_))) ||
            (lang != Lang.Python && lang != Lang.Java && Set("u8", "u", "U", "L", "R", "u8R", "uR", "UR", "LR")(prefix))) then j
          else if prefix.isEmpty && (c == '"' || c == '\'') then i
          else -1
        if quoteAt >= 0 then
          val q = line.charAt(quoteAt)
          val raw = prefix.toLowerCase.contains("r")
          val triple = (lang == Lang.Python || (lang == Lang.Java && q == '"')) && line.startsWith(s"$q$q$q", quoteAt)
          if triple then
            val e = closeAt(line, quoteAt + 3, s"$q$q$q", raw)
            if e < 0 then { add(i, n, "xstr"); st = if q == '"' then St.Triple2 else St.Triple1; i = n }
            else { add(i, e + 3, "xstr"); i = e + 3 }
          else if raw && lang != Lang.Python && q == '"' then
            // C++ raw string R"delim( … )delim" (one line only)
            val open = line.indexOf('(', quoteAt)
            val delim = if open > quoteAt then line.substring(quoteAt + 1, open) else ""
            val e = if open > quoteAt then line.indexOf(s")$delim\"", open) else -1
            if e < 0 then { add(i, n, "xstr"); i = n }
            else { add(i, e + delim.length + 2, "xstr"); i = e + delim.length + 2 }
          else
            val e = closeAt(line, quoteAt + 1, q.toString, raw)
            if e < 0 then
              add(i, n, "xstr")
              if !line.endsWith("\\") then bad = Some(i)
              i = n
            else { add(i, e + 1, "xstr"); i = e + 1 }
          prev = ""
          firstWord = false
        else if c.isDigit || (c == '.' && i + 1 < n && line.charAt(i + 1).isDigit) then
          var k = i + 1
          while k < n && (line.charAt(k).isLetterOrDigit || line.charAt(k) == '_' || line.charAt(k) == '.' || line.charAt(k) == '\'' ||
            ((line.charAt(k) == '+' || line.charAt(k) == '-') && "eEpP".contains(line.charAt(k - 1)) && !line.substring(i, k).toLowerCase.startsWith("0x"))) do k += 1
          add(i, k, "xnum")
          i = k
          prev = ""
          firstWord = false
        else if isIdStart(c, lang) then
          var k = i + 1
          while k < n && isId(line.charAt(k), lang) do k += 1
          val w = line.substring(i, k)
          var m = k
          while m < n && line.charAt(m) == ' ' do m += 1
          val next = if m < n then line.charAt(m) else ' '
          val cls = classify(w, prev, next, lang, firstWord)
          add(i, k, cls)
          prev = w
          firstWord = false
          i = k
        else if c == '@' && i + 1 < n && isIdStart(line.charAt(i + 1), lang) && (lang == Lang.Java || (lang == Lang.Python && i == lead)) then
          var k = i + 1
          while k < n && (isId(line.charAt(k), lang) || line.charAt(k) == '.') do k += 1
          add(i, k, "xdec")
          prev = if lang == Lang.Java && line.startsWith("@interface", i) then "@interface" else ""
          i = k
        else
          if c != '*' && c != '&' && c != '<' && c != '>' && c != ':' && c != ',' && c != '[' && c != ']' then prev = if c == '.' then "." else ""
          if c != ':' && c != '*' && c != '&' then firstWord = false
          i += 1
    Lexed(out.toList, st, bad)

  /** Colours for every line of a buffer. */
  def highlight(lines: Vector[String], lang: Lang): Vector[List[Span]] =
    lang match
      case Lang.Markdown => markdown(lines)
      case l if l.isCode =>
        var st = St.Code
        lines.map { line =>
          val r = lex(line, st, lang)
          st = r.end
          r.spans
        }
      case _ => lines.map(_ => Nil)

  private val MdInline = """`[^`]+`|\*\*[^*]+\*\*|__[^_]+__|(?<![\w*])\*[^*\s][^*]*\*(?![\w*])|\[[^\]]+\]\([^)]+\)""".r
  private val MdItem   = """^(\s*)([-*+]|\d+[.)])\s""".r

  private def markdown(lines: Vector[String]): Vector[List[Span]] =
    var fence = false
    lines.map { line =>
      val t = line.trim
      if t.startsWith("```") || t.startsWith("~~~") then { fence = !fence; List(Span(0, line.length, "block")) }
      else if fence then List(Span(0, line.length, "src"))
      else if t.startsWith("#") && t.takeWhile(_ == '#').length <= 6 && t.drop(t.takeWhile(_ == '#').length).startsWith(" ") then
        List(Span(0, line.length, s"h${math.min(4, t.takeWhile(_ == '#').length)}"))
      else if t.startsWith(">") then List(Span(0, line.length, "comment"))
      else
        val items = MdItem.findPrefixMatchOf(line).map(m => Span(m.start(2), m.end(2), "bullet")).toList
        items ++ MdInline.findAllMatchIn(line).map { m =>
          val s = m.matched
          val c = if s.startsWith("`") then "code" else if s.startsWith("[") then "link" else if s.startsWith("**") || s.startsWith("__") then "bold" else "ital"
          Span(m.start, m.end, c)
        }
    }

  /** Each line with strings and comments blanked out, plus the lexer state at the start of each line. */
  def masked(lines: Vector[String], lang: Lang): (Vector[String], Vector[Int]) =
    var st = St.Code
    val starts = Vector.newBuilder[Int]
    val out = lines.map { line =>
      starts += st
      val r = lex(line, st, lang)
      st = r.end
      maskLine(line, r.spans)
    }
    (out, starts.result())

  private def maskLine(line: String, spans: List[Span]): String =
    if spans.forall(s => s.cls != "xstr" && s.cls != "xcom" && s.cls != "xpre") then line
    else
      val a = line.toCharArray
      spans.foreach { s =>
        if s.cls == "xstr" || s.cls == "xcom" then (s.start until math.min(s.end, a.length)).foreach(a(_) = ' ')
        else if s.cls == "xpre" then (s.start until a.length).foreach(a(_) = ' ')
      }
      String(a)

  // ---- indentation ---------------------------------------------------------------------------------

  def indentOf(s: String): Int =
    var n = 0
    var i = 0
    while i < s.length && (s.charAt(i) == ' ' || s.charAt(i) == '\t') do
      n += (if s.charAt(i) == '\t' then 4 - n % 4 else 1)
      i += 1
    n

  private val Openers = "([{"
  private val Closers = ")]}"

  /** An open bracket: where it is, the indentation its contents hang from, whether it ends its line. */
  private final case class Frame(ch: Char, line: Int, col: Int, anchor: Int, hanging: Boolean, inCase: Boolean = false)

  private def firstWord(s: String): String = s.trim.takeWhile(c => c.isLetterOrDigit || c == '_')

  private val CaseLabel   = """^(case\b.*|default\s*):\s*(//.*)?$""".r
  private val AccessLabel = """^(public|private|protected)\s*:\s*$""".r
  private val pyDedenters = Map(
    "else" -> Set("if", "elif", "for", "while", "try", "except"),
    "elif" -> Set("if", "elif"),
    "except" -> Set("try", "except"),
    "finally" -> Set("try", "except", "else"),
    "case" -> Set("case")
  )

  /**
   * Walks the buffer top to bottom, keeping what decides each line's indentation: open brackets, the
   * line each statement started on, and the last line of code. `want` gives the indentation a line
   * should have given everything above it; `feed` moves past a line.
   */
  private final class Scanner(lang: Lang):
    private val unit = lang.unit
    var lexState = St.Code
    var stack: List[Frame] = Nil
    private var commentCol = 0
    // the last line of real code (not blank, not only a comment, not a preprocessor line)
    private var prevCode: Option[(String, String)] = None // (raw line, masked line)
    private var prevIsCont = false
    private var prevStmtIndent = 0
    private var prevStmtWord = ""
    private var stmtIndent = 0
    private var stmtWord = ""
    private var lineIsCont = false
    // Python: the first line of each statement so far, for lining up else / except / finally
    private val starts = scala.collection.mutable.ArrayBuffer.empty[(Int, String)] // (indent, first word)

    private def terminated(raw: String, m: String): Boolean =
      val t = m.trim
      val r = raw.trim
      t.isEmpty ||
      (lang == Lang.Java && r.startsWith("@") && (t.endsWith(")") || !t.contains("("))) ||
      ";{},".contains(t.last) ||
      (t.endsWith(":") && (CaseLabel.matches(t) || AccessLabel.matches(t))) ||
      (lang != Lang.Java && t.matches("""[A-Za-z_]\w*\s*:"""))

    private def isHead(m: String): Boolean =
      val t = m.trim
      Set("if", "for", "while", "else", "do", "switch").contains(firstWord(t)) || t.startsWith("} else") || t.startsWith("}else")

    /**
     * Python indentation means something, so a line may sit at any enclosing block's level: every
     * indentation it could validly have, deepest first. Other languages have exactly one.
     */
    def levels(raw: String): List[Int] =
      val w = want(raw)
      val forced = lang != Lang.Python || stack.nonEmpty || lexState != St.Code ||
        prevCode.exists(_._2.trim.endsWith(":")) || prevCode.exists(_._2.trim.endsWith("\\")) ||
        pyDedenters.contains(firstWord(raw.trim))
      if forced then List(w)
      else (0 :: w :: starts.map(_._1).filter(_ <= w).toList).distinct.sorted.reverse

    /** The indentation line `raw` should have given everything fed so far. */
    def want(raw: String): Int =
      val body = raw.trim
      if lexState == St.Comment then (if body.startsWith("*") then commentCol + 1 else indentOf(raw))
      else if lexState == St.Triple1 || lexState == St.Triple2 then indentOf(raw)
      else if lang.cLike then wantC(body)
      else wantPy(body)

    private def frameIndent(f: Frame, closing: Boolean): Int =
      if f.ch == '{' && lang.cLike then (if closing then f.anchor else f.anchor + unit)
      else if closing then f.anchor
      else if f.hanging then f.anchor + unit
      else f.col + 1

    private def wantC(body: String): Int =
      if body.startsWith("#") && lang != Lang.Java then 0
      else
        stack.headOption match
          case Some(f) if body.nonEmpty && Closers.contains(body.head) => frameIndent(f, closing = true)
          case Some(f) if f.ch != '{' => frameIndent(f, closing = false)
          case top =>
            val block = top.fold(0)(f => frameIndent(f, closing = false))
            if CaseLabel.matches(body) then block
            else if lang == Lang.Cpp && AccessLabel.matches(body) then top.fold(0)(_.anchor)
            else
              val base = block + (if top.exists(_.inCase) then unit else 0)
              prevCode match
                case Some((praw, pm)) if !terminated(praw, pm) && !body.startsWith("{") =>
                  if isHead(pm) then indentOf(praw) + unit
                  else if prevIsCont then indentOf(praw)
                  else base + unit
                case _ => base

    private def wantPy(body: String): Int =
      stack.headOption match
        case Some(f) if body.nonEmpty && Closers.contains(body.head) => frameIndent(f, closing = true)
        case Some(f) => frameIndent(f, closing = false)
        case None =>
          val computed = prevCode match
            case None => 0
            case Some((praw, pm)) =>
              val t = pm.trim
              if t.endsWith(":") then prevStmtIndent + unit
              else if t.endsWith("\\") then (if prevIsCont then indentOf(praw) else prevStmtIndent + unit)
              else if Set("return", "pass", "break", "continue", "raise").contains(prevStmtWord) then math.max(0, prevStmtIndent - unit)
              else prevStmtIndent
          val w = firstWord(body)
          pyDedenters.get(w) match
            case Some(openers) if body.drop(w.length).headOption.forall(c => c == ':' || c == ' ' || c == '(') && (w != "case" || body.endsWith(":")) =>
              starts.reverseIterator.find((i, fw) => i < computed && openers.contains(fw))
                .orElse(starts.reverseIterator.find((i, fw) => i <= computed && openers.contains(fw)))
                .map(_._1)
                .getOrElse(if w == "case" then computed else math.max(0, computed - unit))
            case _ => computed

    /** Move past a line, with its final text. */
    def feed(idx: Int, raw: String): Unit =
      val startedInCode = lexState == St.Code
      val lx = lex(raw, lexState, lang)
      val m = maskLine(raw, lx.spans)
      if lexState != St.Comment && lx.end == St.Comment then commentCol = math.max(0, raw.lastIndexOf("/*"))
      val t = m.trim
      val pre = lang.cLike && lang != Lang.Java && raw.trim.startsWith("#") && startedInCode
      val code = t.nonEmpty && !pre
      if startedInCode && code then
        lineIsCont =
          if stack.nonEmpty && (lang == Lang.Python || stack.head.ch != '{') then true
          else
            prevCode match
              case Some((praw, pm)) =>
                if lang == Lang.Python then pm.trim.endsWith("\\")
                else !terminated(praw, pm) && !raw.trim.startsWith("{")
              case None => false
        if !lineIsCont then
          stmtIndent = indentOf(raw)
          stmtWord = firstWord(t)
          if lang == Lang.Python then starts += ((stmtIndent, stmtWord))
        // a case label marks the rest of its block
        if lang.cLike && CaseLabel.matches(t) then stack = stack match
          case f :: rest if f.ch == '{' => f.copy(inCase = true) :: rest
          case s => s
      var i = 0
      while i < m.length do
        val c = m.charAt(i)
        if Openers.contains(c) then
          val anchor = if (c == '{' && lang.cLike) || lang == Lang.Python then stmtIndent else indentOf(raw)
          stack = Frame(c, idx, i, anchor, hanging = m.substring(i + 1).trim.isEmpty) :: stack
        else if Closers.contains(c) && stack.nonEmpty then stack = stack.tail
        i += 1
      if code then
        prevCode = Some((raw, m))
        prevIsCont = if startedInCode then lineIsCont else true
        prevStmtIndent = stmtIndent
        prevStmtWord = stmtWord
      lexState = lx.end

  /** The indentation line `l` should have, given the lines above it. */
  def indentFor(lines: Vector[String], l: Int, lang: Lang): Int =
    val sc = Scanner(lang)
    var i = 0
    while i < l do { sc.feed(i, lines(i)); i += 1 }
    sc.want(lines.lift(l).getOrElse(""))

  /** Every indentation line `l` may have, deepest first (several only in Python). */
  def levelsFor(lines: Vector[String], l: Int, lang: Lang): List[Int] =
    val sc = Scanner(lang)
    var i = 0
    while i < l do { sc.feed(i, lines(i)); i += 1 }
    sc.levels(lines.lift(l).getOrElse(""))

  /** Reindent lines `a`..`b`, keeping blank lines empty and lines inside strings as they are. */
  def reindent(lines: Vector[String], a: Int, b: Int, lang: Lang): Vector[String] =
    val sc = Scanner(lang)
    var ls = lines
    var i = 0
    val last = math.min(b, ls.length - 1)
    while i <= last do
      if i >= a then
        val l = ls(i)
        val body = l.dropWhile(c => c == ' ' || c == '\t')
        val inString = sc.lexState == St.Triple1 || sc.lexState == St.Triple2
        if !inString then
          val lv = sc.levels(l)
          val keep = lv.length > 1 && lv.contains(indentOf(l))
          val nl = if body.isEmpty then "" else " " * (if keep then indentOf(l) else lv.head) + body
          ls = ls.updated(i, nl)
      sc.feed(i, ls(i))
      i += 1
    ls

  /** Whether typing `c` just now should reindent the line: closing braces and dedenting keywords. */
  def electric(line: String, col: Int, c: Char, lang: Lang): Boolean =
    val before = line.substring(0, math.min(col, line.length)).trim
    lang match
      case l if l.cLike =>
        (c == '}' || c == ')' || c == ']' || c == '{') && before == c.toString ||
          c == ':' && (CaseLabel.matches(line.trim) || (lang == Lang.Cpp && AccessLabel.matches(line.trim)))
      case Lang.Python =>
        c == ':' && pyDedenters.keySet.contains(firstWord(before)) && before.endsWith(":") ||
          (c == ')' || c == ']' || c == '}') && before == c.toString
      case _ => false

  // ---- comments ------------------------------------------------------------------------------------

  /** Comment or uncomment lines `a`..`b` with the language's line comment, at their common indentation. */
  def toggleComment(lines: Vector[String], a: Int, b: Int, lang: Lang): Vector[String] =
    val mark = lang.comment
    val bare = mark.trim
    val range = (a to b).filter(lines(_).trim.nonEmpty)
    if range.isEmpty || mark.isEmpty then lines
    else
      val all = range.forall(i => lines(i).trim.startsWith(bare))
      val col = range.map(i => indentOf(lines(i))).min
      (a to b).foldLeft(lines) { (ls, i) =>
        val l = ls(i)
        if l.trim.isEmpty then ls
        else if all then
          val s = l.indexOf(bare)
          val after = l.substring(s + bare.length)
          ls.updated(i, l.substring(0, s) + (if after.startsWith(" ") then after.drop(1) else after))
        else
          val cut = l.indexWhere(!_.isWhitespace).min(col).max(0)
          val pre = l.substring(0, l.indexWhere(!_.isWhitespace)).take(cut)
          ls.updated(i, pre + mark + l.substring(pre.length))
      }

  // ---- brackets ------------------------------------------------------------------------------------

  /** The bracket matching the one at or just before `p`, skipping strings and comments: (this, match). */
  def bracketPair(text: String, p: Int, lang: Lang): Option[(Int, Int)] =
    if text.isEmpty then None
    else
      val lines = Text.lines(text)
      val (m, _) = masked(lines, lang)
      val flat = m.mkString("\n")
      def at(i: Int) = i >= 0 && i < flat.length && (Openers.contains(flat.charAt(i)) || Closers.contains(flat.charAt(i)))
      val here = if at(p) then Some(p) else if at(p - 1) then Some(p - 1) else None
      here.flatMap { i =>
        val c = flat.charAt(i)
        if Openers.contains(c) then
          val close = Closers.charAt(Openers.indexOf(c))
          var depth = 0
          var j = i
          var found = -1
          while j < flat.length && found < 0 do
            val d = flat.charAt(j)
            if d == c then depth += 1
            else if d == close then { depth -= 1; if depth == 0 then found = j }
            j += 1
          Option.when(found >= 0)((i, found))
        else
          val open = Openers.charAt(Closers.indexOf(c))
          var depth = 0
          var j = i
          var found = -1
          while j >= 0 && found < 0 do
            val d = flat.charAt(j)
            if d == c then depth += 1
            else if d == open then { depth -= 1; if depth == 0 then found = j }
            j -= 1
          Option.when(found >= 0)((i, found))
      }

  // ---- symbols -------------------------------------------------------------------------------------

  /** A definition: its line, name, kind (def, class, method, function…) and nesting depth. */
  final case class Sym(line: Int, name: String, kind: String, depth: Int)

  private val PyDef   = """^(\s*)(?:async\s+)?def\s+([A-Za-z_]\w*)""".r
  private val PyClass = """^(\s*)class\s+([A-Za-z_]\w*)""".r
  private val TypeDecl = """\b(class|interface|enum|record|struct|union|namespace)\s+([A-Za-z_]\w*)""".r
  private val FuncDecl = """^\s*(?:[\w:<>\[\],.?*&~]+\s+)*?[*&]*\s*([~A-Za-z_][\w:~]*)\s*\(""".r
  private val notFunctions = Set("if", "for", "while", "switch", "catch", "return", "new", "else", "throw", "do", "sizeof", "case", "delete",
    "using", "typedef", "assert", "synchronized", "try")

  def symbols(lines: Vector[String], lang: Lang): List[Sym] =
    lang match
      case Lang.Python =>
        val (m, starts) = masked(lines, lang)
        lines.indices.toList.flatMap { i =>
          if starts(i) != St.Code then None
          else
            PyDef.findPrefixMatchOf(m(i)).map(d => Sym(i, d.group(2), if indentOf(d.group(1)) > 0 then "method" else "def", indentOf(d.group(1)) / 4))
              .orElse(PyClass.findPrefixMatchOf(m(i)).map(c => Sym(i, c.group(2), "class", indentOf(c.group(1)) / 4)))
        }
      case l if l.cLike =>
        val (m, starts) = masked(lines, lang)
        var depth = 0
        var types: List[Int] = Nil // brace depths at which a class/struct/namespace body starts
        val out = ListBuffer.empty[Sym]
        lines.indices.foreach { i =>
          val ml = m(i)
          val t = ml.trim
          if starts(i) == St.Code && t.nonEmpty then
            TypeDecl.findFirstMatchIn(ml).filterNot(_ => t.endsWith(";") && !t.contains("{")).foreach { mt =>
              out += Sym(i, mt.group(2), mt.group(1), types.length)
              types = (depth + 1) :: types
            }
            if TypeDecl.findFirstMatchIn(ml).isEmpty then
              FuncDecl.findPrefixMatchOf(ml).foreach { mt =>
                val name = mt.group(1)
                val short = name.split("::").last
                val before = ml.substring(0, mt.start(1)).trim
                val atLevel = depth == 0 || types.headOption.contains(depth)
                val assign = t.indexOf('=') match
                  case -1 => false
                  case e  => e < t.indexOf('(') && !t.startsWith("operator")
                val ctor = out.lastOption.exists(s => s.kind != "function" && s.kind != "method" && s.name == short) || name.contains("::")
                if atLevel && !t.endsWith(";") && !assign && !notFunctions(firstWord(t)) && !notFunctions(short) && (before.nonEmpty || ctor) then
                  out += Sym(i, name, if types.nonEmpty then "method" else "function", types.length)
              }
          ml.foreach { c =>
            if c == '{' then depth += 1
            else if c == '}' then
              depth -= 1
              while types.headOption.exists(_ > depth) do types = types.tail
          }
        }
        out.toList
      case Lang.Markdown =>
        lines.indices.toList.flatMap { i =>
          val t = lines(i).trim
          val h = t.takeWhile(_ == '#').length
          Option.when(h > 0 && h <= 6 && t.drop(h).startsWith(" "))(Sym(i, t.drop(h).trim, "heading", h - 1))
        }
      case _ => Nil

  /** Where the definition starting on line `h` ends (exclusive line index). */
  def defEnd(lines: Vector[String], h: Int, lang: Lang): Int =
    if lang == Lang.Python then
      val ind = indentOf(lines(h))
      var i = h + 1
      var last = h
      while i < lines.length && (lines(i).trim.isEmpty || indentOf(lines(i)) > ind) do
        if lines(i).trim.nonEmpty then last = i
        i += 1
      last + 1
    else
      val (m, _) = masked(lines, lang)
      var depth = 0
      var opened = false
      var i = h
      while i < lines.length do
        m(i).foreach { c =>
          if c == '{' then { depth += 1; opened = true }
          else if c == '}' then depth -= 1
        }
        if opened && depth <= 0 then return i + 1
        if !opened && m(i).trim.endsWith(";") then return i + 1
        i += 1
      lines.length

  // ---- checking ------------------------------------------------------------------------------------

  /**
   * Quick problems: unbalanced brackets, unterminated strings and comments, and for Python the
   * indentation errors the interpreter would raise. For Java, a public class must match its file.
   */
  def check(lines: Vector[String], lang: Lang, fileName: String = ""): List[Problem] =
    if !lang.isCode then Nil
    else
      val out = ListBuffer.empty[Problem]
      var st = St.Code
      var stack: List[(Char, Int, Int)] = Nil
      val masks = Vector.newBuilder[String]
      val starts = Vector.newBuilder[Int]
      lines.indices.foreach { i =>
        val line = lines(i)
        starts += st
        val lx = lex(line, st, lang)
        lx.openString.foreach(c => out += Problem(i, c, "String literal is not terminated"))
        val m = maskLine(line, lx.spans)
        masks += m
        var j = 0
        while j < m.length do
          val c = m.charAt(j)
          if Openers.contains(c) then stack = (c, i, j) :: stack
          else if Closers.contains(c) then
            val want = Openers.charAt(Closers.indexOf(c))
            stack match
              case (o, _, _) :: rest if o == want => stack = rest
              case (o, ol, _) :: rest =>
                out += Problem(i, j, s"'$c' does not match '$o' on line ${ol + 1}")
                stack = rest
              case Nil => out += Problem(i, j, s"Unmatched '$c'")
          j += 1
        st = lx.end
      }
      stack.reverse.foreach((c, l, col) => out += Problem(l, col, s"'$c' is never closed"))
      if st == St.Comment then out += Problem(lines.length - 1, 0, "Comment is not closed (missing */)")
      if st == St.Triple1 || st == St.Triple2 then out += Problem(lines.length - 1, 0, "Triple-quoted string is not closed")
      if lang == Lang.Python then out ++= pythonIndentation(lines, masks.result(), starts.result())
      if lang == Lang.Java then
        val base = fileName.stripSuffix(".java")
        """\bpublic\s+(?:final\s+|abstract\s+|sealed\s+)*(?:class|interface|enum|record)\s+([A-Za-z_$][\w$]*)""".r
          .findFirstMatchIn(masks.result().mkString("\n")).foreach { mt =>
            if base.nonEmpty && mt.group(1) != base then
              val l = masks.result().mkString("\n").substring(0, mt.start).count(_ == '\n')
              out += Problem(l, 0, s"public ${mt.group(1)} should be in ${mt.group(1)}.java (this file is $fileName)", error = false)
          }
      out.toList.sortBy(p => (p.line, p.col)).distinct

  private def pythonIndentation(lines: Vector[String], m: Vector[String], starts: Vector[Int]): List[Problem] =
    val out = ListBuffer.empty[Problem]
    var levels = List(0)
    var depth = 0
    var backslash = false
    var expectBlock: Option[Int] = None
    lines.indices.foreach { i =>
      val raw = lines(i)
      val t = m(i).trim
      val logicalStart = depth == 0 && !backslash && starts(i) == St.Code
      if logicalStart && t.nonEmpty then
        val lead = raw.takeWhile(c => c == ' ' || c == '\t')
        if lead.contains(' ') && lead.contains('\t') then out += Problem(i, 0, "Mixed tabs and spaces in indentation")
        val ind = indentOf(raw)
        expectBlock match
          case Some(opener) if ind <= levels.head => out += Problem(i, 0, s"Expected an indented block after line ${opener + 1}")
          case _ => ()
        if ind > levels.head then
          if expectBlock.isEmpty then out += Problem(i, 0, "Unexpected indent")
          levels = ind :: levels
        else if ind < levels.head then
          while levels.head > ind do levels = levels.tail
          if levels.head != ind then
            out += Problem(i, 0, "Unindent does not match any outer indentation level")
            levels = ind :: levels
        expectBlock = None
      if t.nonEmpty then
        m(i).foreach { c => if Openers.contains(c) then depth += 1 else if Closers.contains(c) then depth = math.max(0, depth - 1) }
        backslash = t.endsWith("\\")
        if depth == 0 && !backslash && t.endsWith(":") then expectBlock = Some(i)
    }
    expectBlock.foreach(o => out += Problem(o, lines(o).length, s"Expected an indented block after line ${o + 1}"))
    out.toList

  // ---- templates -----------------------------------------------------------------------------------

  /** What a new, empty file starts with, and where the cursor goes (Doom's file templates). */
  def template(name: String): (String, Int) =
    val base = name.lastIndexOf('.') match
      case -1 => name
      case i  => name.substring(0, i)
    val ident = if base.nonEmpty && (base.head.isLetter || base.head == '_') && base.forall(c => c.isLetterOrDigit || c == '_') then base else "Main"
    def at(s: String, marker: String = "§") = (s.replace(marker, ""), s.indexOf(marker))
    Lang.ext(name).getOrElse("") match
      case "py" | "pyw" =>
        at("def main():\n    §pass\n\n\nif __name__ == \"__main__\":\n    main()\n")
      case "java" =>
        at(s"public class $ident {\n    public static void main(String[] args) {\n        §\n    }\n}\n")
      case "cpp" | "cc" | "cxx" | "c++" =>
        at("#include <iostream>\n\nint main() {\n    §\n    return 0;\n}\n")
      case "c" =>
        at("#include <stdio.h>\n\nint main(void) {\n    §\n    return 0;\n}\n")
      case "h" | "hpp" | "hh" | "hxx" =>
        at("#pragma once\n\n§\n")
      case "md" | "markdown" =>
        at(s"# $base\n\n§")
      case _ => ("", 0)
