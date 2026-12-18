package flashcards.web

import flashcards.core.{CipherParams, Envelope, KdfParams}

import scala.concurrent.Future
import scala.concurrent.ExecutionContext.Implicits.global
import scala.scalajs.js
import scala.scalajs.js.typedarray.*

/**
 * Browser implementation of the vault encryption using WebCrypto. Byte-compatible with the Java
 * `flashcards.crypto.VaultCrypto`: PBKDF2-HMAC-SHA256 → AES-256-GCM, 16B salt, 12B IV, 128-bit tag,
 * AAD = "flashvault/v1".
 */
object WebCrypto:
  /** A derived, non-extractable AES key together with the salt/iterations it came from. */
  final case class VaultKey(key: js.Any, salt: String, iterations: Int)

  private def subtle: js.Dynamic = js.Dynamic.global.crypto.subtle

  def utf8(s: String): Uint8Array = js.Dynamic.newInstance(js.Dynamic.global.TextEncoder)().encode(s).asInstanceOf[Uint8Array]
  def fromUtf8(b: js.Any): String = js.Dynamic.newInstance(js.Dynamic.global.TextDecoder)("utf-8", js.Dynamic.literal(fatal = true)).decode(b).asInstanceOf[String]

  def randomBytes(n: Int): Uint8Array =
    val a = new Uint8Array(n)
    js.Dynamic.global.crypto.getRandomValues(a)
    a

  def toBase64(bytes: Uint8Array): String =
    val sb = new StringBuilder
    var i  = 0
    while i < bytes.length do
      sb += bytes(i).toChar
      i += 1
    js.Dynamic.global.btoa(sb.toString).asInstanceOf[String]

  def fromBase64(b64: String): Uint8Array =
    val bin = js.Dynamic.global.atob(b64).asInstanceOf[String]
    val out = new Uint8Array(bin.length)
    var i   = 0
    while i < bin.length do
      out(i) = bin.charAt(i).toShort
      i += 1
    out

  private val aad = utf8(Envelope.Aad)

  def deriveKey(passphrase: String, saltB64: String, iterations: Int): Future[VaultKey] =
    val base = subtle.importKey("raw", utf8(passphrase), "PBKDF2", false, js.Array("deriveKey")).asInstanceOf[js.Promise[js.Any]].toFuture
    base.flatMap { baseKey =>
      subtle
        .deriveKey(
          js.Dynamic.literal(name = "PBKDF2", hash = "SHA-256", salt = fromBase64(saltB64), iterations = iterations),
          baseKey,
          js.Dynamic.literal(name = "AES-GCM", length = 256),
          false,
          js.Array("encrypt", "decrypt")
        )
        .asInstanceOf[js.Promise[js.Any]]
        .toFuture
        .map(k => VaultKey(k, saltB64, iterations))
    }

  def newKey(passphrase: String, iterations: Int = Envelope.DefaultIterations): Future[VaultKey] =
    deriveKey(passphrase, toBase64(randomBytes(16)), iterations)

  def encrypt(key: VaultKey, plaintext: String): Future[Envelope] =
    val iv = randomBytes(12)
    subtle
      .encrypt(js.Dynamic.literal(name = "AES-GCM", iv = iv, additionalData = aad, tagLength = 128), key.key, utf8(plaintext))
      .asInstanceOf[js.Promise[ArrayBuffer]]
      .toFuture
      .map { ct =>
        Envelope(
          kdf = KdfParams(iterations = key.iterations, salt = key.salt),
          cipher = CipherParams(iv = toBase64(iv)),
          ciphertext = toBase64(new Uint8Array(ct)),
          savedAt = new js.Date().toISOString()
        )
      }

  /** Fails with [[WrongPassphrase]] if authentication fails. */
  def decrypt(key: VaultKey, env: Envelope): Future[String] =
    subtle
      .decrypt(js.Dynamic.literal(name = "AES-GCM", iv = fromBase64(env.cipher.iv), additionalData = aad, tagLength = 128), key.key, fromBase64(env.ciphertext))
      .asInstanceOf[js.Promise[ArrayBuffer]]
      .toFuture
      .map(buf => fromUtf8(new Uint8Array(buf)))
      .recoverWith { case _ => Future.failed(WrongPassphrase()) }

  /** Derive the key for an envelope and decrypt it. */
  def open(passphrase: String, env: Envelope): Future[(VaultKey, String)] =
    deriveKey(passphrase, env.kdf.salt, env.kdf.iterations).flatMap(k => decrypt(k, env).map(k -> _))

  def isAvailable: Boolean = !js.isUndefined(js.Dynamic.global.crypto) && !js.isUndefined(js.Dynamic.global.crypto.subtle)

  def sha256Hex(s: String): Future[String] =
    subtle.digest("SHA-256", utf8(s)).asInstanceOf[js.Promise[ArrayBuffer]].toFuture.map { buf =>
      new Uint8Array(buf).toArray.map(b => f"${b & 0xff}%02x").mkString
    }

final case class WrongPassphrase() extends Exception("Wrong passphrase, or the vault file was modified.")
