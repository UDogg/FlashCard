package flashcards.core.ed

/** The *help* buffer: an Org document, so it can be folded with TAB like any note. */
object Help:
  val text: String =
    """#+TITLE: Scratch editor keys
      |# Read-only. TAB folds a heading, S-TAB folds everything, q or C-x k closes this buffer.
      |
      |* Opening and closing
      |- Ctrl+` or Alt+X anywhere in FlashVault opens the editor on the last buffer
      |- SPC x (Vim) / C-c SPC x (Emacs) jumps to *scratch*
      |- :q, ZZ, SPC q or C-x C-c saves every note and closes the editor
      |- Notes are stored inside your encrypted vault and synced with it
      |- Browsers keep Ctrl+W, Ctrl+N and Ctrl+T: use the arrows for C-n, M-x kill-region for C-w
      |
      |* Vim and Emacs keys
      |Vim keys are on by default, set up so you learn the Emacs keys along the way:
      |- Normal and visual state are Vim, with a Doom-style SPC leader
      |- Insert state uses Emacs keys: C-a/C-e line start/end, C-k kill to end,
      |  C-n/C-p/C-f/C-b move, M-f/M-b words, C-y paste, C-w kill word
      |- C-z flips the current buffer to pure Emacs keys and back
      |- C-c v (SPC t e) turns Vim keys off and on everywhere
      |- M-SPC is the leader from insert state, C-c SPC the leader without Vim keys
      |
      |* Leader (SPC with Vim keys, C-c SPC without)
      || Key       | Does                            |
      ||-----------+---------------------------------|
      || SPC SPC   | find note                       |
      || SPC ,     | switch buffer                   |
      || SPC .     | find note                       |
      || SPC TAB   | last buffer                     |
      || SPC x     | *scratch*                       |
      || SPC /     | search buffer                   |
      || SPC :     | M-x                             |
      || SPC b b/k | switch / kill buffer            |
      || SPC b n/p | next / previous buffer          |
      || SPC b N   | new note                        |
      || SPC f s   | save                            |
      || SPC f r   | rename note                     |
      || SPC f D   | delete note                     |
      || SPC n n   | new note                        |
      || SPC t e   | Vim keys off / on               |
      || SPC t l   | line numbers                    |
      || SPC t v   | wrap long lines                 |
      || SPC m t   | TODO / DONE                     |
      || SPC m x   | toggle checkbox                 |
      || SPC m d t | insert date                     |
      || SPC m s … | subtree: h/l promote, j/k move  |
      || SPC h     | this help                       |
      || SPC q     | save all and close              |
      |
      |* Vim (normal and visual)
      |- Motions: h j k l w b e W B E 0 ^ $ gg G { } % f F t T ; , n N * #  (with counts)
      |- Operators: d c y > < g~ gu gU with any motion or text object (iw aw i" a( ip …)
      |- dd cc yy >> << x X s S D C Y p P r J ~ u C-r . (repeat)
      |- i a I A o O v V, then ESC
      |- : commands: :w :q :wq :e note :b name :ls :bd :noh :s/a/b/g :%s :'<,'>s :sort :42 :set nonu
      |- / and ? search (lowercase means case-insensitive), n N to repeat
      |
      |* Emacs
      || Key             | Does                                    |
      ||-----------------+-----------------------------------------|
      || C-x C-s         | save                                    |
      || C-x b           | switch buffer (notes and deck outlines) |
      || C-x C-f         | find or create a note                   |
      || C-x k           | kill buffer                             |
      || C-x h           | select all                              |
      || C-SPC           | set mark (then move to select)          |
      || C-w / M-w       | kill / copy region (or word / line)     |
      || C-y             | paste                                   |
      || C-k             | kill to end of line                     |
      || C-/ and C-?     | undo / redo                             |
      || C-s C-r         | incremental search                      |
      || M-x             | run a command by name                   |
      || M-p / M-n       | move line up / down                     |
      || C-,             | duplicate line                          |
      || C-a             | first non-blank, again for column 0     |
      || C-c T           | insert a (20261110-130512) timestamp    |
      || C-g             | quit                                    |
      |
      |* Org mode
      |- TAB on a heading: folded → children → subtree; S-TAB: overview → contents → all
      |- zc zo za zR zM fold in Vim normal state
      |- M-RET new item or heading, C-RET new heading after the subtree
      |- M-h / M-l (M-<left> / M-<right>) promote / demote; M-H / M-L the subtree
      |- M-k / M-j (M-<up> / M-<down>) move the subtree
      |- C-c C-t or S-<right> cycle TODO → DONE; S-<up>/<down> priority [#A]
      |- C-c C-c toggles a checkbox and updates [1/3] and [33%] cookies; aligns a table
      |- RET in normal state: toggle checkbox, follow link, or cycle TODO
      |- Tables: start a line with | and press TAB to align and jump to the next cell
      |- Links: [[Other note]] opens that note; [[https://example.com][text]] opens the page (C-c C-o or gx)
      |- C-c . inserts today's date as <2026-01-01 Thu>
      |- Markup: *bold* /italic/ =verbatim= ~code~ +strike+ _underline_
      |
      |* Deck outlines
      |Switch to a buffer named *outline: Deck* to edit that deck as Org text
      |(the same format as the Outline page). C-x C-s, :w or C-c C-c applies it to your cards.
      |""".stripMargin
