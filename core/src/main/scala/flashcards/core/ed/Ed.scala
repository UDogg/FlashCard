package flashcards.core.ed

import flashcards.core.{Ids, Note}

/** Where a buffer's text comes from and goes back to. */
enum Source:
  case Scratch
  case NoteSrc(id: String)
  case Outline(deckId: String)
  case Help
  /** A read-only list (`*Buffer List*`, `*Notes*`): RET opens the name at the end of the line. */
  case Menu(kind: String)
  /** The `*shell*` buffer: RET on a `$ ` line runs it with the built-in filters. */
  case ShellBuf

final case class Snap(text: String, point: Int)

final case class Buf(
    name: String,
    source: Source,
    text: String,
    point: Int = 0,
    mark: Option[Int] = None,
    saved: String = "",
    undo: List[Snap] = Nil,
    redo: List[Snap] = Nil,
    folds: Set[Int] = Set.empty,
    global: Int = 2,
    emacsState: Boolean = false,
    readOnly: Boolean = false,
    goal: Option[Int] = None,
    marks: Map[Char, Int] = Map.empty,
    changes: Vector[Int] = Vector.empty,
    changeIdx: Int = 0,
    lineUndo: Option[(Int, String)] = None,
    lastVisual: Option[(VState, Int, Int)] = None,
    markRing: List[Int] = Nil,
    foldLevel: Int = 0
):
  def modified: Boolean    = !readOnly && text != saved
  def lines: Vector[String] = Text.lines(text)
  def line: Int             = Text.lineIndex(text, point)
  /** Org, plain text or a programming language, from the buffer's name. */
  def lang: Lang            = Lang.of(name)
  def isOrg: Boolean        = lang.isOrg

enum VState:
  case Normal, Insert, Visual, VisualLine, VisualBlock, Replace

enum MiniKind:
  case Ex, MX, SwitchBuffer, FindNote, RenameNote
  case Search(forward: Boolean)
  case ISearch(forward: Boolean, origin: Int, regex: Boolean = false)
  /** Any other prompt; `Keys.promptDone` acts on it by id. */
  case Prompt(id: String)

/**
 * The minibuffer. `target` says where a chosen buffer opens: 0 this window, 1 another window,
 * 2 another window without selecting it, 3 instead of this buffer (find-alternate-file), 4 another
 * window read-only. `hist` walks the history with M-p / M-n; `ok` is the last input an I-search found.
 */
final case class Mini(kind: MiniKind, prompt: String, input: String = "", sel: Int = 0, target: Int = 0, hist: Int = -1,
                      ok: String = "", data: List[String] = Nil)

/**
 * What the editor knows about the vault: notes to open and decks whose outline can be edited.
 * `repo` names the GitHub repository files are pushed to ("owner/repo@branch"), when sync is set
 * up; `repoFiles` is its last file listing.
 */
final case class Catalog(notes: List[Note] = Nil, decks: List[(String, String)] = Nil, outline: String => String = _ => "",
                         repo: Option[String] = None, repoFiles: List[String] = Nil)

/** Side effects for the host page to carry out after a key press. */
enum Effect:
  case Close
  case SaveNote(id: String, title: String, body: String)
  case DeleteNote(id: String)
  case ApplyOutline(deckId: String, text: String)
  case OpenLink(target: String)
  case Clipboard(text: String)
  /** Scroll window `win` (a [[Win]] id); the host knows how tall it is. */
  case Scroll(win: Int, to: ScrollTo)
  /** Put the system clipboard, which can only be read asynchronously (`"+p`). */
  case PasteClipboard(after: Boolean, count: Int)
  /**
   * `p` / `P` / `gp` / `gP` (key "p", "P", "gp", "gP"), visual `p` / `P` ("vp", "vP") or `C-y` ("C-y") with the system clipboard in reach: read it,
   * pass it to [[Ed.adoptClipboard]], then run the put with [[Ed.putNow]].
   */
  case PutClipboard(key: String, count: Int)
  /** Commit note `id`'s text to the repository at `path` as plain text; `sha` is the copy it replaces. */
  case PushFile(id: String, path: String, text: String, sha: String, force: Boolean)
  /** Read a plain-text file from the repository; the host answers with [[Coding.fetched]]. */
  case FetchFile(path: String, force: Boolean)
  /** List the repository's files; the host answers with [[Coding.listed]]. */
  case ListRepo(show: Boolean)
  /** Remember where a note lives in the repository. */
  case NoteRepo(id: String, path: String, sha: String)

enum ScrollTo:
  /** Positive scrolls the text up (C-e), negative down (C-y). */
  case Lines(n: Int)
  case Pages(n: Int)
  case Top, Center, Bottom
  /** Horizontal scroll by columns when lines are not wrapped (zl, zh, C-x <, C-x >). */
  case Cols(n: Int)
  case ColStart, ColEnd

/** A killed or yanked piece of text; `block` for rectangles and Vim visual-block yanks. */
final case class Kill(text: String = "", linewise: Boolean = false, block: Boolean = false)

/** A window: which buffer it shows and its own cursor. The selected window's cursor lives in its buffer. */
final case class Win(id: Int, buf: Int, point: Int = 0)

/** How windows tile the editor: `side` splits are side by side (C-x 3), others stacked (C-x 2). */
enum Layout:
  case Leaf(id: Int)
  case Split(side: Boolean, a: Layout, b: Layout, ratio: Double = 0.5)

  def leaves: Vector[Int] = this match
    case Leaf(id)          => Vector(id)
    case Split(_, a, b, _) => a.leaves ++ b.leaves

/** Emacs's prefix argument: `C-u` (×4 each), `C-u 12`, `M-5`, `M--`. */
final case class UArg(digits: String = "", neg: Boolean = false, cu: Int = 0):
  def value: Int =
    val base = if digits.nonEmpty then digits.take(6).toInt else if cu > 0 then math.pow(4, cu).toInt else 1
    if neg then -base else base
  def label: String =
    (if cu > 0 && digits.isEmpty then List.fill(cu)("C-u").mkString(" ") else "C-u") + (if neg then " -" else "") + (if digits.nonEmpty then s" $digits" else "") + "-"

/** An interactive replace in progress (M-%, C-M-%, :s///c). */
final case class QR(pat: String, rep: String, regex: Boolean, end: Int, count: Int, cur: (Int, Int), back: List[Int],
                    vim: Boolean, perLine: Boolean, lastLine: Int = -1)

/** A command waiting for one more key, such as a register name or M-z's character. */
final case class Await(prompt: String, k: (Ed, String) => Ed)

final case class Ed(
    bufs: Vector[Buf],
    cur: Int = 0,
    prev: Int = 0,
    evil: Boolean = true,
    vs: VState = VState.Normal,
    pending: List[String] = Nil,
    mini: Option[Mini] = None,
    message: String = "",
    search: Option[(String, Boolean)] = None,
    highlight: Boolean = true,
    lastChange: List[String] = Nil,
    recording: Option[List[String]] = None,
    replaying: Boolean = false,
    lastFind: Option[(String, Char)] = None,
    lineNumbers: Boolean = true,
    wrap: Boolean = true,
    catalog: Catalog = Catalog(),
    effects: Vector[Effect] = Vector.empty,
    pageLines: Int = 20,
    lastCmd: String = "",
    prevCmd: String = "",
    now: Long = 0L,
    tzMinutes: Int = 0,
    ring: Vector[Kill] = Vector.empty,
    yank: Option[(Int, Int, Int)] = None,
    regs: Map[Char, Kill] = Map.empty,
    posRegs: Map[Char, (String, Int)] = Map.empty,
    reg: Option[Char] = None,
    gmarks: Map[Char, (String, Int)] = Map.empty,
    jumps: Vector[(String, Int)] = Vector.empty,
    jumpIdx: Int = 0,
    tags: List[(String, Int)] = Nil,
    wins: Vector[Win] = Vector(Win(0, 0)),
    sel: Int = 0,
    layout: Layout = Layout.Leaf(0),
    prevWin: Int = 0,
    views: Map[Int, (Int, Int)] = Map.empty,
    uarg: Option[UArg] = None,
    lastCommand: String = "",
    kmacro: Option[(Option[Char], Vector[String])] = None,
    lastKbd: Vector[String] = Vector.empty,
    macros: Map[Char, Vector[String]] = Map.empty,
    named: Map[String, Vector[String]] = Map.empty,
    lastAt: Option[Char] = None,
    executing: Int = 0,
    qr: Option[QR] = None,
    await: Option[Await] = None,
    describing: Option[List[String]] = None,
    /** The host can read the system clipboard: `p`, `P` and `C-y` then paste what was copied in other apps. */
    sysClip: Boolean = false,
    abbrevs: Map[String, String] = Map.empty,
    abbrevMode: Boolean = false,
    dabbrev: Option[(Int, Int, String, List[String])] = None,
    fillColumn: Int = 70,
    fillPrefix: String = "",
    history: Map[String, Vector[String]] = Map.empty,
    lastEx: String = "",
    lastComplex: Option[(String, String)] = None,
    lastSub: Option[(String, String, String)] = None,
    lastInsert: String = "",
    exMode: Boolean = false,
    recenter: Int = 0,
    replaced: List[Option[Char]] = Nil,
    blockInsert: Option[(Int, Int, Int, Int, Boolean)] = None,
    blockDollar: Boolean = false,
    insStart: Int = 0,
    cmdCount: Int = 0
):
  def buf: Buf             = bufs(cur)
  /** The newest kill (Vim's unnamed register, Emacs's C-y). */
  def kill: Kill           = ring.headOption.getOrElse(Kill())
  def winId: Int           = wins(sel).id
  /** Windows with the selected one's buffer and cursor written back. */
  def synced: Ed           = copy(wins = wins.updated(sel, wins(sel).copy(buf = cur, point = buf.point)))
  def argN: Int            = uarg.fold(1)(_.value)
  def emacsKeys: Boolean   = !evil || buf.emacsState
  def withBuf(f: Buf => Buf): Ed = copy(bufs = bufs.updated(cur, f(buf)))
  def msg(m: String): Ed   = copy(message = m)
  def emit(e: Effect): Ed  = copy(effects = effects :+ e)
  def drain: (Ed, Vector[Effect]) = (copy(effects = Vector.empty), effects)

  /** Text of the mode-line state tag, like evil's `<N>`. */
  def stateTag: String =
    if !evil then "Emacs"
    else if buf.emacsState then "<E>"
    else
      vs match
        case VState.Normal     => "<N>"
        case VState.Insert     => "<I>"
        case VState.Visual      => "<V>"
        case VState.VisualLine  => "<VL>"
        case VState.VisualBlock => "<VB>"
        case VState.Replace     => "<R>"

  /** Selected range [a, b) to highlight: Vim visual selections or the active Emacs region. */
  def selection: Option[(Int, Int)] =
    val b = buf
    if emacsKeys then b.mark.filter(_ != b.point).map(m => (math.min(m, b.point), math.max(m, b.point)))
    else
      vs match
        case VState.Visual =>
          b.mark.map { m =>
            val (x, y) = (math.min(m, b.point), math.max(m, b.point))
            (x, math.min(b.text.length, y + 1))
          }
        case VState.VisualLine =>
          b.mark.map { m =>
            val (x, y) = (math.min(m, b.point), math.max(m, b.point))
            (Text.lineStart(b.text, x), math.min(b.text.length, Text.lineEnd(b.text, y) + 1))
          }
        case _ => None

  /** Vim visual-block rectangle: lines l1..l2, columns [c1, c2). */
  def blockRect: Option[(Int, Int, Int, Int)] =
    if emacsKeys || vs != VState.VisualBlock then None
    else buf.mark.map { m =>
      val (l1, l2, c1, c2) = Fmt.rect(buf.text, m, buf.point)
      (l1, l2, c1, if blockDollar then Int.MaxValue / 2 else c2 + 1)
    }

  /** Every selected range, one per line for a visual block. */
  def selRanges: Vector[(Int, Int)] = blockRect match
    case Some((l1, l2, c1, c2)) =>
      val t = buf.text
      (l1 to l2).toVector.map { l =>
        val s = Text.lineOffset(t, l)
        val e = Text.lineEnd(t, s)
        (math.min(s + c1, e), s + math.min(c2, e - s))
      }.filter((a, b) => b > a)
    case None => selection.toVector

  /** Whether the cursor should be drawn as a block (Vim normal/visual) or a bar. */
  def blockCursor: Boolean = !emacsKeys && vs != VState.Insert && vs != VState.Replace

object Ed:
  val ScratchId = "scratch"

  val ScratchWelcome: String =
    """#+TITLE: *scratch*
      |# Notes here are encrypted with the rest of your vault. SPC h (or F1 ?) for help, SPC H k (F1 k) to ask what a key does.
      |
      |* Ideas
      |- [ ] Turn this list into cards
      |* Reading notes
      |""".stripMargin

  def initial(catalog: Catalog, evil: Boolean, now: Long): Ed =
    val body = catalog.notes.find(_.id == ScratchId).map(_.body).getOrElse(ScratchWelcome)
    val abbrevs = parseAbbrevs(catalog.notes.find(_.title == AbbrevNote).map(_.body).getOrElse(""))
    Ed(Vector(Buf("*scratch*", Source.Scratch, body, saved = body)), evil = evil, catalog = catalog, now = now,
      abbrevs = abbrevs, abbrevMode = abbrevs.nonEmpty)

  /** Abbrevs are kept in this note (encrypted with the vault), one `name<TAB>expansion` per line. */
  val AbbrevNote = "abbrev_defs"

  def parseAbbrevs(body: String): Map[String, String] =
    body.linesIterator.filterNot(l => l.startsWith("#") || l.trim.isEmpty).flatMap { l =>
      l.split("\t", 2) match
        case Array(k, v) if k.trim.nonEmpty => Some(k.trim -> v.replace("\\n", "\n"))
        case _ => None
    }.toMap

  /** Write the abbrev table back to its note. */
  def saveAbbrevs(ed: Ed): Ed =
    val body = (s"#+TITLE: $AbbrevNote" :: "# Abbrevs for the scratch editor: name, a tab, then the expansion. C-x a g defines one." ::
      ed.abbrevs.toList.sortBy(_._1).map((k, v) => s"$k\t${v.replace("\n", "\\n")}")).mkString("\n")
    val existing = ed.catalog.notes.find(_.title == AbbrevNote)
    val id = existing.map(_.id).getOrElse(Ids.next())
    val note = Note(id, AbbrevNote, body, existing.map(_.createdAt).getOrElse(ed.now), ed.now)
    val e = ed.copy(catalog = ed.catalog.copy(notes = ed.catalog.notes.filterNot(_.id == id) :+ note)).emit(Effect.SaveNote(id, AbbrevNote, body))
    // keep an open abbrev_defs buffer in step
    e.copy(bufs = e.bufs.map(b => if b.source == Source.NoteSrc(id) && !b.modified then b.copy(text = body, saved = body, point = math.min(b.point, body.length)) else b))

  def noteName(n: Note): String = if n.id == ScratchId then "*scratch*" else fileName(n.title)

  /** A note's buffer name: file names (`hello.py`) as they are, other titles with `.org`. */
  def fileName(title: String): String = if Lang.isFileName(title) || title.endsWith(".org") then title else s"$title.org"
  def outlineName(deck: String): String = s"*outline: $deck*"

  // ---- buffers ------------------------------------------------------------------------------------

  def switchTo(ed: Ed, i: Int, jump: Boolean = true): Ed =
    if i == ed.cur || i < 0 || i >= ed.bufs.length then ed
    else
      val e0 = if jump then pushJump(ed) else ed
      val e1 = e0.copy(cur = i, prev = ed.cur, vs = VState.Normal, pending = Nil)
      e1.copy(wins = e1.wins.updated(e1.sel, e1.wins(e1.sel).copy(buf = i))).withBuf(b => b.copy(mark = None))

  def findBuffer(ed: Ed, name: String): Option[Int] = ed.bufs.indexWhere(_.name == name) match
    case -1 => None
    case i  => Some(i)

  def addBuffer(ed: Ed, b: Buf): Ed =
    findBuffer(ed, b.name) match
      case Some(i) => switchTo(ed, i)
      case None    => switchTo(ed.copy(bufs = ed.bufs :+ b), ed.bufs.length)

  def scratch(ed: Ed): Ed =
    findBuffer(ed, "*scratch*") match
      case Some(i) => switchTo(ed, i)
      case None =>
        val body = ed.catalog.notes.find(_.id == ScratchId).map(_.body).getOrElse(ScratchWelcome)
        addBuffer(ed, Buf("*scratch*", Source.Scratch, body, saved = body))

  /** Every name that `switch-to-buffer` offers: open buffers first, then notes and deck outlines. */
  def bufferCandidates(ed: Ed): List[String] =
    val open = (ed.bufs.indices.filter(_ != ed.cur).sortBy(i => if i == ed.prev then -1 else i).map(ed.bufs(_).name) :+ ed.buf.name).toList
    val notes = ed.catalog.notes.map(noteName).filterNot(open.contains)
    val outlines = ed.catalog.decks.map((_, n) => outlineName(n)).filterNot(open.contains)
    val extra = List("*scratch*", "*help*").filterNot(open.contains)
    (open ++ notes ++ outlines ++ extra).distinct

  /** Open a buffer by name, creating a new note when nothing matches. */
  def openByName(ed: Ed, raw: String): Ed =
    val name = raw.trim
    if name.isEmpty then ed
    else
      findBuffer(ed, name) match
        case Some(i) => switchTo(ed, i)
        case None if name == "*scratch*" => scratch(ed)
        case None if name == "*help*" => help(ed)
        case None =>
          ed.catalog.notes.find(n => noteName(n) == name || n.title.equalsIgnoreCase(name.stripSuffix(".org"))) match
            case Some(n) => addBuffer(ed, Buf(noteName(n), Source.NoteSrc(n.id), n.body, saved = n.body))
            case None =>
              ed.catalog.decks.find((_, d) => outlineName(d) == name) match
                case Some((id, d)) =>
                  val t = ed.catalog.outline(id)
                  addBuffer(ed, Buf(outlineName(d), Source.Outline(id), t, saved = t))
                case None => newNote(ed, name.stripSuffix(".org"))

  def newNote(ed: Ed, title0: String): Ed =
    val title = if title0.trim.isEmpty then s"note-${ed.bufs.length}" else title0.trim
    val id    = Ids.next()
    val file  = Lang.isFileName(title)
    val (body, at) = if file then Code.template(title) else { val t = s"#+TITLE: $title\n\n* "; (t, t.length) }
    val b     = Buf(fileName(title), Source.NoteSrc(id), body, point = at, saved = "")
    val ed2   = addBuffer(ed, b)
    val ed3   = ed2.copy(catalog = ed2.catalog.copy(notes = ed2.catalog.notes :+ Note(id, title, "", ed.now, ed.now)))
    val what  = if file then s"New ${b.lang.label.toLowerCase} file" else "New note"
    (if ed3.emacsKeys then ed3 else ed3.copy(vs = VState.Insert)).msg(s"$what: ${b.name} (saved, encrypted, when you write it)")

  def help(ed: Ed): Ed =
    findBuffer(ed, "*help*") match
      case Some(i) => switchTo(ed, i)
      case None    => addBuffer(ed, Buf("*help*", Source.Help, Help.text, saved = Help.text, readOnly = true))

  def killBuffer(ed: Ed): Ed =
    val e1 = save(ed, quiet = true)
    if e1.bufs.length == 1 then
      if e1.buf.source == Source.Scratch then e1.msg("Can't kill the last buffer") else scratch(e1).pipe(e => killAt(e, 0))
    else killAt(e1, e1.cur)

  private[ed] def killAt(ed0: Ed, i: Int): Ed =
    val ed = ed0.synced
    val name = ed.bufs(i).name
    val rest = ed.bufs.patch(i, Nil, 1)
    val target = if ed.prev != i && ed.prev < ed.bufs.length then ed.prev else if i == 0 then 1 else 0
    val nt = math.max(0, if target > i then target - 1 else math.min(target, rest.length - 1))
    val curAfter = if ed.cur == i then nt else if ed.cur > i then ed.cur - 1 else ed.cur
    val wins = ed.wins.map(w => if w.buf == i then w.copy(buf = nt, point = rest.lift(nt).fold(0)(_.point)) else if w.buf > i then w.copy(buf = w.buf - 1) else w)
    ed.copy(bufs = rest, cur = curAfter, prev = nt, vs = VState.Normal, wins = wins).msg(s"Killed $name")

  def cycleBuffer(ed: Ed, dir: Int): Ed = switchTo(ed, (ed.cur + dir + ed.bufs.length) % ed.bufs.length)

  /** Write the current buffer back: notes are saved, deck outlines are applied. */
  def save(ed: Ed, quiet: Boolean = false): Ed =
    val b = ed.buf
    b.source match
      case Source.Help => if quiet then ed else ed.msg("*help* is read-only")
      case _ if !b.modified => if quiet then ed else ed.msg("(No changes need to be saved)")
      case Source.Outline(deck) => ed.withBuf(_.copy(saved = b.text)).emit(Effect.ApplyOutline(deck, b.text)).msg(s"Applying ${b.name}…")
      case src =>
        val id = src match
          case Source.NoteSrc(i) => i
          case _                 => ScratchId
        val file = src != Source.Scratch && Lang.isFileName(b.name)
        val title =
          if file then b.name
          else titleOf(b.text).filter(_ => src != Source.Scratch).getOrElse(if src == Source.Scratch then "*scratch*" else b.name.stripSuffix(".org"))
        val name = if src == Source.Scratch then "*scratch*" else fileName(title)
        val old  = ed.catalog.notes.find(_.id == id)
        val note = Note(id, title, b.text, old.map(_.createdAt).getOrElse(ed.now), ed.now, old.fold("")(_.repoPath), old.fold("")(_.repoSha))
        val cat  = ed.catalog.copy(notes = ed.catalog.notes.filterNot(_.id == id) :+ note)
        ed.copy(catalog = cat).withBuf(_.copy(saved = b.text, name = name)).emit(Effect.SaveNote(id, title, b.text))
          .pipe(e => if quiet then e else e.msg(s"Wrote $name (encrypted)"))

  def saveAll(ed: Ed): Ed =
    ed.bufs.indices.foldLeft(ed) { (e, i) =>
      if e.bufs(i).modified && !e.bufs(i).source.isInstanceOf[Source.Outline] then
        val back = e.cur
        save(e.copy(cur = i), quiet = true).copy(cur = back)
      else e
    }

  def deleteNote(ed: Ed): Ed =
    ed.buf.source match
      case Source.NoteSrc(id) =>
        val name = ed.buf.name
        killAt(ed.copy(catalog = ed.catalog.copy(notes = ed.catalog.notes.filterNot(_.id == id))).emit(Effect.DeleteNote(id)), ed.cur)
          .pipe(e => if e.bufs.isEmpty then scratch(e.copy(bufs = Vector(Buf("*scratch*", Source.Scratch, ScratchWelcome, saved = ScratchWelcome)), cur = 0)) else e)
          .msg(s"Deleted note $name")
      case _ => ed.msg("Only notes can be deleted")

  def renameNote(ed: Ed, title: String): Ed =
    ed.buf.source match
      case Source.NoteSrc(_) if title.trim.nonEmpty && (Lang.isFileName(title.trim) || Lang.isFileName(ed.buf.name)) =>
        val t = title.trim
        save(ed.withBuf(b => b.copy(name = fileName(t), saved = "")), quiet = true).msg(s"Renamed to ${fileName(t)}")
      case Source.NoteSrc(_) if title.trim.nonEmpty =>
        val t = title.trim
        val text = titleOf(ed.buf.text) match
          case Some(_) => ed.buf.text.replaceFirst("(?m)^#\\+TITLE:.*$", java.util.regex.Matcher.quoteReplacement(s"#+TITLE: $t"))
          case None    => s"#+TITLE: $t\n" + ed.buf.text
        save(edit(ed, _ => (text, ed.buf.point)), quiet = true).msg(s"Renamed to $t.org")
      case _ => ed.msg("Only notes can be renamed")

  def titleOf(text: String): Option[String] =
    text.linesIterator.take(20).collectFirst { case l if l.toUpperCase.startsWith("#+TITLE:") => l.drop(8).trim }.filter(_.nonEmpty)

  /** Refresh a buffer after the host applied an outline (new IDs, normalised text). */
  def reloadOutline(ed: Ed, deckId: String, text: String): Ed =
    ed.copy(bufs = ed.bufs.map { b =>
      if b.source == Source.Outline(deckId) && !b.modified then b.copy(text = text, saved = text, point = math.min(b.point, text.length), folds = Set.empty)
      else b
    })

  // ---- editing primitives -------------------------------------------------------------------------

  /** Change the current buffer's text, keeping undo history and fold positions. */
  def edit(ed: Ed, f: Buf => (String, Int), snapshot: Boolean = true): Ed =
    val b = ed.buf
    if b.readOnly then ed.msg("Buffer is read-only")
    else
      val (t, p) = f(b)
      if t == b.text then ed.withBuf(_.copy(point = math.max(0, math.min(p, t.length))))
      else
        val firstDiff = { var i = 0; val n = math.min(t.length, b.text.length); while i < n && t.charAt(i) == b.text.charAt(i) do i += 1; i }
        val line  = Text.lineIndex(b.text, firstDiff)
        val delta = Text.lineCount(t) - Text.lineCount(b.text)
        val folds = b.folds.flatMap(f => if f <= line then Some(f) else if f + delta > line then Some(f + delta) else None)
        val undo  = if snapshot then (Snap(b.text, b.point) :: b.undo).take(200) else b.undo
        val dlen  = t.length - b.text.length
        def sh(x: Int) = if x <= firstDiff then x else math.max(firstDiff, math.min(t.length, x + dlen))
        val marks = b.marks.map((k, v) => k -> sh(v)) + ('.' -> firstDiff) + ('[' -> firstDiff) + (']' -> math.max(firstDiff, math.min(t.length, firstDiff + math.max(0, dlen) - 1).max(firstDiff)))
        val changes =
          if b.changes.lastOption.exists(c => Text.lineIndex(b.text, math.min(c, b.text.length)) == line) then b.changes.dropRight(1) :+ firstDiff
          else (b.changes :+ firstDiff).takeRight(100)
        val lineUndo =
          if delta != 0 then None
          else if b.lineUndo.exists(_._1 == line) then b.lineUndo
          else Some((line, Text.lines(b.text)(line)))
        val wins = ed.wins.zipWithIndex.map((w, i) => if i != ed.sel && w.buf == ed.cur then w.copy(point = sh(w.point)) else w)
        val gmarks = ed.gmarks.map((k, v) => if v._1 == b.name then k -> (v._1, sh(v._2)) else k -> v)
        ed.copy(wins = wins, gmarks = gmarks, yank = None).withBuf(_.copy(text = t, point = math.max(0, math.min(p, t.length)), undo = undo, redo = Nil,
          folds = folds, goal = None, marks = marks, changes = changes, changeIdx = changes.length, lineUndo = lineUndo))

  def replace(ed: Ed, a: Int, b: Int, s: String, point: Int, snapshot: Boolean = true): Ed =
    edit(ed, buf => (buf.text.substring(0, a) + s + buf.text.substring(b), point), snapshot)

  def insert(ed: Ed, s: String, snapshot: Boolean = true): Ed =
    val p = ed.buf.point
    replace(ed, p, p, s, p + s.length, snapshot)

  def undo(ed: Ed): Ed =
    ed.buf.undo match
      case s :: rest => ed.withBuf(b => b.copy(text = s.text, point = s.point, undo = rest, redo = Snap(b.text, b.point) :: b.redo)).msg("Undo")
      case Nil       => ed.msg("No further undo information")

  def redo(ed: Ed): Ed =
    ed.buf.redo match
      case s :: rest => ed.withBuf(b => b.copy(text = s.text, point = s.point, redo = rest, undo = Snap(b.text, b.point) :: b.undo)).msg("Redo")
      case Nil       => ed.msg("No further redo information")

  def snapshot(ed: Ed): Ed = ed.withBuf(b => b.copy(undo = (Snap(b.text, b.point) :: b.undo).take(200), redo = Nil))

  def moveTo(ed: Ed, p: Int, keepGoal: Boolean = false): Ed =
    ed.withBuf(b => b.copy(point = math.max(0, math.min(p, b.text.length)), goal = if keepGoal then b.goal else None)).pipe(reveal)

  /** Unfold any heading that hides the cursor. */
  def reveal(ed: Ed): Ed =
    val b = ed.buf
    if b.folds.isEmpty then ed
    else
      val ls = b.lines
      val l  = b.line
      val hid = Org.hidden(ls, b.folds)
      if l < hid.length && hid(l) then ed.withBuf(_.copy(folds = b.folds.filterNot(f => f < l && Org.subtreeEnd(ls, f) > l)))
      else ed

  /**
   * Record killed or yanked text: the Emacs kill ring and Vim's registers. A register named with
   * `"x` (in `ed.reg`) gets it too: `a`-`z` set, `A`-`Z` append, `_` throws it away. Unnamed yanks
   * also fill `"0`; deletions fill `"1`-`"9` (whole lines) or `"-` (within a line).
   */
  def setKill(ed: Ed, text: String, linewise: Boolean, append: Boolean = false, yank: Boolean = false, block: Boolean = false): Ed =
    ed.reg match
      case Some('_') => ed
      case r =>
        val k0 = Kill(text, linewise, block)
        val ring =
          if append && ed.ring.nonEmpty && r.isEmpty then ed.ring.updated(0, Kill(ed.ring(0).text + text, linewise, block))
          else (k0 +: ed.ring).take(60)
        var regs = ed.regs
        r match
          case Some(c) if c.isLower || c.isDigit => regs += c -> k0
          case Some(c) if c.isUpper =>
            val lc = c.toLower
            regs += lc -> regs.get(lc).fold(k0)(o => Kill(o.text + (if o.linewise && !o.text.endsWith("\n") then "\n" else "") + text, o.linewise || linewise))
          case _ =>
            if yank then regs += '0' -> k0
            else if linewise || text.contains('\n') then
              regs = (9 to 2 by -1).foldLeft(regs)((m, i) => m.get(('0' + i - 1).toChar).fold(m - ('0' + i).toChar)(v => m + (('0' + i).toChar -> v))) + ('1' -> k0)
            else regs += '-' -> k0
        val e = ed.copy(ring = ring, regs = regs)
        if r.forall(c => c == '"' || c == '+' || c == '*') then e.emit(Effect.Clipboard(ring.head.text)) else e

  /**
   * Text copied in another app becomes the newest kill, so `p` and `C-y` paste it. Text the editor itself put on the
   * clipboard (every yank and kill does) is already the newest kill and is left alone. Copied text that ends in a
   * newline pastes as whole lines, as in Vim.
   */
  def adoptClipboard(ed: Ed, clip: String): Ed =
    val t = clip.replace("\r\n", "\n")
    val k = ed.kill
    if t.isEmpty || t == k.text || t.stripSuffix("\n") == k.text.stripSuffix("\n") then ed
    else ed.copy(ring = (Kill(t, linewise = t.endsWith("\n")) +: ed.ring).take(60))

  /** Run a put that waited for the clipboard ([[Effect.PutClipboard]]) without asking for it again. */
  def putNow(ed: Ed, key: String, count: Int): Ed =
    val e0 = ed.copy(sysClip = false, reg = None)
    val e1 = key match
      case "C-y" => Emacs.yankKill(e0, 1)
      case k if k.startsWith("v") => Keys.press(e0, k.drop(1))
      case k     => Vim.putFromKill(e0, k, count)
    e1.copy(sysClip = ed.sysClip)

  /** Contents of a Vim register (`None` for empty ones and for the clipboard, which is read asynchronously). */
  def getReg(ed: Ed, c: Char): Option[Kill] = c match
    case '"'                          => ed.ring.headOption
    case x if x.isLower || x.isDigit || x == '-' => ed.regs.get(x)
    case x if x.isUpper               => ed.regs.get(x.toLower)
    case '.'                          => Some(Kill(ed.lastInsert)).filter(_.text.nonEmpty)
    case '/'                          => ed.search.map(s => Kill(s._1))
    case ':'                          => Some(Kill(ed.lastEx)).filter(_.text.nonEmpty)
    case '%'                          => Some(Kill(ed.buf.name))
    case '#'                          => ed.bufs.lift(ed.prev).map(b => Kill(b.name))
    case _                            => None

  // ---- jumps and marks ------------------------------------------------------------------------------

  /** Remember where we are before a jump (for C-o, C-i and the `` ` `` mark). */
  def pushJump(ed: Ed): Ed =
    val b = ed.buf
    val here = (b.name, b.point)
    val line = b.line
    val kept = ed.jumps.filterNot((n, p) => n == b.name && Text.lineIndex(b.text, math.min(p, b.text.length)) == line)
    val js = (kept :+ here).takeRight(100)
    ed.copy(jumps = js, jumpIdx = js.length).withBuf(x => x.copy(marks = x.marks + ('\'' -> x.point)))

  /** Go to a position in a named buffer, reopening it if it was closed. */
  def goPos(ed: Ed, name: String, pos: Int): Ed =
    if name == ed.buf.name then moveTo(ed, pos)
    else
      findBuffer(ed, name) match
        case Some(i) => switchTo(ed, i, jump = false).pipe(e => moveTo(e, math.min(pos, e.buf.text.length)))
        case None =>
          val known = ed.catalog.notes.exists(n => noteName(n) == name) || name == "*scratch*"
          if known then openByName(ed, name).pipe(e => moveTo(e, math.min(pos, e.buf.text.length))) else ed.msg(s"Buffer $name is gone")

  /** Move by `n` visible lines keeping the goal column. */
  def lineMove(ed: Ed, n: Int): Ed =
    val b   = ed.buf
    val ls  = b.lines
    val hid = Org.hidden(ls, b.folds)
    val goal = b.goal.getOrElse(Text.col(b.text, b.point))
    var l = b.line
    var left = math.abs(n)
    val dir = if n > 0 then 1 else -1
    var moved = false
    while left > 0 do
      var j = l + dir
      while j >= 0 && j < ls.length && hid(j) do j += dir
      if j >= 0 && j < ls.length then { l = j; moved = true }
      left -= 1
    if !moved then ed.msg(if dir > 0 then "End of buffer" else "Beginning of buffer")
    else
      val normal = !ed.emacsKeys && ed.vs == VState.Normal
      ed.withBuf(_.copy(point = Text.atCol(b.text, l, goal, normal), goal = Some(goal)))

  // ---- org commands -------------------------------------------------------------------------------

  private def withLines(ed: Ed)(f: (Vector[String], Int) => Option[(Vector[String], Int, Int)]): Ed =
    val b = ed.buf
    val ls = b.lines
    f(ls, b.line) match
      case None => ed
      case Some((nl, line, col)) =>
        val t = nl.mkString("\n")
        edit(ed, _ => (t, Text.lineOffset(t, line) + math.max(0, math.min(col, nl(line).length))))

  /** TAB: cycle a heading's visibility, move through a table, or (when typing) indent. */
  def orgCycle(ed: Ed, insertTab: Boolean): Ed =
    val b  = ed.buf
    val ls = b.lines
    val l  = b.line
    if Org.level(ls(l)) > 0 then
      val (f, m) = Org.cycle(ls, l, b.folds)
      ed.withBuf(_.copy(folds = f, point = Text.lineOffset(b.text, l) + math.min(Text.col(b.text, b.point), ls(l).length))).msg(m)
    else if Org.isTable(ls(l)) then tableNext(ed)
    else if insertTab then insert(ed, "  ")
    else ed

  def orgGlobalCycle(ed: Ed): Ed =
    val b = ed.buf
    val (f, st, m) = Org.globalCycle(b.lines, b.global)
    val ed2 = ed.withBuf(_.copy(folds = f, global = st)).msg(m)
    // keep the cursor on a visible line
    val ls  = b.lines
    val hid = Org.hidden(ls, f)
    var l = b.line
    while l > 0 && hid(l) do l -= 1
    if l != b.line then ed2.withBuf(_.copy(point = Text.lineOffset(b.text, l))) else ed2

  def orgTodo(ed: Ed, dir: Int = 1): Ed =
    withLines(ed) { (ls, l) =>
      Org.headingOf(ls, l).map(h => (ls.updated(h, Org.cycleTodo(ls(h), dir)), l, Text.col(ed.buf.text, ed.buf.point)))
    }.pipe(e => if e eq ed then ed.msg("Not in an Org entry") else e)

  def orgPriority(ed: Ed, dir: Int): Ed =
    withLines(ed) { (ls, l) =>
      Org.headingOf(ls, l).map(h => (ls.updated(h, Org.cyclePriority(ls(h), dir)), l, Text.col(ed.buf.text, ed.buf.point)))
    }

  def orgCheckbox(ed: Ed): Option[Ed] =
    val b = ed.buf
    Org.toggleCheckbox(b.lines, b.line).map { nl =>
      val t = nl.mkString("\n")
      edit(ed, _ => (t, math.min(b.point, Text.lineOffset(t, b.line) + nl(b.line).length)))
    }

  def orgShift(ed: Ed, delta: Int, subtree: Boolean): Ed =
    val col = Text.col(ed.buf.text, ed.buf.point)
    withLines(ed)((ls, l) => Org.shiftLevel(ls, l, delta, subtree).map(nl => (nl, l, col + nl(l).length - ls(l).length)))
      .pipe(e => if e eq ed then ed.msg("Cannot shift here") else e)

  def orgMove(ed: Ed, dir: Int): Ed =
    val b = ed.buf
    val ls = b.lines
    Org.headingOf(ls, b.line) match
      case None => moveLine(ed, dir)
      case Some(h) =>
        Org.moveSubtree(ls, h, dir) match
          case None => ed.msg(s"Cannot move past superior level or buffer limit")
          case Some((nl, nh)) =>
            val t = nl.mkString("\n")
            val folds = if b.folds.contains(h) then Set(nh) else Set.empty[Int]
            edit(ed, _ => (t, Text.lineOffset(t, nh + (b.line - h)) + Text.col(b.text, b.point))).withBuf(_.copy(folds = folds))

  /** M-RET (`afterSubtree` false) or C-RET (true): a new item or heading below. */
  def orgNewEntry(ed: Ed, afterSubtree: Boolean): Ed =
    val b  = ed.buf
    val ls = b.lines
    val l  = b.line
    val prefix = if afterSubtree then "*" * math.max(1, Org.headingOf(ls, l).map(h => Org.level(ls(h))).getOrElse(1)) + " " else Org.newEntryPrefix(ls, l)
    val at =
      if afterSubtree then Org.headingOf(ls, l).map(h => Org.subtreeEnd(ls, h)).getOrElse(l + 1)
      else if Org.level(ls(l)) > 0 && b.folds.contains(l) then Org.subtreeEnd(ls, l)
      else l + 1
    val nl = ls.patch(at, List(prefix), 0)
    val t  = nl.mkString("\n")
    val ed2 = edit(ed, _ => (t, Text.lineOffset(t, at) + prefix.length))
    if ed2.emacsKeys then ed2 else ed2.copy(vs = VState.Insert)

  def moveLine(ed: Ed, dir: Int): Ed =
    val b = ed.buf
    val ls = b.lines
    val l = b.line
    val j = l + dir
    if j < 0 || j >= ls.length then ed
    else
      val nl = ls.updated(l, ls(j)).updated(j, ls(l))
      val t = nl.mkString("\n")
      edit(ed, _ => (t, Text.lineOffset(t, j) + Text.col(b.text, b.point)))

  def duplicateLine(ed: Ed): Ed =
    val b = ed.buf
    val s = Text.lineStart(b.text, b.point)
    val e = Text.lineEnd(b.text, b.point)
    val line = b.text.substring(s, e)
    replace(ed, e, e, "\n" + line, b.point + line.length + 1)

  def tableNext(ed: Ed): Ed =
    val b  = ed.buf
    val l  = b.line
    val nl = Org.alignTable(b.lines, l)
    val t  = nl.mkString("\n")
    val c  = Text.col(b.text, b.point)
    val starts = Org.cellStarts(nl(l))
    val (line, col) = starts.find(_ > c) match
      case Some(s) => (l, s)
      case None =>
        if l + 1 < nl.length && Org.isTable(nl(l + 1)) then (l + 1, Org.cellStarts(nl(l + 1)).headOption.getOrElse(2))
        else (-1, 0)
    if line >= 0 then edit(ed, _ => (t, Text.lineOffset(t, line) + col))
    else
      // past the last cell: add a row
      val row = nl(l).map(ch => if ch == '|' then '|' else ' ')
      val nl2 = nl.patch(l + 1, List(row), 0)
      val t2  = nl2.mkString("\n")
      edit(ed, _ => (t2, Text.lineOffset(t2, l + 1) + Org.cellStarts(row).headOption.getOrElse(2)))

  /** `C-c C-c`: toggle a checkbox, align a table, recount cookies, or apply a deck outline. */
  def ctrlCC(ed: Ed): Ed =
    val b = ed.buf
    val ls = b.lines
    b.source match
      case Source.Outline(_) if !Org.isCheckbox(ls(b.line)) && !Org.isTable(ls(b.line)) => save(ed)
      case _ =>
        orgCheckbox(ed).getOrElse {
          if Org.isTable(ls(b.line)) then
            val t = Org.alignTable(ls, b.line).mkString("\n")
            edit(ed, _ => (t, b.point)).msg("Table aligned")
          else
            val t = Org.updateCookies(ls, b.line).mkString("\n")
            if t != b.text then edit(ed, _ => (t, b.point)) else ed.msg("Nothing to do here")
        }

  def openLink(ed: Ed): Ed =
    val b = ed.buf
    Org.linkAt(Text.lineText(b.text, b.point), Text.col(b.text, b.point)) match
      case None => ed.msg("No link here")
      case Some(t) if t.startsWith("http://") || t.startsWith("https://") => ed.emit(Effect.OpenLink(t))
      case Some(t) =>
        val target = t.stripPrefix("file:").stripPrefix("note:")
        val asNote = ed.catalog.notes.find(n => n.title.equalsIgnoreCase(target.stripSuffix(".org")) || n.id == target)
        asNote match
          case Some(n) => openByName(ed, noteName(n))
          case None if target.startsWith("*") => openByName(ed, target)
          case None => ed.emit(Effect.OpenLink(target))

  /** Org's RET in normal state (Doom's dwim-at-point): checkbox, link, TODO, table. */
  def dwim(ed: Ed): Ed =
    val b = ed.buf
    val line = Text.lineText(b.text, b.point)
    if Org.isCheckbox(line) then orgCheckbox(ed).getOrElse(ed)
    else if Org.linkAt(line, Text.col(b.text, b.point)).isDefined then openLink(ed)
    else if Org.level(line) > 0 then orgTodo(ed)
    else if Org.isTable(line) then tableNext(ed)
    else lineMove(ed, 1).pipe(e => moveTo(e, Text.firstNonBlank(e.buf.text, e.buf.point), keepGoal = false))

  def insertTimestamp(ed: Ed, org: Boolean): Ed =
    val local = ed.now + ed.tzMinutes * 60000L
    val days  = Math.floorDiv(local, 86400000L)
    val secs  = Math.floorMod(local, 86400000L) / 1000
    val (y, mo, da) = civil(days)
    val s =
      if org then
        val wd = Vector("Thu", "Fri", "Sat", "Sun", "Mon", "Tue", "Wed")(Math.floorMod(days, 7L).toInt)
        Org.timestamp(y, mo, da, wd)
      else f"($y%04d$mo%02d$da%02d-${secs / 3600}%02d${secs / 60 % 60}%02d${secs % 60}%02d)"
    insert(ed, s)

  /** Days since 1970-01-01 to (year, month, day), proleptic Gregorian. */
  def civil(days: Long): (Int, Int, Int) =
    val z   = days + 719468
    val era = Math.floorDiv(z, 146097L)
    val doe = z - era * 146097
    val yoe = (doe - doe / 1460 + doe / 36524 - doe / 146096) / 365
    val doy = doe - (365 * yoe + yoe / 4 - yoe / 100)
    val mp  = (5 * doy + 2) / 153
    val d   = (doy - (153 * mp + 2) / 5 + 1).toInt
    val m   = (if mp < 10 then mp + 3 else mp - 9).toInt
    val yr  = (yoe + era * 400 + (if m <= 2 then 1 else 0)).toInt
    (yr, m, d)

  // ---- toggles --------------------------------------------------------------------------------------

  /** `C-c v` / `SPC t e`: Vim keys off or on everywhere (my/toggle-evil). */
  def toggleEvil(ed: Ed): Ed =
    if ed.evil then ed.copy(evil = false, vs = VState.Normal, pending = Nil).withBuf(_.copy(mark = None))
      .msg("Emacs keys ON.  C-c v brings Vim keys back.  Cheat sheet: C-c SPC ?")
    else ed.copy(evil = true, vs = VState.Normal, pending = Nil).withBuf(b => b.copy(mark = None, emacsState = false, point = Text.clampNormal(b.text, b.point))).msg("Vim keys ON")

  /** `C-z`: this buffer only, between evil's normal state and Emacs state. */
  def toggleEmacsState(ed: Ed): Ed =
    if !ed.evil then ed.msg("Vim keys are off (C-c v turns them on)")
    else if ed.buf.emacsState then ed.withBuf(b => b.copy(emacsState = false, mark = None, point = Text.clampNormal(b.text, b.point))).copy(vs = VState.Normal).msg("Vim keys in this buffer")
    else ed.withBuf(_.copy(emacsState = true, mark = None)).copy(vs = VState.Normal).msg("Emacs keys in this buffer (C-z to go back)")

  extension [A](a: A) private[ed] def pipe[B](f: A => B): B = f(a)
