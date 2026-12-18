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
 * {{{
 * { "format": "flashvault", "version": 1,
 *   "kdf":    { "name": "PBKDF2-SHA256", "iterations": 600000, "salt": "<base64 16B>" },
 *   "cipher": { "name": "AES-256-GCM", "iv": "<base64 12B>" },
 *   "ciphertext": "<base64 ciphertext || 16B tag>",
 *   "savedAt": "2026-01-01T00:00:00Z" }
 * }}}
 *
 * The AES-GCM additional authenticated data is the ASCII string `flashvault/v1`.
 */
@upickle.implicits.serializeDefaults(true)
final case class KdfParams(name: String = Envelope.KdfName, iterations: Int = Envelope.DefaultIterations, salt: String) derives ReadWriter
@upickle.implicits.serializeDefaults(true)
final case class CipherParams(name: String = Envelope.CipherName, iv: String) derives ReadWriter
@upickle.implicits.serializeDefaults(true)
final case class Envelope(
    format: String = Envelope.Format,
    version: Int = 1,
    kdf: KdfParams,
    cipher: CipherParams,
    ciphertext: String,
    savedAt: String = ""
) derives ReadWriter

object Envelope:
  val Format            = "flashvault"
  val KdfName           = "PBKDF2-SHA256"
  val CipherName        = "AES-256-GCM"
  val DefaultIterations = 600000
  val Aad               = "flashvault/v1"

  def parse(json: String): Either[String, Envelope] =
    try
      val e = read[Envelope](json)
      if e.format != Format then Left("Not a flashvault file")
      else if e.version != 1 then Left(s"Unsupported vault file version ${e.version}")
      else if e.kdf.name != KdfName || e.cipher.name != CipherName then Left("Unsupported encryption parameters")
      else Right(e)
    catch case e: Throwable => Left(s"Not a valid vault file: ${e.getMessage}")

  def toJson(e: Envelope): String = write(e, indent = 2)
