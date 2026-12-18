package flashcards.web

import scala.scalajs.js
import org.scalajs.dom

/** Text-to-speech via the Web Speech API (works offline with OS voices). */
object Speech:
  private def synth: js.Dynamic = dom.window.asInstanceOf[js.Dynamic].speechSynthesis

  def available: Boolean = !js.isUndefined(dom.window.asInstanceOf[js.Dynamic].speechSynthesis)

  /** Reduce card markup to something worth reading aloud. */
  def plain(text: String): String =
    text
      .replaceAll("""!\[[^\]]*\]\([^)]*\)""", " ")
      .replaceAll("""\[([^\]]*)\]\([^)]*\)""", "$1")
      .replaceAll("""\{\{c\d+::([^}]*?)(::[^}]*)?\}\}""", "$1")
      .replaceAll("""[*_`#>|~]""", " ")
      .replaceAll("""\s+""", " ")
      .trim

  def say(text: String, lang: Option[String]): Unit =
    if !available then Toasts.info("Speech is not supported in this browser")
    else
      synth.cancel()
      val u = js.Dynamic.newInstance(dom.window.asInstanceOf[js.Dynamic].SpeechSynthesisUtterance)(plain(text))
      lang.foreach(l => u.lang = l)
      synth.speak(u)
