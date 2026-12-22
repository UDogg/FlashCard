package flashcards.core

import flashcards.core.ed.*
import scala.util.chaining.*

/** Coding mode through real key presses: typing, indenting, commenting, problems, symbols and the repository commands. */
class CodingSuite extends munit.FunSuite:
  private def mk(text: String, name: String, point: Int = 0, evil: Boolean = true, repo: Option[String] = None): Ed =
    val note = Note("n1", name, text, 1L, 1L)
    Ed(Vector(Buf(name, Source.NoteSrc("n1"), text, point = point, saved = text)), evil = evil, now = 1766016000000L,
      catalog = Catalog(notes = List(note), repo = repo))
  private def keys(e: Ed, ks: String): Ed = ks.split(" ").filter(_.nonEmpty).map(k => if k == "·" then "SPC" else k).foldLeft(e)(Keys.press)
  private def typed(e: Ed, s: String): Ed = s.map {
    case ' '  => "SPC"
    case '\n' => "RET"
    case c    => c.toString
  }.foldLeft(e)(Keys.press)
  private def text(s: String) = s.stripMargin

  test("typing Python: RET indents, else snaps back, return dedents") {
    val e = typed(keys(mk("", "t.py"), "i"), "def f(x):\nif x:\nreturn 1\nelse:\nreturn 2")
    assertEquals(e.buf.text, text("""def f(x):
                                    |    if x:
                                    |        return 1
                                    |    else:
                                    |        return 2"""))
  }

  test("typing Java: braces pair, RET opens a block, closing keys step over") {
    val e = typed(keys(mk("", "A.java"), "i"), "class A {\nvoid f(int n) {\nx(n);")
    assertEquals(e.buf.text, text("""class A {
                                    |    void f(int n) {
                                    |        x(n);
                                    |    }
                                    |}"""))
    // the same with Emacs keys
    val em = typed(mk("", "A.java", evil = false), "class A {\nint g() {\nreturn 1;")
    assertEquals(em.buf.text, text("""class A {
                                     |    int g() {
                                     |        return 1;
                                     |    }
                                     |}"""))
  }

  test("quotes pair outside strings and comments; DEL deletes an empty pair") {
    assertEquals(typed(keys(mk("", "t.py"), "i"), "s = \"hi\"").buf.text, "s = \"hi\"")
    assertEquals(typed(keys(mk("", "t.py"), "i"), "# don't").buf.text, "# don't")
    assertEquals(typed(keys(mk("", "t.py"), "i"), "x = f'a'").buf.text, "x = f'a'")
    assertEquals(keys(typed(keys(mk("", "t.c"), "i"), "f("), "DEL").buf.text, "f")
    assertEquals(typed(keys(mk("", "t.py"), "i"), "\"\"\"doc").buf.text, "\"\"\"doc\"\"\"")
    // brackets don't pair in front of a word
    assertEquals(typed(keys(mk("x", "t.py"), "i"), "(").buf.text, "(x")
  }

  test("closing braces and case labels snap to the right column") {
    val src = "switch (x) {\n    case 1:\n        a();\n        "
    val e = typed(keys(mk(src, "t.cpp", point = src.length), "i"), "}")
    assertEquals(e.buf.text.linesIterator.toList.last, "}")
    val src2 = "switch (x) {\n    case 1:\n        a();\n        "
    val e2 = typed(keys(mk(src2, "t.cpp", point = src2.length), "i"), "case 2:")
    assertEquals(e2.buf.text.linesIterator.toList.last, "    case 2:")
  }

  test("TAB indents, and in Python cycles through the valid levels; DEL in indentation steps back") {
    val src = "def f():\n    x = 1\ny = 2"
    val at = src.indexOf("y")
    val e1 = keys(mk(src, "t.py", point = at), "i TAB")
    assertEquals(e1.buf.text.linesIterator.toList.last, "    y = 2")
    val e2 = keys(e1, "TAB")
    assertEquals(e2.buf.text.linesIterator.toList.last, "y = 2")
    val j = keys(mk("int f() {\nx();\n}", "t.c", point = 10), "i TAB")
    assertEquals(j.buf.text, "int f() {\n    x();\n}")
    val d = keys(mk("if x:\n        ", "t.py", point = 14), "i DEL")
    assertEquals(d.buf.text, "if x:\n    ")
  }

  test("gg=G reindents, >> shifts by the language's width, o opens an indented line") {
    val flat = "class A {\nint f() {\nreturn 1;\n}\n}"
    assertEquals(keys(mk(flat, "A.java"), "g g = G").buf.text, "class A {\n    int f() {\n        return 1;\n    }\n}")
    assertEquals(keys(mk("x = 1", "t.py"), "> >").buf.text, "    x = 1")
    assertEquals(keys(mk("plain", "t.org"), "> >").buf.text, "  plain")
    val o = typed(keys(mk("def f():", "t.py"), "o"), "pass")
    assertEquals(o.buf.text, "def f():\n    pass")
    val O = typed(keys(mk("int f() {\n}", "t.c", point = 10), "O"), "x;")
    assertEquals(O.buf.text, "int f() {\n    x;\n}")
  }

  test("comments: gcc, gc with a motion, visual gc, M-; and C-x C-;") {
    val py = "def f():\n    a = 1\n    b = 2"
    assertEquals(keys(mk(py, "t.py", point = py.indexOf("a")), "g c c").buf.text, "def f():\n    # a = 1\n    b = 2")
    assertEquals(keys(mk(py, "t.py", point = py.indexOf("a")), "g c j").buf.text, "def f():\n    # a = 1\n    # b = 2")
    assertEquals(keys(mk(py, "t.py", point = py.indexOf("a")), "V j g c").buf.text, "def f():\n    # a = 1\n    # b = 2")
    val j = "int a;\nint b;"
    assertEquals(keys(mk(j, "t.java", evil = false), "M-;").buf.text, "// int a;\nint b;")
    val twice = keys(mk(j, "t.java", evil = false), "C-x C-; C-x C-;")
    assertEquals(twice.buf.text, "// int a;\n// int b;")
    assertEquals(keys(mk("note", "t.org"), "g c c").buf.text, "# note")
    assert(keys(mk("words", "t.txt"), "g c c").message.contains("no comment syntax"))
  }

  test("problems: counted, listed, stepped through") {
    val src = "def f(x):\nreturn x\nprint((1)"
    val e = keys(mk(src, "t.py"), "] e")
    assertEquals(e.buf.line, 1)
    assert(e.message.contains("Expected an indented block"), e.message)
    val l = keys(mk(src, "t.py"), "SPC c x")
    assertEquals(l.buf.name, "*Problems*")
    assert(l.buf.text.contains("t.py:2:1: error: Expected an indented block after line 1"), l.buf.text)
    val jumped = keys(keys(l, "j"), "RET")
    assertEquals(jumped.buf.name, "t.py")
    assertEquals(jumped.buf.line, 2)
    assert(keys(mk("def f():\n    return 1\n", "t.py"), "SPC c x").message.startsWith("No problems"))
    assert(keys(mk("x", "t.py"), ": m a k e RET").bufs.exists(_.name == "*Problems*") || keys(mk("x", "t.py"), ": m a k e RET").message.startsWith("No problems"))
  }

  test("symbols: jump by name, gd, [[ ]], C-M-a / C-M-e") {
    val src = "import os\n\ndef helper():\n    return 1\n\ndef main():\n    helper()\n"
    val p = keys(mk(src, "t.py"), "SPC c j")
    assertEquals(p.mini.map(_.kind), Some(MiniKind.Prompt("goto-symbol")))
    assertEquals(Keys.candidates(p), List("helper  (def, line 3)", "main  (def, line 6)"))
    val j = typed(p, "main\n")
    assertEquals(j.buf.line, 5)
    val gd = keys(mk(src, "t.py", point = src.lastIndexOf("helper")), "g d")
    assertEquals(gd.buf.line, 2)
    assertEquals(keys(mk(src, "t.py"), "] ]").buf.line, 2)
    assertEquals(keys(mk(src, "t.py"), "] ] ] ]").buf.line, 5)
    val em = keys(mk(src, "t.py", point = src.indexOf("helper()\n") , evil = false), "C-M-a")
    assertEquals(em.buf.line, 5)
    val end = keys(mk(src, "t.py", point = src.indexOf("def helper"), evil = false), "C-M-e")
    assertEquals(end.buf.line, 4)
  }

  test("a new file starts from a template and saves under its file name") {
    val e = typed(keys(mk("x", "t.org"), "SPC ."), "Hello.java\n")
    assertEquals(e.buf.name, "Hello.java")
    assert(e.buf.text.startsWith("public class Hello {\n    public static void main(String[] args) {\n"), e.buf.text)
    assertEquals(e.vs, VState.Insert)
    assertEquals(Text.col(e.buf.text, e.buf.point), 8)
    val saved = keys(typed(e, "System.out.println(1);"), "ESC : w RET")
    val fx = saved.effects.collect { case s: Effect.SaveNote => s }
    assertEquals(fx.map(_.title), Vector("Hello.java"))
    assertEquals(saved.buf.name, "Hello.java")
    assert(!fx.head.body.contains("#+TITLE"))
    assertEquals(Ed.noteName(Note("x", "algo.cpp")), "algo.cpp")
    assertEquals(Ed.noteName(Note("x", "Reading")), "Reading.org")
    val r = typed(keys(mk("print(1)", "a.py"), ": r e n a m e SPC"), "b.py\n")
    assertEquals(r.buf.name, "b.py")
  }

  test("colours, problems and plain text are per language") {
    assertEquals(Buf("a.py", Source.Scratch, "").lang, Lang.Python)
    assertEquals(Buf("*scratch*", Source.Scratch, "").lang, Lang.Org)
    // plain text: RET keeps the indentation, TAB inserts spaces, no Org folding
    val t = typed(keys(mk("  item", "todo.txt", point = 6), "a"), "\nnext")
    assertEquals(t.buf.text, "  item\n  next")
    assertEquals(keys(mk("* heading", "todo.txt", point = 0), "i TAB").buf.text, "    * heading")
  }

  test("pushing to the repository asks first, then remembers the path") {
    assert(keys(mk("print(1)", "hello.py"), "SPC g w").message.contains("Sync page"))
    val ask = keys(mk("print(1)", "hello.py", repo = Some("me/notes@main")), "SPC g w")
    assert(ask.await.isDefined && ask.message.contains("PLAIN TEXT"), ask.message)
    assertEquals(keys(ask, "n").effects.collect { case p: Effect.PushFile => p }, Vector.empty)
    val yes = keys(ask, "y")
    val push = yes.effects.collect { case p: Effect.PushFile => p }
    assertEquals(push, Vector(Effect.PushFile("n1", "files/hello.py", "print(1)", "", false)))
    val done = Coding.pushed(yes.copy(effects = Vector.empty), "n1", "files/hello.py", "sha1", "abcdef123")
    assert(done.message.contains("Pushed files/hello.py") && done.message.contains("abcdef1"), done.message)
    assert(done.effects.contains(Effect.NoteRepo("n1", "files/hello.py", "sha1")))
    // the second push goes straight through, naming the copy it replaces
    val again = keys(done, "SPC g w")
    assertEquals(again.await, None)
    assertEquals(again.effects.collect { case p: Effect.PushFile => p }, Vector(Effect.PushFile("n1", "files/hello.py", "print(1)", "sha1", false)))
    // another path, a forced write
    val other = keys(typed(keys(mk("x", "a.py", repo = Some("me/r@main")), ":"), "Gwrite! src/a.py"), "RET")
    assert(other.await.isDefined)
    assertEquals(keys(other, "y").effects.collect { case p: Effect.PushFile => p.path -> p.force }, Vector("src/a.py" -> true))
  }

  test("repository paths that are refused") {
    def tryPath(p: String) = keys(typed(keys(mk("x", "a.py", repo = Some("me/r@main")), ":"), s"Gwrite $p"), "RET").message
    assert(tryPath("../up.py").contains("not a clean path"))
    assert(tryPath(".github/workflows/x.yml").contains(".github"))
    assert(tryPath("vaults/my.vault.json").contains("vault"))
    assert(tryPath("/abs.py").contains("inside the repository"))
    assertEquals(Coding.pathProblem("files/ok.py"), None)
  }

  test("reading from the repository: new notes, reloads, the file list") {
    val base = mk("x", "a.py", repo = Some("me/r@main"))
    assertEquals(keys(typed(keys(base, ":"), "Gread src/util.py"), "RET").effects.collect { case f: Effect.FetchFile => f }, Vector(Effect.FetchFile("src/util.py", false)))
    val got = Coding.fetched(base, "src/util.py", "def util():\r\n    pass\r\n", "s1", force = false)
    assertEquals(got.buf.name, "util.py")
    assertEquals(got.buf.text, "def util():\n    pass\n")
    assert(got.effects.exists { case Effect.SaveNote(_, "util.py", _) => true; case _ => false })
    assert(got.effects.exists { case Effect.NoteRepo(_, "src/util.py", "s1") => true; case _ => false })
    // a clash of names gets a number
    assertEquals(Coding.fetched(base, "other/a.py", "y", "s2", force = false).buf.name, "a-2.py")
    // reloading a file with unsaved changes needs !
    val pushedNote = base.copy(catalog = base.catalog.copy(notes = base.catalog.notes.map(_.copy(repoPath = "files/a.py", repoSha = "s0"))))
    val dirty = typed(keys(pushedNote, "A"), " # edit")
    assert(Coding.fetched(dirty, "files/a.py", "z = 2", "s3", force = false).message.contains("unsaved changes"))
    assertEquals(Coding.fetched(dirty, "files/a.py", "z = 2", "s3", force = true).buf.text, "z = 2")
    // the listing opens in a buffer; RET reads the file on that line
    val listed = Coding.listed(base, List("README.md", "files/a.py"), show = true)
    assertEquals(listed.buf.name, "*Repo files*")
    val open = keys(listed, "RET")
    assertEquals(open.effects.collect { case f: Effect.FetchFile => f.path }, Vector("README.md"))
    // SPC g o offers the listed files
    val prompt = keys(Coding.listed(base, List("README.md", "files/a.py"), show = false), "SPC g o")
    assertEquals(Keys.candidates(prompt), List("README.md", "files/a.py"))
    assert(prompt.effects.contains(Effect.ListRepo(false)))
  }

  test("paste: Ctrl+V text acts like p in normal state, inserts while typing, replaces a selection") {
    val n = mk("abc", "t.txt")
    assertEquals(Keys.paste(n, "XY").buf.text, "aXYbc", "after the cursor, like p")
    assertEquals(Keys.paste(n, "line\n").buf.text, "abc\nline", "text ending in a newline goes below as a line")
    assertEquals(Keys.paste(keys(n, "A"), "!").buf.text, "abc!", "insert state inserts at the cursor")
    assertEquals(Keys.paste(keys(n, "v l"), "Z").buf.text, "Zc", "visual replaces the selection")
    assertEquals(Keys.paste(mk("abc", "t.txt", evil = false), "Z").buf.text, "Zabc", "Emacs keys insert at point")
    assertEquals(keys(Keys.paste(n, "XY"), "u").buf.text, "abc", "one undo step")
  }

  test("p, P, visual p and C-y read the system clipboard first when the host can") {
    val n = mk("abc", "t.txt").copy(sysClip = true)
    val asked = keys(n, "p")
    assertEquals(asked.effects.collect { case c: Effect.PutClipboard => c }, Vector(Effect.PutClipboard("p", 1)))
    assertEquals(asked.buf.text, "abc", "nothing yet: the host reads the clipboard first")
    // copied in another app
    assertEquals(Ed.putNow(Ed.adoptClipboard(asked, "XY"), "p", 1).buf.text, "aXYbc")
    assertEquals(Ed.putNow(Ed.adoptClipboard(keys(n, "3 P").copy(effects = Vector.empty), "x"), "P", 3).buf.text, "xxxabc")
    // the clipboard holds the editor's own yank: the kill (here linewise) is pasted as it is
    val yanked = keys(n.copy(sysClip = false), "y y").copy(sysClip = true, effects = Vector.empty)
    assertEquals(Ed.putNow(Ed.adoptClipboard(keys(yanked, "p"), "abc"), "p", 1).buf.text, "abc\nabc")
    // refused or empty clipboard: the kill ring
    assertEquals(Ed.putNow(keys(yanked, "p"), "p", 1).buf.text, "abc\nabc")
    // visual p
    val v = keys(n, "v l p")
    assertEquals(v.effects.collect { case c: Effect.PutClipboard => c.key }, Vector("vp"))
    assertEquals(Ed.putNow(Ed.adoptClipboard(v, "Q"), "vp", 1).buf.text, "Qc")
    // Emacs C-y
    val em = keys(mk("abc", "t.txt", evil = false).copy(sysClip = true), "C-y")
    assertEquals(em.effects.collect { case c: Effect.PutClipboard => c.key }, Vector("C-y"))
    assertEquals(Ed.putNow(Ed.adoptClipboard(em, "hi"), "C-y", 1).buf.text, "hiabc")
    // a named register never waits for the clipboard
    assertEquals(keys(n.copy(sysClip = false), "\" a y y").copy(sysClip = true).pipe(e => keys(e, "\" a p")).effects.collect { case c: Effect.PutClipboard => c }, Vector.empty)
  }
