package flashcards.web

import com.raquo.laminar.api.L.*
import flashcards.core.Vault
import org.scalajs.dom
import org.scalajs.dom.{Headers, HttpMethod, RequestInit}

import scala.concurrent.Future
import scala.concurrent.ExecutionContext.Implicits.global
import scala.scalajs.js

/**
 * Client for the desktop app's loopback storage API (see `LocalServer.java`). When the web app is
 * opened by FlashVault Desktop, vaults are additionally saved as encrypted files in the local data
 * folder — the same envelope format as files in the repository.
 */
object DesktopApi:
  final case class FileInfo(name: String, size: Double, modified: Double)

  /**
   * In the Android app the same storage is offered by a JavaScript bridge (`FlashVaultNative`,
   * see `android/…/NativeBridge.java`) instead of the loopback HTTP API.
   */
  private val native: Option[js.Dynamic] =
    val n = dom.window.asInstanceOf[js.Dynamic].FlashVaultNative
    Option.when(!js.isUndefined(n) && n != null)(n)
  def isNative: Boolean = native.isDefined

  /** "desktop" or "android" once the storage answered. */
  val platform: Var[String] = Var("")

  private def nativeCall[A](f: js.Dynamic => A): Future[A] =
    Future.fromTry(scala.util.Try(f(native.get)))

  /** Hand a file to the user: share/save sheet on Android, a download elsewhere. Returns false if not native. */
  def saveFile(filename: String, mime: String, content: String): Boolean =
    native.exists { n => n.saveFile(filename, mime, content); true }

  def revealLabel: String = if isNative then "Share vault files" else "Show vault files"

  private val TokenKey = "flashvault.desktop.token"

  /** The per-launch token, handed over in `?desktop=…` and then kept only for this tab. */
  val token: Option[String] =
    val params = new dom.URLSearchParams(dom.window.location.search)
    Option(params.get("desktop")).filter(_.nonEmpty) match
      case Some(t) =>
        dom.window.sessionStorage.setItem(TokenKey, t)
        dom.window.history.replaceState(null, "", dom.window.location.pathname + dom.window.location.hash)
        Some(t)
      case None => Option(dom.window.sessionStorage.getItem(TokenKey)).filter(_.nonEmpty)

  /** The data folder when running inside the desktop app (set once the API answered). */
  val dataDir: Var[Option[String]] = Var(None)
  def enabled: Boolean             = dataDir.now().nonEmpty

  private def headers(): Headers =
    val h = new Headers()
    token.foreach(t => h.append("X-FlashVault-Token", t))
    h

  private def call(method: HttpMethod, path: String, body: Option[String] = None): Future[dom.Response] =
    val init = new RequestInit {}
    init.method = method
    init.headers = headers()
    init.cache = dom.RequestCache.`no-store`
    body.foreach(b => init.body = b)
    dom.fetch(path, init).toFuture

  def probe(): Future[Option[String]] =
    if isNative then
      nativeCall { n =>
        val info = js.JSON.parse(n.info().asInstanceOf[String])
        platform.set(info.platform.asInstanceOf[String])
        Option(info.dataDir.asInstanceOf[String])
      }.recover { case _ => None }.map { d => dataDir.set(d); d }
    else if token.isEmpty then Future.successful(None)
    else
      call(HttpMethod.GET, "api/info").flatMap { r =>
        if r.ok then r.json().toFuture.map(j => Option(j.asInstanceOf[js.Dynamic].dataDir.asInstanceOf[String]))
        else Future.successful(None)
      }.recover { case _ => None }.map { d => if d.nonEmpty then platform.set("desktop"); dataDir.set(d); d }

  def list(): Future[List[FileInfo]] =
    val json: Future[js.Any] =
      if isNative then nativeCall(n => js.JSON.parse(n.list().asInstanceOf[String]))
      else call(HttpMethod.GET, "api/vaults").flatMap(_.json().toFuture)
    json.map { j =>
      j.asInstanceOf[js.Array[js.Dynamic]].toList.map(d => FileInfo(d.name.asInstanceOf[String], d.size.asInstanceOf[Double], d.modified.asInstanceOf[Double]))
    }

  def read(name: String): Future[String] =
    if isNative then
      nativeCall(n => Option(n.read(name).asInstanceOf[String])).flatMap {
        case Some(t) => Future.successful(t)
        case None    => Future.failed(new Exception(s"Could not read $name"))
      }
    else call(HttpMethod.GET, s"api/vaults/${js.URIUtils.encodeURIComponent(name)}").flatMap { r =>
      if r.ok then r.text().toFuture else Future.failed(new Exception(s"Could not read $name (${r.status})"))
    }

  def write(name: String, json: String): Future[Unit] =
    if isNative then
      nativeCall(_.write(name, json).asInstanceOf[String]).flatMap { err =>
        if err == null || err.isEmpty then Future.successful(()) else Future.failed(new Exception(s"Saving $name failed: $err"))
      }
    else call(HttpMethod.PUT, s"api/vaults/${js.URIUtils.encodeURIComponent(name)}", Some(json)).flatMap { r =>
      if r.ok then Future.successful(()) else r.text().toFuture.flatMap(t => Future.failed(new Exception(s"Saving $name failed (${r.status}): ${t.take(160)}")))
    }

  def reveal(): Unit =
    if isNative then native.foreach(_.reveal())
    else call(HttpMethod.POST, "api/reveal", Some("")).foreach(_ => ())

  private def rememberedKey(id: String) = s"flashvault.file.$id"

  /** Choose (and remember) the file a vault is saved to; never reuses another vault's file name. */
  def fileFor(v: Vault, existing: Set[String]): String =
    Option(dom.window.localStorage.getItem(rememberedKey(v.id))).filter(_.nonEmpty).getOrElse {
      val base = Ui.slug(v.name)
      val name = Iterator.from(1).map(i => if i == 1 then s"$base.vault.json" else s"$base-$i.vault.json").find(n => !existing.contains(n)).get
      remember(v.id, name)
      name
    }

  def remember(vaultId: String, file: String): Unit = dom.window.localStorage.setItem(rememberedKey(vaultId), file)
