package flashcards.core

import flashcards.core.ed.*

class EditorSuite extends munit.FunSuite:
  private def mk(text: String, point: Int = 0, evil: Boolean = true, catalog: Catalog = Catalog()): Ed =
    Ed(Vector(Buf("t.org", Source.NoteSrc("n1"), text, point = point, saved = text)), evil = evil, catalog = catalog, now = 1766016000000L)

  /** Keys separated by spaces; `·` types a literal space. */
  private def keys(e: Ed, ks: String): Ed = ks.split(" ").filter(_.nonEmpty).map(k => if k == "·" then "SPC" else k).foldLeft(e)(Keys.press)
  private def typed(e: Ed, s: String): Ed = s.map(c => if c == ' ' then "SPC" else c.toString).foldLeft(e)(Keys.press)

  test("vim operators, counts, undo and repeat") {
    var e = mk("one two three\nfour five\nsix")
    e = keys(e, "d w")
    assertEquals(e.buf.text, "two three\nfour five\nsix")
    e = keys(e, "u")
    assertEquals(e.buf.text, "one two three\nfour five\nsix")
    e = keys(e, "c w")
    e = typed(e, "ONE")
    e = keys(e, "ESC")
    assertEquals(e.buf.text, "ONE two three\nfour five\nsix")
    e = keys(e, "w .")
    assertEquals(e.buf.text, "ONE ONE three\nfour five\nsix")
    e = keys(e, "j d d")
    assertEquals(e.buf.text, "ONE ONE three\nsix")
    e = keys(e, "p")
    assertEquals(e.buf.text, "ONE ONE three\nsix\nfour five")
    e = keys(e, "g g 3 x")
    assertEquals(e.buf.text, " ONE three\nsix\nfour five")
    e = keys(e, "y y P")
    assertEquals(e.buf.text, " ONE three\n ONE three\nsix\nfour five")
  }

  test("text objects and visual mode") {
    var e = mk("say \"hello world\" (a (b) c)", point = 7)
    e = keys(e, "c i \"")
    e = typed(e, "hi")
    e = keys(e, "ESC")
    assertEquals(e.buf.text, "say \"hi\" (a (b) c)")
    e = keys(e, "f b d a (")
    assertEquals(e.buf.text, "say \"hi\" (a  c)")
    e = mk("alpha beta\ngamma\ndelta")
    e = keys(e, "v e d")
    assertEquals(e.buf.text, " beta\ngamma\ndelta")
    e = keys(e, "V j d")
    assertEquals(e.buf.text, "delta")
    e = mk("a\nb")
    e = keys(e, "V j >")
    assertEquals(e.buf.text, "  a\n  b")
  }

  test("insert state types with Emacs keys") {
    var e = mk("hello world")
    e = keys(e, "i C-e")
    e = typed(e, "!")
    e = keys(e, "C-a C-k")
    assertEquals(e.buf.text, "")
    e = keys(e, "C-y M-b C-d ESC")
    assertEquals(e.buf.text, "hello orld!")
    assertEquals(e.vs, VState.Normal)
  }

  test("C-z flips one buffer to Emacs keys; C-c v turns Vim keys off everywhere") {
    var e = mk("abc def")
    e = keys(e, "C-z")
    assert(e.buf.emacsState && e.emacsKeys)
    assertEquals(e.stateTag, "<E>")
    e = typed(e, "x")
    assertEquals(e.buf.text, "xabc def")
    e = keys(e, "C-z")
    assertEquals(e.stateTag, "<N>")
    e = keys(e, "C-c v")
    assertEquals(e.stateTag, "Emacs")
    e = keys(e, "M-f C-SPC M-f C-w")
    assertEquals(e.buf.text, "xabc")
    e = keys(e, "M-< C-y")
    assertEquals(e.buf.text, " defxabc")
    e = keys(e, "C-/")
    assertEquals(e.buf.text, "xabc")
    e = keys(e, "C-c SPC t e")
    assertEquals(e.stateTag, "<N>")
  }

  test("org folding, TODO, checkboxes with cookies, structure editing") {
    val doc = "* Tasks [0/2]\n- [ ] one\n- [ ] two\n** Sub\nbody\n* Other\ntext"
    var e = mk(doc)
    e = keys(e, "TAB")
    assertEquals(e.buf.folds, Set(0))
    assertEquals(e.message, "FOLDED")
    e = keys(e, "TAB")
    assertEquals(e.message, "CHILDREN")
    e = keys(e, "TAB")
    assertEquals(e.message, "SUBTREE")
    e = keys(e, "<backtab>")
    assertEquals(e.message, "OVERVIEW")
    e = keys(e, "z R j C-c C-c")
    assertEquals(e.buf.lines.take(2), Vector("* Tasks [1/2]", "- [X] one"))
    e = keys(e, "RET")
    assertEquals(e.buf.lines(1), "- [ ] one")
    e = keys(e, "g g C-c C-t")
    assertEquals(e.buf.lines(0), "* TODO Tasks [0/2]")
    e = keys(e, "S-<right>")
    assertEquals(e.buf.lines(0), "* DONE Tasks [0/2]")
    e = keys(e, "M-j")
    assertEquals(e.buf.lines(0), "* Other")
    assertEquals(e.buf.lines(2), "* DONE Tasks [0/2]")
    e = keys(e, "M-L")
    assertEquals(e.buf.lines(2), "** DONE Tasks [0/2]")
    assertEquals(e.buf.lines(5), "*** Sub")
    e = keys(e, "M-RET")
    assertEquals(e.vs, VState.Insert)
    e = typed(e, "New")
    assertEquals(e.buf.lines(3), "** New")
  }

  test("org tables align on TAB") {
    var e = mk("| a | bb |\n|-\n| ccc | 1 |", point = 2)
    e = keys(e, "TAB")
    assertEquals(e.buf.text, "| a   | bb |\n|-----+----|\n| ccc |  1 |")
  }

  test("leader, notes, ex commands and effects") {
    var e = mk("text", catalog = Catalog(decks = List(("d1", "Spanish")), outline = _ => "#+TITLE: Spanish\n* Spanish :deck:"))
    e = keys(e, "SPC x")
    assertEquals(e.buf.name, "*scratch*")
    e = keys(e, "SPC b N")
    e = typed(e, "Reading list")
    e = keys(e, "RET")
    assertEquals(e.buf.name, "Reading list.org")
    assertEquals(e.vs, VState.Insert)
    e = typed(e, "Book")
    e = keys(e, "ESC :")
    e = typed(e, "w")
    e = keys(e, "RET")
    val (e2, fx) = e.drain
    assert(fx.exists { case Effect.SaveNote(_, "Reading list", body) => body.endsWith("* Book"); case _ => false }, fx)
    e = keys(e2, "SPC ,")
    e = typed(e, "spanish")
    e = keys(e, "RET")
    assertEquals(e.buf.name, "*outline: Spanish*")
    e = keys(e, "G o")
    e = typed(e, "** hola")
    e = keys(e, "ESC C-x C-s")
    assert(e.effects.exists { case Effect.ApplyOutline("d1", t) => t.contains("** hola"); case _ => false }, (e.buf.text, e.message, e.effects))
    e = keys(e, ":")
    e = typed(e, "q")
    e = keys(e, "RET")
    assert(e.effects.contains(Effect.Close))
  }

  test("substitute and search") {
    var e = mk("foo bar\nfoo baz foo")
    e = keys(e, ":")
    e = typed(e, "%s/foo/qux/g")
    e = keys(e, "RET")
    assertEquals(e.buf.text, "qux bar\nqux baz qux")
    e = keys(e, "g g /")
    e = typed(e, "baz")
    e = keys(e, "RET")
    assertEquals(e.buf.point, 12)
    e = keys(e, "n")
    assertEquals(e.buf.point, 12)
    e = mk("one two one", evil = false)
    e = keys(e, "C-s o n e C-s RET")
    assertEquals(e.buf.point, 8)
  }

  test("timestamps use the calendar date") {
    val e = keys(mk(""), "i C-c .")
    assertEquals(e.buf.text, "<2025-12-18 Thu>")
  }

  test("notes merge by id, newest wins, deletions stick") {
    val base = Vault(id = "v", name = "v", notes = List(Note("a", "A", "old", 1, 1), Note("b", "B", "x", 1, 1)))
    val left = base.copy(notes = List(Note("a", "A", "new", 1, 5), Note("b", "B", "x", 1, 1)), updatedAt = 5)
    val right = base.copy(notes = List(Note("a", "A", "old", 1, 1)), deletedIds = List("b"), updatedAt = 3)
    val m = Merge.merge(left, right)
    assertEquals(m.notes.map(n => (n.id, n.body)), List(("a", "new")))
    assertEquals(Merge.merge(right, left).notes, m.notes)
    assert(Codec.vaultFromJson(Codec.vaultToJson(m)).toOption.get.notes == m.notes)
  }
