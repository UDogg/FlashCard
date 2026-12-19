package flashcards.web

import flashcards.core.{CipherParams, Envelope, KdfParams, KemParams}
import flashcards.core.pq.MlKem

import scala.concurrent.Future
import scala.concurrent.ExecutionContext.Implicits.global
import scala.scalajs.js
import scala.scalajs.js.typedarray.*

/**
 * Browser implementation of the vault encryption, byte-compatible with the desktop and command-line
 * `flashcards.jvm.VaultCipher`. Version 2 files are a hybrid: a PBKDF2-HMAC-SHA256 passphrase key
 * (kept inside WebCrypto, never readable by scripts) combined through HKDF-SHA256 with a fresh
 * ML-KEM-768 (FIPS 203) shared secret on every save, then AES-256-GCM. See [[Envelope]].
 * Version 1 files (passphrase only) are still read; the next save upgrades them.
 */
object WebCrypto:
  /**
   * What a session needs to save: the passphrase key (as a non-extractable HKDF key, plus the same
   * bits as an AES key for reading version 1 files), the vault's ML-KEM-768 encapsulation key and its
   * sealed seed. The seed itself and the decapsulation key exist only briefly while a file is read.
   */
  final case class VaultKey(hkdf: js.Any, legacy: js.Any, salt: String, iterations: Int, encapsulationKey: Array[Byte], wrappedSeed: Array[Byte])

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

  def toBytes(u: Uint8Array): Array[Byte] = Array.tabulate(u.length)(i => u(i).toByte)
  def toU8(b: Array[Byte]): Uint8Array =
    val u = new Uint8Array(b.length)
    var i = 0
    while i < b.length do
      u(i) = (b(i) & 0xff).toShort
      i += 1
    u

  private val aad     = utf8(Envelope.Aad)
  private val aadV1   = utf8(Envelope.AadV1)
  private val seedTag = utf8(Envelope.SeedInfo)

  private def await[A](p: js.Dynamic): Future[A] = p.asInstanceOf[js.Promise[A]].toFuture

  /** PBKDF2 once; the bits become two non-extractable keys and are then wiped. */
  private def passphraseKeys(passphrase: String, saltB64: String, iterations: Int): Future[(js.Any, js.Any)] =
    for
      base <- await[js.Any](subtle.importKey("raw", utf8(passphrase), "PBKDF2", false, js.Array("deriveBits")))
      bits <- await[ArrayBuffer](subtle.deriveBits(js.Dynamic.literal(name = "PBKDF2", hash = "SHA-256", salt = fromBase64(saltB64), iterations = iterations), base, 256))
      raw   = new Uint8Array(bits)
      hkdf <- await[js.Any](subtle.importKey("raw", raw, "HKDF", false, js.Array("deriveKey")))
      aes  <- await[js.Any](subtle.importKey("raw", raw, js.Dynamic.literal(name = "AES-GCM"), false, js.Array("decrypt")))
    yield
      raw.fill(0.toShort)
      (hkdf, aes)

  private def hkdfAes(base: js.Any, salt: Uint8Array, info: Uint8Array): Future[js.Any] =
    await(subtle.deriveKey(js.Dynamic.literal(name = "HKDF", hash = "SHA-256", salt = salt, info = info), base,
      js.Dynamic.literal(name = "AES-GCM", length = 256), false, js.Array("encrypt", "decrypt")))

  private def gcmEncrypt(key: js.Any, iv: Uint8Array, data: Uint8Array, ad: Uint8Array): Future[Uint8Array] =
    await[ArrayBuffer](subtle.encrypt(js.Dynamic.literal(name = "AES-GCM", iv = iv, additionalData = ad, tagLength = 128), key, data)).map(new Uint8Array(_))

  private def gcmDecrypt(key: js.Any, iv: Uint8Array, data: Uint8Array, ad: Uint8Array): Future[Uint8Array] =
    await[ArrayBuffer](subtle.decrypt(js.Dynamic.literal(name = "AES-GCM", iv = iv, additionalData = ad, tagLength = 128), key, data)).map(new Uint8Array(_))

  private def sealSeed(hkdf: js.Any, seed: Array[Byte]): Future[Array[Byte]] =
    val iv = randomBytes(12)
    hkdfAes(hkdf, new Uint8Array(0), seedTag).flatMap(k => gcmEncrypt(k, iv, toU8(seed), seedTag)).map(ct => toBytes(iv) ++ toBytes(ct))

  private def openSeed(hkdf: js.Any, wrapped: Array[Byte]): Future[Array[Byte]] =
    hkdfAes(hkdf, new Uint8Array(0), seedTag)
      .flatMap(k => gcmDecrypt(k, toU8(wrapped.take(12)), toU8(wrapped.drop(12)), seedTag))
      .map(toBytes)

  /** A new salt and a new ML-KEM-768 key pair for this passphrase. */
  def newKey(passphrase: String, iterations: Int = Envelope.DefaultIterations): Future[VaultKey] =
    val salt = toBase64(randomBytes(16))
    passphraseKeys(passphrase, salt, iterations).flatMap { (hkdf, aes) =>
      val seed = toBytes(randomBytes(MlKem.SeedBytes))
      val ek   = MlKem.keyGen(seed).encapsulationKey
      sealSeed(hkdf, seed).map { wrapped =>
        java.util.Arrays.fill(seed, 0.toByte)
        VaultKey(hkdf, aes, salt, iterations, ek, wrapped)
      }
    }

  def encrypt(key: VaultKey, plaintext: String): Future[Envelope] =
    val (shared, kemCt) = MlKem.encaps(key.encapsulationKey, toBytes(randomBytes(32)))
    val iv = randomBytes(12)
    hkdfAes(key.hkdf, toU8(shared), toU8(Envelope.contentInfo(key.encapsulationKey, kemCt)))
      .flatMap(k => gcmEncrypt(k, iv, utf8(plaintext), aad))
      .map { ct =>
        java.util.Arrays.fill(shared, 0.toByte)
        Envelope(
          kdf = KdfParams(iterations = key.iterations, salt = key.salt),
          kem = Some(KemParams(
            encapsulationKey = toBase64(toU8(key.encapsulationKey)),
            wrappedSeed = toBase64(toU8(key.wrappedSeed)),
            ciphertext = toBase64(toU8(kemCt)))),
          cipher = CipherParams(iv = toBase64(iv)),
          ciphertext = toBase64(ct),
          savedAt = new js.Date().toISOString()
        )
      }

  /** The vault's key pair, checked against the file: a swapped public key counts as tampering. */
  private def keyPairOf(hkdf: js.Any, kem: KemParams): Future[MlKem.KeyPair] =
    openSeed(hkdf, toBytes(fromBase64(kem.wrappedSeed))).flatMap { seed =>
      val kp = MlKem.keyGen(seed)
      java.util.Arrays.fill(seed, 0.toByte)
      if MlKem.constantTimeEquals(kp.encapsulationKey, toBytes(fromBase64(kem.encapsulationKey))) then Future.successful(kp)
      else Future.failed(WrongPassphrase())
    }

  /** Fails with [[WrongPassphrase]] if the passphrase is wrong or the file was changed. */
  def decrypt(key: VaultKey, env: Envelope): Future[String] =
    val plain = env.kem match
      case None => gcmDecrypt(key.legacy, fromBase64(env.cipher.iv), fromBase64(env.ciphertext), aadV1)
      case Some(kem) =>
        keyPairOf(key.hkdf, kem).flatMap { kp =>
          val kemCt  = toBytes(fromBase64(kem.ciphertext))
          val shared = MlKem.decaps(kp.decapsulationKey, kemCt)
          java.util.Arrays.fill(kp.decapsulationKey, 0.toByte)
          hkdfAes(key.hkdf, toU8(shared), toU8(Envelope.contentInfo(kp.encapsulationKey, kemCt)))
            .flatMap(k => gcmDecrypt(k, fromBase64(env.cipher.iv), fromBase64(env.ciphertext), aad))
        }
    plain.map(fromUtf8).recoverWith { case _ => Future.failed(WrongPassphrase()) }

  /**
   * Derive the key for an envelope and decrypt it. A version 2 file keeps its key pair; a version 1
   * file gets a new one, so the next save writes version 2.
   */
  def open(passphrase: String, env: Envelope): Future[(VaultKey, String)] =
    passphraseKeys(passphrase, env.kdf.salt, env.kdf.iterations).flatMap { (hkdf, aes) =>
      val keyF = env.kem match
        case Some(kem) =>
          keyPairOf(hkdf, kem).map(kp => VaultKey(hkdf, aes, env.kdf.salt, env.kdf.iterations, kp.encapsulationKey, toBytes(fromBase64(kem.wrappedSeed))))
            .recoverWith { case _ => Future.failed(WrongPassphrase()) }
        case None =>
          val seed = toBytes(randomBytes(MlKem.SeedBytes))
          val ek   = MlKem.keyGen(seed).encapsulationKey
          sealSeed(hkdf, seed).map { w => java.util.Arrays.fill(seed, 0.toByte); VaultKey(hkdf, aes, env.kdf.salt, env.kdf.iterations, ek, w) }
      keyF.flatMap(k => decrypt(k, env).map(k -> _))
    }

  def isAvailable: Boolean = !js.isUndefined(js.Dynamic.global.crypto) && !js.isUndefined(js.Dynamic.global.crypto.subtle)

  def sha256Hex(s: String): Future[String] =
    subtle.digest("SHA-256", utf8(s)).asInstanceOf[js.Promise[ArrayBuffer]].toFuture.map { buf =>
      new Uint8Array(buf).toArray.map(b => f"${b & 0xff}%02x").mkString
    }

final case class WrongPassphrase() extends Exception("Wrong passphrase, or the vault file was modified.")
