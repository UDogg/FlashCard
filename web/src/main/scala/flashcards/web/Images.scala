package flashcards.web

import org.scalajs.dom

import scala.concurrent.{Future, Promise}
import scala.scalajs.js

/**
 * Pasted / dropped images are downscaled in the browser and embedded in the
 * card as a `data:` URL, so they are encrypted inside the vault with
 * everything else — no external hosting.
 */
object Images:
  val MaxSide  = 1024
  val MaxBytes = 400 * 1024

  def isImage(f: dom.File): Boolean = f.`type`.startsWith("image/")

  def toDataUrl(file: dom.File): Future[String] =
    val p      = Promise[String]()
    val reader = new dom.FileReader()
    reader.onload = _ =>
      val img = dom.document.createElement("img").asInstanceOf[dom.HTMLImageElement]
      img.addEventListener("load", (_: dom.Event) => p.trySuccess(shrink(img)))
      img.addEventListener("error", (_: dom.Event) => p.tryFailure(new Exception("That file could not be read as an image")))
      img.src = reader.result.asInstanceOf[String]
    reader.onerror = _ => p.tryFailure(new Exception("Could not read the file"))
    reader.readAsDataURL(file)
    p.future

  private def shrink(img: dom.HTMLImageElement): String =
    val scale  = math.min(1.0, MaxSide.toDouble / math.max(img.naturalWidth, img.naturalHeight).max(1))
    val canvas = dom.document.createElement("canvas").asInstanceOf[dom.HTMLCanvasElement]
    canvas.width = (img.naturalWidth * scale).round.toInt.max(1)
    canvas.height = (img.naturalHeight * scale).round.toInt.max(1)
    canvas.getContext("2d").asInstanceOf[dom.CanvasRenderingContext2D].drawImage(img, 0, 0, canvas.width, canvas.height)
    def encode(q: Double): String =
      val webp = canvas.toDataURL("image/webp", q)
      if webp.startsWith("data:image/webp") then webp else canvas.toDataURL("image/jpeg", q)
    Iterator(0.85, 0.7, 0.55, 0.4).map(encode).find(_.length * 3 / 4 <= MaxBytes).getOrElse(encode(0.3))

  /** Insert text at the caret of a textarea and return the new value. */
  def insertAtCaret(ta: dom.HTMLTextAreaElement, text: String): String =
    val v    = ta.value
    val a    = ta.selectionStart
    val b    = ta.selectionEnd
    val next = v.substring(0, a) + text + v.substring(b)
    ta.value = next
    ta.selectionStart = a + text.length
    ta.selectionEnd = a + text.length
    next

  def files(list: dom.FileList): List[dom.File] =
    if list == null then Nil else (0 until list.length).map(list(_)).toList

  def fromClipboard(e: dom.ClipboardEvent): List[dom.File] =
    val dt = e.clipboardData
    if dt == null || js.isUndefined(dt.asInstanceOf[js.Dynamic].files) then Nil
    else files(dt.asInstanceOf[js.Dynamic].files.asInstanceOf[dom.FileList]).filter(isImage)
