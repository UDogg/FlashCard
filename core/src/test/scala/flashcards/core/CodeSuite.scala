package flashcards.core

import flashcards.core.ed.*

class CodeSuite extends munit.FunSuite:
  private def ls(s: String): Vector[String] = s.stripMargin.split("\n", -1).toVector
  private def flat(s: String): Vector[String] = ls(s).map(_.trim)
  private def spans(line: String, lang: Lang) = Code.highlight(Vector(line), lang).head.map(s => line.substring(s.start, s.end) -> s.cls)

  test("languages come from file names") {
    assertEquals(Lang.of("hello.py"), Lang.Python)
    assertEquals(Lang.of("Main.java"), Lang.Java)
    assertEquals(Lang.of("algo.cpp"), Lang.Cpp)
    assertEquals(Lang.of("util.h"), Lang.Cpp)
    assertEquals(Lang.of("main.c"), Lang.C)
    assertEquals(Lang.of("todo.txt"), Lang.Text)
    assertEquals(Lang.of("README.md"), Lang.Markdown)
    assertEquals(Lang.of("Reading notes.org"), Lang.Org)
    assertEquals(Lang.of("*scratch*"), Lang.Org)
    assert(Lang.isFileName("hello.py") && Lang.isFileName("my notes.txt"))
    assert(!Lang.isFileName("Ch. 3 notes") && !Lang.isFileName("v1.2") && !Lang.isFileName("Reading"))
  }

  test("Python colours") {
    val s = spans("""def add(a, b):  # sum it""", Lang.Python)
    assert(s.contains("def" -> "xkw"))
    assert(s.contains("add" -> "xfn"))
    assert(s.contains("# sum it" -> "xcom"))
    val t = spans("""x = f"hi {n}" + r'\d' + len(xs) if True else None""", Lang.Python)
    assert(t.contains("f\"hi {n}\"" -> "xstr"), t.toString)
    assert(t.contains("r'\\d'" -> "xstr"))
    assert(t.contains("len" -> "xbi"))
    assert(t.contains("True" -> "xconst") && t.contains("None" -> "xconst"))
    assertEquals(spans("@dataclass", Lang.Python), List("@dataclass" -> "xdec"))
    // a triple-quoted string carries over lines
    val q3 = "\"\"\""
    val hl = Code.highlight(Vector(s"s = ${q3}one", "two", s"three$q3 + x"), Lang.Python)
    assertEquals(hl(1).map(_.cls), List("xstr"))
    assert(hl(2).exists(sp => sp.cls == "xstr" && sp.start == 0 && sp.end == 8))
  }

  test("Java and C++ colours") {
    val j = spans("""@Override public String name() { return "x"; } // done""", Lang.Java)
    assert(j.contains("@Override" -> "xdec"))
    assert(j.contains("public" -> "xkw") && j.contains("String" -> "xtype") && j.contains("name" -> "xfn"))
    assert(j.contains("\"x\"" -> "xstr") && j.contains("// done" -> "xcom"))
    val c = spans("""#include <vector>""", Lang.Cpp)
    assertEquals(c, List("#include" -> "xpre", "<vector>" -> "xstr"))
    val d = spans("""std::vector<int> v = {1, 2}; /* a */ int n = 0x1F;""", Lang.Cpp)
    assert(d.contains("vector" -> "xtype") && d.contains("/* a */" -> "xcom") && d.contains("0x1F" -> "xnum"))
    val hl = Code.highlight(ls("""/* one
                                 |two */ int x;"""), Lang.C)
    assert(hl(1).contains(Org.Span(0, 6, "xcom")))
  }

  test("Python indentation: blocks, else, return") {
    val out = Code.reindent(flat("""def f(x):
                                   |if x > 0:
                                   |return 1
                                   |else:
                                   |return 2
                                   |
                                   |print(f(3))"""), 0, 6, Lang.Python)
    assertEquals(out, ls("""def f(x):
                           |    if x > 0:
                           |        return 1
                           |    else:
                           |        return 2
                           |
                           |print(f(3))"""))
  }

  test("Python indentation: try/except and brackets") {
    val out = Code.reindent(flat("""try:
                                   |result = compute(a,
                                   |b)
                                   |except ValueError:
                                   |items = [
                                   |1,
                                   |2,
                                   |]
                                   |finally:
                                   |pass"""), 0, 9, Lang.Python)
    assertEquals(out, ls("""try:
                           |    result = compute(a,
                           |                     b)
                           |except ValueError:
                           |    items = [
                           |        1,
                           |        2,
                           |    ]
                           |finally:
                           |    pass"""))
  }

  test("Java indentation: methods, switch, unbraced if") {
    val out = Code.reindent(flat("""public class Main {
                                   |@Override
                                   |public String toString() { return "m"; }
                                   |public static void main(String[] args) {
                                   |int x = 1;
                                   |if (x > 0)
                                   |x++;
                                   |switch (x) {
                                   |case 1:
                                   |foo();
                                   |break;
                                   |default:
                                   |bar();
                                   |}
                                   |}
                                   |}"""), 0, 15, Lang.Java)
    assertEquals(out, ls("""public class Main {
                           |    @Override
                           |    public String toString() { return "m"; }
                           |    public static void main(String[] args) {
                           |        int x = 1;
                           |        if (x > 0)
                           |            x++;
                           |        switch (x) {
                           |            case 1:
                           |                foo();
                           |                break;
                           |            default:
                           |                bar();
                           |        }
                           |    }
                           |}"""))
  }

  test("C++ indentation: Allman braces, continuation, comments, preprocessor") {
    val out = Code.reindent(flat("""#include <iostream>
                                   |/* a
                                   |* note
                                   |*/
                                   |int main()
                                   |{
                                   |int total = 1 +
                                   |2;
                                   |if (total > 2 &&
                                   |total < 9) {
                                   |std::cout << total;
                                   |}
                                   |return 0;
                                   |}"""), 0, 13, Lang.Cpp)
    assertEquals(out, ls("""#include <iostream>
                           |/* a
                           | * note
                           | */
                           |int main()
                           |{
                           |    int total = 1 +
                           |        2;
                           |    if (total > 2 &&
                           |        total < 9) {
                           |        std::cout << total;
                           |    }
                           |    return 0;
                           |}"""))
  }

  test("Python keeps a valid existing level, and lists the levels TAB cycles through") {
    val src = ls("""def f():
                   |    x = 1
                   |y = 2""")
    assertEquals(Code.reindent(src, 0, 2, Lang.Python), src)
    assertEquals(Code.levelsFor(src, 2, Lang.Python), List(4, 0))
    assertEquals(Code.levelsFor(ls("""class A:
                                     |    def f(self):
                                     |        pass
                                     |x"""), 3, Lang.Python), List(4, 0))
    assertEquals(Code.levelsFor(ls("if x:\ny"), 1, Lang.Python), List(4))
  }

  test("indentation of a new line") {
    assertEquals(Code.indentFor(ls("def f():\n"), 1, Lang.Python), 4)
    assertEquals(Code.indentFor(ls("    return 1\n"), 1, Lang.Python), 0)
    assertEquals(Code.indentFor(ls("int f() {\n"), 1, Lang.C), 4)
    assertEquals(Code.indentFor(ls("int f() {\n    x();\n}"), 2, Lang.C), 0)
  }

  test("electric keys") {
    assert(Code.electric("        }", 9, '}', Lang.Java))
    assert(!Code.electric("  x = {}", 8, '}', Lang.Java))
    assert(Code.electric("        else:", 13, ':', Lang.Python))
    assert(!Code.electric("        x = d[k]:", 17, ':', Lang.Python))
    assert(Code.electric("    case 3:", 11, ':', Lang.Cpp))
  }

  test("toggle comments at the common indentation") {
    val py = ls("""def f():
                  |    a = 1
                  |
                  |    b = 2""")
    val c = Code.toggleComment(py, 1, 3, Lang.Python)
    assertEquals(c, ls("""def f():
                         |    # a = 1
                         |
                         |    # b = 2"""))
    assertEquals(Code.toggleComment(c, 1, 3, Lang.Python), py)
    assertEquals(Code.toggleComment(Vector("  int x;", "    y();"), 0, 1, Lang.Java), Vector("  // int x;", "  //   y();"))
  }

  test("matching brackets skip strings and comments") {
    val t = """f(")", g[1]) # (x"""
    assertEquals(Code.bracketPair(t, 1, Lang.Python), Some((1, 11)))
    assertEquals(Code.bracketPair(t, 12, Lang.Python), Some((11, 1)))
    assertEquals(Code.bracketPair("{ a }", 5, Lang.Java), Some((4, 0)))
  }

  test("symbols") {
    val py = Code.symbols(ls("""import os
                               |class Shape:
                               |    def area(self):
                               |        return 0
                               |async def main():
                               |    pass"""), Lang.Python)
    assertEquals(py.map(s => (s.line, s.name, s.kind)), List((1, "Shape", "class"), (2, "area", "method"), (4, "main", "def")))
    val java = Code.symbols(ls("""public class Main {
                                 |    private int n = count(3);
                                 |    public Main() { }
                                 |    public static void main(String[] args) {
                                 |        if (n > 0) {
                                 |            run(n);
                                 |        }
                                 |    }
                                 |}"""), Lang.Java)
    assertEquals(java.map(s => (s.line, s.name, s.kind)), List((0, "Main", "class"), (2, "Main", "method"), (3, "main", "method")))
    val cpp = Code.symbols(ls("""#include <iostream>
                                |struct Point { int x; };
                                |static int square(int v) {
                                |    return v * v;
                                |}
                                |char *dup(const char *s);
                                |int main() {
                                |    std::cout << square(3);
                                |}"""), Lang.Cpp)
    assertEquals(cpp.map(s => (s.line, s.name, s.kind)), List((1, "Point", "struct"), (2, "square", "function"), (6, "main", "function")))
  }

  test("checker: Python indentation errors and brackets") {
    val p = Code.check(ls("""def f(x):
                            |return x
                            |  y = 1
                            |print((1, 2)
                            |s = 'open"""), Lang.Python, "a.py")
    val msgs = p.map(x => (x.line, x.message))
    assert(msgs.contains((1, "Expected an indented block after line 1")), msgs.toString)
    assert(msgs.contains((2, "Unexpected indent")), msgs.toString)
    assert(msgs.exists((l, m) => l == 3 && m.contains("'(' is never closed")), msgs.toString)
    assert(msgs.contains((4, "String literal is not terminated")), msgs.toString)
    assertEquals(Code.check(ls("""def f(x):
                                 |    if x:
                                 |        return 1
                                 |    return 2"""), Lang.Python), Nil)
    val bad = Code.check(ls("""if x:
                              |        a()
                              |    b()"""), Lang.Python)
    assert(bad.exists(_.message == "Unindent does not match any outer indentation level"), bad.toString)
  }

  test("checker: Java and C") {
    val j = Code.check(ls("""public class Hello {
                            |    void f() { int[] a = {1, 2); }
                            |}"""), Lang.Java, "Main.java")
    assert(j.exists(_.message.contains("')' does not match '{'")), j.toString)
    assert(j.exists(p => !p.error && p.message.contains("Hello.java")), j.toString)
    assertEquals(Code.check(ls("""#include <stdio.h>
                                 |int main(void) {
                                 |    printf("%d)\n", 1); /* ( */
                                 |    return 0;
                                 |}"""), Lang.C, "main.c"), Nil)
    assert(Code.check(ls("int x; /* never"), Lang.C).exists(_.message.contains("*/")))
  }

  test("templates for new files") {
    val (j, at) = Code.template("Greeter.java")
    assert(j.startsWith("public class Greeter {"), j)
    assertEquals(j.substring(at - 8, at), " " * 8)
    assertEquals(Code.template("hello.py")._1.linesIterator.next(), "def main():")
    assert(Code.template("algo.cpp")._1.contains("#include <iostream>"))
    assertEquals(Code.template("notes.txt"), ("", 0))
    assert(Code.template("2fast.java")._1.startsWith("public class Main"))
  }
