package flashcards.core

import upickle.default.*

/** JSON (de)serialisation of vaults plus the plaintext-independent encrypted envelope format. */
object Codec:
  def vaultToJson(v: Vault, pretty: Boolean = false): String = write(v, indent = if pretty then 2 else -1)

  def vaultFromJson(json: String): Either[String, Vault] =
    try
      val v = read[Vault](json)
      if v.schemaVersion > Vault.CurrentSchema then Left(s"Vault schema ${v.schemaVersion} is newer than this app supports (${Vault.CurrentSchema}). Please update.")
      else Right(migrate(v))
    catch case e: Throwable => Left(s"Invalid vault JSON: ${e.getMessage}")

  /** Hook for future schema migrations. */
  def migrate(v: Vault): Vault = v.copy(schemaVersion = Vault.CurrentSchema)

/**
 * The on-disk encrypted file. Only crypto parameters are in the clear; the vault (including its name,
 * decks and every card) is inside `ciphertext`.
 *
 * Version 2 (written since 2.2) is a hybrid of a passphrase and post-quantum ML-KEM-768 (FIPS 203):
 * {{{
 * { "format": "flashvault", "version": 2,
 *   "kdf":    { "name": "PBKDF2-SHA256", "iterations": 600000, "salt": "<base64 16B>" },
 *   "kem":    { "name": "ML-KEM-768", "combiner": "HKDF-SHA256",
 *               "encapsulationKey": "<base64 1184B>",
 *               "wrappedSeed": "<base64 12B IV || AES-256-GCM(64B key-pair seed) || 16B tag>",
 *               "ciphertext": "<base64 1088B, fresh on every save>" },
 *   "cipher": { "name": "AES-256-GCM", "iv": "<base64 12B>" },
 *   "ciphertext": "<base64 ciphertext || 16B tag>",
 *   "savedAt": "2026-01-01T00:00:00Z" }
 * }}}
 *
 *  - `P = PBKDF2-HMAC-SHA256(passphrase, salt, iterations, 32 bytes)`
 *  - the seed is sealed with `HKDF-SHA256(ikm = P, salt = none, info = "flashvault/v2 seed")`, AAD `flashvault/v2 seed`
 *  - each save runs `(S, kemCiphertext) = ML-KEM-768.Encaps(encapsulationKey)` and encrypts with
 *    `HKDF-SHA256(ikm = P, salt = S, info = "flashvault/v2 content" || SHA3-256(encapsulationKey || kemCiphertext))`,
 *    AAD `flashvault/v2`. Reading it back needs the passphrase (to open the seed) and ML-KEM decapsulation.
 *
 * Version 1 (still read, never written) used `P` directly as the AES-256-GCM key, AAD `flashvault/v1`.
 */
@upickle.implicits.serializeDefaults(true)
final case class KdfParams(name: String = Envelope.KdfName, iterations: Int = Envelope.DefaultIterations, salt: String) derives ReadWriter
@upickle.implicits.serializeDefaults(true)
final case class CipherParams(name: String = Envelope.CipherName, iv: String) derives ReadWriter
@upickle.implicits.serializeDefaults(true)
final case class KemParams(
    name: String = Envelope.KemName,
    combiner: String = Envelope.Combiner,
    encapsulationKey: String,
    wrappedSeed: String,
    ciphertext: String
) derives ReadWriter

final case class Envelope(
    format: String = Envelope.Format,
    version: Int = Envelope.Version,
    kdf: KdfParams,
    kem: Option[KemParams] = None,
    cipher: CipherParams,
    ciphertext: String,
    savedAt: String = ""
)

object Envelope:
  val Format            = "flashvault"
  val Version           = 2
  val KdfName           = "PBKDF2-SHA256"
  val CipherName        = "AES-256-GCM"
  val KemName           = "ML-KEM-768"
  val Combiner          = "HKDF-SHA256"
  val DefaultIterations = 600000
  val Aad               = "flashvault/v2"
  val AadV1             = "flashvault/v1"
  val SeedInfo          = "flashvault/v2 seed"
  val ContentInfo       = "flashvault/v2 content"

  // written by hand so a version-1 file stays byte-for-byte what it was (no "kem" key)
  given ReadWriter[Envelope] = readwriter[ujson.Value].bimap[Envelope](
    e =>
      val o = ujson.Obj("format" -> e.format, "version" -> e.version, "kdf" -> writeJs(e.kdf))
      e.kem.foreach(k => o("kem") = writeJs(k))
      o("cipher") = writeJs(e.cipher)
      o("ciphertext") = e.ciphertext
      o("savedAt") = e.savedAt
      o,
    j =>
      val o = j.obj
      Envelope(
        format = o("format").str,
        version = o("version").num.toInt,
        kdf = read[KdfParams](o("kdf")),
        kem = o.get("kem").filterNot(_.isNull).map(read[KemParams](_)),
        cipher = read[CipherParams](o("cipher")),
        ciphertext = o("ciphertext").str,
        savedAt = o.get("savedAt").filterNot(_.isNull).map(_.str).getOrElse("")
      )
  )

  def parse(json: String): Either[String, Envelope] =
    try
      val e = read[Envelope](json)
      if e.format != Format then Left("Not a flashvault file")
      else if e.version != 1 && e.version != 2 then Left(s"Unsupported vault file version ${e.version}; please update FlashVault")
      else if e.kdf.name != KdfName || e.cipher.name != CipherName then Left("Unsupported encryption parameters")
      else if e.kdf.iterations < 1000 then Left("Refusing to use fewer than 1000 PBKDF2 iterations")
      else if e.version == 1 && e.kem.nonEmpty then Left("A version 1 vault file cannot carry ML-KEM parameters")
      else if e.version == 2 && !e.kem.exists(k => k.name == KemName && k.combiner == Combiner) then Left("Unsupported post-quantum parameters")
      else Right(e)
    catch case e: Throwable => Left(s"Not a valid vault file: ${e.getMessage}")

  def toJson(e: Envelope): String = write(e, indent = 2)

  /** `info` for the content key: binds the key to this vault's encapsulation key and this save's KEM ciphertext. */
  def contentInfo(encapsulationKey: Array[Byte], kemCiphertext: Array[Byte]): Array[Byte] =
    ContentInfo.getBytes("UTF-8") ++ flashcards.core.pq.Keccak.sha3_256(encapsulationKey, kemCiphertext)
