package flashcards.core.ed

import java.util.regex.{Pattern, PatternSyntaxException}

/** Buffer search with Vim's smartcase: lowercase patterns ignore case. Wraps around the buffer. */
object Search:
  def compile(pat: String, literal: Boolean = false): Option[Pattern] =
    if pat.isEmpty then None
    else
      val src = if literal then Pattern.quote(pat) else vimToJava(pat)
      val visible = if literal then pat else pat.replaceAll("""\\[bBwWsSdD]""", "")
      val flags = if visible.exists(_.isUpper) then 0 else Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE
      try Some(Pattern.compile(src, flags))
      catch case _: PatternSyntaxException => Some(Pattern.compile(Pattern.quote(pat), flags))

  /** Vim's magic regexps (`\(`, `\|`, `\+`, `\<`) to Java's. */
  def vimToJava(p: String): String =
    p.replace("\\(", "\u0001").replace("\\)", "\u0002").replace("\\|", "\u0003").replace("\\+", "\u0004").replace("\\?", "\u0005")
      .replace("\\<", "\\b").replace("\\>", "\\b")
      .replace("\u0001", "(").replace("\u0002", ")").replace("\u0003", "|").replace("\u0004", "+").replace("\u0005", "?")

  /** First match strictly after `from` (forward) or strictly before it (backward), wrapping. */
  def next(text: String, pat: String, from: Int, forward: Boolean, literal: Boolean = false): Option[(Int, Int)] =
    compile(pat, literal).flatMap { re =>
      val m = re.matcher(text)
      val all = Iterator.continually(if m.find() then Some((m.start, m.end)) else None).takeWhile(_.isDefined).flatten
        .filter((a, b) => b > a).take(100000).toVector
      if all.isEmpty then None
      else if forward then all.find(_._1 > from).orElse(all.headOption)
      else all.reverse.find(_._1 < from).orElse(all.lastOption)
    }

  /** Every match in [from, to), for highlighting. */
  def all(text: String, pat: String, from: Int, to: Int): Vector[(Int, Int)] =
    compile(pat).toVector.flatMap { re =>
      val m = re.matcher(text)
      m.region(math.max(0, from), math.min(text.length, to))
      Iterator.continually(if m.find() then Some((m.start, m.end)) else None).takeWhile(_.isDefined).flatten.filter((a, b) => b > a).take(2000).toVector
    }
