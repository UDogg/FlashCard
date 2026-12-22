package flashcards.web

import com.raquo.laminar.api.L.*
import flashcards.core.*
import org.scalajs.dom

import scala.concurrent.Future
import scala.concurrent.ExecutionContext.Implicits.global
import scala.scalajs.js
import scala.util.Failure

enum SaveState:
  case Saved, Dirty, Saving
  case Failed(msg: String)

enum SyncState:
  case Off, Idle, Busy
  case Done(at: Double, what: String)
  case Failed(msg: String)

/** An unlocked vault. Holds the decrypted data, the derived key, and handles saving and GitHub sync. */
final class Session(initial: Vault, private var vkey: WebCrypto.VaultKey, private var passphrase: String, val origin: String):
  val vault: Var[Vault]         = Var(initial)
  val saveState: Var[SaveState] = Var(SaveState.Saved)
  val syncState: Var[SyncState] = Var(if initial.settings.sync.isConfigured then SyncState.Idle else SyncState.Off)
  val hasToken: Var[Boolean]    = Var(false)
  val canUndo: Var[Option[String]] = Var(None)

  private var token: Option[String] = None
  private var undoStack             = List.empty[(String, Vault)]
  private var saveTimer: Option[Int] = None
  private var pushTimer: Option[Int] = None
  private var remoteSha: Option[String] = None
  /** In the desktop app: the encrypted file in the data folder this vault is saved to. */
  val desktopFile: Var[Option[String]] = Var(None)

  def now: Vault          = vault.now()
  def id: String          = now.id
  def iterations: Int     = vkey.iterations
  def clock: DayClock     = DayClock(-new js.Date().getTimezoneOffset().toInt, now.settings.dayStartHour)
  def checkPassphrase(p: String): Boolean = p == passphrase

  // ---- mutations ---------------------------------------------------------------------------------

  /** Apply a change, remember it for undo and schedule an encrypted save. */
  def update(label: String)(f: Vault => Vault): Unit =
    val before = now
    val after  = f(before)
    if after ne before then
      undoStack = ((label, before) :: undoStack).take(50)
      canUndo.set(Some(label))
      vault.set(after)
      scheduleSave()

  /** Apply a change without an undo entry (note edits from the scratch editor, which has its own undo). */
  def updateQuiet(f: Vault => Vault): Unit =
    val after = f(now)
    if after ne now then
      vault.set(after)
      scheduleSave()

  def undo(): Option[String] =
    undoStack match
      case (label, prev) :: rest =>
        undoStack = rest
        canUndo.set(rest.headOption.map(_._1))
        // notes are edited outside the undo stack: undoing a card change must not roll them back
        val notes = if label.startsWith("note") then prev.notes else now.notes
        vault.set(prev.copy(notes = notes, updatedAt = js.Date.now().toLong))
        scheduleSave()
        Some(label)
      case Nil => None

  /** Replace the vault without an undo entry (e.g. after a merge from GitHub). */
  def replace(v: Vault): Unit =
    vault.set(v)
    scheduleSave()

  // ---- local persistence -------------------------------------------------------------------------

  private def scheduleSave(): Unit =
    saveState.set(SaveState.Dirty)
    saveTimer.foreach(dom.window.clearTimeout)
    saveTimer = Some(dom.window.setTimeout(() => { saveNow(); () }, 600))
    if now.settings.sync.autoPush && token.nonEmpty && now.settings.sync.isConfigured then
      pushTimer.foreach(dom.window.clearTimeout)
      pushTimer = Some(dom.window.setTimeout(() => { push(); () }, 8000))

  def saveNow(): Future[Unit] =
    saveTimer.foreach(dom.window.clearTimeout)
    saveTimer = None
    saveState.set(SaveState.Saving)
    val v = now
    WebCrypto.encrypt(vkey, Codec.vaultToJson(v)).flatMap { env =>
      LocalStore.put(v.id, v.name, origin, env)
      desktopFile.now() match
        case Some(f) => DesktopApi.write(f, Envelope.toJson(env))
        case None    => Future.successful(())
    }.map { _ =>
      if saveState.now() == SaveState.Saving then saveState.set(SaveState.Saved)
    }.recover { case e =>
      saveState.set(SaveState.Failed(e.getMessage))
      Toasts.error(s"Could not save: ${e.getMessage}")
    }

  def encryptedFile(): Future[String] = WebCrypto.encrypt(vkey, Codec.vaultToJson(now)).map(Envelope.toJson)

  def changePassphrase(newPass: String): Future[Unit] =
    WebCrypto.newKey(newPass, vkey.iterations).flatMap { k =>
      vkey = k
      passphrase = newPass
      update("change passphrase")(v => VaultOps.log(v, js.Date.now().toLong, "vault.passwd", "passphrase changed"))
      token.foreach(storeToken)
      saveNow()
    }

  // ---- GitHub token ------------------------------------------------------------------------------

  def loadToken(): Future[Unit] =
    LocalStore.getToken(id) match
      case None => Future.successful(())
      case Some(env) =>
        WebCrypto.decrypt(vkey, env).map { t => token = Some(t); hasToken.set(true) }
          .recover { case _ => LocalStore.removeToken(id) } // encrypted with an old passphrase: forget it

  private def storeToken(t: String): Unit =
    WebCrypto.encrypt(vkey, t).foreach(env => LocalStore.putToken(id, env))

  def setToken(t: String): Unit =
    if t.trim.isEmpty then
      token = None; hasToken.set(false); LocalStore.removeToken(id)
    else
      token = Some(t.trim); hasToken.set(true); storeToken(t.trim)

  def tokenValue: String = token.getOrElse("")

  // ---- GitHub sync -------------------------------------------------------------------------------

  private def decryptAny(json: String): Future[Vault] =
    Envelope.parse(json) match
      case Left(err) => Future.failed(new Exception(err))
      case Right(env) =>
        val sameKey = env.kdf.salt == vkey.salt && env.kdf.iterations == vkey.iterations
        val plain   = if sameKey then WebCrypto.decrypt(vkey, env) else WebCrypto.open(passphrase, env).map(_._2)
        plain.flatMap(j => Codec.vaultFromJson(j).fold(e => Future.failed(new Exception(e)), Future.successful))

  /** Merge another encrypted copy (e.g. an uploaded file) into this vault. Same passphrase required. */
  def mergeEncrypted(json: String, label: String): Future[(Int, Int)] =
    decryptAny(json).map { other =>
      val before = now.cards.size
      if other.id != now.id then throw new Exception("That file is a different vault (ids differ). Use import instead.")
      update(s"merge $label")(v => VaultOps.log(Merge.merge(v, other), js.Date.now().toLong, "vault.merge", label))
      (now.cards.size - before, other.cards.size)
    }

  private def target = now.settings.sync

  /** Pull from GitHub and merge into the local vault. */
  def pull(): Future[Unit] =
    if !target.isConfigured then Future.failed(new Exception("Configure the repository first"))
    else
      syncState.set(SyncState.Busy)
      val t = target
      GitHub.get(t.owner, t.repo, t.branch, t.path, tokenValue).flatMap {
        case None =>
          syncState.set(SyncState.Done(js.Date.now(), "nothing on GitHub yet"))
          Future.successful(())
        case Some(file) =>
          decryptAny(file.content).map { remote =>
            remoteSha = Some(file.sha)
            if remote.id != now.id then throw new Exception(s"${t.path} on GitHub is a different vault. Choose another path.")
            val merged = Merge.merge(now, remote)
            if Codec.vaultToJson(merged) != Codec.vaultToJson(now) then replace(merged)
            syncState.set(SyncState.Done(js.Date.now(), "pulled"))
          }
      }.andThen { case Failure(e) => syncState.set(SyncState.Failed(e.getMessage)) }

  /** Merge with whatever is on GitHub, then commit the encrypted result. */
  def push(): Future[Unit] =
    pushTimer.foreach(dom.window.clearTimeout)
    pushTimer = None
    if !target.isConfigured then Future.failed(new Exception("Configure the repository first"))
    else if token.isEmpty then Future.failed(new Exception("Add a GitHub token to push"))
    else
      syncState.set(SyncState.Busy)
      val t = target
      def attempt(retries: Int): Future[Unit] =
        GitHub.get(t.owner, t.repo, t.branch, t.path, tokenValue).flatMap { existing =>
          val merged: Future[Vault] = existing match
            case Some(f) if !remoteSha.contains(f.sha) =>
              decryptAny(f.content).map { remote =>
                if remote.id != now.id then throw new Exception(s"${t.path} on GitHub is a different vault. Choose another path.")
                Merge.merge(now, remote)
              }
            case _ => Future.successful(now)
          merged.flatMap { m =>
            if Codec.vaultToJson(m) != Codec.vaultToJson(now) then replace(m)
            encryptedFile().flatMap { content =>
              val msg = s"Update encrypted vault (${now.cards.size} cards)"
              GitHub.put(t.owner, t.repo, t.branch, t.path, tokenValue, content, existing.map(_.sha), msg)
            }
          }.map { sha =>
            remoteSha = Some(sha)
            syncState.set(SyncState.Done(js.Date.now(), "pushed"))
          }
        }.recoverWith {
          case e: GitHub.GitHubError if e.status == 409 && retries > 0 => attempt(retries - 1)
        }
      attempt(2).andThen { case Failure(e) => syncState.set(SyncState.Failed(e.getMessage)) }

  // ---- plain-text files in the repository (the scratch editor's SPC g w / :Gread) ----------------

  /** "owner/repo@branch" once sync is set up: where the editor pushes files. */
  def repoLabel: Option[String] =
    val t = target
    Option.when(t.isConfigured)(s"${t.owner}/${t.repo}@${t.branch}")

  private val binaryExt = Set("png", "jpg", "jpeg", "gif", "webp", "ico", "bmp", "pdf", "zip", "gz", "tgz", "xz", "7z", "jar", "apk", "aab",
    "dmg", "exe", "msi", "so", "dylib", "dll", "class", "o", "a", "woff", "woff2", "ttf", "otf", "keystore", "jks", "p12", "mp3", "mp4", "wav",
    "ogg", "mov", "sqlite", "db", "bin")

  private def ext(path: String) = path.split("/").last match
    case n if n.contains('.') => n.substring(n.lastIndexOf('.') + 1).toLowerCase
    case _ => ""

  private def plainPathError(path: String): Option[String] =
    if path == target.path || path.endsWith(".vault.json") then Some(s"$path is an encrypted vault file; pick another path")
    else if binaryExt.contains(ext(path)) then Some(s"$path looks like a binary file; the editor handles text only")
    else None

  /**
   * Commit `text` to `path` as plain text. `expectSha` is the copy the editor last pushed or read;
   * if GitHub has another, nothing is written unless `force`. Returns (blob sha, commit sha or
   * "unchanged").
   */
  def pushPlain(path: String, text: String, expectSha: String, force: Boolean): Future[(String, String)] =
    val t = target
    if !t.isConfigured then Future.failed(new Exception("Set the repository on the Sync page first"))
    else if token.isEmpty then Future.failed(new Exception("Add a GitHub token (Contents: write) on the Sync page to push files"))
    else plainPathError(path) match
      case Some(err) => Future.failed(new Exception(err))
      case None =>
        GitHub.get(t.owner, t.repo, t.branch, path, tokenValue).flatMap { existing =>
          existing match
            case Some(f) if f.content == text => Future.successful((f.sha, "unchanged"))
            case Some(f) if !force && f.sha != expectSha =>
              Future.failed(new Exception(
                if expectSha.isEmpty then s"$path already exists in ${t.owner}/${t.repo}: :Gread $path to see it, or :Gwrite! $path to replace it"
                else s"$path changed on GitHub since you last pushed or read it: :Gread! takes GitHub's copy, :Gwrite! overwrites it"))
            case _ =>
              val msg = s"${if existing.isEmpty then "Add" else "Update"} $path (from the FlashVault editor)"
              GitHub.putFile(t.owner, t.repo, t.branch, path, tokenValue, text, existing.map(_.sha), msg)
        }

  /** Read a text file from the repository (works without a token for public repositories). */
  def fetchPlain(path: String): Future[GitHub.RemoteFile] =
    val t = target
    if !t.isConfigured then Future.failed(new Exception("Set the repository on the Sync page first"))
    else plainPathError(path) match
      case Some(err) => Future.failed(new Exception(err))
      case None =>
        GitHub.get(t.owner, t.repo, t.branch, path, tokenValue).flatMap {
          case Some(f) => Future.successful(f)
          case None    => Future.failed(new Exception(s"No file $path in ${t.owner}/${t.repo}@${t.branch}"))
        }

  /** The repository's text files, without vault files, .github or binaries. */
  def listPlain(): Future[List[String]] =
    val t = target
    if !t.isConfigured then Future.failed(new Exception("Set the repository on the Sync page first"))
    else
      GitHub.listFiles(t.owner, t.repo, t.branch, tokenValue).map(
        _.filterNot(p => p.endsWith(".vault.json") || p.startsWith(".github/") || p == ".git" || binaryExt.contains(ext(p))).sorted.take(5000))

  /** Save to a file in the desktop app's data folder from now on. */
  def attachFile(name: String): Future[Unit] =
    DesktopApi.remember(id, name)
    desktopFile.set(Some(name))
    saveNow()

  /** Forget secrets held in memory. */
  def wipe(): Unit =
    saveTimer.foreach(dom.window.clearTimeout)
    pushTimer.foreach(dom.window.clearTimeout)
    passphrase = ""
    token = None
    undoStack = Nil

object Session:
  /** Decrypt an envelope and, if this device already has a copy of the same vault, merge the two. */
  def open(json: String, passphrase: String, origin: String): Future[Session] =
    Envelope.parse(json) match
      case Left(err) => Future.failed(new Exception(err))
      case Right(env) =>
        WebCrypto.open(passphrase, env).flatMap { case (key, plain) =>
          Codec.vaultFromJson(plain) match
            case Left(err) => Future.failed(new Exception(err))
            case Right(v) =>
              val local: Future[Option[Vault]] = LocalStore.get(v.id) match
                case Some(localEnv) if Envelope.toJson(localEnv) != Envelope.toJson(env) =>
                  WebCrypto.open(passphrase, localEnv).map { case (_, p) => Codec.vaultFromJson(p).toOption }.recover { case _ => None }
                case _ => Future.successful(None)
              local.flatMap { localCopy =>
                val merged = localCopy.fold(v)(l => Merge.merge(v, l))
                val s      = new Session(merged, key, passphrase, origin)
                s.loadToken().flatMap(_ => s.saveNow()).map(_ => s)
              }
        }

  def create(name: String, passphrase: String, withSamples: Boolean): Future[Session] =
    WebCrypto.newKey(passphrase).flatMap { key =>
      val now = js.Date.now().toLong
      val v   = if withSamples then Samples.vault(name, now) else Vault.empty(name, now)
      val s   = new Session(v, key, passphrase, "new")
      s.saveNow().map(_ => s)
    }

