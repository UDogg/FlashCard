package flashcards.web

import flashcards.core.Envelope
import org.scalajs.dom
import upickle.default.*

import scala.util.Try

/**
 * Browser persistence. Vaults are only ever stored encrypted (the same envelope format as files in the
 * repo). A small unencrypted index remembers which vaults exist on this device.
 */
object LocalStore:
  final case class Entry(id: String, label: String, updatedAt: Double, origin: String = "") derives ReadWriter

  private val IndexKey = "flashvault.index"
  private def vaultKey(id: String) = s"flashvault.vault.$id"
  private def tokenKey(id: String) = s"flashvault.token.$id"
  private val ls = dom.window.localStorage

  def index: List[Entry] = Option(ls.getItem(IndexKey)).flatMap(j => Try(read[List[Entry]](j)).toOption).getOrElse(Nil).sortBy(-_.updatedAt)

  def put(id: String, label: String, origin: String, env: Envelope): Unit =
    ls.setItem(vaultKey(id), Envelope.toJson(env))
    val e = Entry(id, label, scalajs.js.Date.now(), origin)
    ls.setItem(IndexKey, write(e :: index.filterNot(_.id == id)))

  def get(id: String): Option[Envelope] = Option(ls.getItem(vaultKey(id))).flatMap(j => Envelope.parse(j).toOption)

  def remove(id: String): Unit =
    ls.removeItem(vaultKey(id))
    ls.removeItem(tokenKey(id))
    ls.setItem(IndexKey, write(index.filterNot(_.id == id)))

  /** The GitHub token, encrypted with the vault key (never stored in the vault itself). */
  def putToken(id: String, env: Envelope): Unit = ls.setItem(tokenKey(id), Envelope.toJson(env))
  def getToken(id: String): Option[Envelope]     = Option(ls.getItem(tokenKey(id))).flatMap(j => Envelope.parse(j).toOption)
  def removeToken(id: String): Unit              = ls.removeItem(tokenKey(id))

  def pref(key: String): Option[String]       = Option(ls.getItem(s"flashvault.pref.$key"))
  def setPref(key: String, v: String): Unit   = ls.setItem(s"flashvault.pref.$key", v)
