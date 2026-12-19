package flashcards.core

import flashcards.core.ed.*

/** Commands from the GNU Emacs reference card and the vi/vim cheat sheet. */
class EditorCardsSuite extends munit.FunSuite:
  private def mk(text: String, point: Int = 0, evil: Boolean = true): Ed =
    Ed(Vector(Buf("t.org", Source.NoteSrc("n1"), text, point = point, saved = text)), evil = evil, now = 1766016000000L)

  private def keys(e: Ed, ks: String): Ed = ks.split(" ").filter(_.nonEmpty).map(k => if k == "·" then "SPC" else k).foldLeft(e)(Keys.press)
  private def typed(e: Ed, s: String): Ed = s.map(c => if c == ' ' then "SPC" else c.toString).foldLeft(e)(Keys.press)
  private def ex(e: Ed, cmd: String): Ed = keys(typed(keys(e, ":"), cmd), "RET")

  test("windows: split, move, close, only (evil and Emacs keys)") {
    var e = mk("one\ntwo")
    e = keys(e, "C-w v")
    assertEquals(Windows.count(e), 2)
    e = keys(e, "SPC w s")
    assertEquals(Windows.count(e), 3)
    e = keys(e, "C-w o")
    assertEquals(Windows.count(e), 1)
    e = ex(e, "vsplit")
    assertEquals(Windows.count(e), 2)
    e = ex(e, "q")
    assertEquals(Windows.count(e), 1)
    assert(e.effects.forall(_ != Effect.Close), "closing a split must not close the editor")
    var m = mk("abc", evil = false)
    m = keys(m, "C-x 3")
    assertEquals(Windows.count(m), 2)
    assertEquals(m.sel, 0, "Emacs splits keep focus")
    m = keys(m, "C-x o")
    assertEquals(m.sel, 1)
    m = keys(m, "C-x 0")
    assertEquals(Windows.count(m), 1)
    m = keys(m, "C-x 0")
    assert(m.effects.contains(Effect.Close), "C-x 0 in the last window closes the editor, as it always did")
  }

  test("each window keeps its own cursor on the same buffer") {
    var e = mk("aaa\nbbb\nccc")
    e = keys(e, "C-w s j j")
    assertEquals(e.buf.line, 2)
    e = keys(e, "C-w w")
    assertEquals(e.buf.line, 0)
  }

  test("vim registers, named and appending, and the yank register") {
    var e = mk("alpha\nbeta\ngamma")
    e = keys(e, "\" a y y j \" A y y")
    assertEquals(Ed.getReg(e, 'a').map(_.text), Some("alpha\nbeta\n"))
    assertEquals(Ed.getReg(e, '0'), None, "a named yank leaves register 0 alone, as in Vim")
    e = keys(e, "y y j d d")
    assertEquals(Ed.getReg(e, '0').map(_.text), Some("beta\n"))
    assertEquals(Ed.getReg(e, '1').map(_.text), Some("gamma\n"))
    e = keys(e, "\" a P")
    assertEquals(e.buf.text, "alpha\nalpha\nbeta\nbeta")
  }

  test("vim macros record and replay with counts") {
    var e = mk("1\n2\n3\n4")
    e = keys(e, "q q A")
    e = typed(e, "!")
    e = keys(e, "ESC j q")
    e = keys(e, "2 @ q")
    assertEquals(e.buf.text, "1!\n2!\n3!\n4")
    e = keys(e, "@ @")
    assertEquals(e.buf.text, "1!\n2!\n3!\n4!")
  }

  test("emacs keyboard macros and prefix arguments") {
    var e = mk("a\nb\nc\nd", evil = false)
    e = keys(e, "C-x ( C-e")
    e = typed(e, ";")
    e = keys(e, "C-n C-a C-x )")
    e = keys(e, "C-u 2 C-x e")
    assertEquals(e.buf.text, "a;\nb;\nc;\nd")
    e = mk("", evil = false)
    e = keys(e, "C-u x")
    assertEquals(e.buf.text, "xxxx")
    e = keys(e, "M-3 y")
    assertEquals(e.buf.text, "xxxxyyy")
    e = keys(e, "C-u C-u =")
    assertEquals(e.buf.text, "xxxxyyy" + "=" * 16)
    e = keys(e, "M-- C-d")
    assertEquals(e.buf.text, "xxxxyyy" + "=" * 15)
  }

  test("ESC works as Meta in Emacs keys") {
    var e = mk("one two", evil = false)
    e = keys(e, "ESC f")
    assertEquals(e.buf.point, 3)
  }

  test("query replace answers y n ! q") {
    var e = mk("a a a a", evil = false)
    e = keys(e, "M-%")
    e = typed(e, "a")
    e = keys(e, "RET")
    e = typed(e, "b")
    e = keys(e, "RET y n !")
    assertEquals(e.buf.text, "b a b b")
    var v = mk("x x\nx")
    v = ex(v, "%s/x/y/gc")
    v = keys(v, "y q")
    assertEquals(v.buf.text, "y x\nx")
  }

  test("rectangles kill, yank and fill") {
    var e = mk("abcd\nefgh\nijkl", point = 1, evil = false)
    e = keys(e, "C-SPC C-n C-n C-f C-f C-x r k")
    assertEquals(e.buf.text, "ad\neh\nil")
    e = keys(e, "C-x r y")
    assertEquals(e.buf.text, "abcd\nefgh\nijkl")
    var b = mk("one\ntwo\nsix", evil = false)
    b = keys(b, "C-SPC C-n C-n C-x r t")
    b = typed(b, "- ")
    b = keys(b, "RET")
    assertEquals(b.buf.text, "- one\n- two\n- six")
  }

  test("visual block insert and change") {
    var e = mk("abc\ndef\nghi")
    e = keys(e, "C-v j j I")
    e = typed(e, "> ")
    e = keys(e, "ESC")
    assertEquals(e.buf.text, "> abc\n> def\n> ghi")
    e = mk("abc\ndef\nghi")
    e = keys(e, "l C-v j j d")
    assertEquals(e.buf.text, "ac\ndf\ngi")
    e = keys(e, "g g C-v j j $ A")
    e = typed(e, ";")
    e = keys(e, "ESC")
    assertEquals(e.buf.text, "ac;\ndf;\ngi;")
  }

  test("replace mode, U, ~, increment and gJ") {
    var e = mk("hello world")
    e = keys(e, "R")
    e = typed(e, "HEL")
    e = keys(e, "DEL ESC")
    assertEquals(e.buf.text, "HEllo world")
    e = keys(e, "U")
    assertEquals(e.buf.text, "hello world")
    e = mk("x 41 y")
    e = keys(e, "C-a")
    assertEquals(e.buf.text, "x 42 y")
    e = keys(e, "5 g -")
    assertEquals(e.buf.text, "x 37 y")
    e = mk("a\n  b")
    e = keys(e, "g J")
    assertEquals(e.buf.text, "a  b")
    e = mk("abc")
    e = keys(e, "g ~ ~")
    assertEquals(e.buf.text, "ABC")
  }

  test("marks, jumps and the change list") {
    var e = mk("a\nb\nc\nd\ne")
    e = keys(e, "j j m x G")
    assertEquals(e.buf.line, 4)
    e = keys(e, "' x")
    assertEquals(e.buf.line, 2)
    e = keys(e, "C-o")
    assertEquals(e.buf.line, 4)
    e = keys(e, "g g x G g ;")
    assertEquals(e.buf.line, 0)
  }

  test("emacs editing: transpose, case, kill sentence, zap, fill") {
    var e = mk("one two", point = 3, evil = false)
    e = keys(e, "M-t")
    assertEquals(e.buf.text, "two one")
    e = mk("ab", point = 1, evil = false)
    e = keys(e, "C-t")
    assertEquals(e.buf.text, "ba")
    e = mk("hello world", evil = false)
    e = keys(e, "M-u M-c")
    assertEquals(e.buf.text, "HELLO World")
    e = mk("First one. Second one.", evil = false)
    e = keys(e, "M-k")
    assertEquals(e.buf.text, " Second one.")
    e = mk("abc:def", evil = false)
    e = keys(e, "M-z :")
    assertEquals(e.buf.text, "def")
    e = mk("aa bb cc dd ee", evil = false)
    e = keys(e, "C-u 5 C-x f M-q")
    assertEquals(e.buf.text, "aa bb\ncc dd\nee")
  }

  test("abbrevs and dynamic expansion") {
    var e = mk("", evil = false)
    e = typed(e, "foo")
    e = keys(e, "C-x a i g")
    e = typed(e, "football")
    e = keys(e, "RET")
    assertEquals(e.buf.text, "football")
    e = keys(e, "RET")
    e = typed(e, "fo")
    e = keys(e, "M-/")
    assertEquals(e.buf.text, "football\nfootball")
  }

  test("calculator replaces Lisp evaluation") {
    assertEquals(Calc.run("2 + 3 * 4"), Right("14"))
    assertEquals(Calc.run("(1 + 1) ^ 10"), Right("1024"))
    assert(Calc.run("1 +").isLeft)
    var e = mk("(+ 1 2) 6*7", evil = false)
    e = keys(e, "C-e C-x C-e")
    assert(e.message.contains("42"), e.message)
  }

  test("text filters replace the shell") {
    assertEquals(Shell.run("sort -n | tac", "10\n9\n100"), Right("100\n10\n9"))
    assertEquals(Shell.run("tr a-z A-Z", "hi"), Right("HI"))
    assertEquals(Shell.run("wc -l", "a\nb\nc"), Right("3"))
    var e = mk("c\nb\na")
    e = ex(e, "%!sort")
    assertEquals(e.buf.text, "a\nb\nc")
  }

  test("ex: global, normal, move, copy, sort and ranges") {
    var e = mk("keep 1\ndrop\nkeep 2\ndrop")
    e = ex(e, "g/drop/d")
    assertEquals(e.buf.text, "keep 1\nkeep 2")
    e = keys(e, "u")
    assertEquals(e.buf.text, "keep 1\ndrop\nkeep 2\ndrop")
    e = ex(e, "v/keep/normal A!")
    assertEquals(e.buf.text, "keep 1\ndrop!\nkeep 2\ndrop!")
    e = mk("a\nb\nc")
    e = ex(e, "1m$")
    assertEquals(e.buf.text, "b\nc\na")
    e = ex(e, "1t0")
    assertEquals(e.buf.text, "b\nb\nc\na")
    e = ex(e, "%sort u")
    assertEquals(e.buf.text, "a\nb\nc")
    e = ex(e, "2,3d")
    assertEquals(e.buf.text, "a")
  }

  test("help knows every key it documents") {
    val e = keys(mk("x"), "SPC H k C-w")
    assert(Help.text.contains("C-x 3"))
    assert(Help.text.contains("C-w v"))
    assert(Help.text.contains("What a browser editor can't do"))
    val tableRows = Help.text.linesIterator.filter(l => l.contains(" | ") && !l.startsWith("-"))
    assert(tableRows.forall(_.startsWith("|")), "every help table row keeps its left border")
    assert(e.mini.isDefined || e.describing.nonEmpty || e.message.nonEmpty)
  }
