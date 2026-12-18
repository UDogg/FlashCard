package flashcards.core.ed

import Ed.*

/**
 * Key dispatch for the scratch editor. Keys use Emacs notation: `a`, `A`, `SPC`, `RET`, `TAB`,
 * `<backtab>`, `ESC`, `DEL`, `<left>`, `C-x`, `M-f`, `C-S-o`, `M-S-<left>`.
 *
 * With Vim keys on (the default), normal and visual states are Vim with a Doom-style `SPC` leader,
 * and insert state types with Emacs keys (C-a, C-e, C-k, M-f, C-y…). `C-z` flips one buffer to
 * Emacs keys; `C-c v` (or `SPC t e`) turns Vim keys off and on everywhere.
 */
object Keys:

  // ---- command table (M-x, the leader and the Emacs prefix keys all name these) ------------------

  final case class Cmd(doc: String, run: Ed => Ed)

  val commands: Map[String, Cmd] = Map(
    "scratch-buffer"                    -> Cmd("Open the *scratch* buffer", scratch),
    "switch-to-buffer"                  -> Cmd("Switch buffer: open buffers, notes, deck outlines", e => openMini(e, MiniKind.SwitchBuffer, "Switch to buffer: ")),
    "find-file"                         -> Cmd("Open or create a note", e => openMini(e, MiniKind.FindNote, "Find note: ")),
    "save-buffer"                       -> Cmd("Save the note (or apply the deck outline)", e => save(e)),
    "save-some-buffers"                 -> Cmd("Save every modified note", e => saveAll(e).msg("Saved all notes")),
    "kill-buffer"                       -> Cmd("Close this buffer (saves it first)", killBuffer),
    "next-buffer"                       -> Cmd("Next buffer", cycleBuffer(_, 1)),
    "previous-buffer"                   -> Cmd("Previous buffer", cycleBuffer(_, -1)),
    "mode-line-other-buffer"            -> Cmd("Toggle to the previous buffer", e => switchTo(e, e.prev)),
    "my/toggle-evil"                    -> Cmd("Vim keys off / on everywhere", toggleEvil),
    "evil-emacs-state"                  -> Cmd("Emacs keys in this buffer / back to Vim", toggleEmacsState),
    "org-cycle"                         -> Cmd("Fold / unfold the heading", orgCycle(_, false)),
    "org-shifttab"                      -> Cmd("Overview / contents / show all", orgGlobalCycle),
    "org-todo"                          -> Cmd("Cycle TODO → DONE → none", orgTodo(_, 1)),
    "org-ctrl-c-ctrl-c"                 -> Cmd("Toggle checkbox, align table, or apply outline", ctrlCC),
    "org-insert-heading"                -> Cmd("New item or heading below", orgNewEntry(_, false)),
    "org-insert-heading-respect-content" -> Cmd("New heading after this subtree", orgNewEntry(_, true)),
    "org-promote-subtree"               -> Cmd("Promote the subtree", orgShift(_, -1, true)),
    "org-demote-subtree"                -> Cmd("Demote the subtree", orgShift(_, 1, true)),
    "org-do-promote"                    -> Cmd("Promote the heading", orgShift(_, -1, false)),
    "org-do-demote"                     -> Cmd("Demote the heading", orgShift(_, 1, false)),
    "org-move-subtree-up"               -> Cmd("Move the subtree up", orgMove(_, -1)),
    "org-move-subtree-down"             -> Cmd("Move the subtree down", orgMove(_, 1)),
    "org-open-at-point"                 -> Cmd("Follow the link at point", openLink),
    "org-time-stamp"                    -> Cmd("Insert today's date <2026-01-01 Thu>", insertTimestamp(_, true)),
    "org-priority-up"                   -> Cmd("Raise priority", orgPriority(_, 1)),
    "org-priority-down"                 -> Cmd("Lower priority", orgPriority(_, -1)),
    "my/insert-timestamp"               -> Cmd("Insert (20261110-130512)", insertTimestamp(_, false)),
    "new-note"                          -> Cmd("Create a note", e => openMini(e, MiniKind.FindNote, "New note: ")),
    "rename-note"                       -> Cmd("Rename this note", e => openMini(e, MiniKind.RenameNote, "Rename note to: ")),
    "delete-note"                       -> Cmd("Delete this note from the vault", deleteNote),
    "display-line-numbers-mode"         -> Cmd("Line numbers on / off", e => e.copy(lineNumbers = !e.lineNumbers)),
    "visual-line-mode"                  -> Cmd("Wrap long lines on / off", e => e.copy(wrap = !e.wrap)),
    "read-only-mode"                    -> Cmd("Read-only on / off", e => if e.buf.source == Source.Help then e else e.withBuf(b => b.copy(readOnly = !b.readOnly)).pipe(x => x.msg(if x.buf.readOnly then "Read-only" else "Writable"))),
    "undo"                              -> Cmd("Undo", Ed.undo),
    "undo-redo"                         -> Cmd("Redo", Ed.redo),
    "mark-whole-buffer"                 -> Cmd("Select everything", e => e.withBuf(b => b.copy(mark = Some(b.text.length), point = 0))),
    "isearch-forward"                   -> Cmd("Search forward as you type", e => openMini(e, MiniKind.ISearch(true, e.buf.point), "I-search: ")),
    "isearch-backward"                  -> Cmd("Search backward as you type", e => openMini(e, MiniKind.ISearch(false, e.buf.point), "I-search backward: ")),
    "execute-extended-command"          -> Cmd("M-x", e => openMini(e, MiniKind.MX, "M-x ")),
    "help"                              -> Cmd("Key reference (*help*)", Ed.help),
    "my/vim-to-emacs"                   -> Cmd("Vim → Emacs cheat sheet", Ed.help),
    "save-buffers-kill-terminal"        -> Cmd("Save notes and close the editor", e => saveAll(e).emit(Effect.Close)),
    "exchange-point-and-mark"           -> Cmd("Swap point and mark", e => e.buf.mark.fold(e)(m => e.withBuf(b => b.copy(mark = Some(b.point), point = m)))),
    "duplicate-line"                    -> Cmd("Duplicate the line", duplicateLine),
    "kill-region"                       -> Cmd("Cut the region (C-w; browsers keep Ctrl+W)", e => e.buf.mark.filter(_ != e.buf.point).fold(e.msg("The mark is not set")) { m =>
      val (x, y) = (math.min(m, e.buf.point), math.max(m, e.buf.point))
      setKill(replace(e, x, y, "", x), e.buf.text.substring(x, y), false).withBuf(_.copy(mark = None))
    }),
    "nohlsearch"                        -> Cmd("Clear search highlight", e => e.copy(highlight = false))
  )

  private def run(ed: Ed, name: String): Ed =
    commands.get(name).fold(ed.msg(s"No command $name"))(_.run(ed.copy(pending = Nil)))

  /** Doom-style leader: `SPC` in normal/visual, `M-SPC` in insert, `C-c SPC` with Emacs keys. */
  val leader: Map[List[String], String] = Map(
    List("SPC")         -> "find-file",
    List(".")           -> "find-file",
    List(",")           -> "switch-to-buffer",
    List("<")           -> "switch-to-buffer",
    List("/")           -> "isearch-forward",
    List(":")           -> "execute-extended-command",
    List("TAB")         -> "mode-line-other-buffer",
    List("`")           -> "mode-line-other-buffer",
    List("x")           -> "scratch-buffer",
    List("?")           -> "my/vim-to-emacs",
    List("h")           -> "help",
    List("q")           -> "save-buffers-kill-terminal",
    List("b", "b")      -> "switch-to-buffer",
    List("b", "k")      -> "kill-buffer",
    List("b", "d")      -> "kill-buffer",
    List("b", "n")      -> "next-buffer",
    List("b", "p")      -> "previous-buffer",
    List("b", "N")      -> "new-note",
    List("b", "s")      -> "save-buffer",
    List("b", "S")      -> "save-some-buffers",
    List("b", "r")      -> "rename-note",
    List("b", "x")      -> "scratch-buffer",
    List("f", "f")      -> "find-file",
    List("f", "s")      -> "save-buffer",
    List("f", "r")      -> "rename-note",
    List("f", "D")      -> "delete-note",
    List("n", "n")      -> "new-note",
    List("n", "f")      -> "find-file",
    List("o", "c")      -> "new-note",
    List("s", "s")      -> "isearch-forward",
    List("t", "e")      -> "my/toggle-evil",
    List("t", "l")      -> "display-line-numbers-mode",
    List("t", "v")      -> "visual-line-mode",
    List("t", "r")      -> "read-only-mode",
    List("m", "t")      -> "org-todo",
    List("m", "x")      -> "org-ctrl-c-ctrl-c",
    List("m", "h")      -> "org-insert-heading",
    List("m", "o")      -> "org-open-at-point",
    List("m", "d", "t") -> "org-time-stamp",
    List("m", "b", "a") -> "org-ctrl-c-ctrl-c",
    List("m", "s", "h") -> "org-promote-subtree",
    List("m", "s", "l") -> "org-demote-subtree",
    List("m", "s", "k") -> "org-move-subtree-up",
    List("m", "s", "j") -> "org-move-subtree-down",
    List("m", "a")      -> "org-ctrl-c-ctrl-c",
    List("q", "q")      -> "save-buffers-kill-terminal"
  )

  /** Emacs prefix bindings, available in every state. */
  val global: Map[List[String], String] = Map(
    List("C-x", "C-s")     -> "save-buffer",
    List("C-x", "s")       -> "save-some-buffers",
    List("C-x", "b")       -> "switch-to-buffer",
    List("C-x", "C-b")     -> "switch-to-buffer",
    List("C-x", "k")       -> "kill-buffer",
    List("C-x", "C-f")     -> "find-file",
    List("C-x", "C-w")     -> "rename-note",
    List("C-x", "h")       -> "mark-whole-buffer",
    List("C-x", "u")       -> "undo",
    List("C-x", "C-x")     -> "exchange-point-and-mark",
    List("C-x", "C-c")     -> "save-buffers-kill-terminal",
    List("C-x", "0")       -> "save-buffers-kill-terminal",
    List("C-x", "<left>")  -> "previous-buffer",
    List("C-x", "<right>") -> "next-buffer",
    List("C-c", "v")       -> "my/toggle-evil",
    List("C-c", "b")       -> "mode-line-other-buffer",
    List("C-c", "T")       -> "my/insert-timestamp",
    List("C-c", "C-t")     -> "org-todo",
    List("C-c", "C-c")     -> "org-ctrl-c-ctrl-c",
    List("C-c", "C-o")     -> "org-open-at-point",
    List("C-c", ".")       -> "org-time-stamp",
    List("C-c", "C-x", "C-b") -> "org-ctrl-c-ctrl-c",
    List("M-x")            -> "execute-extended-command",
    List("C-c", "SPC", "?") -> "my/vim-to-emacs"
  )

  private def isPrefix[K](m: Map[List[K], ?], seq: List[K]): Boolean = m.keys.exists(k => k.length > seq.length && k.startsWith(seq))

  /** Try the leader (after its trigger) and global prefix maps. */
  private def prefixed(ed: Ed, seq: List[String]): Option[Ed] =
    def lead(rest: List[String]): Ed =
      leader.get(rest) match
        case Some(c) => run(ed, c)
        case None if rest.isEmpty || isPrefix(leader, rest) => ed.copy(pending = seq).msg(seq.mkString(" ") + "-")
        case None => ed.copy(pending = Nil).msg(s"${seq.mkString(" ")} is undefined")
    seq match
      case "SPC" :: rest if !ed.emacsKeys && ed.vs != VState.Insert => Some(lead(rest))
      case "M-SPC" :: rest if ed.evil => Some(lead(rest))
      case "C-c" :: "SPC" :: rest => Some(lead(rest))
      case _ =>
        global.get(seq) match
          case Some(c) => Some(run(ed, c))
          case None if isPrefix(global, seq) || seq == List("C-c", "SPC") => Some(ed.copy(pending = seq).msg(seq.mkString(" ") + "-"))
          case None if seq.length > 1 && (seq.head == "C-x" || seq.head == "C-c") => Some(ed.copy(pending = Nil).msg(s"${seq.mkString(" ")} is undefined"))
          case None => None

  // ---- entry point ----------------------------------------------------------------------------------

  /** Handle one key. */
  def press(ed0: Ed, k: String): Ed =
    val ed = ed0.copy(prevCmd = ed0.lastCmd, lastCmd = k, message = "", effects = ed0.effects)
    val out =
      if ed.mini.isDefined then miniKey(ed, k)
      else if k == "C-z" && ed.pending.isEmpty && ed.evil then toggleEmacsState(ed)
      else if k == "C-g" && ed.pending.nonEmpty then ed.copy(pending = Nil).msg("Quit")
      else if ed.emacsKeys then emacsKey(ed, k)
      else
        ed.vs match
          case VState.Normal                       => normalKey(ed, k)
          case VState.Insert                       => insertKey(ed, k)
          case VState.Visual | VState.VisualLine   => visualKey(ed, k)
    // a Vim normal-state cursor never rests on a line's newline
    if !out.emacsKeys && (out.vs == VState.Normal || out.vs == VState.Visual || out.vs == VState.VisualLine) && out.mini.isEmpty then
      out.withBuf(b => b.copy(point = Text.clampNormal(b.text, b.point)))
    else out

  def pressAll(ed: Ed, keys: String*): Ed = keys.foldLeft(ed)(press)

  /** Paste text from the system clipboard at point. */
  def paste(ed: Ed, s: String): Ed =
    if ed.mini.isDefined then ed.copy(mini = ed.mini.map(m => m.copy(input = m.input + s.replace("\n", " "), sel = 0)))
    else insert(ed, s)

  private def printable(k: String): Option[String] =
    if k == "SPC" then Some(" ") else if k.length == 1 then Some(k) else None

  // ---- shared editing keys (Emacs state, and Vim insert state) ---------------------------------

  /** One Emacs editing key; `None` when it is not an editing key. */
  private def emacsEdit(ed: Ed, k: String, insertState: Boolean): Option[Ed] =
    val b = ed.buf
    val t = b.text
    val p = b.point
    def mv(q: Int) = Some(moveTo(ed, q))
    def deactivate(e: Ed) = e.withBuf(_.copy(mark = None))
    k match
      case "C-f" | "<right>" => mv(math.min(t.length, p + 1))
      case "C-b" | "<left>"  => mv(math.max(0, p - 1))
      case "C-n" | "<down>"  => Some(lineMove(ed, 1))
      case "C-p" | "<up>"    => Some(lineMove(ed, -1))
      case "C-a" | "<home>" =>
        val fnb = Text.firstNonBlank(t, p)
        mv(if p == fnb then Text.lineStart(t, p) else fnb)
      case "C-e" | "<end>"   => mv(Text.lineEnd(t, p))
      case "M-f"             => mv(Text.forwardWord(t, p))
      case "M-b"             => mv(Text.backwardWord(t, p))
      case "M-<"             => mv(0)
      case "M->"             => mv(t.length)
      case "M-}"             => mv(Text.paragraphForward(t, p))
      case "M-{"             => mv(Text.paragraphBackward(t, p))
      case "C-v" | "<next>"  => Some(lineMove(ed, ed.pageLines))
      case "M-v" | "<prior>" => Some(lineMove(ed, -ed.pageLines))
      case "C-l"             => Some(ed)
      case "C-d" | "<delete>" => Some(if p < t.length then deactivate(replace(ed, p, p + 1, "", p)) else ed)
      case "DEL" | "C-h" =>
        b.mark.filter(m => m != p && !insertState) match
          case Some(m) => Some(deactivate(replace(ed, math.min(m, p), math.max(m, p), "", math.min(m, p))))
          case None => Some(if p > 0 then replace(ed, p - 1, p, "", p - 1, snapshot = !insertState && ed.prevCmd != "DEL") else ed)
      case "M-d" =>
        val q = Text.forwardWord(t, p)
        Some(setKill(replace(ed, p, q, "", p), t.substring(p, q), false, append = ed.prevCmd == "M-d"))
      case "M-DEL" | "C-DEL" =>
        val q = Text.backwardWord(t, p)
        Some(setKill(replace(ed, q, p, "", q), t.substring(q, p), false))
      case "C-k" =>
        val e = Text.lineEnd(t, p)
        val q = if e == p && p < t.length then p + 1 else e
        val killed = t.substring(p, q)
        Some(setKill(replace(ed, p, q, "", p), killed, false, append = ed.prevCmd == "C-k").copy(lastCmd = "C-k"))
      case "C-w" =>
        b.mark.filter(_ != p) match
          case Some(m) =>
            val (x, y) = (math.min(m, p), math.max(m, p))
            Some(deactivate(setKill(replace(ed, x, y, "", x), t.substring(x, y), false)))
          case None =>
            val q = Text.backwardWord(t, p)
            Some(setKill(replace(ed, q, p, "", q), t.substring(q, p), false))
      case "M-w" =>
        b.mark.filter(_ != p) match
          case Some(m) =>
            val (x, y) = (math.min(m, p), math.max(m, p))
            Some(deactivate(setKill(ed, t.substring(x, y), false)).msg("Copied region"))
          case None =>
            val s = Text.lineStart(t, p)
            val e = math.min(t.length, Text.lineEnd(t, p) + 1)
            Some(setKill(ed, t.substring(s, e), true).msg("Copied line"))
      case "C-y" =>
        val s = ed.kill.text
        Some(deactivate(insert(ed.withBuf(_.copy(mark = Some(p))), s)))
      case "C-SPC" | "C-@" => Some(ed.withBuf(_.copy(mark = Some(p))).msg("Mark set"))
      case "C-g"           => Some(deactivate(ed).msg("Quit"))
      case "C-/" | "C-_"   => Some(Ed.undo(deactivate(ed)))
      case "C-?" | "C-M-_" | "C-S-/" => Some(Ed.redo(ed))
      case "C-s"           => Some(openMini(ed, MiniKind.ISearch(true, p), "I-search: "))
      case "C-r"           => Some(openMini(ed, MiniKind.ISearch(false, p), "I-search backward: "))
      case "C-o"           => Some(replace(ed, p, p, "\n", p))
      case "C-S-o" =>
        val s = Text.lineStart(t, p)
        val ind = t.substring(s, Text.firstNonBlank(t, p))
        Some(replace(ed, s, s, ind + "\n", s + ind.length))
      case "M-p"           => Some(moveLine(ed, -1))
      case "M-n"           => Some(moveLine(ed, 1))
      case "C-,"           => Some(duplicateLine(ed))
      case "C-t" =>
        if p > 0 && p < t.length then Some(replace(ed, p - 1, p + 1, s"${t.charAt(p)}${t.charAt(p - 1)}", p + 1)) else Some(ed)
      case "M-u" | "M-l" | "M-c" =>
        val q = Text.forwardWord(t, p)
        val w = t.substring(p, q)
        val r = k match
          case "M-u" => w.toUpperCase
          case "M-l" => w.toLowerCase
          case _ =>
            val i = w.indexWhere(_.isLetterOrDigit)
            if i < 0 then w else w.take(i) + w.charAt(i).toUpper + w.drop(i + 1).toLowerCase
        Some(replace(ed, p, q, r, q))
      case "M-SPC" if !insertState => Some(insert(ed, " "))
      case "RET" | "C-j" | "C-m" =>
        Some(deactivate(insert(ed, "\n", snapshot = !insertState)))
      case "TAB"           => Some(orgCycle(ed, insertTab = true))
      case "<backtab>"     => Some(orgGlobalCycle(ed))
      case "M-RET"         => Some(orgNewEntry(ed, false))
      case "C-RET"         => Some(orgNewEntry(ed, true))
      case "M-<left>"      => Some(orgShift(ed, -1, false))
      case "M-<right>"     => Some(orgShift(ed, 1, false))
      case "M-S-<left>"    => Some(orgShift(ed, -1, true))
      case "M-S-<right>"   => Some(orgShift(ed, 1, true))
      case "M-<up>"        => Some(orgMove(ed, -1))
      case "M-<down>"      => Some(orgMove(ed, 1))
      case "S-<right>"     => Some(orgTodo(ed, 1))
      case "S-<left>"      => Some(orgTodo(ed, -1))
      case "S-<up>"        => Some(orgPriority(ed, 1))
      case "S-<down>"      => Some(orgPriority(ed, -1))
      case _ =>
        printable(k).map { c =>
          // consecutive letters are one undo step; a space or a pause in typing starts the next
          val group = insertState || (ed.prevCmd.length == 1 && c != " ")
          insert(deactivate(ed), c, snapshot = !group)
        }

  // ---- Emacs state ----------------------------------------------------------------------------------

  private def emacsKey(ed: Ed, k: String): Ed =
    val seq = ed.pending :+ k
    prefixed(ed, seq).getOrElse {
      if ed.pending.nonEmpty then ed.copy(pending = Nil).msg(s"${seq.mkString(" ")} is undefined")
      else emacsEdit(ed, k, insertState = false).getOrElse(ed.msg(s"$k is undefined"))
    }

  // ---- Vim insert state -----------------------------------------------------------------------------

  private def insertKey(ed: Ed, k: String): Ed =
    val rec = ed.recording.map(_ :+ k)
    if (k == "ESC" || k == "C-[") && ed.pending.isEmpty then
      val b = ed.buf
      val back = if b.point > Text.lineStart(b.text, b.point) then b.point - 1 else b.point
      ed.copy(vs = VState.Normal, recording = None, lastChange = if ed.replaying then ed.lastChange else rec.getOrElse(ed.lastChange))
        .withBuf(_.copy(point = back, goal = None))
    else
      val seq = ed.pending :+ k
      prefixed(ed, seq) match
        case Some(e) => e
        case None =>
          val e = emacsEdit(ed, k, insertState = true).getOrElse(ed.msg(s"$k is undefined"))
          if ed.replaying then e else e.copy(recording = rec)

  // ---- Vim normal state -----------------------------------------------------------------------------

  private enum P:
    case Inc
    case Bad
    case Ok(n: Int)

  private val simpleMotions = Set(
    "h", "j", "k", "l", "w", "W", "b", "B", "e", "E", "0", "^", "$", "G", "{", "}", "%", "n", "N", ";", ",", "_", "+", "-",
    "<left>", "<right>", "<up>", "<down>", "<home>", "<end>", "DEL", "C-d", "C-u", "C-f", "C-b", "*", "#", "<next>", "<prior>"
  )
  private val objects = Set("w", "W", "\"", "'", "`", "(", ")", "b", "[", "]", "{", "}", "B", "<", ">", "p")

  private def motionP(ks: List[String], op: Boolean): P = ks match
    case Nil                                                  => P.Inc
    case ("f" | "F" | "t" | "T") :: Nil                       => P.Inc
    case ("f" | "F" | "t" | "T") :: c :: _ if printable(c).isDefined => P.Ok(2)
    case "g" :: Nil                                           => P.Inc
    case "g" :: ("g" | "e" | "E" | "_" | "j" | "k" | "0" | "$") :: _ => P.Ok(2)
    case ("i" | "a") :: Nil if op                             => P.Inc
    case ("i" | "a") :: o :: _ if op && objects(o)            => P.Ok(2)
    case m :: _ if simpleMotions(m)                           => P.Ok(1)
    case _                                                    => P.Bad

  private def splitCount(ks: List[String]): (Option[Int], List[String]) =
    val digits = ks.takeWhile(k => k.length == 1 && k.head.isDigit)
    val ds = if digits.headOption.contains("0") then Nil else digits
    (if ds.isEmpty then None else Some(ds.mkString.toInt.min(9999)), ks.drop(ds.length))

  private enum MK:
    case Excl, Incl, Line

  /** Where a motion lands, and how an operator treats the range. */
  private def motion(ed: Ed, ks: List[String], count: Option[Int], op: Boolean): Option[(Int, MK)] =
    val b = ed.buf
    val t = b.text
    val p = b.point
    val n = count.getOrElse(1)
    def rep(f: Int => Int): Int = (1 to n).foldLeft(p)((q, _) => f(q))
    def lineTarget(e: Ed) = e.buf.point
    ks match
      case List("h") | List("<left>") | List("DEL") => Some((math.max(Text.lineStart(t, p), p - n), MK.Excl))
      case List("l") | List("<right>") =>
        val e = Text.lineEnd(t, p)
        Some((math.min(if op then e else math.max(Text.lineStart(t, p), e - 1), p + n), MK.Excl))
      case List("j") | List("<down>") | List("g", "j") | List("+") =>
        val e = lineMove(ed, n)
        val q = if ks == List("+") then Text.firstNonBlank(t, lineTarget(e)) else lineTarget(e)
        Some((q, MK.Line))
      case List("k") | List("<up>") | List("g", "k") | List("-") =>
        val e = lineMove(ed, -n)
        val q = if ks == List("-") then Text.firstNonBlank(t, lineTarget(e)) else lineTarget(e)
        Some((q, MK.Line))
      case List("C-d") | List("<next>") | List("C-f") => Some((lineTarget(lineMove(ed, if ks.head == "C-d" then ed.pageLines / 2 else ed.pageLines)), MK.Line))
      case List("C-u") | List("<prior>") | List("C-b") => Some((lineTarget(lineMove(ed, -(if ks.head == "C-u" then ed.pageLines / 2 else ed.pageLines))), MK.Line))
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
      case List("$") | List("<end>") | List("g", "$") =>
        val e = if n > 1 then lineMove(ed, n - 1).buf.point else p
        val end = Text.lineEnd(t, e)
        Some((if op then math.max(Text.lineStart(t, e), end - 1) else end, MK.Incl))
      case List("g", "_") =>
        val s = Text.lineStart(t, p)
        var e = Text.lineEnd(t, p)
        while e > s && t.charAt(e - 1).isWhitespace do e -= 1
        Some((math.max(s, e - 1), MK.Incl))
      case List("g", "g") =>
        val l = count.getOrElse(1) - 1
        Some((Text.firstNonBlank(t, Text.lineOffset(t, l)), MK.Line))
      case List("G") =>
        val l = count.map(_ - 1).getOrElse(Text.lineCount(t) - 1)
        Some((Text.firstNonBlank(t, Text.lineOffset(t, l)), MK.Line))
      case List("}") => Some((rep(Text.paragraphForward(t, _)), MK.Excl))
      case List("{") => Some((rep(Text.paragraphBackward(t, _)), MK.Excl))
      case List("%") => Text.matchBracket(t, p).map(q => (q, MK.Incl))
      case List(d @ ("n" | "N")) =>
        ed.search.flatMap { (pat, fwd) =>
          val forward = if d == "n" then fwd else !fwd
          (1 to n).foldLeft(Option(p))((q, _) => q.flatMap(x => Search.next(t, pat, x, forward).map(_._1)))
        }.map((_, MK.Excl))
      case List(d @ ("*" | "#")) =>
        Text.wordAt(t, p).flatMap { (a, z) =>
          val w = "\\b" + java.util.regex.Pattern.quote(t.substring(a, z)) + "\\b"
          Search.next(t, w, p, d == "*").map(r => (r._1, MK.Excl))
        }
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

  /** Apply an operator to [a, b). */
  private def applyOp(ed0: Ed, op: String, a: Int, b0: Int, linewise: Boolean): Ed =
    val ed = ed0.withBuf(_.copy(mark = None))
    val t = ed.buf.text
    val b = math.min(b0, t.length)
    val chunk = t.substring(a, b)
    val killText = if linewise && !chunk.endsWith("\n") then chunk + "\n" else chunk
    op match
      case "y" =>
        setKill(moveTo(ed, if linewise then math.min(ed.buf.point, a).max(a) else a), killText, linewise)
          .msg(if linewise then s"${killText.count(_ == '\n')} line(s) yanked" else "")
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
        val first = Text.lineIndex(t, a)
        val last  = Text.lineIndex(t, math.max(a, b - 1))
        val ls = Text.lines(t)
        val anyHeading = (first to last).exists(i => Org.level(ls(i)) > 0)
        val nl = (first to last).foldLeft(ls) { (acc, i) =>
          val l = acc(i)
          val nl1 =
            if anyHeading then
              if Org.level(l) > 0 then (if op == ">" then "*" + l else if Org.level(l) > 1 then l.drop(1) else l) else l
            else if l.isEmpty then l
            else if op == ">" then "  " + l
            else l.drop(math.min(2, l.takeWhile(_ == ' ').length))
          acc.updated(i, nl1)
        }
        val nt = nl.mkString("\n")
        edit(ed, _ => (nt, Text.firstNonBlank(nt, Text.lineOffset(nt, first))))
      case "~" | "u" | "U" =>
        val r = op match
          case "u" => chunk.toLowerCase
          case "U" => chunk.toUpperCase
          case _   => chunk.map(c => if c.isUpper then c.toLower else c.toUpper)
        replace(ed, a, b, r, a)
      case _ => ed

  /** Commands that change text, for `.` */
  private val changeStarts = Set("d", "c", "x", "X", "s", "S", "D", "C", "p", "P", "r", "J", "~", ">", "<", "o", "O", "i", "a", "I", "A", "g~", "gu", "gU", "M-h", "M-l", "M-H", "M-L", "M-k", "M-j", "M-RET", "RET")

  private def normalKey(ed: Ed, k: String): Ed =
    val seq = ed.pending :+ k
    prefixed(ed, seq).getOrElse {
      val (count, rest) = splitCount(seq)
      val n = count.getOrElse(1)
      if rest.isEmpty then ed.copy(pending = seq)
      else
        val res = normalParse(ed, rest, count, n)
        res match
          case None => ed.copy(pending = seq)
          case Some(Left(err)) => ed.copy(pending = Nil).msg(err)
          case Some(Right(e)) =>
            val e2 = e.copy(pending = Nil)
            if ed.replaying || rest == List(".") || rest == List("u") || rest == List("C-r") then e2
            else
              val key0 = if rest.head == "g" && rest.length > 1 then "g" + rest(1) else rest.head
              val changed = changeStarts(key0) && (e2.buf.text != ed.buf.text || e2.vs == VState.Insert)
              if !changed then e2
              else if e2.vs == VState.Insert then e2.copy(recording = Some(seq))
              else e2.copy(lastChange = seq)
    }

  private def enterInsert(ed: Ed, at: Int): Ed = snapshot(ed).copy(vs = VState.Insert).withBuf(_.copy(point = at, goal = None))

  private def openLine(ed: Ed, below: Boolean): Ed =
    val t = ed.buf.text
    val p = ed.buf.point
    val ind = t.substring(Text.lineStart(t, p), Text.firstNonBlank(t, p))
    val e0 = snapshot(ed)
    if below then
      val e = Text.lineEnd(t, p)
      replace(e0, e, e, "\n" + ind, e + 1 + ind.length, snapshot = false).copy(vs = VState.Insert)
    else
      val s = Text.lineStart(t, p)
      replace(e0, s, s, ind + "\n", s + ind.length, snapshot = false).copy(vs = VState.Insert)

  private def put(ed: Ed, after: Boolean, n: Int): Ed =
    val k = ed.kill
    if k.text.isEmpty then ed.msg("Nothing to paste")
    else
      val t = ed.buf.text
      val p = ed.buf.point
      val s = k.text * n
      if k.linewise then
        val body = if s.endsWith("\n") then s else s + "\n"
        if after then
          val e = Text.lineEnd(t, p)
          if e >= t.length then replace(ed, e, e, "\n" + body.dropRight(1), e + 1).pipe(x => moveTo(x, Text.firstNonBlank(x.buf.text, e + 1)))
          else replace(ed, e + 1, e + 1, body, e + 1).pipe(x => moveTo(x, Text.firstNonBlank(x.buf.text, e + 1)))
        else
          val st = Text.lineStart(t, p)
          replace(ed, st, st, body, st).pipe(x => moveTo(x, Text.firstNonBlank(x.buf.text, st)))
      else
        val at = if after && p < t.length && t.charAt(p) != '\n' then p + 1 else p
        replace(ed, at, at, s, at + s.length - 1)

  /** `None` → need more keys; `Left` → error message. */
  private def normalParse(ed: Ed, rest: List[String], count: Option[Int], n: Int): Option[Either[String, Ed]] =
    val b = ed.buf
    val t = b.text
    val p = b.point
    val opKey: Option[(String, Int)] = rest match
      case ("d" | "c" | "y" | ">" | "<") :: _                     => Some((rest.head, 1))
      case "g" :: ("~" | "u" | "U") :: _                          => Some((rest(1), 2))
      case _                                                      => None
    opKey match
      case Some((op, len)) =>
        val after = rest.drop(len)
        val (c2, mk) = splitCount(after)
        val total = (count, c2) match
          case (None, None) => None
          case (a, b)       => Some(a.getOrElse(1) * b.getOrElse(1))
        val lineKey = if len == 2 then List(rest(1)) else List(op)
        if mk.isEmpty then None
        else if mk == lineKey || (len == 2 && mk == List("g", rest(1))) then
          val (a, z) = linesRange(t, p, total.getOrElse(1))
          Some(Right(applyOp(ed, if op == "~" then "~" else op, a, z, true)))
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
          // two-key commands
          case List("r") | List("z") | List("Z") | List("[") | List("]") | List("g") => None
          case List("r", c) =>
            printable(c).orElse(if c == "RET" then Some("\n") else None) match
              case Some(ch) if p + n <= Text.lineEnd(t, p) => ok(replace(ed, p, p + n, ch * n, p + n - 1))
              case _ => ok(ed)
          case List("z", "a") => ok(Ed.orgCycle(ed, false))
          case List("z", "c") =>
            Org.headingOf(b.lines, b.line).fold(ok(ed))(h => ok(ed.withBuf(x => x.copy(folds = x.folds + h, point = Text.lineOffset(t, h)))))
          case List("z", "o") | List("z", "O") =>
            Org.headingOf(b.lines, b.line).fold(ok(ed))(h => ok(ed.withBuf(x => x.copy(folds = x.folds - h))))
          case List("z", "R") => ok(ed.withBuf(_.copy(folds = Set.empty, global = 2)).msg("SHOW ALL"))
          case List("z", "M") => ok(ed.withBuf(_.copy(global = 2)).pipe(Ed.orgGlobalCycle))
          case List("z", ("z" | "t" | "b")) => ok(ed)
          case List("Z", "Z") => ok(saveAll(ed).emit(Effect.Close))
          case List("Z", "Q") => ok(ed.emit(Effect.Close))
          case List("]", "b") => ok(cycleBuffer(ed, 1))
          case List("[", "b") => ok(cycleBuffer(ed, -1))
          case List("g", "t") => ok(cycleBuffer(ed, 1))
          case List("g", "T") => ok(cycleBuffer(ed, -1))
          case List("g", "x") => ok(openLink(ed))
          case List("g", "J") => ok(join(ed, n, spaces = false))
          case List("g", "c") => None
          case List("g", "c", "c") =>
            val s = Text.lineStart(t, p)
            ok(if t.startsWith("# ", s) then replace(ed, s, s + 2, "", s) else replace(ed, s, s, "# ", s))
          case "g" :: _ :: _ if motionP(rest, false) != P.Bad =>
            motion(ed, rest, count, false).fold(ok(ed))((q, _) => ok(moveTo(ed, q)))
          // single keys
          case List("i") => ok(enterInsert(ed, p))
          case List("a") => ok(enterInsert(ed, if p < Text.lineEnd(t, p) then p + 1 else p))
          case List("I") => ok(enterInsert(ed, Text.firstNonBlank(t, p)))
          case List("A") => ok(enterInsert(ed, Text.lineEnd(t, p)))
          case List("o") => ok(openLine(ed, true))
          case List("O") => ok(openLine(ed, false))
          case List("v") => ok(ed.copy(vs = VState.Visual).withBuf(_.copy(mark = Some(p))))
          case List("V") => ok(ed.copy(vs = VState.VisualLine).withBuf(_.copy(mark = Some(p))))
          case List("x") | List("<delete>") =>
            val e = math.min(Text.lineEnd(t, p), p + n)
            ok(if e > p then setKill(replace(ed, p, e, "", p), t.substring(p, e), false) else ed)
          case List("X") =>
            val s = math.max(Text.lineStart(t, p), p - n)
            ok(if s < p then setKill(replace(ed, s, p, "", s), t.substring(s, p), false) else ed)
          case List("s") =>
            val e = math.min(Text.lineEnd(t, p), p + n)
            ok(setKill(replace(snapshot(ed), p, e, "", p, snapshot = false), t.substring(p, e), false).copy(vs = VState.Insert))
          case List("S") | List("c", "c") =>
            val (a, z) = linesRange(t, p, n)
            ok(applyOp(ed, "c", a, z, true))
          case List("D") =>
            val (a, _) = (p, 0)
            val z = if n > 1 then Text.lineEnd(t, lineMove(ed, n - 1).buf.point) else Text.lineEnd(t, p)
            ok(setKill(replace(ed, a, z, "", a), t.substring(a, z), false))
          case List("C") =>
            val z = Text.lineEnd(t, p)
            ok(setKill(replace(snapshot(ed), p, z, "", p, snapshot = false), t.substring(p, z), false).copy(vs = VState.Insert))
          case List("Y") =>
            val z = Text.lineEnd(t, p)
            ok(setKill(ed, t.substring(p, z), false))
          case List("p") => ok(put(ed, true, n))
          case List("P") => ok(put(ed, false, n))
          case List("u") => ok((1 to n).foldLeft(ed)((e, _) => Ed.undo(e)))
          case List("C-r") => ok((1 to n).foldLeft(ed)((e, _) => Ed.redo(e)))
          case List("J") => ok(join(ed, math.max(2, n), spaces = true))
          case List("~") =>
            val e = math.min(Text.lineEnd(t, p), p + n)
            val s = t.substring(p, e).map(c => if c.isUpper then c.toLower else c.toUpper)
            ok(replace(ed, p, e, s, math.min(e, Text.lineEnd(t, p))))
          case List(".") =>
            if ed.lastChange.isEmpty then ok(ed.msg("No change to repeat"))
            else
              val replayed = ed.lastChange.foldLeft(ed.copy(replaying = true, pending = Nil))(press)
              ok(replayed.copy(replaying = false))
          case List(":") => ok(openMini(ed, MiniKind.Ex, ":"))
          case List("/") => ok(openMini(ed, MiniKind.Search(true), "/"))
          case List("?") => ok(openMini(ed, MiniKind.Search(false), "?"))
          case List("ESC") => ok(ed.copy(highlight = false))
          case List("q") => ok(if ed.buf.source == Source.Help then killBuffer(ed) else ed.msg("Macros are not supported here"))
          case List("TAB") => ok(Ed.orgCycle(ed, false))
          case List("<backtab>") => ok(Ed.orgGlobalCycle(ed))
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
          case _ =>
            motionP(rest, op = false) match
              case P.Inc => None
              case P.Bad => Some(Left(s"${rest.mkString(" ")} is undefined"))
              case P.Ok(_) =>
                val ed1 = rest match
                  case List(f @ ("f" | "F" | "t" | "T"), c) => ed.copy(lastFind = Some((f, printable(c).get.head)))
                  case _ => ed
                val ed2 = if rest == List("*") || rest == List("#") then
                  Text.wordAt(t, p).fold(ed1)((a, z) => ed1.copy(search = Some(("\\b" + java.util.regex.Pattern.quote(t.substring(a, z)) + "\\b", rest.head == "*")), highlight = true))
                  else if rest == List("n") || rest == List("N") then ed1.copy(highlight = true) else ed1
                motion(ed2, rest, count, false) match
                  case Some((q, MK.Line)) if rest.headOption.exists(Set("j", "k", "<down>", "<up>", "C-d", "C-u", "C-f", "C-b", "<next>", "<prior>", "g")) && !rest.contains("g") || rest == List("g", "j") || rest == List("g", "k") =>
                    val dir = if q >= p then 1 else -1
                    val lines = rest.head match
                      case "C-d" | "C-u" => ed.pageLines / 2
                      case "C-f" | "C-b" | "<next>" | "<prior>" => ed.pageLines
                      case _ => n
                    ok(lineMove(ed2, dir * lines))
                  case Some((q, _)) => ok(moveTo(ed2, q))
                  case None => ok(ed2.msg(if rest.head == "n" || rest.head == "N" || rest.head == "*" then "Search failed" else ""))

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

  // ---- Vim visual state -----------------------------------------------------------------------------

  private def visualKey(ed: Ed, k: String): Ed =
    val seq = ed.pending :+ k
    prefixed(ed, seq).getOrElse {
      val b = ed.buf
      val t = b.text
      val m = b.mark.getOrElse(b.point)
      val lineMode = ed.vs == VState.VisualLine
      val (a0, z0) = (math.min(m, b.point), math.max(m, b.point))
      val (a, z) = if lineMode then (Text.lineStart(t, a0), math.min(t.length, Text.lineEnd(t, z0) + 1)) else (a0, math.min(t.length, z0 + 1))
      def exit(e: Ed) = e.copy(vs = VState.Normal, pending = Nil).withBuf(_.copy(mark = None))
      val (count, rest) = splitCount(seq)
      rest match
        case Nil => ed.copy(pending = seq)
        case List("ESC") | List("C-g") | List("C-[") => exit(ed)
        case List("v") => if lineMode then ed.copy(vs = VState.Visual) else exit(ed)
        case List("V") => if lineMode then exit(ed) else ed.copy(vs = VState.VisualLine)
        case List("o") => ed.withBuf(x => x.copy(mark = Some(x.point), point = m))
        case List("d") | List("x") | List("<delete>") | List("DEL") => exit(applyOp(ed, "d", a, z, lineMode))
        case List("D") | List("X") =>
          val (la, lz) = (Text.lineStart(t, a0), math.min(t.length, Text.lineEnd(t, z0) + 1))
          exit(applyOp(ed, "d", la, lz, true))
        case List("y") => exit(applyOp(ed, "y", a, z, lineMode)).pipe(e => moveTo(e, a))
        case List("Y") => exit(applyOp(ed, "y", Text.lineStart(t, a0), math.min(t.length, Text.lineEnd(t, z0) + 1), true)).pipe(e => moveTo(e, a))
        case List("c") | List("s") => applyOp(ed, "c", a, z, lineMode).copy(pending = Nil).withBuf(_.copy(mark = None))
        case List(">") | List("<") => exit(applyOp(ed, k, a, z, true))
        case List("~") | List("u") | List("U") => exit(applyOp(ed, k, a, z, false))
        case List("J") => exit(join(moveTo(ed, a), math.max(2, Text.lineIndex(t, z0) - Text.lineIndex(t, a0) + 1), spaces = true))
        case List("p") | List("P") =>
          val kill = ed.kill
          val e1 = replace(ed, a, if lineMode && z == t.length then z else z, "", a)
          val e2 = e1.copy(kill = kill)
          exit(if lineMode then put(e2.withBuf(_.copy(point = math.max(0, a - 1))), after = a > 0, 1) else insert(e2, kill.text))
        case List(":") => openMini(ed, MiniKind.Ex, ":", "'<,'>")
        case List("TAB") => ed
        case List("g", "c") | List("C-c", "C-c") =>
          val first = Text.lineIndex(t, a0)
          val last  = Text.lineIndex(t, z0)
          val ls = Text.lines(t)
          val all = (first to last).forall(i => ls(i).startsWith("# ") || ls(i).isEmpty)
          val nl = (first to last).foldLeft(ls)((acc, i) => acc.updated(i, if all then acc(i).stripPrefix("# ") else if acc(i).isEmpty then "" else "# " + acc(i)))
          val nt = nl.mkString("\n")
          exit(edit(ed, _ => (nt, Text.lineOffset(nt, first))))
        case List(ia @ ("i" | "a"), o) if objects(o) =>
          textObject(ed, ia, o).fold(ed.copy(pending = Nil))((x, y, _) => ed.copy(pending = Nil).withBuf(_.copy(mark = Some(x), point = math.max(x, y - 1))))
        case List("i" | "a") => ed.copy(pending = seq)
        case _ =>
          motionP(rest, op = false) match
            case P.Inc => ed.copy(pending = seq)
            case P.Bad => ed.copy(pending = Nil).msg(s"${rest.mkString(" ")} is undefined")
            case P.Ok(_) =>
              motion(ed, rest, count, false) match
                case Some((_, MK.Line)) if Set("j", "k", "<down>", "<up>")(rest.head) =>
                  lineMove(ed, if rest.head == "j" || rest.head == "<down>" then count.getOrElse(1) else -count.getOrElse(1)).copy(pending = Nil)
                case Some((q, _)) => moveTo(ed, q).copy(pending = Nil)
                case None => ed.copy(pending = Nil)
    }

  // ---- minibuffer -----------------------------------------------------------------------------------

  def openMini(ed: Ed, kind: MiniKind, prompt: String, input: String = ""): Ed =
    ed.copy(mini = Some(Mini(kind, prompt, input)), pending = Nil)

  /** Space-separated terms, each a case-insensitive substring (orderless-style). */
  def matches(cand: String, input: String): Boolean =
    val terms = input.toLowerCase.split("\\s+").filter(_.nonEmpty)
    val c = cand.toLowerCase
    terms.forall(c.contains)

  def candidates(ed: Ed): List[String] = ed.mini match
    case None => Nil
    case Some(m) =>
      val all = m.kind match
        case MiniKind.SwitchBuffer => bufferCandidates(ed)
        case MiniKind.FindNote     => ed.catalog.notes.filterNot(_.id == ScratchId).map(noteName) ++ ed.catalog.decks.map((_, d) => outlineName(d))
        case MiniKind.MX           => commands.keys.toList.sorted
        case _                     => Nil
      all.filter(matches(_, m.input)).take(200)

  private def closeMini(ed: Ed): Ed = ed.copy(mini = None)

  private def miniKey(ed: Ed, k: String): Ed =
    val m = ed.mini.get
    def upd(input: String) =
      val e = ed.copy(mini = Some(m.copy(input = input, sel = 0)))
      m.kind match
        case MiniKind.ISearch(fwd, origin) => isearchTo(e, input, origin, fwd)
        case MiniKind.Search(_)            => e.copy(search = Some((input, true)), highlight = true)
        case _                             => e
    val cands = candidates(ed)
    k match
      case "ESC" | "C-g" | "C-[" =>
        m.kind match
          case MiniKind.ISearch(_, origin) => closeMini(ed).withBuf(_.copy(point = origin))
          case _                           => closeMini(ed)
      case "DEL" =>
        if m.input.isEmpty && (m.kind == MiniKind.Ex || m.kind.isInstanceOf[MiniKind.Search]) then closeMini(ed)
        else upd(m.input.dropRight(1))
      case "C-w" | "M-DEL" =>
        val trimmed = m.input.reverse.dropWhile(_ == ' ').dropWhile(_ != ' ').reverse
        upd(trimmed)
      case "C-u" => upd("")
      case "C-n" | "<down>" | "C-j" => ed.copy(mini = Some(m.copy(sel = math.min(math.max(0, cands.length - 1), m.sel + 1))))
      case "C-p" | "<up>" | "C-k" => ed.copy(mini = Some(m.copy(sel = math.max(0, m.sel - 1))))
      case "TAB" => cands.lift(m.sel).fold(ed)(c => ed.copy(mini = Some(m.copy(input = c, sel = 0))))
      case "C-s" | "C-r" =>
        m.kind match
          case MiniKind.ISearch(_, _) if m.input.nonEmpty =>
            val fwd = k == "C-s"
            val from = ed.buf.point
            Search.next(ed.buf.text, m.input, from, fwd).fold(ed.msg("Failing I-search"))(r => moveTo(ed.copy(mini = Some(m.copy(kind = MiniKind.ISearch(fwd, m.kind.asInstanceOf[MiniKind.ISearch].origin)))), r._1))
          case MiniKind.ISearch(fwd, o) => ed.search.fold(ed)((s, _) => upd(s)).pipe(e => e.copy(mini = e.mini.map(_.copy(kind = MiniKind.ISearch(fwd, o)))))
          case _ => ed
      case "RET" =>
        val chosen = cands.lift(m.sel)
        val e = closeMini(ed)
        m.kind match
          case MiniKind.SwitchBuffer => openByName(e, chosen.filter(_ => m.input.isEmpty || cands.nonEmpty).getOrElse(m.input))
          case MiniKind.FindNote =>
            if m.prompt.startsWith("New") || cands.isEmpty then
              if m.input.trim.isEmpty then e.msg("No name given") else openByName(e, if cands.contains(m.input) then m.input else m.input.trim.stripSuffix(".org") + ".org")
            else openByName(e, chosen.getOrElse(m.input))
          case MiniKind.RenameNote => renameNote(e, m.input)
          case MiniKind.MX => chosen.orElse(Some(m.input)).filter(commands.contains).fold(e.msg(s"[No match] ${m.input}"))(run(e, _))
          case MiniKind.Ex => Ex.run(e, m.input)
          case MiniKind.Search(fwd) =>
            if m.input.isEmpty then
              e.search.fold(e)((s, _) => e.copy(search = Some((s, fwd)))).pipe(x => normalKey(x.copy(pending = Nil), "n"))
            else
              val e2 = e.copy(search = Some((m.input, fwd)), highlight = true)
              Search.next(e2.buf.text, m.input, e2.buf.point, fwd).fold(e2.msg(s"Pattern not found: ${m.input}"))(r => moveTo(e2, r._1))
          case MiniKind.ISearch(fwd, _) =>
            (if m.input.nonEmpty then e.copy(search = Some((m.input, fwd)), highlight = true) else e).withBuf(b => b.copy(mark = if ed.emacsKeys then b.mark else None))
      case _ =>
        printable(k).fold(ed)(c => upd(m.input + c))

  private def isearchTo(ed: Ed, input: String, origin: Int, fwd: Boolean): Ed =
    if input.isEmpty then ed.withBuf(_.copy(point = origin))
    else
      Search.next(ed.buf.text, input, if fwd then origin - 1 else origin + 1, fwd, literal = true) match
        case Some((a, _)) => moveTo(ed.copy(search = Some((java.util.regex.Pattern.quote(input), fwd)), highlight = true), a)
        case None         => ed.msg(s"Failing I-search: $input")
