package flashcards.core.ed

/**
 * Documentation tables for every key: the `*help*` buffer, `F1 k` (describe-key), `F1 a`
 * (apropos) and `F1 w` (where-is) are built from these, and single Emacs keys listed here can be
 * run by name with `M-x`.
 */
object Bindings:
  final case class B(cat: String, keys: String, cmd: String, doc: String)

  /** Emacs keys (Emacs state, and typing in Vim's insert state). Prefix keys come from [[Keys.global]]. */
  val emacs: List[B] = List(
    // motion
    B("Motion", "C-f", "forward-char", "Forward a character"),
    B("Motion", "C-b", "backward-char", "Back a character"),
    B("Motion", "C-n", "next-line", "Down a line (browsers keep Ctrl+N: use the down arrow there)"),
    B("Motion", "C-p", "previous-line", "Up a line"),
    B("Motion", "M-f", "forward-word", "Forward a word"),
    B("Motion", "M-b", "backward-word", "Back a word"),
    B("Motion", "C-a", "move-beginning-of-line", "First non-blank, then column 0"),
    B("Motion", "C-e", "move-end-of-line", "End of the line"),
    B("Motion", "M-a", "backward-sentence", "Back to the start of the sentence"),
    B("Motion", "M-e", "forward-sentence", "Forward to the end of the sentence"),
    B("Motion", "M-{", "backward-paragraph", "Back a paragraph"),
    B("Motion", "M-}", "forward-paragraph", "Forward a paragraph"),
    B("Motion", "C-M-b", "backward-sexp", "Back over a balanced expression: (…), […], \"…\" or a word"),
    B("Motion", "C-M-f", "forward-sexp", "Forward over a balanced expression"),
    B("Motion", "C-M-a", "beginning-of-defun", "Previous Org heading (a note's \"function\")"),
    B("Motion", "C-M-e", "end-of-defun", "End of this heading's subtree"),
    B("Motion", "M-<", "beginning-of-buffer", "Start of the buffer"),
    B("Motion", "M->", "end-of-buffer", "End of the buffer"),
    B("Motion", "C-v", "clipboard-yank", "Paste from the system clipboard, as in other apps (a screen down: PageDown; back up: M-v)"),
    B("Motion", "M-v", "scroll-down-command", "Up a screen"),
    B("Motion", "C-l", "recenter-top-bottom", "Put the cursor line at the centre, then top, then bottom"),
    // killing
    B("Killing and deleting", "C-d", "delete-char", "Delete the next character"),
    B("Killing and deleting", "DEL C-h", "delete-backward-char", "Delete the previous character (help is on F1)"),
    B("Killing and deleting", "M-d", "kill-word", "Kill to the end of the word"),
    B("Killing and deleting", "M-DEL", "backward-kill-word", "Kill back to the start of the word"),
    B("Killing and deleting", "C-k", "kill-line", "Kill to the end of the line; C-u 3 C-k three lines, M-0 C-k back to the line start"),
    B("Killing and deleting", "M-k", "kill-sentence", "Kill to the end of the sentence"),
    B("Killing and deleting", "C-M-k", "kill-sexp", "Kill the next balanced expression (M-- C-M-k the previous one)"),
    B("Killing and deleting", "C-w", "kill-region", "Kill the region, or the previous word (browsers keep Ctrl+W: M-x kill-region)"),
    B("Killing and deleting", "M-w", "kill-ring-save", "Copy the region, or the whole line"),
    B("Killing and deleting", "M-z", "zap-to-char", "Kill through the next occurrence of a character"),
    B("Killing and deleting", "C-y", "yank", "Paste the newest kill, or text copied in another app (C-u 2 C-y the one before)"),
    B("Killing and deleting", "M-y", "yank-pop", "Right after C-y: swap it for the next older kill"),
    B("Killing and deleting", "C-/", "undo", "Undo (also C-_ and C-x u)"),
    B("Killing and deleting", "C-?", "undo-redo", "Redo"),
    // marking
    B("Marking", "C-SPC", "set-mark-command", "Set the mark (also C-@); C-u C-SPC jumps back to the previous mark"),
    B("Marking", "M-@", "mark-word", "Mark to the end of the word (again to extend)"),
    B("Marking", "M-h", "mark-paragraph", "Mark the paragraph"),
    B("Marking", "C-M-@", "mark-sexp", "Mark the next balanced expression (also C-M-SPC)"),
    B("Marking", "C-M-h", "mark-defun", "Mark this heading's subtree"),
    // search
    B("Incremental search", "C-s", "isearch-forward", "Search forward as you type; again for the next match"),
    B("Incremental search", "C-r", "isearch-backward", "Search backward as you type"),
    B("Incremental search", "C-M-s", "isearch-forward-regexp", "Regular-expression search forward"),
    B("Incremental search", "C-M-r", "isearch-backward-regexp", "Regular-expression search backward"),
    B("Query replace", "M-%", "query-replace", "Replace one match at a time: SPC yes, DEL no, ! all, ^ back, , replace and stay, . replace and stop, RET quit"),
    B("Query replace", "C-M-%", "query-replace-regexp", "The same with a regular expression (\\1 and \\& in the replacement)"),
    // transposing and case
    B("Transposing", "C-t", "transpose-chars", "Swap the two characters around point"),
    B("Transposing", "M-t", "transpose-words", "Swap the words around point"),
    B("Transposing", "C-M-t", "transpose-sexps", "Swap the balanced expressions around point"),
    B("Case change", "M-u", "upcase-word", "Uppercase the word"),
    B("Case change", "M-l", "downcase-word", "Lowercase the word"),
    B("Case change", "M-c", "capitalize-word", "Capitalise the word"),
    // formatting
    B("Formatting", "TAB", "org-cycle", "Fold a heading, next table cell, or indent; in code, indent the line (Python: again to cycle levels)"),
    B("Formatting", "C-o", "open-line", "Open a line after point"),
    B("Formatting", "C-S-o", "open-line-above", "Open a line above, keeping the indentation"),
    B("Formatting", "C-M-o", "split-line", "Move the rest of the line straight down"),
    B("Formatting", "C-M-\\", "indent-region", "Reindent the region to match the lines around it"),
    B("Formatting", "M-^", "delete-indentation", "Join this line to the previous one"),
    B("Formatting", "M-\\", "delete-horizontal-space", "Delete the spaces around point"),
    B("Formatting", "M-SPC", "just-one-space", "Leave exactly one space (with Vim keys on, M-SPC is the leader)"),
    B("Formatting", "M-q", "fill-paragraph", "Refill the paragraph to the fill column (C-x f sets it)"),
    B("Formatting", "M-p", "move-line-up", "Move the line up"),
    B("Formatting", "M-n", "move-line-down", "Move the line down"),
    B("Formatting", "C-,", "duplicate-line", "Duplicate the line"),
    B("Formatting", "C-q", "quoted-insert", "Insert the next key literally: C-q TAB a tab, C-q C-l a page break"),
    // abbrevs, macros, shell, calc, links
    B("Abbrevs", "M-/", "dabbrev-expand", "Complete the word from other words in your buffers; repeat for the next"),
    B("Shell", "M-!", "shell-command", "Run a built-in command (C-u M-! inserts its output)"),
    B("Shell", "M-|", "shell-command-on-region", "Pipe the region through a command (C-u M-| replaces the region)"),
    B("Calculator", "M-:", "eval-expression", "Evaluate arithmetic: 2^10/3, sqrt(2), max(3,7)"),
    B("Calculator", "C-M-x", "eval-defun", "Evaluate the current line"),
    B("Links", "M-.", "xref-find-definitions", "Follow the link at point, or jump to a heading that mentions the word; in code, the definition of the name"),
    // coding mode
    B("Code", "M-;", "comment-dwim", "Comment or uncomment the region's lines, or this line (# in Python and Org, // in Java and C++)"),
    B("Links", "M-,", "xref-go-back", "Back to where M-. started"),
    B("Multiple windows", "C-M-v", "scroll-other-window", "Scroll the other window down (C-M-S-v up)"),
    // org
    B("Org", "RET", "newline", "New line (runs the line in *shell*, opens the entry in a list)"),
    B("Org", "<backtab>", "org-shifttab", "Fold everything: overview, contents, show all"),
    B("Org", "M-RET", "org-insert-heading", "New item or heading of the same level"),
    B("Org", "C-RET", "org-insert-heading-respect-content", "New heading after this subtree"),
    B("Org", "M-<left>", "org-do-promote", "Promote the heading (M-<right> demotes)"),
    B("Org", "M-S-<left>", "org-promote-subtree", "Promote the subtree (M-S-<right> demotes)"),
    B("Org", "M-<up>", "org-move-subtree-up", "Move the subtree up (M-<down> down)"),
    B("Org", "S-<right>", "org-todo", "Cycle TODO / DONE (S-<left> backwards)"),
    B("Org", "S-<up>", "org-priority-up", "Raise priority (S-<down> lowers)"),
    // misc
    B("Error recovery", "C-g", "keyboard-quit", "Cancel the pending key, prompt or region"),
    B("Error recovery", "ESC", "ESC-prefix", "ESC then a key is the same as Alt+key: ESC f is M-f, ESC C-f is C-M-f"),
    B("Leaving", "C-z", "suspend-frame", "Hide the editor (with Vim keys on, C-z toggles Emacs keys in this buffer)"),
    B("Prefix argument", "C-u", "universal-argument", "Prefix argument: ×4 each time, or C-u then digits; also M-0…M-9 and M--")
  )

  /** Keys bound under the prefix map, documented by command name. */
  val prefixCats: List[(String, List[String])] = List(
    "Files" -> List("C-x C-f", "C-x C-s", "C-x s", "C-x i", "C-x C-v", "C-x C-w", "C-x C-q", "C-x d"),
    "Buffers" -> List("C-x b", "C-x C-b", "C-x k", "C-x <left>", "C-x <right>", "C-c b"),
    "Multiple windows" -> List("C-x 2", "C-x 3", "C-x 0", "C-x 1", "C-x o", "C-x ^", "C-x {", "C-x }", "C-x +", "C-x 4 b", "C-x 4 f", "C-x 4 C-o", "C-x 4 r", "C-x 4 0", "C-x 4 d", "C-x 4 .", "C-x 5 2", "C-x 5 0", "C-x 5 o"),
    "Motion" -> List("C-x [", "C-x ]", "C-x <", "C-x >"),
    "Killing and deleting" -> List("C-x DEL", "C-x u"),
    "Marking" -> List("C-x h", "C-x C-x", "C-x C-p"),
    "Transposing" -> List("C-x C-t"),
    "Case change" -> List("C-x C-u", "C-x C-l"),
    "Formatting" -> List("C-x C-o", "C-x TAB", "C-x f", "C-x ."),
    "Rectangles" -> List("C-x r r", "C-x r k", "C-x r y", "C-x r o", "C-x r c", "C-x r t", "C-x r d", "C-x r M-w", "C-x r N"),
    "Registers" -> List("C-x r s", "C-x r i", "C-x r SPC", "C-x r j"),
    "Abbrevs" -> List("C-x a g", "C-x a l", "C-x a i g", "C-x a i l", "C-x a e"),
    "Keyboard macros" -> List("C-x (", "C-x )", "C-x e", "<f3>", "<f4>"),
    "Calculator" -> List("C-x C-e"),
    "Minibuffer" -> List("C-x ESC ESC", "M-x"),
    "Help" -> List("<f1> k", "<f1> f", "<f1> a", "<f1> w", "<f1> b", "<f1> m", "<f1> t", "<f1> ?"),
    "Leaving" -> List("C-x C-c"),
    "Org" -> List("C-c C-c", "C-c C-t", "C-c C-o", "C-c .", "C-c T", "C-c v")
  )

  /** Extended commands without a key, worth knowing about. */
  val unbound: List[(String, String)] = List(
    "revert-buffer"            -> "Throw away unsaved changes (Vim :e!)",
    "recover-session"          -> "Notes save themselves every 1.5 s, so there is nothing to recover",
    "abbrev-mode"              -> "Expand abbrevs as you type (on once you define one)",
    "list-abbrevs"             -> "Show the abbrev table",
    "kill-all-abbrevs"         -> "Forget every abbrev",
    "name-last-kbd-macro"      -> "Name the last keyboard macro; then M-x NAME runs it",
    "insert-kbd-macro"         -> "Insert a macro's definition as text",
    "eval-region"              -> "Evaluate each line of the region as arithmetic",
    "shell"                    -> "Open *shell*, a buffer for the built-in commands",
    "yank-from-kill-ring"      -> "Choose any older kill to paste",
    "view-registers"           -> "Show every register",
    "evil-show-marks"          -> "Show the marks",
    "evil-show-jumps"          -> "Show the jump list",
    "delete-rectangle"         -> "Delete a rectangle without saving it",
    "rectangle-number-lines"   -> "Number the lines of a rectangle"
  )

  /** Vim normal-state keys. */
  val vimNormal: List[B] = List(
    B("Motion", "h j k l", "evil-backward-char …", "Left, down, up, right (also the arrows, C-h, C-j, C-n, C-p)"),
    B("Motion", "w W", "evil-forward-word-begin", "Next word / WORD (WORD = anything between spaces)"),
    B("Motion", "b B", "evil-backward-word-begin", "Previous word / WORD"),
    B("Motion", "e E", "evil-forward-word-end", "End of word / WORD"),
    B("Motion", "ge gE", "evil-backward-word-end", "End of the previous word / WORD"),
    B("Motion", "0 ^ $", "evil-beginning-of-line …", "Line start, first non-blank, line end"),
    B("Motion", "g_", "evil-last-non-blank", "Last non-blank of the line"),
    B("Motion", "+ - _", "evil-next-line-first-non-blank", "First non-blank of the next / previous / current line (also C-m)"),
    B("Motion", "|", "evil-goto-column", "Column N (3| is column 3)"),
    B("Motion", "gg G", "evil-goto-first-line", "First / last line, or line N (5G)"),
    B("Motion", "go", "evil-goto-char", "Character N of the buffer"),
    B("Motion", "( )", "evil-backward-sentence-begin", "Previous / next sentence"),
    B("Motion", "{ }", "evil-backward-paragraph", "Previous / next paragraph"),
    B("Motion", "[[ ]]", "evil-backward-section-begin", "Previous / next Org heading ([] and ][ end of section)"),
    B("Motion", "[( ])", "evil-previous-open-paren", "Unmatched ( before / ) after; [{ ]} for braces"),
    B("Motion", "%", "evil-jump-item", "Matching bracket"),
    B("Motion", "H M L", "evil-window-top …", "Top, middle, bottom line of the window"),
    B("Motion", "gm gM", "evil-middle-of-visual-line", "Middle of the line"),
    B("Motion", "f F t T", "evil-find-char …", "To / till a character on the line; ; repeats, , reverses"),
    B("Motion", "C-d C-u", "evil-scroll-down", "Half a screen down / up"),
    B("Motion", "C-f C-b", "evil-scroll-page-down", "A screen down / up"),
    B("Motion", "C-e C-y", "evil-scroll-line-down", "Scroll the window a line without moving the cursor"),
    B("Search", "/ ?", "evil-search-forward", "Search forward / backward (smartcase, Vim regexps)"),
    B("Search", "n N", "evil-search-next", "Next / previous match"),
    B("Search", "* #", "evil-search-word-forward", "Search for the word under the cursor (g* g# without word boundaries)"),
    B("Search", "gd gD", "evil-goto-definition", "First use of the word in this subtree / buffer"),
    B("Search", "K", "lookup", "Find every line in your notes that mentions the word"),
    B("Marks and jumps", "m{a-z}", "evil-set-marker", "Set a mark (A-Z work across buffers)"),
    B("Marks and jumps", "`{a-z}", "evil-goto-mark", "Jump to a mark (`` back to where you jumped from, `. last change, `^ last insert, `[ `] last change's ends, `< `> last selection)"),
    B("Marks and jumps", "'{a-z}", "evil-goto-mark-line", "Jump to a mark's line"),
    B("Marks and jumps", "C-o C-i", "evil-jump-backward", "Back / forward through the jump list"),
    B("Marks and jumps", "g; g,", "goto-last-change", "Back / forward through the change list"),
    B("Marks and jumps", "C-] C-t", "evil-jump-to-tag", "Follow the link at point / come back"),
    B("Marks and jumps", "C-^", "evil-switch-to-windows-last-buffer", "The alternate (previous) buffer (also C-6)"),
    B("Operators", "d c y", "evil-delete …", "Delete, change, yank, followed by a motion or text object (dw, c$, yip); doubled for lines (dd)"),
    B("Operators", "> < =", "evil-shift-right …", "Indent, outdent (headings: demote, promote), reindent"),
    B("Operators", "g~ gu gU g?", "evil-invert-case …", "Toggle case, lowercase, uppercase, ROT13"),
    B("Operators", "gq gw", "evil-fill-and-move", "Refill to the text width (gw keeps the cursor)"),
    B("Operators", "!", "evil-shell-command", "Filter lines through a built-in command: !ip then sort"),
    B("Text objects", "iw aw iW aW", "evil-inner-word", "A word / WORD (a… includes the space)"),
    B("Text objects", "is as ip ap", "evil-inner-sentence", "A sentence, a paragraph"),
    B("Text objects", "i\" i' i` i( i[ i{ i<", "evil-inner-double-quote …", "Inside quotes or brackets (a… includes them; ib = i(, iB = i{)"),
    B("Editing", "i a I A", "evil-insert …", "Insert before, after, at first non-blank, at line end"),
    B("Editing", "o O", "evil-open-below", "Open a line below / above"),
    B("Editing", "gi gI", "evil-insert-resume", "Insert where you last stopped / at column 0"),
    B("Editing", "x X", "evil-delete-char", "Delete the character under / before the cursor"),
    B("Editing", "s S", "evil-substitute", "Change a character / the line"),
    B("Editing", "D C Y", "evil-delete-line", "Delete, change, yank to the line end"),
    B("Editing", "r R", "evil-replace", "Replace one character / replace mode (DEL restores)"),
    B("Editing", "J gJ", "evil-join", "Join lines (gJ without a space)"),
    B("Editing", "~", "evil-invert-char", "Toggle the case of the character"),
    B("Editing", "p P gp gP", "evil-paste-after", "Paste after / before (g… leaves the cursor after the text); text copied in another app comes first"),
    B("Editing", "C-v", "clipboard-yank", "Paste from the system clipboard, like p (visual block: C-q)"),
    B("Editing", "\"{reg}", "evil-use-register", "Use a register for the next delete, yank or paste: \"ayy, \"Ayy appends, \"ap, \"_d deletes for good, \"+y the clipboard"),
    B("Editing", "u C-r U", "evil-undo", "Undo, redo, undo every change on the line"),
    B("Editing", ".", "evil-repeat", "Repeat the last change"),
    B("Editing", "& g&", "evil-ex-repeat-substitute", "Repeat the last :s on this line / every line"),
    B("Editing", "C-a g= g-", "evil-numbers/inc-at-pt", "Add 1 to the number at or after the cursor (g- subtracts; C-x is Emacs's prefix)"),
    B("Editing", "gcc", "evilnc-comment-or-uncomment-lines", "Comment or uncomment the line"),
    B("Code", "gc", "evilnc-comment-operator", "Comment or uncomment over a motion: gcap paragraph, gcj two lines, gcG to the end"),
    B("Code", "gd", "+lookup/definition", "In code: the definition of the name under the cursor (elsewhere: its first use)"),
    B("Code", "]e", "next-error", "Next problem (brackets, strings, Python indentation)"),
    B("Code", "[e", "previous-error", "Previous problem"),
    B("Code", "==", "evil-indent-line", "Reindent the line (= with a motion: gg=G reindents the file)"),
    B("Code", "TAB", "evil-jump-item", "In code: jump to the matching bracket (in Org: fold the heading)"),
    B("Editing", "[SPC ]SPC", "+evil/insert-newline-above", "Add blank lines above / below"),
    B("Visual", "v V C-q", "evil-visual-char", "Select characters, lines, a block (Ctrl+V pastes instead); gv reselects"),
    B("Macros", "q{a-z}", "evil-record-macro", "Record a macro into a register; q stops"),
    B("Macros", "@{a-z} @@", "evil-execute-macro", "Run a macro (3@a three times); @@ repeats, @: repeats the last ex command"),
    B("Folding", "TAB S-TAB", "org-cycle", "Fold a heading / everything"),
    B("Folding", "za zA", "evil-toggle-fold", "Toggle a fold / recursively"),
    B("Folding", "zc zC zo zO", "evil-close-fold", "Close / open (C, O: the whole subtree)"),
    B("Folding", "zR zM zr zm", "evil-open-folds", "Open all, close all, one level more / less"),
    B("Folding", "zj zk zv zx", "evil-next-fold", "Next / previous heading, show the cursor, refold"),
    B("Scrolling", "zt zz zb", "evil-scroll-line-to-top", "Cursor line to the top, centre, bottom (z RET, z., z- also go to the first non-blank)"),
    B("Scrolling", "zh zl zs ze", "evil-scroll-column-left", "Scroll sideways when lines don't wrap"),
    B("Info", "C-g g C-g", "file-info", "Buffer name and position / word count"),
    B("Info", "ga g8", "what-cursor-position", "The character's code / its UTF-8 bytes"),
    B("Info", "C-l", "redraw", "Redraw and clear the message"),
    B("Buffers and windows", "C-w", "evil-window-map", "Window commands (C-w s, C-w v, C-w w…)"),
    B("Buffers and windows", "]b [b gt gT", "next-buffer", "Next / previous buffer"),
    B("Buffers and windows", "gf gx", "find-file-at-point", "Open the note named under the cursor / follow a link"),
    B("Buffers and windows", "ZZ ZQ", "evil-save-modified-and-close", "Save and close the window (or the editor) / close without saving"),
    B("Buffers and windows", "Q gQ", "evil-ex-mode", "Ex mode: run : commands until :vi"),
    B("Org", "RET", "+org/dwim-at-point", "Tick a checkbox, follow a link, cycle TODO"),
    B("Org", "M-RET C-RET", "org-insert-heading", "New item or heading / after the subtree"),
    B("Org", "M-h M-l M-H M-L", "org-metaleft …", "Promote / demote heading or subtree"),
    B("Org", "M-k M-j", "org-metaup", "Move the subtree up / down"),
    B("Org", "S-arrows", "org-shiftright …", "TODO state and priority")
  )

  val vimVisual: List[B] = List(
    B("Visual", "o O", "exchange-point-and-mark", "Other end of the selection (O: other corner of a block)"),
    B("Visual", "d x y c s", "evil-delete …", "Delete, yank, change the selection"),
    B("Visual", "> < = !", "evil-shift-right …", "Indent, outdent, reindent, filter through a command"),
    B("Visual", "~ u U g?", "evil-invert-case …", "Toggle case, lower, upper, ROT13"),
    B("Visual", "gq J gJ", "evil-fill-and-move", "Refill, join lines"),
    B("Visual", "r{c}", "evil-replace", "Replace every selected character with c"),
    B("Visual", "p", "evil-paste-after", "Replace the selection with the newest kill (or text copied in another app)"),
    B("Visual", "C-v", "clipboard-yank", "Replace the selection with the system clipboard"),
    B("Visual", "C-a", "evil-numbers/inc-at-pt", "Add 1 to the first number on each line (g- subtracts)"),
    B("Visual", ":", "evil-ex", "Ex command on the selected lines ('<,'>)"),
    B("Visual", "gc", "evilnc-comment-or-uncomment-lines", "Comment or uncomment the lines"),
    B("Visual block", "I A", "evil-insert", "Type on every line of the block (before / after it); ESC copies it down"),
    B("Visual block", "$", "evil-end-of-line", "Extend the block to every line's end")
  )

  val ex: List[(String, String)] = List(
    ":w :wa"                         -> "Save the note / every note (outline buffers apply to your cards)",
    ":q :wq :x ZZ"                   -> "Close the window; the last one closes the editor (saving first)",
    ":q! :qa"                        -> "Close without saving / close the editor",
    ":e NOTE :e! :new NOTE"          -> "Open or create a note (:new, :enew, :vnew too); revert",
    ":sp [NOTE] :vs [NOTE]"          -> "Split the window below / to the right",
    ":close :only :wincmd C"         -> "Close the window, close the others, run C-w C",
    ":b NAME :ls :bn :bp :bd"        -> "Buffers (:ls opens the switcher)",
    ":42 :d :3,7d :m 0 :t $ :j"      -> "Go to line 42, delete, move, copy, join lines",
    ":> :< :y :pu :k a"              -> "Indent, outdent, yank, put, mark lines",
    ":s/a/b/gci :%s :'<,'>s :& :&&"  -> "Substitute (c asks each time, i ignores case); repeat",
    ":g/re/cmd :v/re/cmd"            -> "Run d, s, m0, t$, j or normal on matching (or other) lines",
    ":normal KEYS"                   -> "Run normal-state keys on each line of the range",
    ":sort [n] [u] [i] [!]"          -> "Sort lines (numeric, unique, ignoring case, reversed)",
    ":r NOTE :r !CMD :!CMD :{range}!CMD" -> "Read a note or a command's output; run a command; filter lines",
    ":ab X Y :una X :abc"            -> "Define, remove, clear abbreviations (also C-x a g)",
    ":reg :marks :jumps :changes"    -> "Show registers, marks, the jump list, the change list",
    ":set nu wrap ro tw=72"          -> "Line numbers, wrapping, read-only, text width for gq (no… turns off)",
    ":echo 2*3+1"                    -> "Calculator",
    ":noh :f :sh :help :scratch"     -> "Clear highlight, file info, *shell*, *help*, *scratch*",
    ":rename NAME :delete :emacs"    -> "Rename or delete the note (:delete with no range; also :Delete, :rm); toggle Vim keys",
    ":make :clist :cn :cp"           -> "Code: list problems, next / previous problem",
    ":Format :Symbols"               -> "Code: reindent the file; jump to a definition",
    ":Gwrite [PATH] :Gwrite!"        -> "Commit this file to the GitHub repository in plain text (! overwrites a newer copy)",
    ":Gread [PATH] :Gread! :Gls"     -> "Open a repository file, or reload this one from it (! drops unsaved changes); list files"
  )

  // ---- lookups ------------------------------------------------------------------------------------

  private lazy val emacsMap: Map[String, B] = emacs.map(b => b.keys -> b).toMap

  /** Every key sequence bound to a command, for where-is and apropos. */
  def keysFor(cmd: String): List[String] =
    val g = Keys.global.toList.filter(_._2 == cmd).map(_._1.mkString(" "))
    val l = Keys.leader.toList.filter(_._2 == cmd).map(k => ("SPC" :: k._1).mkString(" "))
    val w = Keys.windowKeys.toList.filter(_._2 == cmd).map("C-w " + _._1)
    val e = emacs.filter(_.cmd == cmd).map(_.keys)
    (e ++ g ++ w ++ l).distinct

  def doc(cmd: String): String = Keys.commands.get(cmd).map(_.doc).orElse(unbound.find(_._1 == cmd).map(_._2)).getOrElse("")

  /** describe-key: `None` while the sequence is still a prefix. */
  def describe(ed: Ed, seq: List[String]): Option[String] =
    val keys = seq.mkString(" ")
    def named(cmd: String) = s"$keys runs $cmd${Option(doc(cmd)).filter(_.nonEmpty).fold("")(d => s": $d")}"
    def prefixOf[K](m: Iterable[List[String]]) = m.exists(k => k.length > seq.length && k.startsWith(seq))
    val vim = !ed.emacsKeys && ed.vs != VState.Insert
    val leaderSeq = seq match
      case "SPC" :: r if vim  => Some(r)
      case "M-SPC" :: r if ed.evil => Some(r)
      case "C-c" :: "SPC" :: r => Some(r)
      case _ => None
    leaderSeq match
      case Some(r) =>
        Keys.leader.get(r).map(named).orElse(if r.isEmpty || Keys.leader.keys.exists(k => k.length > r.length && k.startsWith(r)) then None else Some(s"$keys is undefined"))
      case None =>
        Keys.global.get(seq).map(named).orElse {
          seq match
            case "C-w" :: Nil if vim => None
            case "C-w" :: k :: Nil if vim => Some(Keys.windowKeys.get(k.stripPrefix("C-")).fold(s"$keys is undefined")(named))
            case _ if prefixOf(Keys.global.keys) => None
            case _ if vim =>
              val v = vimNormal.find(b => b.keys.split(" ").contains(keys) || b.keys == keys || b.keys.startsWith(keys.take(1) + "{") && seq.length == 2)
              v.map(b => s"$keys: ${b.doc}").orElse(if seq.length == 1 && vimNormal.exists(_.keys.split(" ").exists(x => x.length > 1 && x.startsWith(keys))) then None else Some(s"$keys is undefined"))
            case _ =>
              emacsMap.get(keys).map(b => named(b.cmd)).orElse(Some(if seq.length == 1 && keys.length == 1 then s"$keys runs self-insert-command" else s"$keys is undefined"))
        }
