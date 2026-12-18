package flashcards.core

/** Cloze deletions in Anki-compatible syntax: `{{c1::answer}}` or `{{c1::answer::hint}}`. */
object Cloze:
  private val Pattern = """\{\{c(\d+)::(.*?)(?:::(.*?))?\}\}""".r

  final case class Deletion(number: Int, answer: String, hint: Option[String])

  def deletions(text: String): List[Deletion] =
    Pattern.findAllMatchIn(text).map(m => Deletion(m.group(1).toInt, m.group(2), Option(m.group(3)).filter(_.nonEmpty))).toList

  def numbers(text: String): List[Int] = deletions(text).map(_.number).distinct.sorted

  def isValid(text: String): Boolean = numbers(text).nonEmpty

  /**
   * Render cloze text for card variant `n`. On the question side the active deletion is masked;
   * on the answer side it is wrapped in a marker the markup renderer highlights. Other deletions
   * always show their answer.
   */
  def render(text: String, n: Int, revealed: Boolean): String =
    Pattern.replaceAllIn(
      text,
      m =>
        val num    = m.group(1).toInt
        val answer = m.group(2)
        val hint   = Option(m.group(3)).filter(_.nonEmpty)
        val out =
          if num != n then answer
          else if revealed then s"${Markup.ClozeOpen}$answer${Markup.ClozeClose}"
          else s"${Markup.ClozeOpen}[${hint.getOrElse("…")}]${Markup.ClozeClose}"
        scala.util.matching.Regex.quoteReplacement(out)
    )

  /** The text that should be typed / revealed for variant n. */
  def answerFor(text: String, n: Int): String = deletions(text).filter(_.number == n).map(_.answer).mkString(", ")

  /** Next unused cloze number, handy for an editor's "insert cloze" button. */
  def nextNumber(text: String): Int = numbers(text).maxOption.getOrElse(0) + 1
