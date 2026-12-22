package flashcards.core.ed

/**
 * The *help* buffer: an Org document (TAB folds a heading), built from the [[Bindings]] tables
 * and the key maps in [[Keys]], so it always matches what the keys do.
 */
object Help:

  private def table(rows: List[(String, String)]): String =
    val w = math.max(12, rows.map(_._1.length).maxOption.getOrElse(0))
    val head = s"| ${"Key".padTo(w, ' ')} | Does |"
    (head :: s"|${"-" * (w + 2)}+------|" :: rows.map((k, d) => s"| ${k.replace("|", "\\vert").padTo(w, ' ')} | ${d.replace("|", "\\vert")} |")).mkString("\n")

  private def cmdDoc(c: String): String = Keys.commands.get(c).map(_.doc).getOrElse(c)

  private def emacsSection: String =
    val single = Bindings.emacs.groupBy(_.cat)
    val pre = Bindings.prefixCats.toMap
    val cats = (Bindings.emacs.map(_.cat) ++ Bindings.prefixCats.map(_._1)).distinct
    cats.map { c =>
      val rows = single.getOrElse(c, Nil).map(b => (b.keys, b.doc)) ++
        pre.getOrElse(c, Nil).map(k => (k, Keys.global.get(k.split(" ").toList).map(cmdDoc).getOrElse("")))
      s"** $c\n${table(rows)}"
    }.mkString("\n")

  private def vimSection(rows: List[Bindings.B]): String =
    rows.map(_.cat).distinct.map(c => s"** $c\n${table(rows.filter(_.cat == c).map(b => (b.keys, b.doc)))}").mkString("\n")

  private def leaderSection: String =
    val rows = Keys.leader.toList.filterNot((k, _) => k.headOption.contains("w") && k.length == 2 && Keys.windowKeys.contains(k(1)))
      .sortBy(_._1.mkString(" ")).map((k, c) => (("SPC" :: k).mkString(" "), cmdDoc(c)))
    table(rows :+ ("SPC w …" -> "the C-w window keys: SPC w v, SPC w s, SPC w w…"))

  private def windowSection: String =
    val order = List("s", "v", "n", "c", "q", "o", "w", "W", "p", "t", "b", "h", "j", "k", "l", "H", "J", "K", "L", "x", "r", "R", "=", "+", "-", ">", "<", "_", "|")
    table(order.flatMap(k => Keys.windowKeys.get(k).map(c => (s"C-w $k", cmdDoc(c)))))

  lazy val text: String =
    s"""#+TITLE: Scratch editor keys
       §# Read-only. TAB folds a heading, S-TAB folds everything, q closes this window. SPC H k (F1 k with Emacs keys) says what any key does.
       §
       §* Opening and closing
       §- Ctrl+` or Alt+X anywhere in FlashVault opens the editor on the last buffer
       §- SPC x (Vim) / C-c SPC x (Emacs) jumps to *scratch*
       §- :q, ZZ and C-w q close the window; the last one saves every note and closes the editor (also SPC q, C-x C-c)
       §- Notes are stored inside your encrypted vault and synced with it
       §- Browsers keep Ctrl+W, Ctrl+N and Ctrl+T: use the arrows for C-n, M-x kill-region for C-w, ESC w for M-w if Alt is taken
       §- ESC then a key is the same as Alt and the key in Emacs keys: ESC x is M-x, ESC C-f is C-M-f
       §
       §* Vim and Emacs keys
       §Vim keys are on by default, set up so you learn the Emacs keys along the way:
       §- Normal and visual state are Vim, with a Doom-style SPC leader
       §- Insert state uses Emacs keys: C-a/C-e line start/end, C-k kill to end,
       §  C-n/C-p/C-f/C-b move, M-f/M-b words, C-y paste, C-w kill word, C-u to the line start,
       §  C-r x inserts register x, C-q inserts the next key literally
       §- Ctrl+V pastes from the system clipboard in every state (Cmd+V on a Mac); p, P and C-y also paste
       §  text copied in another app (the browser may ask once). Visual block moved to C-q
       §- C-z flips the current buffer to pure Emacs keys and back
       §- C-c v (SPC t e) turns Vim keys off and on everywhere
       §- M-SPC is the leader from insert state, C-c SPC the leader without Vim keys
       §- Help: SPC h (Vim), C-c SPC h (Emacs keys) or F1 ?; describe a key with SPC H k or F1 k
       §- C-h deletes backward (in Emacs keys and insert state) and moves left in normal state
       §- Prefix arguments (Emacs keys): C-u (×4), C-u 12, M-5, M-- (negative); C-u 3 C-f moves 3, C-u 8 - types 8 dashes
       §
       §* Windows
       §Each window shows a buffer with its own cursor; the same note in two windows stays in step.
       §- Emacs: C-x 2 below, C-x 3 right, C-x 0 close, C-x 1 only this one, C-x o next, C-x ^ / C-x } / C-x { / C-x + resize and balance
       §- C-x 4 b, C-x 4 f, C-x 4 C-o, C-x 4 r, C-x 4 0: the same in another window; C-x 5 2 / 5 0 / 5 o: frames are windows here
       §- C-M-v scrolls the other window (C-M-S-v back); click a window to select it
       §- Ex: :sp [note], :vs [note], :new, :vnew, :close, :only, :wincmd C
       §${windowSection}
       §
       §* Leader (SPC with Vim keys, M-SPC in insert, C-c SPC without Vim keys)
       §${leaderSection}
       §
       §* Vim normal state
       §${vimSection(Bindings.vimNormal)}
       §
       §* Vim visual state
       §${vimSection(Bindings.vimVisual)}
       §
       §* Ex commands
       §${table(Bindings.ex)}
       §- Ranges: % whole buffer, . this line, $$ last, 42, 'a mark a, '<,'> the selection, /pat/ next match, ?pat? previous; +N and -N offsets
       §- Patterns are Vim style: \\< \\> word ends, \\( \\) groups, \\{n,m}; lowercase searches ignore case
       §
       §* Emacs keys (Emacs state, and typing in insert state)
       §${emacsSection}
       §** Extended commands (M-x NAME)
       §${table(Bindings.unbound)}
       §** In the minibuffer
       §- TAB completes the highlighted candidate; C-n / C-p choose; space-separated words match in any order
       §- M-p / M-n walk the history (also the arrows at : and / prompts); RET accepts; C-g quits
       §- In I-search: C-s / C-r next and previous match, DEL undoes a character, C-w adds the next word, C-y the kill,
       §  C-g goes back to the last match (twice: back where you started), RET or any other key stops there
       §- Query replace: SPC or y replace, DEL or n skip, , replace and stay, ! all the rest, ^ back, . replace and quit, RET or q quit, ? help
       §
       §* Regular expressions (search, query-replace-regexp, :s)
       §- . any character; ^ and $$ line start and end; \\b a word boundary
       §- * + ? repeat 0 or more, 1 or more, 0 or 1; {2,4} a range of repeats
       §- [a-z] and [^0-9] character classes; \\s \\S whitespace or not; \\w \\W word characters or not
       §- ( ) or \\( \\) groups, \\1 in the replacement (or \\& for the whole match); a\\|b or a|b alternatives
       §
       §* Org mode
       §- TAB on a heading: folded → children → subtree; S-TAB: overview → contents → all
       §- zc zo za zA zC zO zR zM zr zm fold in Vim normal state ([[ ]] zj zk move between headings)
       §- M-RET new item or heading, C-RET new heading after the subtree
       §- M-h / M-l (M-<left> / M-<right>) promote / demote; M-H / M-L the subtree
       §- M-k / M-j (M-<up> / M-<down>) move the subtree
       §- C-c C-t or S-<right> cycle TODO → DONE; S-<up>/<down> priority [#A]
       §- C-c C-c toggles a checkbox and updates [1/3] and [33%] cookies; aligns a table
       §- RET in normal state: toggle checkbox, follow link, or cycle TODO
       §- Tables: start a line with | and press TAB to align and jump to the next cell
       §- Links: [[Other note]] opens that note; [[https://example.com][text]] opens the page (C-c C-o, gx, M-. or C-])
       §- C-c . inserts today's date as <2026-01-01 Thu>
       §- Markup: *bold* /italic/ =verbatim= ~code~ +strike+ _underline_
       §
       §* Coding mode (Python, Java, C, C++) and plain-text files
       §A note whose name ends in a file extension is a file: SPC . hello.py (C-x C-f, :e) makes one.
       §- .py Python; .java Java; .cpp .cc .h .hpp C++; .c C: colours, smart indentation, checks
       §- .txt .md .json .csv .sh and other text files: plain text (Markdown gets headings and code colours)
       §- A new code file starts from a template (a main function, or the class named after a .java file)
       §- RET indents the new line; between brackets it opens a block. o and O indent too
       §- TAB indents the line where it belongs; in Python press it again to cycle the valid levels
       §- S-TAB (M-h, M-<left>) one level out; >> << shift by the language's indent (4 spaces)
       §- Brackets and quotes come in pairs; typing the closing one steps over it; DEL deletes an empty pair
       §- In leading spaces DEL goes back one indentation step; } else: case: snap to the right column
       §- == or = with a motion reindents (gg=G the file); SPC c f or :Format also drops trailing spaces
       §- gcc, gc{motion}, visual gc, M-;, C-x C-; comment and uncomment (# or //)
       §- The bracket matching the one at the cursor is highlighted; % (TAB in Vim normal state) jumps to it
       §- [[ ]] (C-M-a C-M-e) previous and next definition; C-M-h marks one; SPC c j, SPC s i, M-g i jump by name
       §- gd, M-., SPC c d: the definition of the name under the cursor in this file
       §- Problems: unbalanced brackets, unterminated strings and comments, Python indentation errors,
       §  a public Java class in the wrong file. The mode line counts them; ]e [e, M-g n M-g p step through,
       §  SPC c x, :make, C-c ! l list them (RET jumps)
       §- The editor checks and indents but does not run or compile code
       §
       §* Repository files (plain text on GitHub)
       §Files are notes, so they are saved encrypted in your vault. To share one as an ordinary file:
       §- SPC g w, :Gwrite [path], C-x v v commit this file to the repository GitHub sync uses,
       §  as files/NAME unless you give a path; the first push to a path asks, as GitHub's copy is NOT encrypted
       §- Pushing again updates it; if it changed on GitHub since, you're told: :Gwrite! overwrites
       §- SPC g o, :Gread PATH, C-x v f open a repository file (as a new note); SPC g r, :Gread, C-x v u reload this one
       §- SPC g l, :Gls, C-x v d list the repository's files; RET opens one
       §- Needs the repository and a token with Contents: write on the Sync page; vault files and .github are off limits
       §
       §* Deck outlines
       §Switch to a buffer named *outline: Deck* to edit that deck as Org text
       §(the same format as the Outline page). C-x C-s, :w or C-c C-c applies it to your cards.
       §
       §* What a browser editor can't do, and what happens instead
       §${table(List(
         "Shell commands (M-!, :!)" -> "Built-in text tools: sort, uniq, grep, tr, cut, wc, sed s///, seq, bc, date… (M-! help lists them)",
         "Lisp (M-:, C-x C-e)" -> "A calculator: + - * / % ^, sqrt, sin, log, min, max…",
         "Tags tables (M-.)" -> "Follows Org links, or jumps to a heading that names the word",
         "Dired (C-x d)" -> "*Notes*, your notes newest first; RET opens one",
         "Frames (C-x 5)" -> "Windows",
         "Spelling (M-$)" -> "Your browser's own spell checker (right-click a word)",
         "Info, customize, rebinding" -> "This buffer; settings and bindings are fixed by design",
         "Suspend (C-z)" -> "Hides the editor (with Vim keys on, C-z is evil's Emacs-state toggle)",
         "Ctrl+W, Ctrl+N, Ctrl+T" -> "Browsers keep these: M-x kill-region, the arrows, M-t or C-x C-t",
         "C-s / C-q flow control" -> "Not a terminal: C-s searches, C-q inserts the next key literally",
         "Recover session" -> "Nothing to recover: notes save themselves every 1.5 s"))}
       §""".stripMargin('§')
