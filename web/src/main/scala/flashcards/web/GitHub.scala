package flashcards.web

import org.scalajs.dom
import org.scalajs.dom.{Headers, HttpMethod, RequestInit}

import scala.concurrent.Future
import scala.concurrent.ExecutionContext.Implicits.global
import scala.scalajs.js

/**
 * Minimal GitHub REST client (Contents API) for reading and committing the encrypted vault file,
 * and the plain-text files the scratch editor pushes on purpose (`SPC g w`). The vault itself only
 * ever leaves the browser as ciphertext.
 */
object GitHub:
  final case class RemoteFile(content: String, sha: String)
  final class GitHubError(val status: Int, msg: String) extends Exception(msg)

  private val Api = "https://api.github.com"

  private def headers(token: String): Headers =
    val h = new Headers()
    h.append("Accept", "application/vnd.github+json")
    h.append("X-GitHub-Api-Version", "2022-11-28")
    if token.nonEmpty then h.append("Authorization", s"Bearer $token")
    h

  private def enc(path: String) = path.split("/").map(p => js.URIUtils.encodeURIComponent(p)).mkString("/")

  private def fail(resp: dom.Response): Future[Nothing] =
    resp.text().toFuture.flatMap { body =>
      val msg = scala.util.Try(js.JSON.parse(body).message.asInstanceOf[String]).getOrElse(body.take(200))
      val hint = resp.status match
        case 401 => " — the token is invalid or expired."
        case 403 => " — the token lacks 'Contents: write' permission on this repository (or rate limited)."
        case 404 => " — repository, branch or file not found (or the token cannot see a private repo)."
        case 409 => " — the file changed on GitHub; pull first."
        case 422 => " — invalid request (does the branch exist?)."
        case _   => ""
      Future.failed(new GitHubError(resp.status, s"GitHub ${resp.status}: $msg$hint"))
    }

  /** Fetch a file. Returns None when it does not exist. */
  def get(owner: String, repo: String, branch: String, path: String, token: String): Future[Option[RemoteFile]] =
    val init = new RequestInit {}
    init.headers = headers(token)
    init.cache = dom.RequestCache.`no-store`
    dom.fetch(s"$Api/repos/${enc(owner)}/${enc(repo)}/contents/${enc(path)}?ref=${js.URIUtils.encodeURIComponent(branch)}", init).toFuture.flatMap { resp =>
      if resp.status == 404 then Future.successful(None)
      else if !resp.ok then fail(resp)
      else
        resp.json().toFuture.flatMap { j =>
          val d = j.asInstanceOf[js.Dynamic]
          val sha = d.sha.asInstanceOf[String]
          val b64 = d.content.asInstanceOf[js.UndefOr[String]].getOrElse("").replace("\n", "")
          if b64.nonEmpty then Future.successful(Some(RemoteFile(WebCrypto.fromUtf8(WebCrypto.fromBase64(b64)), sha)))
          else
            // files > 1 MB: fetch the raw blob
            val raw = new RequestInit {}
            val h   = headers(token)
            h.set("Accept", "application/vnd.github.raw+json")
            raw.headers = h
            dom.fetch(s"$Api/repos/${enc(owner)}/${enc(repo)}/git/blobs/$sha", raw).toFuture.flatMap(r => if r.ok then r.text().toFuture.map(t => Some(RemoteFile(t, sha))) else fail(r))
        }
    }

  /** Create or update a file; returns the new blob sha. `sha` must be the current one when updating. */
  def put(owner: String, repo: String, branch: String, path: String, token: String, content: String, sha: Option[String], message: String): Future[String] =
    val body = js.Dynamic.literal(message = message, content = WebCrypto.toBase64(WebCrypto.utf8(content)), branch = branch)
    sha.foreach(s => body.updateDynamic("sha")(s))
    val init = new RequestInit {}
    init.method = HttpMethod.PUT
    init.headers = headers(token)
    init.body = js.JSON.stringify(body)
    dom.fetch(s"$Api/repos/${enc(owner)}/${enc(repo)}/contents/${enc(path)}", init).toFuture.flatMap { resp =>
      if !resp.ok then fail(resp)
      else resp.json().toFuture.map(j => j.asInstanceOf[js.Dynamic].content.sha.asInstanceOf[String])
    }

  /** Create or update a file; returns the new blob sha and the commit sha. */
  def putFile(owner: String, repo: String, branch: String, path: String, token: String, content: String, sha: Option[String], message: String): Future[(String, String)] =
    val body = js.Dynamic.literal(message = message, content = WebCrypto.toBase64(WebCrypto.utf8(content)), branch = branch)
    sha.foreach(s => body.updateDynamic("sha")(s))
    val init = new RequestInit {}
    init.method = HttpMethod.PUT
    init.headers = headers(token)
    init.body = js.JSON.stringify(body)
    dom.fetch(s"$Api/repos/${enc(owner)}/${enc(repo)}/contents/${enc(path)}", init).toFuture.flatMap { resp =>
      if !resp.ok then fail(resp)
      else resp.json().toFuture.map { j =>
        val d = j.asInstanceOf[js.Dynamic]
        (d.content.sha.asInstanceOf[String], scala.util.Try(d.commit.sha.asInstanceOf[String]).getOrElse(""))
      }
    }

  /** Every file path on a branch (one request; GitHub truncates past 100,000 entries). */
  def listFiles(owner: String, repo: String, branch: String, token: String): Future[List[String]] =
    val init = new RequestInit {}
    init.headers = headers(token)
    init.cache = dom.RequestCache.`no-store`
    dom.fetch(s"$Api/repos/${enc(owner)}/${enc(repo)}/git/trees/${js.URIUtils.encodeURIComponent(branch)}?recursive=1", init).toFuture.flatMap { resp =>
      if !resp.ok then fail(resp)
      else resp.json().toFuture.map { j =>
        j.asInstanceOf[js.Dynamic].tree.asInstanceOf[js.Array[js.Dynamic]].toList
          .filter(_.`type`.asInstanceOf[String] == "blob")
          .map(_.path.asInstanceOf[String])
      }
    }

  /** Check that a token can see the repository; returns whether it can push. */
  def checkAccess(owner: String, repo: String, token: String): Future[Boolean] =
    val init = new RequestInit {}
    init.headers = headers(token)
    dom.fetch(s"$Api/repos/${enc(owner)}/${enc(repo)}", init).toFuture.flatMap { resp =>
      if !resp.ok then fail(resp)
      else resp.json().toFuture.map(j => scala.util.Try(j.asInstanceOf[js.Dynamic].permissions.push.asInstanceOf[Boolean]).getOrElse(false))
    }

  /** Guess owner/repo when the app is served from `<owner>.github.io/<repo>/`. */
  def guessFromLocation(): Option[(String, String)] =
    val host = dom.window.location.hostname
    if host.endsWith(".github.io") then
      val owner = host.stripSuffix(".github.io")
      val repo  = dom.window.location.pathname.split("/").filter(_.nonEmpty).headOption.getOrElse(s"$owner.github.io")
      Some(owner -> repo)
    else None
