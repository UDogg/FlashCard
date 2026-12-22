package flashcards.core.ed

import flashcards.core.Ids
import flashcards.core.ed.Ed.*

/**
 * Coding mode: the editor commands for Python, Java, C and C++ buffers (and plain-text files),
 * built on [[Code]]. Also the repository commands that push a file to GitHub as plain text and
 * read one back.
 */
object Coding:

  private def lines(ed: Ed) = ed.buf.lines

  /** Set line `l`'s indentation to `n` spaces, keeping the cursor on the same character. */
  private def setIndent(ed: Ed, l: Int, n: Int, snapshot: Boolean = true): Ed =
    val t = ed.buf.text
    val s = Text.lineOffset(t, l)
    val e = Text.lineEnd(t, s)
    val line = t.substring(s, e)
    val lead = line.takeWhile(c => c == ' ' || c == '\t').length
    if lead == n && !line.substring(0, lead).contains('\t') then ed
    else
      val p = ed.buf.point
      val np = if p < s + lead then s + n else if p > e then p + n - lead else p + n - lead
      replace(ed, s, s + lead, " " * n, math.max(s, np), snapshot)

  // ---- typing --------------------------------------------------------------------------------------

  /** RET: a new line at the right indentation; between a pair of brackets, open a block. */
  def newline(ed: Ed, snapshot: Boolean): Ed =
    val b = ed.buf
    val t = b.text
    val p = b.point
    val lang = b.lang
    val ls = Text.lineStart(t, p)
    val before = t.substring(ls, p)
    val a = ls + before.length - before.reverse.takeWhile(c => c == ' ' || c == '\t').length
    val rest = t.substring(p).dropWhile(c => c == ' ' || c == '\t')
    val head = t.substring(0, a) + "\n"
    val idx = Text.lineCount(head) - 1
    if lang.plain then
      val ind = before.takeWhile(c => c == ' ' || c == '\t')
      edit(ed, _ => (head + ind + rest, a + 1 + ind.length), snapshot)
    else
      val prev = if a > ls then t.charAt(a - 1) else ' '
      val next = rest.headOption.getOrElse(' ')
      val between = "([{".indexOf(prev) >= 0 && "([{".indexOf(prev) == ")]}".indexOf(next)
      if between then
        val inner = Code.indentFor(Text.lines(head + "x"), idx, lang)
        val text0 = head + " " * inner + "\n" + rest
        val ls2 = Code.reindent(Text.lines(text0), idx + 1, idx + 1, lang)
        edit(ed, _ => (ls2.mkString("\n"), a + 1 + inner), snapshot)
      else
        val ind = Code.indentFor(Text.lines(head + rest), idx, lang)
        edit(ed, _ => (head + " " * ind + rest, a + 1 + ind), snapshot)

  /** TAB: indent the line to where it belongs; in Python, again to cycle through the valid levels. */
  def tab(ed: Ed): Ed =
    val b = ed.buf
    val l = b.line
    val line = lines(ed)(l)
    val cur = Code.indentOf(line)
    val lead = line.takeWhile(c => c == ' ' || c == '\t').length
    val col = Text.col(b.text, b.point)
    if b.lang.plain then insert(ed, " " * (b.lang.unit - col % b.lang.unit))
    else
      val lv = Code.levelsFor(lines(ed), l, b.lang)
      if lv.length > 1 then
        val target = lv.indexOf(cur) match
          case -1 => lv.head
          case i  => lv((i + 1) % lv.length)
        setIndent(ed, l, target).msg(if lv.length > 1 then s"Indentation ${target / b.lang.unit} of ${lv.map(_ / b.lang.unit).mkString(", ")}" else "")
      else if cur != lv.head || line.substring(0, lead).contains('\t') then setIndent(ed, l, lv.head)
      else if col < lead then moveTo(ed, b.point - col + lead)
      else insert(ed, " " * (b.lang.unit - col % b.lang.unit))

  /** S-TAB: one level out (the region's lines, or this line). */
  def dedent(ed: Ed): Ed =
    val b = ed.buf
    val (first, last) = Emacs.region(ed).map((x, y) => (Text.lineIndex(b.text, x), Text.lineIndex(b.text, math.max(x, y - 1)))).getOrElse((b.line, b.line))
    (first to last).foldLeft(snapshot(ed)) { (e, l) =>
      val cur = Code.indentOf(lines(e)(l))
      setIndent(e, l, math.max(0, (cur - 1) / b.lang.unit * b.lang.unit), snapshot = false)
    }

  /** The string or comment span the cursor at `p` is inside, if any. */
  private def inStringOrComment(ed: Ed, p: Int): Option[Org.Span] =
    val b = ed.buf
    val l = Text.lineIndex(b.text, p)
    val ls = lines(ed)
    var st = Code.St.Code
    ls.take(l).foreach(x => st = Code.lex(x, st, b.lang).end)
    val col = Text.col(b.text, p)
    val line = ls(l)
    Code.lex(line, st, b.lang).spans.find(sp =>
      (sp.cls == "xstr" || sp.cls == "xcom") && sp.start < col && (col < sp.end || (sp.cls == "xcom" && col == line.length)))

  private val pairs = Map('(' -> ')', '[' -> ']', '{' -> '}', '"' -> '"', '\'' -> '\'')

  /** A printable key in a code buffer: brackets and quotes come in pairs, closing keys reindent. */
  def selfInsert(ed: Ed, c: String, snapshot: Boolean): Ed =
    val b = ed.buf
    val t = b.text
    val p = b.point
    val ch = c.head
    val next = if p < t.length then t.charAt(p) else '\n'
    val prev = if p > 0 then t.charAt(p - 1) else '\n'
    val out =
      if c.length != 1 || !b.lang.isCode then insert(ed, c, snapshot)
      else if ")]}".contains(ch) && next == ch then moveTo(ed, p + 1)
      else if ch == '"' || ch == '\'' then
        val inside = inStringOrComment(ed, p)
        if next == ch && inside.exists(sp => sp.cls == "xstr" && sp.end == Text.col(t, p) + 1) then moveTo(ed, p + 1)
        else if next == ch && inside.isEmpty && prev == ch then moveTo(ed, p + 1)
        else if b.lang == Lang.Python && p >= 2 && t.substring(p - 2, p) == s"$ch$ch" && next != ch && inside.isEmpty then
          replace(ed, p, p, s"$ch$ch$ch$ch", p + 1, snapshot)
        else if inside.nonEmpty then insert(ed, c, snapshot)
        else
          val prefix = b.lang == Lang.Python && "rRbBfFuU".contains(prev) && (p < 2 || !t.charAt(p - 2).isLetterOrDigit)
          if (prev.isLetterOrDigit || prev == '_') && !prefix then insert(ed, c, snapshot)
          else if next.isLetterOrDigit || next == '_' then insert(ed, c, snapshot)
          else replace(ed, p, p, s"$ch$ch", p + 1, snapshot)
      else if "([{".contains(ch) && (next.isWhitespace || ")]},;:".contains(next)) && inStringOrComment(ed, p).isEmpty then
        replace(ed, p, p, s"$ch${pairs(ch)}", p + 1, snapshot)
      else insert(ed, c, snapshot)
    val nb = out.buf
    val l = nb.line
    if b.lang.isCode && Code.electric(lines(out)(l), Text.col(nb.text, nb.point), ch, b.lang) then
      val lv = Code.levelsFor(lines(out), l, b.lang)
      setIndent(out, l, lv.head, snapshot = false)
    else out

  /** DEL in a code buffer: an empty pair goes at once; in leading spaces, back one indentation step. */
  def backspace(ed: Ed, snapshot: Boolean): Option[Ed] =
    val b = ed.buf
    val t = b.text
    val p = b.point
    if !b.lang.isCode || p == 0 then None
    else
      val prev = t.charAt(p - 1)
      val next = if p < t.length then t.charAt(p) else '\n'
      if pairs.get(prev).contains(next) then Some(replace(ed, p - 1, p + 1, "", p - 1, snapshot))
      else
        val s = Text.lineStart(t, p)
        val before = t.substring(s, p)
        if before.nonEmpty && before.forall(_ == ' ') then
          val n = before.length % b.lang.unit match
            case 0 => b.lang.unit
            case r => r
          Some(replace(ed, p - n, p, "", p - n, snapshot))
        else None

  // ---- comments ------------------------------------------------------------------------------------

  def toggleComment(ed: Ed, first: Int, last: Int): Ed =
    val b = ed.buf
    if b.lang.isOrg then
      val ls = b.lines
      val all = (first to last).forall(i => ls(i).startsWith("# ") || ls(i).isEmpty)
      replaceLines(ed, first, last, (first to last).map(i => if all then ls(i).stripPrefix("# ") else if ls(i).isEmpty then "" else "# " + ls(i)).toVector)
    else if b.lang.comment.isEmpty then ed.msg(s"${b.lang.label} files have no comment syntax")
    else
      val out = Code.toggleComment(b.lines, first, last, b.lang)
      replaceLines(ed, first, last, out.slice(first, last + 1))

  private def replaceLines(ed: Ed, first: Int, last: Int, nl: Vector[String]): Ed =
    val t = ed.buf.text
    val s = Text.lineOffset(t, first)
    val e = Text.lineEnd(t, Text.lineOffset(t, last))
    val col = Text.col(t, ed.buf.point)
    val line = ed.buf.line
    val e1 = replace(ed, s, e, nl.mkString("\n"), s)
    val t1 = e1.buf.text
    val l1 = math.min(line, Text.lineCount(t1) - 1)
    e1.withBuf(_.copy(point = Text.atCol(t1, l1, col, true)))

  /** M-; : comment or uncomment the region's lines, or this line. */
  def commentDwim(ed: Ed): Ed =
    val b = ed.buf
    Emacs.region(ed) match
      case Some((x, y)) =>
        val first = Text.lineIndex(b.text, x)
        val last = Text.lineIndex(b.text, math.max(x, y - 1))
        toggleComment(ed, first, last).withBuf(_.copy(mark = None))
      case None => toggleComment(ed, b.line, b.line)

  /** C-x C-; : comment or uncomment this line (or the next N), then move down. */
  def commentLine(ed: Ed): Ed =
    val b = ed.buf
    val n = math.max(1, ed.argN)
    val last = math.min(b.line + n - 1, Text.lineCount(b.text) - 1)
    val e = toggleComment(ed, b.line, last)
    val t = e.buf.text
    moveTo(e, Text.lineOffset(t, math.min(last + 1, Text.lineCount(t) - 1)))

  // ---- whole buffer --------------------------------------------------------------------------------

  /** Reindent everything, drop trailing spaces, end with a newline. */
  def format(ed: Ed): Ed =
    val b = ed.buf
    if !b.lang.isCode then deleteTrailingWhitespace(ed)
    else
      val ls = Code.reindent(b.lines.map(_.reverse.dropWhile(c => c == ' ' || c == '\t').reverse), 0, b.lines.length - 1, b.lang)
      val text = ls.mkString("\n").reverse.dropWhile(_ == '\n').reverse + "\n"
      val line = b.line
      val col = Text.col(b.text, b.point) - Code.indentOf(b.lines(line)) max 0
      val e = edit(ed, _ => (text, 0))
      val l = math.min(line, Text.lineCount(text) - 1)
      val s = Text.lineOffset(text, l)
      val ind = Code.indentOf(Text.lines(text)(l))
      val changed = if text == b.text then "already formatted" else s"reindented ${ls.length} lines"
      e.withBuf(_.copy(point = math.min(Text.lineEnd(text, s), s + ind + col))).msg(s"${b.lang.label}: $changed")

  def deleteTrailingWhitespace(ed: Ed): Ed =
    val b = ed.buf
    val text = b.lines.map(_.reverse.dropWhile(c => c == ' ' || c == '\t').reverse).mkString("\n")
    if text == b.text then ed.msg("No trailing whitespace")
    else edit(ed, _ => (text, math.min(b.point, text.length))).msg("Deleted trailing whitespace")

  // ---- problems ------------------------------------------------------------------------------------

  def problems(b: Buf): List[Problem] = if b.lang.isCode then Code.check(b.lines, b.lang, b.name) else Nil

  /** `SPC c x`, `:make`, `C-c ! l`: list the problems in another window; RET jumps to one. */
  def listProblems(ed: Ed): Ed =
    val b = ed.buf
    if !b.lang.isCode then ed.msg("Problems are checked in Python, Java, C and C++ files")
    else
      val ps = problems(b)
      if ps.isEmpty then ed.msg(s"No problems in ${b.name} (brackets, strings, comments${if b.lang == Lang.Python then ", indentation" else ""})")
      else
        val rows = ps.map(p => s"${b.name}:${p.line + 1}:${p.col + 1}: ${if p.error then "error" else "warning"}: ${p.message}")
        val bf = Emacs.menuBuf("*Problems*", "problems", s"#+TITLE: Problems in ${b.name}\n# RET jumps to the problem on this line, q closes. ]e / [e (M-g n / M-g p) step through them.", rows)
        Windows.inOther(ed, select = true)(e => Emacs.openMenu(e, bf)).msg(s"${ps.size} problem${if ps.size == 1 then "" else "s"}")

  private val ProblemRow = """^(.+?):(\d+):(\d+): .*$""".r

  /** RET on a `*Problems*` row. */
  def openProblem(ed: Ed, row: String): Ed =
    row match
      case ProblemRow(name, l, c) =>
        val e = openByName(ed, name)
        val t = e.buf.text
        val line = math.min(l.toInt - 1, Text.lineCount(t) - 1)
        moveTo(pushJump(e), math.min(Text.lineEnd(t, Text.lineOffset(t, line)), Text.lineOffset(t, line) + c.toInt - 1))
      case _ => ed.msg("No problem on this line")

  /** `]e` / `[e`, `M-g n` / `M-g p`: the next or previous problem. */
  def nextProblem(ed: Ed, dir: Int): Ed =
    val b = ed.buf
    val ps = problems(b)
    if ps.isEmpty then ed.msg(if b.lang.isCode then "No problems" else "Problems are checked in Python, Java, C and C++ files")
    else
      val l = b.line
      val target = if dir > 0 then ps.find(_.line > l).getOrElse(ps.head) else ps.reverse.find(_.line < l).getOrElse(ps.last)
      val t = b.text
      val s = Text.lineOffset(t, target.line)
      moveTo(pushJump(ed), math.min(Text.lineEnd(t, s), s + target.col)).msg(s"${target.line + 1}: ${target.message}")

  // ---- symbols -------------------------------------------------------------------------------------

  def symbols(b: Buf): List[Code.Sym] = Code.symbols(b.lines, b.lang)

  /** Lines that start a definition: the code-buffer meaning of `[[`, `]]` and C-M-a. */
  def defLines(b: Buf): Vector[Int] = symbols(b).map(_.line).toVector

  def symbolLabel(s: Code.Sym): String = s"${"  " * s.depth}${s.name}  (${s.kind}, line ${s.line + 1})"

  private val LabelLine = """.*\(.*, line (\d+)\)$""".r

  /** `SPC c j`, `SPC s i`, `M-g i`: jump to a definition in this file, chosen by name. */
  def symbolPrompt(ed: Ed): Ed =
    val ss = symbols(ed.buf)
    if ss.isEmpty then ed.msg(if ed.buf.lang.isCode || ed.buf.lang == Lang.Markdown then "No definitions in this file" else "Symbols are listed in code and Markdown files")
    else
      val o = Keys.openMini(ed, MiniKind.Prompt("goto-symbol"), "Go to symbol: ")
      o.copy(mini = o.mini.map(_.copy(data = ss.map(symbolLabel))))

  def gotoSymbol(ed: Ed, chosen: String): Ed =
    chosen match
      case LabelLine(n) =>
        val t = ed.buf.text
        val l = math.min(n.toInt - 1, Text.lineCount(t) - 1)
        moveTo(pushJump(ed), Text.firstNonBlank(t, Text.lineOffset(t, l)))
      case _ => ed.msg("No such symbol")

  /** `M-.`, `gd`, `SPC c d` in code: the definition of the name under the cursor, in this file. */
  def gotoDefinition(ed: Ed): Ed =
    val b = ed.buf
    Text.wordAt(b.text, b.point) match
      case None => ed.msg("No name under the cursor")
      case Some((x, y)) =>
        val w = b.text.substring(x, y)
        symbols(b).find(s => s.name == w || s.name.split("::").lastOption.contains(w)) match
          case Some(s) =>
            val t = b.text
            val s0 = Text.lineOffset(t, s.line)
            val at = t.indexOf(w, s0) match
              case i if i >= 0 && i < Text.lineEnd(t, s0) => i
              case _ => Text.firstNonBlank(t, s0)
            moveTo(pushJump(ed), at).copy(tags = (b.name, b.point) :: ed.tags).msg(s"${s.kind} ${s.name}, line ${s.line + 1}")
          case None => ed.msg(s"No definition of $w in this file")

  def beginningOfDefun(ed: Ed): Ed =
    val b = ed.buf
    val l = b.line
    val here = Text.lineStart(b.text, b.point)
    val ds = defLines(b)
    ds.reverse.find(d => d < l || (d == l && b.point > Text.firstNonBlank(b.text, here))).fold(moveTo(ed, 0)) { d =>
      moveTo(ed, Text.firstNonBlank(b.text, Text.lineOffset(b.text, d)))
    }

  def endOfDefun(ed: Ed): Ed =
    val b = ed.buf
    val ls = b.lines
    val l = b.line
    val ds = defLines(b)
    val own = ds.reverse.find(_ <= l).filter(d => Code.defEnd(ls, d, b.lang) > l)
    own.orElse(ds.find(_ > l)) match
      case None => moveTo(ed, b.text.length)
      case Some(d) =>
        val end = Code.defEnd(ls, d, b.lang)
        moveTo(ed, if end >= ls.length then b.text.length else Text.lineOffset(b.text, end))

  def markDefun(ed: Ed): Ed =
    val b = ed.buf
    val ls = b.lines
    defLines(b).reverse.find(_ <= b.line) match
      case None => ed.msg("Not in a definition")
      case Some(d) =>
        val end = Code.defEnd(ls, d, b.lang)
        val z = if end >= ls.length then b.text.length else Text.lineOffset(b.text, end)
        ed.withBuf(x => x.copy(point = Text.lineOffset(x.text, d), mark = Some(z)))

  // ---- the repository ------------------------------------------------------------------------------

  /** Why a repository path can't be used, if it can't. */
  def pathProblem(path: String): Option[String] =
    val segs = path.split("/", -1).toList
    if path.trim.isEmpty then Some("No path given")
    else if path.startsWith("/") || path.contains("\\") then Some("Use a path inside the repository, like files/hello.py")
    else if segs.exists(s => s.isEmpty || s == "." || s == "..") then Some(s"$path is not a clean path")
    else if segs.head == ".git" || segs.head == ".github" then Some("Files under .git and .github can't be written from here")
    else if path.endsWith(".vault.json") then Some("That looks like an encrypted vault file: pick another path")
    else if path.length > 300 then Some("That path is too long")
    else None

  def defaultPath(name: String): String = s"files/${name.replace(' ', '-')}"

  private def noRepo(ed: Ed): Ed =
    ed.msg("Repository files use GitHub sync: set the repository and a token on the Sync page first")

  /**
   * `SPC g w`, `:Gwrite [path]`, `C-x v v`: save this note, then commit it to the repository as a
   * plain-text file. The first push to a path asks, because the copy on GitHub is not encrypted.
   */
  def push(ed0: Ed, arg: String, force: Boolean): Ed =
    val ed = ed0
    ed.catalog.repo match
      case None => noRepo(ed)
      case Some(repo) =>
        ed.buf.source match
          case Source.NoteSrc(id) =>
            val e = save(ed, quiet = true)
            val note = e.catalog.notes.find(_.id == id)
            val path = Option(arg.trim).filter(_.nonEmpty).orElse(note.map(_.repoPath).filter(_.nonEmpty)).getOrElse(defaultPath(e.buf.name))
            pathProblem(path) match
              case Some(err) => e.msg(err)
              case None =>
                val text = e.buf.text
                val same = note.exists(_.repoPath == path)
                val sha = if same then note.fold("")(_.repoSha) else ""
                def go(x: Ed) = x.emit(Effect.PushFile(id, path, text, sha, force)).msg(s"Pushing $path to $repo…")
                if same then go(e)
                else
                  e.copy(await = Some(Await(s"Push ${e.buf.name} to $repo as $path in PLAIN TEXT (not encrypted)? (y or n) ", (x, k) =>
                    if k == "y" || k == "Y" then go(x) else x.msg("Not pushed")))).msg(s"Push ${e.buf.name} to $repo as $path in PLAIN TEXT (not encrypted)? (y or n) ")
          case Source.Scratch => ed.msg("Push a note: open a file with SPC . name.py (or C-x C-f), then SPC g w")
          case _ => ed.msg("Only notes can be pushed to the repository")

  /** `SPC g o`, `:Gread [path]`: open a file from the repository (no path: pick from the list). */
  def read(ed: Ed, arg: String, force: Boolean): Ed =
    ed.catalog.repo match
      case None => noRepo(ed)
      case Some(_) =>
        val path = arg.trim
        if path.isEmpty then
          val o = Keys.openMini(ed, MiniKind.Prompt("repo-read"), "Open repository file: ")
          o.copy(mini = o.mini.map(_.copy(data = List(if force then "!" else "")))).emit(Effect.ListRepo(show = false))
        else pathProblem(path) match
          case Some(err) => ed.msg(err)
          case None      => ed.emit(Effect.FetchFile(path, force)).msg(s"Reading $path…")

  /** `SPC g r`, `:Gread` in a pushed file: replace it with the repository's copy. */
  def pull(ed: Ed, force: Boolean): Ed =
    ed.buf.source match
      case Source.NoteSrc(id) =>
        ed.catalog.notes.find(_.id == id).map(_.repoPath).filter(_.nonEmpty) match
          case Some(path) => read(ed, path, force)
          case None       => read(ed, "", force)
      case _ => read(ed, "", force)

  /** `SPC g l`, `:Gls`, `C-x v d`: list the repository's files. */
  def list(ed: Ed): Ed =
    ed.catalog.repo match
      case None    => noRepo(ed)
      case Some(r) => ed.emit(Effect.ListRepo(show = true)).msg(s"Listing $r…")

  // the host calls these when GitHub answers

  def pushed(ed: Ed, id: String, path: String, sha: String, commit: String): Ed =
    val now = ed.now
    val notes = ed.catalog.notes.map(n => if n.id == id then n.copy(repoPath = path, repoSha = sha) else n)
    ed.copy(catalog = ed.catalog.copy(notes = notes, repoFiles = (path :: ed.catalog.repoFiles).distinct))
      .emit(Effect.NoteRepo(id, path, sha))
      .msg(s"Pushed $path to ${ed.catalog.repo.getOrElse("GitHub")} in plain text${if commit.nonEmpty then s" (commit ${commit.take(7)})" else ""}")

  def fetched(ed: Ed, path: String, content: String, sha: String, force: Boolean): Ed =
    val text = content.replace("\r\n", "\n")
    ed.catalog.notes.find(_.repoPath == path) match
      case Some(n) =>
        val open = ed.bufs.indexWhere(_.source == Source.NoteSrc(n.id))
        if open >= 0 && ed.bufs(open).modified && !force then
          ed.msg(s"${noteName(n)} has unsaved changes: :Gread! (or C-u SPC g r) replaces them with $path")
        else
          val e0 = openByName(ed, noteName(n))
          val e1 = if e0.buf.text == text then e0 else edit(e0, _ => (text, math.min(e0.buf.point, text.length)))
          val e2 = save(e1.withBuf(_.copy(saved = "")), quiet = true)
          val notes = e2.catalog.notes.map(x => if x.id == n.id then x.copy(repoPath = path, repoSha = sha) else x)
          e2.copy(catalog = e2.catalog.copy(notes = notes)).emit(Effect.NoteRepo(n.id, path, sha))
            .msg(if e0.buf.text == text then s"${noteName(n)} matches $path" else s"Read $path into ${noteName(n)}")
      case None =>
        val base = path.split("/").last
        val taken = ed.catalog.notes.map(noteName).toSet ++ ed.bufs.map(_.name)
        val name = Iterator.from(1).map { i =>
          if i == 1 then base
          else base.lastIndexOf('.') match
            case -1 => s"$base-$i"
            case d  => s"${base.substring(0, d)}-$i${base.substring(d)}"
        }.find(n => !taken.contains(n) && !taken.contains(s"$n.org")).get
        val title = if Lang.isFileName(name) then name else s"$name.txt"
        val id = Ids.next()
        val note = flashcards.core.Note(id, title, text, ed.now, ed.now, repoPath = path, repoSha = sha)
        val e = addBuffer(ed.copy(catalog = ed.catalog.copy(notes = ed.catalog.notes :+ note)), Buf(noteName(note), Source.NoteSrc(id), text, saved = text))
        e.emit(Effect.SaveNote(id, title, text)).emit(Effect.NoteRepo(id, path, sha))
          .msg(s"Read $path as ${noteName(note)} (now also kept encrypted in your vault)")

  def listed(ed: Ed, paths: List[String], show: Boolean): Ed =
    val e = ed.copy(catalog = ed.catalog.copy(repoFiles = paths))
    if !show then e
    else
      val repo = ed.catalog.repo.getOrElse("the repository")
      val rows = paths.map(p => s"  $p")
      val bf = Emacs.menuBuf("*Repo files*", "repo", s"#+TITLE: Files in $repo\n# RET opens the file on this line (plain text on GitHub), q closes. Vault files are not listed.", rows)
      Windows.inOther(e, select = true)(x => Emacs.openMenu(x, bf)).msg(s"${paths.size} file${if paths.size == 1 then "" else "s"} in $repo")

  def failed(ed: Ed, message: String): Ed = ed.msg(message)
