package flashcards.core

/**
 * A small, safe Markdown subset rendered to HTML. Everything is HTML-escaped first, so user content can
 * never inject markup or script; only the constructs below are turned back into tags.
 *
 * Supported: `# headings`, `**bold**`, `*italic*`, `~~strike~~`, `` `code` ``, fenced ``` blocks,
 * `- bullet` / `1. numbered` lists, `> quotes`, `[links](https://…)`, `![images](https://… or data:image/…)`,
 * `==highlight==`, and line breaks.
 */
object Markup:
  // private-use code points used to carry cloze markers through escaping
  val ClozeOpen  = "\uE000"
  val ClozeClose = "\uE001"

  def escape(s: String): String =
    val sb = new StringBuilder(s.length + 16)
    s.foreach {
      case '&'  => sb ++= "&amp;"
      case '<'  => sb ++= "&lt;"
      case '>'  => sb ++= "&gt;"
      case '"'  => sb ++= "&quot;"
      case '\'' => sb ++= "&#39;"
      case c    => sb += c
    }
    sb.toString

  private val CodeSpan = "`([^`]+)`".r
  private val Image    = """!\[([^\]]*)\]\((https?://[^\s)]+|data:image/(?:png|jpeg|webp|gif);base64,[A-Za-z0-9+/=]+)\)""".r
  private val Link     = """\[([^\]]+)\]\((https?://[^\s)]+)\)""".r
  private val Wiki     = """\[\[([^\[\]|]{1,200})(?:\|([^\[\]]{1,200}))?\]\]""".r
  private val Bold     = """\*\*(.+?)\*\*""".r
  private val Italic   = """(?<![\w*])\*(?!\s)(.+?)(?<!\s)\*(?![\w*])""".r
  private val Under    = """(?<![\w_])_(?!\s)(.+?)(?<!\s)_(?![\w_])""".r
  private val Strike   = """~~(.+?)~~""".r
  private val Mark     = """==(.+?)==""".r

  private def q(s: String) = scala.util.matching.Regex.quoteReplacement(s)

  private def inline(escaped: String): String =
    // protect code spans from further formatting
    val codes = scala.collection.mutable.ArrayBuffer.empty[String]
    var t = CodeSpan.replaceAllIn(escaped, m => { codes += m.group(1); q(s"\uE010${codes.length - 1}\uE011") })
    t = Wiki.replaceAllIn(t, m => {
      val target = m.group(1).trim
      val label  = Option(m.group(2)).map(_.trim).filter(_.nonEmpty).getOrElse(target)
      q(s"""<a class="wikilink" href="#/browse?q=${urlEncode("\"" + unescape(target) + "\"")}">$label</a>""")
    })
    t = Image.replaceAllIn(t, m => q(s"""<img alt="${m.group(1)}" src="${m.group(2)}" loading="lazy">"""))
    t = Link.replaceAllIn(t, m => q(s"""<a href="${m.group(2)}" target="_blank" rel="noopener noreferrer">${m.group(1)}</a>"""))
    t = Bold.replaceAllIn(t, m => q(s"<strong>${m.group(1)}</strong>"))
    t = Italic.replaceAllIn(t, m => q(s"<em>${m.group(1)}</em>"))
    t = Under.replaceAllIn(t, m => q(s"<em>${m.group(1)}</em>"))
    t = Strike.replaceAllIn(t, m => q(s"<del>${m.group(1)}</del>"))
    t = Mark.replaceAllIn(t, m => q(s"<mark>${m.group(1)}</mark>"))
    t = t.replace(ClozeOpen, "<span class=\"cloze\">").replace(ClozeClose, "</span>")
    """\uE010(\d+)\uE011""".r.replaceAllIn(t, m => q(s"<code>${codes(m.group(1).toInt)}</code>"))

  def toHtml(src: String): String =
    val lines = escape(src.replace("\r\n", "\n")).split("\n", -1).toList
    val out   = new StringBuilder
    var list: Option[String] = None
    var para  = List.empty[String]

    def flushPara(): Unit =
      if para.nonEmpty then
        out ++= "<p>" + para.reverse.map(inline).mkString("<br>") + "</p>"
        para = Nil
    def closeList(): Unit = list.foreach { tag => out ++= s"</$tag>"; list = None }
    def openList(tag: String): Unit =
      if !list.contains(tag) then
        closeList(); out ++= s"<$tag>"; list = Some(tag)

    var rest = lines
    while rest.nonEmpty do
      val line    = rest.head
      val trimmed = line.trim
      rest = rest.tail
      if trimmed.startsWith("```") then
        flushPara(); closeList()
        val (code, after) = rest.span(l => !l.trim.startsWith("```"))
        out ++= "<pre><code>" + code.mkString("\n") + "</code></pre>"
        rest = after.drop(1)
      else if trimmed.isEmpty then
        flushPara(); closeList()
      else if trimmed.matches("^#{1,4} .*") then
        flushPara(); closeList()
        val level = trimmed.takeWhile(_ == '#').length
        out ++= s"<h${level + 2}>" + inline(trimmed.drop(level).trim) + s"</h${level + 2}>"
      else if trimmed.matches("^[-*+] .*") then
        flushPara(); openList("ul")
        out ++= "<li>" + inline(trimmed.drop(2)) + "</li>"
      else if trimmed.matches("^\\d+[.)] .*") then
        flushPara(); openList("ol")
        out ++= "<li>" + inline(trimmed.dropWhile(_ != ' ').trim) + "</li>"
      else if trimmed.startsWith("&gt; ") || trimmed == "&gt;" then
        flushPara(); closeList()
        out ++= "<blockquote>" + inline(trimmed.stripPrefix("&gt;").trim) + "</blockquote>"
      else
        closeList()
        para = line :: para
    flushPara(); closeList()
    out.toString

  private def unescape(s: String): String =
    s.replace("&quot;", "\"").replace("&#39;", "'").replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&")

  /** Percent-encoding (UTF-8) of everything but unreserved characters; safe inside an attribute. */
  def urlEncode(s: String): String =
    s.getBytes("UTF-8").map { b =>
      val c = (b & 0xff).toChar
      if c.isLetterOrDigit && c < 128 || "-_.~".contains(c) then c.toString else f"%%${b & 0xff}%02X"
    }.mkString

  /** Plain text for list views / search snippets. */
  def toPlain(src: String, maxLen: Int = 120): String =
    val noCloze = """\{\{c\d+::(.*?)(?:::.*?)?\}\}""".r.replaceAllIn(src, m => q(m.group(1)))
    val noWiki  = Wiki.replaceAllIn(noCloze, m => q(Option(m.group(2)).getOrElse(m.group(1)).trim))
    val flat    = noWiki.replaceAll("""[*_~`#>=]+""", "").replaceAll("""!?\[([^\]]*)\]\([^)]*\)""", "$1").replaceAll("\\s+", " ").trim
    if flat.length <= maxLen then flat else flat.take(maxLen - 1) + "…"
