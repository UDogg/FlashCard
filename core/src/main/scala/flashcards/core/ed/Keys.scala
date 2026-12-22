package flashcards.core.ed

import Ed.*

/**
 * Key dispatch for the scratch editor. Keys use Emacs notation: `a`, `A`, `SPC`, `RET`, `TAB`,
 * `<backtab>`, `ESC`, `DEL`, `<left>`, `<f3>`, `C-x`, `M-f`, `C-M-f`, `C-S-o`, `M-S-<left>`.
 *
 * With Vim keys on (the default), normal and visual states are Vim ([[Vim]]) with a Doom-style
 * `SPC` leader, and insert state types with Emacs keys (C-a, C-e, C-k, M-f, C-y…). `C-z` flips one
 * buffer to Emacs keys; `C-c v` (or `SPC t e`) turns Vim keys off and on everywhere.
 */
object Keys:

  // ---- command table (M-x, the leader and the Emacs prefix keys all name these) ------------------

  final case class Cmd(doc: String, run: Ed => Ed)

  private def withMini(kind: MiniKind, prompt: String, target: Int = 0, input: String = "", data: List[String] = Nil)(e: Ed): Ed =
    val o = openMini(e, kind, prompt, input)
    o.copy(mini = o.mini.map(_.copy(target = target, data = data)))

  private def prompt(id: String, text: String, data: List[String] = Nil)(e: Ed): Ed = withMini(MiniKind.Prompt(id), text, data = data)(e)

  private def notAvailable(what: String, instead: String)(e: Ed): Ed = e.msg(s"$what isn't available in a browser editor. $instead")

  /** `:q`, `ZZ`, `C-w q`: close the window, or the editor when it is the last one. */
  def quit(ed: Ed, save: Boolean): Ed =
    if Windows.count(ed) > 1 then Windows.delete(ed)
    else (if save then saveAll(ed) else ed).emit(Effect.Close)

  private def helpOther(e: Ed): Ed = Windows.display(e, Buf("*help*", Source.Help, Help.text, saved = Help.text, readOnly = true))

  private def resizeBy(side: Boolean, sign: Int)(e: Ed): Ed = Windows.resize(e, side, sign * 0.05 * math.abs(e.argN))

  private def findDefinitionOther(ed: Ed): Ed =
    val e1 = Emacs.findDefinition(ed)
    if e1.cur == ed.cur && e1.buf.point == ed.buf.point then e1
    else
      val (bi, pt) = (e1.cur, e1.buf.point)
      val back = e1.copy(cur = ed.cur).withBuf(_.copy(point = ed.buf.point))
      val back2 = back.copy(wins = back.wins.updated(back.sel, back.wins(back.sel).copy(buf = ed.cur)))
      Windows.inOther(back2, select = true)(e => switchTo(e, bi).pipe(x => moveTo(x, pt)))

  private val base: Map[String, Cmd] = Map(
    "scratch-buffer"                    -> Cmd("Open the *scratch* buffer", scratch),
    "switch-to-buffer"                  -> Cmd("Switch buffer: open buffers, notes, deck outlines", withMini(MiniKind.SwitchBuffer, "Switch to buffer: ")),
    "find-file"                         -> Cmd("Open or create a note", withMini(MiniKind.FindNote, "Find note: ")),
    "find-file-read-only"               -> Cmd("Open a note read-only", withMini(MiniKind.FindNote, "Find note read-only: ", 5)),
    "find-alternate-file"               -> Cmd("Open another note instead of this one", e => withMini(MiniKind.FindNote, "Find alternate note: ", 3)(e)),
    "insert-file"                       -> Cmd("Insert a whole note at point", prompt("insert-note", "Insert note: ")),
    "write-file"                        -> Cmd("Save under a new name (renames the note)", withMini(MiniKind.RenameNote, "Write note: ")),
    "save-buffer"                       -> Cmd("Save the note (or apply the deck outline)", e => save(e)),
    "save-some-buffers"                 -> Cmd("Save every modified note", e => saveAll(e).msg("Saved all notes")),
    "kill-buffer"                       -> Cmd("Close this buffer (saves it first)", killBuffer),
    "next-buffer"                       -> Cmd("Next buffer", cycleBuffer(_, 1)),
    "previous-buffer"                   -> Cmd("Previous buffer", cycleBuffer(_, -1)),
    "mode-line-other-buffer"            -> Cmd("Toggle to the previous buffer", e => switchTo(e, e.prev)),
    "list-buffers"                      -> Cmd("List buffers in another window; RET opens one", Emacs.listBuffers),
    "dired"                             -> Cmd("List your notes, newest first (instead of a directory)", Emacs.dired(_, false)),
    "dired-other-window"                -> Cmd("List your notes in another window", Emacs.dired(_, true)),
    "my/toggle-evil"                    -> Cmd("Vim keys off / on everywhere", toggleEvil),
    // coding mode
    "comment-dwim"                      -> Cmd("Comment or uncomment the region's lines, or this line", Coding.commentDwim),
    "comment-line"                      -> Cmd("Comment or uncomment this line (or the next N), then go down", Coding.commentLine),
    "+format/buffer"                    -> Cmd("Code: reindent the whole file and drop trailing spaces", Coding.format),
    "delete-trailing-whitespace"        -> Cmd("Remove the spaces at the ends of lines", Coding.deleteTrailingWhitespace),
    "flycheck-list-errors"              -> Cmd("Code: list problems (brackets, strings, comments, Python indentation)", Coding.listProblems),
    "next-error"                        -> Cmd("Code: next problem", Coding.nextProblem(_, 1)),
    "previous-error"                    -> Cmd("Code: previous problem", Coding.nextProblem(_, -1)),
    "imenu"                             -> Cmd("Jump to a definition (or Markdown heading) in this file, by name", Coding.symbolPrompt),
    "+lookup/definition"                -> Cmd("Code: jump to the definition of the name under the cursor", Coding.gotoDefinition),
    // the GitHub repository
    "my/repo-push"                      -> Cmd("Commit this file to the GitHub repository as plain text (asks the first time)", Coding.push(_, "", false)),
    "my/repo-read"                      -> Cmd("Open a file from the GitHub repository", Coding.read(_, "", false)),
    "my/repo-pull"                      -> Cmd("Replace this file with its copy in the repository (C-u: even with unsaved changes)", e => Coding.pull(e, e.uarg.isDefined)),
    "my/repo-list"                      -> Cmd("List the files in the GitHub repository; RET opens one", Coding.list),
    "evil-emacs-state"                  -> Cmd("Emacs keys in this buffer / back to Vim", toggleEmacsState),
    "suspend-frame"                     -> Cmd("Hide the editor (with Vim keys on, C-z toggles Emacs keys instead)", e => saveAll(e).emit(Effect.Close)),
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
    "new-note"                          -> Cmd("Create a note", withMini(MiniKind.FindNote, "New note: ")),
    "rename-note"                       -> Cmd("Rename this note", withMini(MiniKind.RenameNote, "Rename note to: ")),
    "delete-note"                       -> Cmd("Delete this note from the vault", deleteNote),
    "display-line-numbers-mode"         -> Cmd("Line numbers on / off", e => e.copy(lineNumbers = !e.lineNumbers)),
    "visual-line-mode"                  -> Cmd("Wrap long lines on / off", e => e.copy(wrap = !e.wrap)),
    "read-only-mode"                    -> Cmd("Read-only on / off", e => if e.buf.source == Source.Help then e else e.withBuf(b => b.copy(readOnly = !b.readOnly)).pipe(x => x.msg(if x.buf.readOnly then "Read-only" else "Writable"))),
    "undo"                              -> Cmd("Undo", Ed.undo),
    "undo-redo"                         -> Cmd("Redo", Ed.redo),
    "revert-buffer"                     -> Cmd("Throw away unsaved changes (Vim :e!)", Emacs.revertBuffer),
    "recover-session"                   -> Cmd("Notes save themselves every 1.5 s, so there is nothing to recover", _.msg("Nothing to recover: notes save themselves every 1.5 seconds")),
    "mark-whole-buffer"                 -> Cmd("Select everything", e => e.withBuf(b => b.copy(mark = Some(b.text.length), point = 0))),
    "mark-page"                         -> Cmd("Mark the page (text between form feeds)", Emacs.markPage),
    "backward-page"                     -> Cmd("Back to the previous page break (C-q C-l inserts one)", Emacs.backwardPage),
    "forward-page"                      -> Cmd("Forward to the next page break", Emacs.forwardPage),
    "scroll-left"                       -> Cmd("Scroll sideways when lines don't wrap", e => e.emit(Effect.Scroll(e.winId, ScrollTo.Cols(8 * math.abs(e.argN))))),
    "scroll-right"                      -> Cmd("Scroll back sideways", e => e.emit(Effect.Scroll(e.winId, ScrollTo.Cols(-8 * math.abs(e.argN))))),
    "isearch-forward"                   -> Cmd("Search forward as you type", e => openMini(e, MiniKind.ISearch(true, e.buf.point), "I-search: ")),
    "isearch-backward"                  -> Cmd("Search backward as you type", e => openMini(e, MiniKind.ISearch(false, e.buf.point), "I-search backward: ")),
    "replace-string"                    -> Cmd("Replace every match after point (or in the region)", prompt("replace-from", "Replace string: ", List("0"))),
    "replace-regexp"                    -> Cmd("Replace every regexp match after point (or in the region)", prompt("replace-from", "Replace regexp: ", List("1"))),
    "goto-line"                         -> Cmd("Go to line N", e => if e.uarg.exists(_.digits.nonEmpty) then gotoLine(e, e.argN) else prompt("goto-line", "Goto line: ")(e)),
    "execute-extended-command"          -> Cmd("M-x", e => openMini(e, MiniKind.MX, e.uarg.fold("M-x ")(u => u.label.dropRight(1) + " M-x "))),
    "repeat-complex-command"            -> Cmd("Repeat the last M-x command", e => e.lastComplex.fold(e.msg("No previous command"))((c, _) => withMini(MiniKind.MX, "Redo: M-x ", input = c)(e))),
    "keyboard-quit"                     -> Cmd("Cancel", e => e.copy(pending = Nil, uarg = None).withBuf(_.copy(mark = None)).msg("Quit")),
    "help"                              -> Cmd("Key reference (*help*)", Ed.help),
    "my/vim-to-emacs"                   -> Cmd("Vim → Emacs cheat sheet", Ed.help),
    "describe-key"                      -> Cmd("Say what a key does", e => e.copy(describing = Some(Nil)).msg("Describe key: ")),
    "describe-function"                 -> Cmd("Say what a command does and where it is", prompt("describe-function", "Describe command: ")),
    "apropos-command"                   -> Cmd("List commands whose name or description matches", prompt("apropos", "Search for command (words): ")),
    "where-is"                          -> Cmd("Say which keys run a command", prompt("where-is", "Where is command: ")),
    "describe-bindings"                 -> Cmd("Every key, in *help*", helpOther),
    "describe-mode"                     -> Cmd("How the editor works, in *help*", helpOther),
    "help-with-tutorial"                -> Cmd("The key reference is the tutorial: *help*", helpOther),
    "info"                              -> Cmd("The manual: *help* here, docs/MANUAL.md for the whole app", helpOther),
    "save-buffers-kill-terminal"        -> Cmd("Save notes and close the editor", e => saveAll(e).emit(Effect.Close)),
    "exchange-point-and-mark"           -> Cmd("Swap point and mark", e => e.buf.mark.orElse(e.buf.markRing.headOption).fold(e.msg("No mark set in this buffer"))(m => e.withBuf(b => b.copy(mark = Some(b.point), point = math.min(m, b.text.length))))),
    "duplicate-line"                    -> Cmd("Duplicate the line", duplicateLine),
    "kill-region"                       -> Cmd("Cut the region (C-w; browsers keep Ctrl+W)", e => e.buf.mark.filter(_ != e.buf.point).fold(e.msg("The mark is not set")) { m =>
      val (x, y) = (math.min(m, e.buf.point), math.max(m, e.buf.point))
      setKill(replace(e, x, y, "", x), e.buf.text.substring(x, y), false).withBuf(_.copy(mark = None))
    }),
    "nohlsearch"                        -> Cmd("Clear search highlight", e => e.copy(highlight = false)),
    // killing, case, formatting
    "backward-kill-sentence"            -> Cmd("Kill back to the start of the sentence", Emacs.backwardKillSentence),
    "transpose-lines"                   -> Cmd("Swap this line with the one above", Emacs.transposeLines),
    "upcase-region"                     -> Cmd("Uppercase the region", Emacs.caseRegion(_, true)),
    "downcase-region"                   -> Cmd("Lowercase the region", Emacs.caseRegion(_, false)),
    "delete-blank-lines"                -> Cmd("Delete blank lines around point (leaves one)", Emacs.deleteBlankLines),
    "indent-rigidly"                    -> Cmd("Shift the region's lines right by 2 (C-u -2 left, C-u 4 by 4)", Emacs.indentRigidly),
    "set-fill-column"                   -> Cmd("Set the fill column for M-q (the cursor's column, or C-u N)", Emacs.setFillColumn),
    "set-fill-prefix"                   -> Cmd("Use the text before point as the prefix of filled lines", Emacs.setFillPrefix),
    // rectangles and registers
    "kill-rectangle"                    -> Cmd("Kill the rectangle between mark and point", Emacs.killRectangle(_, true)),
    "delete-rectangle"                  -> Cmd("Delete the rectangle without saving it", Emacs.killRectangle(_, false)),
    "yank-rectangle"                    -> Cmd("Insert the last killed rectangle at point", Emacs.yankRectangle),
    "copy-rectangle-as-kill"            -> Cmd("Copy the rectangle", Emacs.copyRectangleAsKill),
    "open-rectangle"                    -> Cmd("Shift the rectangle right, leaving blanks", Emacs.openRectangle),
    "clear-rectangle"                   -> Cmd("Blank out the rectangle", Emacs.clearRectangle),
    "string-rectangle"                  -> Cmd("Replace each line of the rectangle with a string", prompt("rect-string", "String rectangle: ")),
    "rectangle-number-lines"            -> Cmd("Number the lines of the rectangle", Emacs.numberLines),
    "copy-to-register"                  -> Cmd("Copy the region to a register (C-u also deletes it)", Emacs.copyToRegister),
    "copy-rectangle-to-register"        -> Cmd("Copy the rectangle to a register", Emacs.copyRectangleToRegister),
    "insert-register"                   -> Cmd("Insert a register's text", Emacs.insertRegister),
    "point-to-register"                 -> Cmd("Save the cursor position in a register", Emacs.pointToRegister),
    "jump-to-register"                  -> Cmd("Jump to a position saved in a register", Emacs.jumpToRegister),
    "view-registers"                    -> Cmd("Show every register", Emacs.showRegisters),
    "evil-show-marks"                   -> Cmd("Show the marks", Emacs.showMarks),
    "evil-show-jumps"                   -> Cmd("Show the jump list", Emacs.showJumps),
    "yank-from-kill-ring"               -> Cmd("Choose any older kill to paste", prompt("kill-ring", "Yank from kill ring: ")),
    // abbrevs
    "add-global-abbrev"                 -> Cmd("Make an abbrev for the word before point (or the region)", Emacs.addAbbrev),
    "add-mode-abbrev"                   -> Cmd("Same as add-global-abbrev (every buffer is Org)", Emacs.addAbbrev),
    "inverse-add-global-abbrev"         -> Cmd("The word before point is an abbrev: ask for its expansion", Emacs.inverseAddAbbrev),
    "inverse-add-mode-abbrev"           -> Cmd("Same as inverse-add-global-abbrev", Emacs.inverseAddAbbrev),
    "expand-abbrev"                     -> Cmd("Expand the abbrev before point", e => Emacs.expandAbbrev(e).getOrElse(e.msg("No abbrev before point"))),
    "abbrev-mode"                       -> Cmd("Expand abbrevs as you type", e => e.copy(abbrevMode = !e.abbrevMode).pipe(x => x.msg(s"Abbrev mode ${if x.abbrevMode then "on" else "off"}"))),
    "list-abbrevs"                      -> Cmd("Show the abbrev table", Emacs.showAbbrevs),
    "kill-all-abbrevs"                  -> Cmd("Forget every abbrev", e => saveAbbrevs(e.copy(abbrevs = Map.empty)).msg("All abbrevs removed")),
    // keyboard macros
    "kmacro-start-macro"                -> Cmd("Start recording keys (C-u: append to the last macro)", Emacs.startMacro),
    "kmacro-end-macro"                  -> Cmd("Stop recording", Emacs.endMacro(_, 2)),
    "kmacro-end-and-call-macro"         -> Cmd("Run the last macro (C-u N: N times); e runs it again", e => Emacs.callMacro(e, e.argN)),
    "kmacro-start-macro-or-insert-counter" -> Cmd("Start recording keys", e => if e.kmacro.isDefined then e.msg("Already recording: <f4> stops") else Emacs.startMacro(e)),
    "kmacro-end-or-call-macro"          -> Cmd("Stop recording, or run the last macro", e => if e.kmacro.exists(_._1.isEmpty) then Emacs.endMacro(e, 1) else Emacs.callMacro(e, e.argN)),
    "name-last-kbd-macro"               -> Cmd("Name the last keyboard macro; then M-x NAME runs it", e => if e.lastKbd.isEmpty then e.msg("No keyboard macro defined") else prompt("kmacro-name", "Name for last kbd macro: ")(e)),
    "insert-kbd-macro"                  -> Cmd("Insert a macro's definition as text", prompt("insert-kmacro", "Insert kbd macro (name): ")),
    // shell and calculator
    "shell-command"                     -> Cmd("Run a built-in command (C-u: insert its output)", e => prompt("shell", "Shell command: ", if e.uarg.isDefined then List("insert") else Nil)(e)),
    "shell-command-on-region"           -> Cmd("Pipe the region through a built-in command (C-u: replace the region)", e =>
      Emacs.region(e).orElse(Some((e.buf.point, e.buf.point))).fold(e) { (a, z) =>
        prompt("shell-region", "Shell command on region: ", List(if e.uarg.isDefined then "region-replace" else "region-show", a.toString, z.toString))(e)
      }),
    "shell"                             -> Cmd("Open *shell*, a buffer for the built-in commands", Emacs.shell),
    "eval-expression"                   -> Cmd("Evaluate arithmetic (C-u: insert the result)", e => prompt("eval", "Eval: ", if e.uarg.isDefined then List("insert") else Nil)(e)),
    "eval-last-sexp"                    -> Cmd("Evaluate the arithmetic before point (C-u: insert the result)", Emacs.evalLastSexp),
    "eval-defun"                        -> Cmd("Evaluate the current line as arithmetic", Emacs.evalLine),
    "eval-region"                       -> Cmd("Evaluate each line of the region as arithmetic", Emacs.evalRegion),
    "xref-find-definitions-other-window" -> Cmd("Follow the link at point in another window", findDefinitionOther),
    "ispell-word"                       -> Cmd("Spelling: use the browser's own spell checker", notAvailable("Spell checking", "Right-click a word for your browser's suggestions.")),
    "visit-tags-table"                  -> Cmd("Tags: M-. follows Org links and heading names instead", notAvailable("Tags tables", "M-. follows links and finds headings instead.")),
    "customize"                         -> Cmd("The editor is not customisable by design", notAvailable("Customize", "The keys are fixed so they match the Doom Emacs setup.")),
    "global-set-key"                    -> Cmd("Keys are fixed by design", notAvailable("Rebinding keys", "Bindings are fixed so they match the Doom Emacs setup.")),
    "load-library"                      -> Cmd("There is no Lisp: M-: is a calculator", notAvailable("Lisp", "M-: evaluates arithmetic instead.")),
    // windows (Emacs)
    "split-window-below"                -> Cmd("Split the window: new one below, cursor stays", Windows.split(_, side = false, focusNew = false)),
    "split-window-right"                -> Cmd("Split the window: new one to the right, cursor stays", Windows.split(_, side = true, focusNew = false)),
    "delete-window"                     -> Cmd("Close this window", Windows.delete),
    "delete-window-or-close"            -> Cmd("Close this window; in the last one, save every note and close the editor",
      e => if Windows.count(e) > 1 then Windows.delete(e) else saveAll(e).emit(Effect.Close)),
    "delete-other-windows"              -> Cmd("Close every other window", Windows.only),
    "other-window"                      -> Cmd("Go to the next window (C-u N: N on)", e => Windows.other(e, e.argN)),
    "enlarge-window"                    -> Cmd("Make the window taller", resizeBy(false, 1)),
    "shrink-window"                     -> Cmd("Make the window shorter", resizeBy(false, -1)),
    "enlarge-window-horizontally"       -> Cmd("Make the window wider", resizeBy(true, 1)),
    "shrink-window-horizontally"        -> Cmd("Make the window narrower", resizeBy(true, -1)),
    "balance-windows"                   -> Cmd("Make every window the same size", Windows.balance),
    "switch-to-buffer-other-window"     -> Cmd("Switch buffer in another window", withMini(MiniKind.SwitchBuffer, "Switch to buffer in other window: ", 1)),
    "find-file-other-window"            -> Cmd("Open a note in another window", withMini(MiniKind.FindNote, "Find note in other window: ", 1)),
    "display-buffer"                    -> Cmd("Show a buffer in another window, staying here", withMini(MiniKind.SwitchBuffer, "Display buffer: ", 2)),
    "find-file-read-only-other-window"  -> Cmd("Open a note read-only in another window", withMini(MiniKind.FindNote, "Find note read-only in other window: ", 4)),
    "kill-buffer-and-window"            -> Cmd("Close this buffer and its window", e => killBuffer(e).pipe(x => if Windows.count(x) > 1 then Windows.delete(x) else x)),
    "make-frame-command"                -> Cmd("New frame: a window to the right here", Windows.split(_, side = true, focusNew = true)),
    "delete-frame"                      -> Cmd("Close this frame (window)", Windows.delete),
    "other-frame"                       -> Cmd("Next frame (window)", Windows.other(_, 1)),
    "scroll-other-window"               -> Cmd("Scroll the other window down", e => Windows.scrollOther(e, if e.argN < 0 then -1 else 1)),
    "scroll-other-window-down"          -> Cmd("Scroll the other window up", Windows.scrollOther(_, -1)),
    // windows (Vim, C-w and SPC w)
    "evil-window-split"                 -> Cmd("Split: new window below, cursor goes there", Windows.split(_, side = false, focusNew = true)),
    "evil-window-vsplit"                -> Cmd("Split: new window to the right, cursor goes there", Windows.split(_, side = true, focusNew = true)),
    "evil-window-new"                   -> Cmd("New note in a window below", e => withMini(MiniKind.FindNote, "New note: ")(Windows.split(e, side = false, focusNew = true))),
    "evil-window-vnew"                  -> Cmd("New note in a window to the right", e => withMini(MiniKind.FindNote, "New note: ")(Windows.split(e, side = true, focusNew = true))),
    "evil-window-delete"                -> Cmd("Close this window", Windows.delete),
    "evil-quit"                         -> Cmd("Close this window; the last one closes the editor", quit(_, save = true)),
    "evil-window-next"                  -> Cmd("Next window", Windows.other(_, 1)),
    "evil-window-prev"                  -> Cmd("Previous window", Windows.other(_, -1)),
    "evil-window-mru"                   -> Cmd("The window you were in before", Windows.previous),
    "evil-window-top-left"              -> Cmd("Top-left window", Windows.first),
    "evil-window-bottom-right"          -> Cmd("Bottom-right window", Windows.last),
    "evil-window-left"                  -> Cmd("Window to the left", Windows.move(_, "h")),
    "evil-window-down"                  -> Cmd("Window below", Windows.move(_, "j")),
    "evil-window-up"                    -> Cmd("Window above", Windows.move(_, "k")),
    "evil-window-right"                 -> Cmd("Window to the right", Windows.move(_, "l")),
    "evil-window-move-far-left"         -> Cmd("Move this window to the far left, full height", Windows.toEdge(_, "H")),
    "evil-window-move-very-bottom"      -> Cmd("Move this window to the bottom, full width", Windows.toEdge(_, "J")),
    "evil-window-move-very-top"         -> Cmd("Move this window to the top, full width", Windows.toEdge(_, "K")),
    "evil-window-move-far-right"        -> Cmd("Move this window to the far right, full height", Windows.toEdge(_, "L")),
    "evil-window-exchange"              -> Cmd("Swap buffers with the next window", Windows.exchange),
    "evil-window-rotate-downwards"      -> Cmd("Rotate buffers through the windows", Windows.rotate(_, true)),
    "evil-window-rotate-upwards"        -> Cmd("Rotate buffers the other way", Windows.rotate(_, false)),
    "evil-window-increase-height"       -> Cmd("Taller", resizeBy(false, 1)),
    "evil-window-decrease-height"       -> Cmd("Shorter", resizeBy(false, -1)),
    "evil-window-increase-width"        -> Cmd("Wider", resizeBy(true, 1)),
    "evil-window-decrease-width"        -> Cmd("Narrower", resizeBy(true, -1)),
    "evil-window-set-height"            -> Cmd("As tall as possible", Windows.maximize(_, false)),
    "evil-window-set-width"             -> Cmd("As wide as possible", Windows.maximize(_, true))
  )

  /** Every command: the table above plus each single Emacs key from [[Bindings.emacs]] by name. */
  lazy val commands: Map[String, Cmd] =
    val fromKeys = Bindings.emacs.filterNot(b => base.contains(b.cmd)).map(b => b.cmd -> Cmd(b.doc, (e: Ed) => emacsEdit(e, b.keys, insertState = false).getOrElse(e)))
    fromKeys.toMap ++ base

  private[ed] def run(ed: Ed, name: String): Ed =
    commands.get(name) match
      case None    => ed.copy(pending = Nil).msg(s"No command $name")
      case Some(c) =>
        val out = c.run(ed.copy(pending = Nil))
        out.copy(cmdCount = out.cmdCount + 1, lastCommand = name)

  private def gotoLine(ed: Ed, n: Int): Ed =
    val t = ed.buf.text
    val l = math.max(0, math.min(n - 1, Text.lineCount(t) - 1))
    moveTo(pushJump(ed), Text.lineOffset(t, l))

  /** Vim `C-w` keys (also `SPC w` keys); `C-w C-v` is the same as `C-w v`. */
  val windowKeys: Map[String, String] = Map(
    "s" -> "evil-window-split", "S" -> "evil-window-split", "v" -> "evil-window-vsplit",
    "n" -> "evil-window-new", "c" -> "evil-window-delete", "q" -> "evil-quit", "o" -> "delete-other-windows",
    "w" -> "evil-window-next", "W" -> "evil-window-prev", "p" -> "evil-window-mru",
    "t" -> "evil-window-top-left", "b" -> "evil-window-bottom-right",
    "h" -> "evil-window-left", "j" -> "evil-window-down", "k" -> "evil-window-up", "l" -> "evil-window-right",
    "<left>" -> "evil-window-left", "<down>" -> "evil-window-down", "<up>" -> "evil-window-up", "<right>" -> "evil-window-right",
    "H" -> "evil-window-move-far-left", "J" -> "evil-window-move-very-bottom", "K" -> "evil-window-move-very-top", "L" -> "evil-window-move-far-right",
    "x" -> "evil-window-exchange", "r" -> "evil-window-rotate-downwards", "R" -> "evil-window-rotate-upwards",
    "=" -> "balance-windows", "+" -> "evil-window-increase-height", "-" -> "evil-window-decrease-height",
    ">" -> "evil-window-increase-width", "<" -> "evil-window-decrease-width",
    "_" -> "evil-window-set-height", "|" -> "evil-window-set-width"
  )

  /** Run a window key with an optional count: `3 C-w w` goes to window 3, `5 C-w +` grows by 5 steps. */
  private[ed] def windowCmd(ed: Ed, k0: String, count: Option[Int]): Ed =
    val k = if k0.startsWith("C-") && k0.length == 3 then k0.drop(2) else k0
    windowKeys.get(k) match
      case None => ed.copy(pending = Nil).msg(s"C-w $k0 is undefined")
      case Some(cmd) =>
        count match
          case Some(n) if k == "w" || k == "W" => Windows.order(ed).lift(n - 1).fold(ed.msg(s"No window $n"))(Windows.selectId(ed, _))
          case Some(n) if Set("h", "j", "k", "l")(k) => Windows.move(ed, k, n)
          case Some(n) => run(ed.copy(uarg = Some(UArg(n.toString))), cmd).copy(uarg = None)
          case None => run(ed, cmd)

  /** Doom-style leader: `SPC` in normal/visual, `M-SPC` in insert, `C-c SPC` with Emacs keys. */
  lazy val leader: Map[List[String], String] = Map(
    List("SPC")         -> "find-file",
    List(".")           -> "find-file",
    List(",")           -> "switch-to-buffer",
    List("<")           -> "switch-to-buffer",
    List("/")           -> "isearch-forward",
    List(":")           -> "execute-extended-command",
    List(";")           -> "eval-expression",
    List("TAB")         -> "mode-line-other-buffer",
    List("`")           -> "mode-line-other-buffer",
    List("x")           -> "scratch-buffer",
    List("?")           -> "my/vim-to-emacs",
    List("h")           -> "help",
    List("q")           -> "save-buffers-kill-terminal",
    List("H", "h")      -> "help",
    List("c", "f")      -> "+format/buffer",
    List("c", "x")      -> "flycheck-list-errors",
    List("c", "j")      -> "imenu",
    List("c", "d")      -> "+lookup/definition",
    List("c", "w")      -> "delete-trailing-whitespace",
    List("s", "i")      -> "imenu",
    List("g", "w")      -> "my/repo-push",
    List("g", "o")      -> "my/repo-read",
    List("g", "r")      -> "my/repo-pull",
    List("g", "l")      -> "my/repo-list",
    List("H", "k")      -> "describe-key",
    List("H", "f")      -> "describe-function",
    List("H", "b")      -> "describe-bindings",
    List("H", "m")      -> "describe-mode",
    List("H", "a")      -> "apropos-command",
    List("H", "w")      -> "where-is",
    List("H", "t")      -> "help-with-tutorial",
    List("b", "b")      -> "switch-to-buffer",
    List("b", "i")      -> "list-buffers",
    List("b", "B")      -> "list-buffers",
    List("b", "k")      -> "kill-buffer",
    List("b", "d")      -> "kill-buffer",
    List("b", "n")      -> "next-buffer",
    List("b", "p")      -> "previous-buffer",
    List("b", "N")      -> "new-note",
    List("b", "s")      -> "save-buffer",
    List("b", "S")      -> "save-some-buffers",
    List("b", "r")      -> "rename-note",
    List("b", "R")      -> "revert-buffer",
    List("b", "x")      -> "scratch-buffer",
    List("f", "f")      -> "find-file",
    List("f", "s")      -> "save-buffer",
    List("f", "r")      -> "rename-note",
    List("f", "R")      -> "rename-note",
    List("f", "D")      -> "delete-note",
    List("f", "i")      -> "insert-file",
    List("n", "n")      -> "new-note",
    List("n", "f")      -> "find-file",
    List("o", "c")      -> "new-note",
    List("o", "-")      -> "dired",
    List("o", "e")      -> "shell",
    List("o", "t")      -> "shell",
    List("i", "y")      -> "yank-from-kill-ring",
    List("i", "r")      -> "view-registers",
    List("i", "s")      -> "expand-abbrev",
    List("s", "s")      -> "isearch-forward",
    List("s", "r")      -> "evil-show-marks",
    List("s", "j")      -> "evil-show-jumps",
    List("s", "R")      -> "query-replace",
    List("t", "e")      -> "my/toggle-evil",
    List("t", "l")      -> "display-line-numbers-mode",
    List("t", "v")      -> "visual-line-mode",
    List("t", "w")      -> "visual-line-mode",
    List("t", "r")      -> "read-only-mode",
    List("t", "a")      -> "abbrev-mode",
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
    List("w", "d")      -> "delete-window",
    List("w", "m", "m") -> "delete-other-windows",
    List("w", "u")      -> "balance-windows"
  ) ++ windowKeys.map((k, c) => List("w", k) -> c)

  /** Emacs prefix bindings, available in every state. Help is on F1 (`C-h` deletes backward, as it always has here). */
  val global: Map[List[String], String] =
    val help = List(
      "k" -> "describe-key", "f" -> "describe-function", "a" -> "apropos-command", "w" -> "where-is",
      "b" -> "describe-bindings", "m" -> "describe-mode", "t" -> "help-with-tutorial", "i" -> "info", "?" -> "help", "<f1>" -> "help"
    )
    val four = List("b" -> "switch-to-buffer-other-window", "f" -> "find-file-other-window", "C-f" -> "find-file-other-window",
      "C-o" -> "display-buffer", "r" -> "find-file-read-only-other-window", "0" -> "kill-buffer-and-window",
      "d" -> "dired-other-window", "." -> "xref-find-definitions-other-window")
    val five = List("2" -> "make-frame-command", "0" -> "delete-frame", "o" -> "other-frame", "b" -> "switch-to-buffer-other-window",
      "f" -> "find-file-other-window", "C-f" -> "find-file-other-window")
    Map(
      List("C-x", "C-s")     -> "save-buffer",
      List("C-x", "s")       -> "save-some-buffers",
      List("C-x", "b")       -> "switch-to-buffer",
      List("C-x", "C-b")     -> "switch-to-buffer",
      List("C-x", "k")       -> "kill-buffer",
      List("C-x", "C-f")     -> "find-file",
      List("C-x", "C-r")     -> "find-file-read-only",
      List("C-x", "C-v")     -> "find-alternate-file",
      List("C-x", "i")       -> "insert-file",
      List("C-x", "C-w")     -> "rename-note",
      List("C-x", "C-q")     -> "read-only-mode",
      List("C-x", "d")       -> "dired",
      List("C-x", "h")       -> "mark-whole-buffer",
      List("C-x", "u")       -> "undo",
      List("C-x", "C-x")     -> "exchange-point-and-mark",
      List("C-x", "C-c")     -> "save-buffers-kill-terminal",
      List("C-x", "0")       -> "delete-window-or-close",
      List("C-x", "1")       -> "delete-other-windows",
      List("C-x", "2")       -> "split-window-below",
      List("C-x", "3")       -> "split-window-right",
      List("C-x", "o")       -> "other-window",
      List("C-x", "^")       -> "enlarge-window",
      List("C-x", "{")       -> "shrink-window-horizontally",
      List("C-x", "}")       -> "enlarge-window-horizontally",
      List("C-x", "+")       -> "balance-windows",
      List("C-x", "<left>")  -> "previous-buffer",
      List("C-x", "<right>") -> "next-buffer",
      List("C-x", "[")       -> "backward-page",
      List("C-x", "]")       -> "forward-page",
      List("C-x", "<")       -> "scroll-left",
      List("C-x", ">")       -> "scroll-right",
      List("C-x", "DEL")     -> "backward-kill-sentence",
      List("C-x", "C-p")     -> "mark-page",
      List("C-x", "C-t")     -> "transpose-lines",
      List("C-x", "C-u")     -> "upcase-region",
      List("C-x", "C-l")     -> "downcase-region",
      List("C-x", "C-o")     -> "delete-blank-lines",
      List("C-x", "TAB")     -> "indent-rigidly",
      List("C-x", "f")       -> "set-fill-column",
      List("C-x", ".")       -> "set-fill-prefix",
      List("C-x", "r", "r")  -> "copy-rectangle-to-register",
      List("C-x", "r", "k")  -> "kill-rectangle",
      List("C-x", "r", "y")  -> "yank-rectangle",
      List("C-x", "r", "o")  -> "open-rectangle",
      List("C-x", "r", "c")  -> "clear-rectangle",
      List("C-x", "r", "t")  -> "string-rectangle",
      List("C-x", "r", "d")  -> "delete-rectangle",
      List("C-x", "r", "M-w") -> "copy-rectangle-as-kill",
      List("C-x", "r", "N")  -> "rectangle-number-lines",
      List("C-x", "r", "s")  -> "copy-to-register",
      List("C-x", "r", "x")  -> "copy-to-register",
      List("C-x", "r", "i")  -> "insert-register",
      List("C-x", "r", "g")  -> "insert-register",
      List("C-x", "r", "SPC") -> "point-to-register",
      List("C-x", "r", "C-SPC") -> "point-to-register",
      List("C-x", "r", "j")  -> "jump-to-register",
      List("C-x", "a", "g")  -> "add-global-abbrev",
      List("C-x", "a", "l")  -> "add-mode-abbrev",
      List("C-x", "a", "i", "g") -> "inverse-add-global-abbrev",
      List("C-x", "a", "i", "l") -> "inverse-add-mode-abbrev",
      List("C-x", "a", "e")  -> "expand-abbrev",
      List("C-x", "a", "'")  -> "expand-abbrev",
      List("C-x", "'")       -> "expand-abbrev",
      List("C-x", "(")       -> "kmacro-start-macro",
      List("C-x", ")")       -> "kmacro-end-macro",
      List("C-x", "e")       -> "kmacro-end-and-call-macro",
      List("C-x", "C-e")     -> "eval-last-sexp",
      List("C-x", "ESC", "ESC") -> "repeat-complex-command",
      List("M-g", "g")       -> "goto-line",
      List("M-g", "n")       -> "next-error",
      List("M-g", "M-n")     -> "next-error",
      List("M-g", "p")       -> "previous-error",
      List("M-g", "M-p")     -> "previous-error",
      List("M-g", "i")       -> "imenu",
      List("C-c", "!", "l")  -> "flycheck-list-errors",
      List("C-c", "!", "n")  -> "next-error",
      List("C-c", "!", "p")  -> "previous-error",
      List("C-x", "C-;")     -> "comment-line",
      List("C-x", "v", "v")  -> "my/repo-push",
      List("C-x", "v", "d")  -> "my/repo-list",
      List("C-x", "v", "f")  -> "my/repo-read",
      List("C-x", "v", "u")  -> "my/repo-pull",
      List("M-g", "M-g")     -> "goto-line",
      List("<f3>")           -> "kmacro-start-macro-or-insert-counter",
      List("<f4>")           -> "kmacro-end-or-call-macro",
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
    ) ++ help.map((k, c) => List("<f1>", k) -> c) ++
      four.map((k, c) => List("C-x", "4", k) -> c) ++ five.map((k, c) => List("C-x", "5", k) -> c)

  private def isPrefix[K](m: Map[List[K], ?], seq: List[K]): Boolean = m.keys.exists(k => k.length > seq.length && k.startsWith(seq))

  /** Try the leader (after its trigger) and global prefix maps. */
  private[ed] def prefixed(ed: Ed, seq: List[String]): Option[Ed] =
    def lead(rest: List[String]): Ed =
      leader.get(rest) match
        case Some(c) => run(ed, c)
        case None if rest.isEmpty || isPrefix(leader, rest) => ed.copy(pending = seq).msg(seq.mkString(" ") + "-")
        case None => ed.copy(pending = Nil).msg(s"${seq.mkString(" ")} is undefined")
    seq match
      case "SPC" :: rest if !ed.emacsKeys && ed.vs != VState.Insert && ed.vs != VState.Replace => Some(lead(rest))
      case "M-SPC" :: rest if ed.evil => Some(lead(rest))
      case "C-c" :: "SPC" :: rest => Some(lead(rest))
      case _ =>
        global.get(seq) match
          case Some(c) => Some(run(ed, c))
          case None if isPrefix(global, seq) || seq == List("C-c", "SPC") => Some(ed.copy(pending = seq).msg(seq.mkString(" ") + "-"))
          case None if seq.length > 1 && Set("C-x", "C-c", "<f1>", "M-g")(seq.head) => Some(ed.copy(pending = Nil).msg(s"${seq.mkString(" ")} is undefined"))
          case None => None

  // ---- entry point ----------------------------------------------------------------------------------

  /** Handle one key. */
  def press(ed0: Ed, k: String): Ed =
    val ed1 = ed0.copy(prevCmd = ed0.lastCmd, lastCmd = k, message = "")
    val ed = if ed1.executing == 0 then ed1.copy(kmacro = ed1.kmacro.map((r, ks) => (r, ks :+ k))) else ed1
    val isArg = ed.emacsKeys && ed.mini.isEmpty && ed.await.isEmpty && ed.qr.isEmpty && ed.describing.isEmpty &&
      ed.pending.isEmpty && argKind(ed, k)
    val out =
      if isArg then argKey(ed, k)
      else if ed.await.isDefined then
        val a = ed.await.get
        val e = ed.copy(await = None)
        if k == "C-g" || (k == "ESC" && !a.prompt.startsWith("C-q")) then e.msg("Quit") else a.k(e, k)
      else if ed.describing.isDefined then describeKey(ed, k)
      else if ed.qr.isDefined then Emacs.queryKey(ed, k)
      else if ed.mini.isDefined then miniKey(ed, k)
      else if k == "C-z" && ed.pending.isEmpty then
        if ed.evil then toggleEmacsState(ed) else run(ed, "suspend-frame")
      else if k == "C-g" && ed.pending.nonEmpty then ed.copy(pending = Nil, uarg = None, reg = None).msg("Quit")
      else if ed.emacsKeys then emacsKey(ed, k)
      else
        ed.vs match
          case VState.Normal  => Vim.normalKey(ed, k)
          case VState.Insert  => insertKey(ed, k)
          case VState.Replace => Vim.replaceKey(ed, k)
          case _              => Vim.visualKey(ed, k)
    finish(ed, out, isArg)

  private def finish(before: Ed, out: Ed, isArg: Boolean): Ed =
    var e = out
    // a Vim normal-state cursor never rests on a line's newline
    if !e.emacsKeys && e.mini.isEmpty && (e.vs == VState.Normal || e.vs == VState.Visual || e.vs == VState.VisualLine || e.vs == VState.VisualBlock) then
      e = e.withBuf(b => b.copy(point = Text.clampNormal(b.text, b.point)))
    val idle = e.pending.isEmpty && e.mini.isEmpty && e.await.isEmpty
    if !isArg && idle && e.uarg.isDefined then e = e.copy(uarg = None)
    if !isArg && idle && e.cmdCount == before.cmdCount && e.lastCommand.nonEmpty then e = e.copy(lastCommand = "")
    if idle && e.reg.isDefined then e = e.copy(reg = None)
    if !e.emacsKeys && before.vs != e.vs && (e.vs == VState.Insert || e.vs == VState.Replace) then e = e.copy(insStart = e.buf.point)
    e

  def pressAll(ed: Ed, keys: String*): Ed = keys.foldLeft(ed)(press)

  /** Paste text from the system clipboard at point. */
  /**
   * Text from the browser's paste (Ctrl+V, Cmd+V, Shift+Insert, the context menu). Typing states insert it at the
   * cursor; Vim's normal and visual states treat it like `p`: after the cursor, whole lines below, or in place of
   * the selection.
   */
  def paste(ed: Ed, s: String): Ed =
    if ed.mini.isDefined then ed.copy(mini = ed.mini.map(m => m.copy(input = m.input + s.replace("\n", " "), sel = 0)))
    else if !ed.emacsKeys && ed.vs != VState.Insert && ed.vs != VState.Replace && !ed.buf.readOnly then
      press(adoptClipboard(ed, s).copy(sysClip = false, pending = Nil, reg = None), "p").copy(sysClip = ed.sysClip)
    else insert(ed, s)

  private[ed] def printable(k: String): Option[String] =
    if k == "SPC" then Some(" ") else if k.length == 1 then Some(k) else None

  // ---- describe-key -----------------------------------------------------------------------------------

  private def describeKey(ed: Ed, k: String): Ed =
    val seq = ed.describing.get :+ k
    val e = ed.copy(describing = None)
    Bindings.describe(e, seq) match
      case Some(s) => e.msg(s)
      case None    => ed.copy(describing = Some(seq)).msg(s"Describe key: ${seq.mkString(" ")}-")

  // ---- prefix argument --------------------------------------------------------------------------------

  private def digitOf(k: String): Option[Char] = k match
    case d if d.length == 1 && d.head.isDigit => Some(d.head)
    case d if (d.startsWith("M-") || d.startsWith("C-")) && d.length == 3 && d.last.isDigit => Some(d.last)
    case d if d.startsWith("C-M-") && d.length == 5 && d.last.isDigit => Some(d.last)
    case _ => None

  private def argKind(ed: Ed, k: String): Boolean = k match
    case "C-u" => true
    case "M--" | "C--" | "C-M--" => true
    case "-" => ed.uarg.exists(u => u.digits.isEmpty && !u.neg)
    case d if d.length == 1 => d.head.isDigit && ed.uarg.isDefined
    case d => digitOf(d).isDefined

  private def argKey(ed: Ed, k: String): Ed =
    val u0 = ed.uarg.getOrElse(UArg())
    val u = k match
      case "C-u" => if ed.uarg.isEmpty then UArg(cu = 1) else if u0.digits.isEmpty && !u0.neg then u0.copy(cu = u0.cu + 1) else u0
      case "M--" | "C--" | "C-M--" | "-" => u0.copy(neg = !u0.neg)
      case d => u0.copy(digits = (u0.digits + digitOf(d).get).take(6))
    ed.copy(uarg = Some(u)).msg(u.label)

  /** Keys that run `|n|` times with a prefix argument; a negative one runs the opposite key. */
  private val inverse: Map[String, String] =
    val pairs = List("C-f" -> "C-b", "C-n" -> "C-p", "M-f" -> "M-b", "M-a" -> "M-e", "M-{" -> "M-}", "C-M-f" -> "C-M-b",
      "C-M-a" -> "C-M-e", "<right>" -> "<left>", "<down>" -> "<up>", "C-d" -> "DEL", "M-d" -> "M-DEL", "M-k" -> "C-x DEL",
      "M-p" -> "M-n", "C-<right>" -> "C-<left>")
    (pairs ++ pairs.map(_.swap)).toMap

  private val repeatable = inverse.keySet ++ Set("C-t", "M-t", "C-M-t", "M-u", "M-l", "M-c", "C-o", "RET", "C-j", "TAB", "M-^", "C-M-k", "M-z")

  /** Run `f` for key `k` honouring the prefix argument. */
  private def withArg(ed: Ed, k: String)(f: (Ed, String) => Option[Ed]): Option[Ed] =
    ed.uarg match
      case Some(u) if repeatable(k) || printable(k).isDefined =>
        val n = u.value
        if k == "C-M-k" && n < 0 then Some(Emacs.killSexp(ed, forward = false))
        else if k == "M-k" && n < 0 then Some(Emacs.backwardKillSentence(ed))
        else
          val key = if n < 0 then inverse.getOrElse(k, k) else k
          (1 to math.min(math.abs(n), 1000)).foldLeft(Option(ed))((o, _) => o.flatMap(e => f(e, key)))
      case _ => f(ed, k)

  // ---- shared editing keys (Emacs state, and Vim insert state) ---------------------------------

  private def roHelp(b: Buf): Boolean = b.readOnly && (b.source == Source.Help || b.source.isInstanceOf[Source.Menu])

  /** One Emacs editing key; `None` when it is not an editing key. */
  private[ed] def emacsEdit(ed: Ed, k: String, insertState: Boolean): Option[Ed] =
    val b = ed.buf
    val t = b.text
    val p = b.point
    def mv(q: Int) = Some(moveTo(ed, q))
    def deactivate(e: Ed) = e.withBuf(_.copy(mark = None))
    def region = b.mark.filter(_ != p).map(m => (math.min(m, p), math.max(m, p)))
    k match
      case "C-f" | "<right>" => mv(math.min(t.length, p + 1))
      case "C-b" | "<left>"  => mv(math.max(0, p - 1))
      case "C-n" | "<down>"  => Some(lineMove(ed, 1))
      case "C-p" | "<up>"    => Some(lineMove(ed, -1))
      case "C-a" | "<home>" =>
        val fnb = Text.firstNonBlank(t, p)
        mv(if p == fnb then Text.lineStart(t, p) else fnb)
      case "C-e" | "<end>"   => mv(Text.lineEnd(t, p))
      case "M-f" | "C-<right>" => mv(Text.forwardWord(t, p))
      case "M-b" | "C-<left>"  => mv(Text.backwardWord(t, p))
      case "M-a"             => Some(Emacs.backwardSentence(ed))
      case "M-e"             => Some(Emacs.forwardSentence(ed))
      case "M-<" | "C-<home>" => Some(moveTo(pushJump(ed).withBuf(x => x.copy(markRing = (p :: x.markRing).take(16))), 0))
      case "M->" | "C-<end>"  => Some(moveTo(pushJump(ed).withBuf(x => x.copy(markRing = (p :: x.markRing).take(16))), t.length))
      case "M-}"             => mv(Text.paragraphForward(t, p))
      case "M-{"             => mv(Text.paragraphBackward(t, p))
      case "C-M-f"           => Some(Emacs.forwardSexp(ed))
      case "C-M-b"           => Some(Emacs.backwardSexp(ed))
      case "C-M-a" if !ed.buf.isOrg => Some(Coding.beginningOfDefun(ed))
      case "C-M-e" if !ed.buf.isOrg => Some(Coding.endOfDefun(ed))
      case "C-M-a"           => Some(Emacs.beginningOfDefun(ed))
      case "C-M-e"           => Some(Emacs.endOfDefun(ed))
      case "C-v" | "<next>" if !insertState || k == "<next>" =>
        Some(ed.uarg.fold(lineMove(ed, ed.pageLines).emit(Effect.Scroll(ed.winId, ScrollTo.Pages(1))))(u => lineMove(ed, u.value)))
      case "M-v" | "<prior>" =>
        Some(ed.uarg.fold(lineMove(ed, -ed.pageLines).emit(Effect.Scroll(ed.winId, ScrollTo.Pages(-1))))(u => lineMove(ed, -u.value)))
      case "C-l"             => Some(Emacs.recenter(ed))
      case "C-d" | "<delete>" => Some(if p < t.length then deactivate(replace(ed, p, p + 1, "", p)) else ed)
      case "DEL" | "C-h" =>
        region.filter(_ => !insertState) match
          case Some((x, y)) => Some(deactivate(replace(ed, x, y, "", x)))
          case None =>
            val snap = !insertState && ed.prevCmd != "DEL"
            Coding.backspace(ed, snap).orElse(Some(if p > 0 then replace(ed, p - 1, p, "", p - 1, snapshot = snap) else ed))
      case "M-d" | "C-<delete>" =>
        val q = Text.forwardWord(t, p)
        Some(setKill(replace(ed, p, q, "", p), t.substring(p, q), false, append = ed.prevCmd == "M-d"))
      case "M-DEL" | "C-DEL" | "C-<backspace>" =>
        val q = Text.backwardWord(t, p)
        Some(setKill(replace(ed, q, p, "", q), t.substring(q, p), false))
      case "C-x DEL" => Some(Emacs.backwardKillSentence(ed))
      case "C-k" =>
        ed.uarg match
          case Some(u) => Some(Emacs.killLines(ed, if u.digits.isEmpty && u.cu > 0 && !u.neg then u.value else u.value))
          case None =>
            val e = Text.lineEnd(t, p)
            val q = if e == p && p < t.length then p + 1 else e
            Some(setKill(replace(ed, p, q, "", p), t.substring(p, q), false, append = ed.prevCmd == "C-k").copy(lastCmd = "C-k"))
      case "C-S-DEL" | "C-S-<backspace>" =>
        val (a, z) = (Text.lineStart(t, p), math.min(t.length, Text.lineEnd(t, p) + 1))
        Some(setKill(replace(ed, a, z, "", a), t.substring(a, z), true))
      case "M-k"   => Some(Emacs.killSentence(ed))
      case "C-M-k" => Some(Emacs.killSexp(ed, forward = true))
      case "C-w" =>
        region match
          case Some((x, y)) => Some(deactivate(setKill(replace(ed, x, y, "", x), t.substring(x, y), false, append = ed.prevCmd == "C-k" || ed.prevCmd == "C-w")))
          case None =>
            val q = Text.backwardWord(t, p)
            Some(setKill(replace(ed, q, p, "", q), t.substring(q, p), false))
      case "M-w" =>
        region match
          case Some((x, y)) => Some(deactivate(setKill(ed, t.substring(x, y), false)).msg("Copied region"))
          case None =>
            val s = Text.lineStart(t, p)
            val e = math.min(t.length, Text.lineEnd(t, p) + 1)
            Some(setKill(ed, t.substring(s, e), true).msg("Copied line"))
      case "M-z" =>
        val n = ed.argN
        Some(ed.copy(await = Some(Await("Zap to char: ", (e, c) => printable(c).orElse(if c == "RET" then Some("\n") else None)
          .fold(e.msg("Not a character"))(ch => Emacs.zapToChar(e, ch.head, n))))).msg("Zap to char: "))
      case "C-y" if ed.sysClip && ed.uarg.isEmpty => Some(ed.emit(Effect.PutClipboard("C-y", 1)))
      case "C-y" =>
        ed.uarg match
          case Some(u) if u.digits.nonEmpty || u.neg => Some(Emacs.yankKill(ed, u.value))
          case Some(_) => Some(Emacs.yankKill(ed, 1).pipe(e => e.withBuf(x => x.copy(point = p, mark = if ed.emacsKeys then Some(x.point) else None))))
          case None => Some(Emacs.yankKill(ed, 1))
      case "M-y" => Some(Emacs.yankPop(ed))
      case "C-SPC" | "C-@" => Some(Emacs.setMark(ed))
      case "M-@"           => Some(Emacs.markWord(ed))
      case "M-h"           => Some(Emacs.markParagraph(ed))
      case "C-M-@" | "C-M-SPC" => Some(Emacs.markSexp(ed))
      case "C-M-h" if !b.isOrg => Some(Coding.markDefun(ed))
      case "C-M-h"         => Some(Emacs.markDefun(ed))
      case "C-g"           => Some(deactivate(ed).copy(uarg = None).msg("Quit"))
      case "ESC" if insertState => Some(ed)
      case "C-/" | "C-_"   => Some(Ed.undo(deactivate(ed)))
      case "C-?" | "C-M-_" | "C-S-/" => Some(Ed.redo(ed))
      case "C-s"           => Some(openMini(ed, MiniKind.ISearch(true, p), "I-search: "))
      case "C-r"           => Some(openMini(ed, MiniKind.ISearch(false, p), "I-search backward: "))
      case "C-M-s"         => Some(openMini(ed, MiniKind.ISearch(true, p, regex = true), "Regexp I-search: "))
      case "C-M-r"         => Some(openMini(ed, MiniKind.ISearch(false, p, regex = true), "Regexp I-search backward: "))
      case "M-%"           => Some(prompt("query-from", "Query replace: ", List("0"))(ed))
      case "C-M-%"         => Some(prompt("query-from", "Query replace regexp: ", List("1"))(ed))
      case "C-o"           => Some(replace(ed, p, p, "\n", p))
      case "C-S-o" =>
        val s = Text.lineStart(t, p)
        val ind = t.substring(s, Text.firstNonBlank(t, p))
        Some(replace(ed, s, s, ind + "\n", s + ind.length))
      case "C-M-o"         => Some(Emacs.splitLine(ed))
      case "C-M-\\"        => Some(Emacs.indentRegion(ed))
      case "M-^"           => Some(Emacs.deleteIndentation(ed))
      case "M-\\"          => Some(Emacs.deleteHorizontalSpace(ed))
      case "M-SPC" if !ed.evil => Some(Emacs.justOneSpace(ed))
      case "M-q"           => Some(Emacs.fillParagraph(ed))
      case "C-q"           => Some(Emacs.quotedInsert(ed))
      case "M-p"           => Some(moveLine(ed, -1))
      case "M-n"           => Some(moveLine(ed, 1))
      case "C-,"           => Some(duplicateLine(ed))
      case "C-t" =>
        if p > 0 && p < t.length && t.charAt(p) != '\n' then Some(replace(ed, p - 1, p + 1, s"${t.charAt(p)}${t.charAt(p - 1)}", p + 1))
        else if p >= 2 && (p == t.length || t.charAt(p) == '\n') then Some(replace(ed, p - 2, p, s"${t.charAt(p - 1)}${t.charAt(p - 2)}", p))
        else Some(ed)
      case "M-t"   => Some(Emacs.transposeWords(ed))
      case "C-M-t" => Some(Emacs.transposeSexps(ed))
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
      case "M-/"   => Some(Emacs.dabbrev(ed))
      case "M-!"   => Some(run(ed, "shell-command"))
      case "M-|"   => Some(run(ed, "shell-command-on-region"))
      case "M-:"   => Some(run(ed, "eval-expression"))
      case "C-M-x" => Some(Emacs.evalLine(ed))
      case "M-."   => Some(Emacs.findDefinition(ed))
      case "M-,"   => Some(Emacs.popTag(ed))
      case "M-$"   => Some(run(ed, "ispell-word"))
      case "C-M-v" => Some(run(ed, "scroll-other-window"))
      case "C-M-S-v" => Some(run(ed, "scroll-other-window-down"))
      case "RET" | "C-m" if b.source == Source.ShellBuf => Emacs.shellReturn(ed).orElse(Some(insert(ed, "\n")))
      case "RET" | "C-m" if b.source.isInstanceOf[Source.Menu] => Emacs.menuOpen(ed)
      case "RET" | "C-j" | "C-m" if !b.isOrg =>
        Some(deactivate(Coding.newline(Emacs.autoExpand(ed, "\n"), snapshot = !insertState)))
      case "RET" | "C-j" | "C-m" =>
        Some(deactivate(insert(Emacs.autoExpand(ed, "\n"), "\n", snapshot = !insertState)))
      case "TAB" if !b.isOrg => Some(Coding.tab(ed))
      case "<backtab>" if !b.isOrg => Some(Coding.dedent(ed))
      case "M-;"           => Some(Coding.commentDwim(ed))
      case "M-RET" | "C-RET" | "M-<left>" | "M-<right>" | "M-S-<left>" | "M-S-<right>" | "S-<right>" | "S-<left>" | "S-<up>" | "S-<down>" if !b.isOrg =>
        if k == "M-RET" || k == "C-RET" then Some(Coding.newline(ed, snapshot = true))
        else if k == "M-<left>" || k == "M-S-<left>" then Some(Coding.dedent(ed))
        else if k == "M-<right>" || k == "M-S-<right>" then
          Some(Coding.tab(ed.withBuf(x => x.copy(point = Text.firstNonBlank(x.text, Text.lineStart(x.text, x.point))))))
        else Some(ed)
      case "M-<up>" | "M-<down>" if !b.isOrg => Some(moveLine(ed, if k == "M-<up>" then -1 else 1))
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
      case "q" if roHelp(b) && !insertState => Some(Emacs.quitWindow(ed))
      case "n" if roHelp(b) && !insertState => Some(lineMove(ed, 1))
      case "p" if roHelp(b) && !insertState => Some(lineMove(ed, -1))
      case "SPC" if roHelp(b) && !insertState => Some(lineMove(ed, ed.pageLines))
      case _ =>
        printable(k).map { c =>
          // consecutive letters are one undo step; a space or a pause in typing starts the next
          val group = insertState || (ed.prevCmd.length == 1 && c != " ")
          if b.lang.isCode then Coding.selfInsert(deactivate(Emacs.autoExpand(ed, c)), c, snapshot = !group)
          else insert(deactivate(Emacs.autoExpand(ed, c)), c, snapshot = !group)
        }

  // ---- Emacs state ----------------------------------------------------------------------------------

  private def meta(k: String): String =
    if k.startsWith("C-") then "C-M-" + k.drop(2) else "M-" + k

  private def emacsKey(ed: Ed, k: String): Ed =
    if ed.pending == List("ESC") then
      // ESC then a key is the same as Meta and the key
      val e = ed.copy(pending = Nil)
      if k == "ESC" then e.withBuf(_.copy(mark = None)).copy(uarg = None).msg("")
      else if argKind(e, meta(k)) then argKey(e, meta(k))
      else emacsKey(e.copy(lastCmd = meta(k)), meta(k))
    else if k == "ESC" && ed.pending.isEmpty then ed.copy(pending = List("ESC")).msg("ESC-")
    else if k == "e" && ed.pending.isEmpty && ed.lastCommand == "kmacro-end-and-call-macro" then run(ed, "kmacro-end-and-call-macro")
    else
      val seq = ed.pending :+ k
      prefixed(ed, seq).getOrElse {
        if ed.pending.nonEmpty then ed.copy(pending = Nil).msg(s"${seq.mkString(" ")} is undefined")
        else withArg(ed, k)((e, kk) => emacsEdit(e, kk, insertState = false)).getOrElse(ed.msg(s"$k is undefined"))
      }

  // ---- Vim insert state -----------------------------------------------------------------------------

  private def insertKey(ed: Ed, k: String): Ed =
    val rec = ed.recording.map(_ :+ k)
    if (k == "ESC" || k == "C-[") && ed.pending.isEmpty then leaveInsert(ed, rec)
    else
      val seq = ed.pending :+ k
      prefixed(ed, seq) match
        case Some(e) => e
        case None =>
          val b = ed.buf
          val e = k match
            case "C-u" if ed.pending.isEmpty =>
              val s = Text.lineStart(b.text, b.point)
              val fnb = Text.firstNonBlank(b.text, b.point)
              val from = if b.point > fnb then fnb else s
              replace(ed, from, b.point, "", from, snapshot = false)
            case "C-r" if ed.pending.isEmpty =>
              ed.copy(await = Some(Await("C-r-", (e2, c) =>
                printable(c).map(_.head).flatMap(ch => getReg(e2, ch)).fold(e2)(kk => insert(e2, kk.text, snapshot = false))))).msg("\"")
            case "C-v" | "C-q" if ed.pending.isEmpty => Emacs.quotedInsert(ed)
            case _ => emacsEdit(ed, k, insertState = true).getOrElse(ed.msg(s"$k is undefined"))
          if ed.replaying then e else e.copy(recording = rec)

  private[ed] def leaveInsert(ed: Ed, rec: Option[List[String]]): Ed =
    val e0 = finishBlockInsert(ed)
    val b = e0.buf
    val typed =
      if ed.insStart >= 0 && ed.insStart <= ed.buf.point && ed.buf.point <= ed.buf.text.length then ed.buf.text.substring(ed.insStart, ed.buf.point) else ""
    val back = if b.point > Text.lineStart(b.text, b.point) then b.point - 1 else b.point
    e0.copy(vs = VState.Normal, recording = None, lastChange = if ed.replaying then ed.lastChange else rec.getOrElse(ed.lastChange),
      lastInsert = if typed.nonEmpty then typed else ed.lastInsert, blockInsert = None, replaced = Nil)
      .withBuf(x => x.copy(point = back, goal = None, marks = x.marks + ('^' -> b.point)))

  /** Copy what was typed on the first line of a visual block to the block's other lines. */
  private def finishBlockInsert(ed: Ed): Ed =
    ed.blockInsert match
      case None => ed
      case Some((l1, l2, col, lenBefore, append)) =>
        val t = ed.buf.text
        val ls = Text.lines(t)
        if l1 >= ls.length || l2 <= l1 then ed
        else
          val add = ls(l1).length - lenBefore
          val c = if col < 0 then lenBefore else col
          if add <= 0 || c + add > ls(l1).length then ed
          else
            val s = ls(l1).substring(c, c + add)
            val nl = (l1 + 1 to math.min(l2, ls.length - 1)).foldLeft(ls) { (acc, i) =>
              val l = acc(i)
              if col < 0 then acc.updated(i, l + s)
              else if l.length < c then (if append then acc.updated(i, l.padTo(c, ' ') + s) else acc)
              else acc.updated(i, l.substring(0, c) + s + l.substring(c))
            }
            val nt = nl.mkString("\n")
            edit(ed, _ => (nt, Text.lineOffset(nt, l1) + c + add), snapshot = false)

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
        case MiniKind.MX           => commands.keys.toList.sorted ++ ed.named.keys.toList.sorted
        case MiniKind.Prompt("describe-function" | "where-is") => commands.keys.toList.sorted
        case MiniKind.Prompt("insert-note") => ed.catalog.notes.map(noteName)
        case MiniKind.Prompt("goto-symbol") => m.data
        case MiniKind.Prompt("repo-read") => ed.catalog.repoFiles
        case MiniKind.Prompt("insert-kmacro") => "last-kbd-macro" :: ed.named.keys.toList.sorted
        case MiniKind.Prompt("kill-ring") => ed.ring.toList.zipWithIndex.map((k, i) => s"${i + 1}: ${k.text.replace("\n", "^J").take(70)}")
        case _                     => Nil
      all.filter(matches(_, m.input)).take(200)

  private def closeMini(ed: Ed): Ed = ed.copy(mini = None)

  private def histKey(k: MiniKind): String = k match
    case MiniKind.Ex => "ex"
    case MiniKind.MX => "mx"
    case MiniKind.SwitchBuffer => "buffer"
    case MiniKind.FindNote | MiniKind.RenameNote => "note"
    case MiniKind.Search(_) | MiniKind.ISearch(_, _, _) => "search"
    case MiniKind.Prompt(id) => id.replace("replace-", "query-")

  private def pushHist(ed: Ed, m: Mini): Ed =
    if m.input.trim.isEmpty then ed
    else
      val key = histKey(m.kind)
      val h = ed.history.getOrElse(key, Vector.empty)
      ed.copy(history = ed.history + (key -> (m.input +: h.filterNot(_ == m.input)).take(100)))

  private def isearchKind(m: Mini): Option[MiniKind.ISearch] = m.kind match
    case i: MiniKind.ISearch => Some(i)
    case _ => None

  private def miniKey(ed: Ed, k: String): Ed =
    val m = ed.mini.get
    def upd(input: String, hist: Int = -1) =
      val e = ed.copy(mini = Some(m.copy(input = input, sel = 0, hist = hist)))
      m.kind match
        case MiniKind.ISearch(fwd, origin, regex) => isearchTo(e, input, origin, fwd, regex)
        case MiniKind.Search(_)                   => e.copy(search = Some((input, true)), highlight = true)
        case _                                    => e
    val cands = candidates(ed)
    def history(back: Boolean): Ed =
      val h = ed.history.getOrElse(histKey(m.kind), Vector.empty)
      val ni = if back then m.hist + 1 else m.hist - 1
      if ni >= h.length then ed.msg("Beginning of history; no preceding item")
      else if ni < -1 then ed.msg("End of history; no default available")
      else upd(if ni == -1 then "" else h(ni), ni)
    val isearch = isearchKind(m)
    k match
      case "ESC" | "C-g" | "C-[" =>
        isearch match
          case Some(i) if k == "C-g" && m.input.nonEmpty && m.input != m.ok => upd(m.ok)
          case Some(i) => closeMini(ed).withBuf(_.copy(point = i.origin))
          case None    => closeMini(ed).copy(exMode = if m.kind == MiniKind.Ex then false else ed.exMode).msg("Quit")
      case "DEL" =>
        if m.input.isEmpty && (m.kind == MiniKind.Ex || m.kind.isInstanceOf[MiniKind.Search]) then closeMini(ed).copy(exMode = false)
        else upd(m.input.dropRight(1))
      case "C-w" if isearch.isDefined =>
        val t = ed.buf.text
        val from = math.min(t.length, ed.buf.point + (if isearch.get.forward then m.input.length else 0))
        val word = t.substring(from, Text.forwardWord(t, from))
        upd(m.input + word)
      case "C-y" if isearch.isDefined => upd(m.input + ed.kill.text.takeWhile(_ != '\n'))
      case "C-w" | "M-DEL" =>
        val trimmed = m.input.reverse.dropWhile(_ == ' ').dropWhile(_ != ' ').reverse
        upd(trimmed)
      case "C-u" => upd("")
      case "M-p" | "M-r" => history(true)
      case "M-n" | "M-s" => history(false)
      case "<up>" if cands.isEmpty => history(true)
      case "<down>" if cands.isEmpty => history(false)
      case "C-n" | "<down>" | "C-j" => ed.copy(mini = Some(m.copy(sel = math.min(math.max(0, cands.length - 1), m.sel + 1))))
      case "C-p" | "<up>" | "C-k" => ed.copy(mini = Some(m.copy(sel = math.max(0, m.sel - 1))))
      case "TAB" => cands.lift(m.sel).fold(ed)(c => ed.copy(mini = Some(m.copy(input = c, sel = 0))))
      case "C-s" | "C-r" | "C-M-s" | "C-M-r" if isearch.isDefined =>
        val i = isearch.get
        val fwd = k == "C-s" || k == "C-M-s"
        if m.input.isEmpty then
          ed.history.get("search").flatMap(_.headOption).fold(ed.msg("No previous search"))(s => upd(s).pipe(e => e.copy(mini = e.mini.map(_.copy(kind = i.copy(forward = fwd))))))
        else
          val from = if fwd then ed.buf.point + 1 else ed.buf.point - 1
          Search.next(ed.buf.text, m.input, from, fwd, literal = !i.regex) match
            case Some((a, _)) => moveTo(ed.copy(mini = Some(m.copy(kind = i.copy(forward = fwd), ok = m.input))), a)
            case None => ed.copy(mini = Some(m.copy(kind = i.copy(forward = fwd)))).msg(s"Failing ${if fwd then "" else "backward "}I-search: ${m.input}")
      case "C-s" | "C-r" => ed
      case "RET" => miniReturn(ed, m, cands)
      case _ =>
        printable(k) match
          case Some(c) => upd(m.input + c)
          case None if isearch.isDefined =>
            // any other key ends the search where it is, then does its usual job
            press(endISearch(closeMini(ed), m, isearch.get), k)
          case None => ed

  private def endISearch(e: Ed, m: Mini, i: MiniKind.ISearch): Ed =
    val e1 = if m.input.nonEmpty then pushHist(e, m).copy(search = Some((if i.regex then m.input else java.util.regex.Pattern.quote(m.input), i.forward)), highlight = true) else e
    val e2 = if e1.buf.point != i.origin then
      val j = pushJump(e1.withBuf(_.copy(point = i.origin)))
      j.withBuf(x => x.copy(point = e1.buf.point, markRing = (i.origin :: x.markRing).take(16)))
    else e1
    e2.withBuf(b => b.copy(mark = if e.emacsKeys then b.mark else None))

  private def openTarget(e: Ed, target: Int, name: String): Ed =
    target match
      case 1 => Windows.inOther(e, select = true)(openByName(_, name))
      case 2 => Windows.inOther(e, select = false)(openByName(_, name))
      case 3 =>
        val old = e.buf.name
        val e2 = openByName(e, name)
        if e2.buf.name == old then e2 else findBuffer(e2, old).fold(e2)(i => killAt(e2, i).msg(s"Opened $name instead of $old"))
      case 4 => Windows.inOther(e, select = true)(x => openByName(x, name).withBuf(_.copy(readOnly = true)))
      case 5 => openByName(e, name).withBuf(_.copy(readOnly = true))
      case _ => openByName(e, name)

  private def miniReturn(ed: Ed, m: Mini, cands: List[String]): Ed =
    val chosen = cands.lift(m.sel)
    val e = pushHist(closeMini(ed), m)
    m.kind match
      case MiniKind.SwitchBuffer => openTarget(e, m.target, chosen.filter(_ => m.input.isEmpty || cands.nonEmpty).getOrElse(m.input))
      case MiniKind.FindNote =>
        if m.prompt.startsWith("New") || cands.isEmpty then
          if m.input.trim.isEmpty then e.msg("No name given") else openTarget(e, m.target, if cands.contains(m.input) then m.input else fileName(m.input.trim.stripSuffix(".org")))
        else openTarget(e, m.target, chosen.getOrElse(m.input))
      case MiniKind.RenameNote => renameNote(e, m.input)
      case MiniKind.MX =>
        val name = chosen.orElse(Some(m.input.trim)).getOrElse("")
        if commands.contains(name) then run(e.copy(lastComplex = Some((name, ""))), name)
        else e.named.get(name).fold(e.msg(s"[No match] ${m.input}"))(ks => Emacs.execute(e, ks, math.max(1, e.argN)))
      case MiniKind.Ex =>
        val r = Ex.run(if m.input.trim.nonEmpty then e.copy(lastEx = m.input) else e, m.input)
        if r.exMode && r.mini.isEmpty && !r.effects.contains(Effect.Close) then openMini(r, MiniKind.Ex, ":") else r
      case MiniKind.Search(fwd) =>
        if m.input.isEmpty then
          e.search.fold(e.msg("No previous search")) { (s, _) =>
            val e2 = e.copy(search = Some((s, fwd)), highlight = true)
            Search.next(e2.buf.text, s, e2.buf.point, fwd).fold(e2.msg(s"Pattern not found: $s"))(r => moveTo(pushJump(e2), r._1))
          }
        else
          val e2 = e.copy(search = Some((m.input, fwd)), highlight = true)
          Search.next(e2.buf.text, m.input, e2.buf.point, fwd).fold(e2.msg(s"Pattern not found: ${m.input}"))(r => moveTo(pushJump(e2), r._1))
      case i: MiniKind.ISearch => endISearch(e, m, i)
      case MiniKind.Prompt(id) => promptDone(e, id, m.input, chosen, m.data)

  /** RET in a [[MiniKind.Prompt]]. */
  private def promptDone(e: Ed, id: String, input: String, chosen: Option[String], data: List[String]): Ed =
    val in = input
    id match
      case "query-from" | "replace-from" =>
        if in.isEmpty then e.msg("No string to replace")
        else
          val regex = data.headOption.contains("1")
          val to = if id == "query-from" then "query-to" else "replace-to"
          prompt(to, s"${if id == "query-from" then "Query replace" else "Replace"}${if regex then " regexp" else ""} $in with: ", List(in, if regex then "1" else "0"))(e)
      case "query-to" => Emacs.startQuery(e, data.head, in, regex = data(1) == "1")
      case "replace-to" =>
        val e2 = Emacs.startQuery(e, data.head, in, regex = data(1) == "1")
        if e2.qr.isDefined then Emacs.queryKey(e2, "!") else e2
      case "shell" => if in.trim.isEmpty then e else Emacs.runShell(e, in, if data.contains("insert") then "insert" else "show", 0, 0)
      case "shell-region" =>
        if in.trim.isEmpty then e else Emacs.runShell(e, in, data.head, data(1).toInt, data(2).toInt)
      case "eval" =>
        Calc.run(in) match
          case Left(err) => e.msg(s"Error: $err")
          case Right(r) => if data.contains("insert") then insert(e, r) else e.msg(r)
      case "abbrev" => Emacs.defineAbbrev(e, in, data.head)
      case "abbrev-inverse" =>
        val e2 = Emacs.defineAbbrev(e, data.head, in)
        Emacs.expandAbbrev(e2).getOrElse(e2)
      case "apropos" =>
        val hits = commands.toList.filter((n, c) => matches(n, in) || matches(c.doc, in)).sortBy(_._1)
        if hits.isEmpty then e.msg(s"No command matches \"$in\"")
        else
          val rows = hits.map { (n, c) =>
            val ks = Bindings.keysFor(n)
            s"- ${n}${if ks.isEmpty then "" else s"  (${ks.take(3).mkString(", ")})"}\n  ${c.doc}"
          }
          Emacs.showList(e, "*Apropos*", (s"#+TITLE: Commands matching \"$in\"\n# M-x NAME runs one. q closes." :: rows).mkString("\n"))
      case "describe-function" =>
        val name = chosen.getOrElse(in.trim)
        commands.get(name).fold(e.msg(s"No command $name")) { c =>
          val ks = Bindings.keysFor(name)
          e.msg(s"$name: ${c.doc}${if ks.isEmpty then " (M-x only)" else s"  —  ${ks.mkString(", ")}"}")
        }
      case "where-is" =>
        val name = chosen.getOrElse(in.trim)
        if !commands.contains(name) then e.msg(s"No command $name")
        else
          val ks = Bindings.keysFor(name)
          e.msg(if ks.isEmpty then s"$name is not on any key (M-x $name)" else s"$name is on ${ks.mkString(", ")}")
      case "insert-note" => Emacs.insertNote(e, chosen.getOrElse(in))
      case "goto-symbol" => chosen.fold(e.msg(s"No symbol matches $in"))(Coding.gotoSymbol(e, _))
      case "repo-read"   =>
        val path = chosen.filter(_ => !e.catalog.repoFiles.contains(in.trim)).getOrElse(in.trim)
        if path.isEmpty then e.msg("No path given") else Coding.read(e, path, data.headOption.contains("!"))
      case "kmacro-name" =>
        val n = in.trim
        if n.isEmpty || n.exists(_.isWhitespace) then e.msg("A macro name is one word")
        else if commands.contains(n) then e.msg(s"$n is already a command")
        else e.copy(named = e.named + (n -> e.lastKbd)).msg(s"M-x $n now runs the macro")
      case "insert-kmacro" => Emacs.insertMacro(e, chosen.getOrElse(in).trim)
      case "rect-string" => Emacs.stringRectangle(e, in)
      case "kill-ring" =>
        chosen.flatMap(_.takeWhile(_ != ':').toIntOption).flatMap(i => e.ring.lift(i - 1)).fold(e.msg("Kill ring is empty")) { k =>
          val at = e.buf.point
          insert(e, k.text).withBuf(_.copy(point = at + k.text.length))
        }
      case "goto-line" => in.trim.toIntOption.fold(e.msg("Not a line number"))(gotoLine(e, _))
      case other => e.msg(s"Unknown prompt $other")

  private def isearchTo(ed: Ed, input: String, origin: Int, fwd: Boolean, regex: Boolean): Ed =
    if input.isEmpty then ed.withBuf(_.copy(point = origin))
    else
      Search.next(ed.buf.text, input, if fwd then origin - 1 else origin + 1, fwd, literal = !regex) match
        case Some((a, _)) =>
          moveTo(ed.copy(search = Some((if regex then input else java.util.regex.Pattern.quote(input), fwd)), highlight = true,
            mini = ed.mini.map(_.copy(ok = input))), a)
        case None => ed.msg(s"Failing ${if regex then "regexp " else ""}I-search: $input")
