package flashcards.jvm

import flashcards.core.Envelope
import flashcards.core.pq.MlKem
import flashcards.crypto.{EncryptedVault, VaultCrypto, WrongPassphraseException}

import java.time.Instant
import java.util.Arrays

/**
 * Hybrid vault encryption (version 2): a PBKDF2 passphrase key combined with a fresh ML-KEM-768
 * shared secret on every save. See [[flashcards.core.Envelope]] for the format. Reads version 1 too.
 * Callable from Java as `VaultCipher.encrypt(...)`.
 */
object VaultCipher:

  /** Encrypt with a new salt and a new ML-KEM-768 key pair. */
  def encrypt(plaintext: Array[Byte], passphrase: Array[Char], iterations: Int): EncryptedVault =
    val salt = VaultCrypto.randomBytes(VaultCrypto.SALT_BYTES)
    val p    = VaultCrypto.passphraseKey(passphrase, salt, iterations)
    val seed = VaultCrypto.randomBytes(MlKem.SeedBytes)
    try
      val ek = MlKem.keyGen(seed).encapsulationKey
      seal(plaintext, p, salt, iterations, ek, VaultCrypto.wrapSeed(p, seed))
    finally
      Arrays.fill(p, 0.toByte); Arrays.fill(seed, 0.toByte)

  private def seal(plaintext: Array[Byte], p: Array[Byte], salt: Array[Byte], iterations: Int, ek: Array[Byte], wrapped: Array[Byte]): EncryptedVault =
    val (shared, kemCt) = MlKem.encaps(ek, VaultCrypto.randomBytes(32))
    val key = VaultCrypto.hkdf(p, shared, Envelope.contentInfo(ek, kemCt), VaultCrypto.KEY_BYTES)
    try
      val iv = VaultCrypto.randomBytes(VaultCrypto.IV_BYTES)
      new EncryptedVault(2, iterations, salt, new EncryptedVault.Kem(ek, wrapped, kemCt), iv,
        VaultCrypto.aesGcmEncrypt(key, iv, plaintext, VaultCrypto.AAD), Instant.now().toString)
    finally
      Arrays.fill(key, 0.toByte); Arrays.fill(shared, 0.toByte)

  /** Decrypt a version 1 or 2 file. A wrong passphrase, or any change to the file, fails the same way. */
  @throws[WrongPassphraseException]
  def decrypt(v: EncryptedVault, passphrase: Array[Char]): Array[Byte] =
    if v.version == 1 then VaultCrypto.decryptV1(v, passphrase)
    else
      val p = VaultCrypto.passphraseKey(passphrase, v.salt, v.iterations)
      try
        val seed = VaultCrypto.unwrapSeed(p, v.kem.wrappedSeed)
        val kp   = MlKem.keyGen(seed)
        Arrays.fill(seed, 0.toByte)
        // the key pair must be the one the sealed seed makes: a swapped public key is tampering
        if !MlKem.constantTimeEquals(kp.encapsulationKey, v.kem.encapsulationKey) then throw new WrongPassphraseException()
        val shared = MlKem.decaps(kp.decapsulationKey, v.kem.ciphertext)
        val key = VaultCrypto.hkdf(p, shared, Envelope.contentInfo(v.kem.encapsulationKey, v.kem.ciphertext), VaultCrypto.KEY_BYTES)
        try VaultCrypto.aesGcmDecrypt(key, v.iv, v.ciphertext, VaultCrypto.AAD)
        finally
          Arrays.fill(key, 0.toByte); Arrays.fill(shared, 0.toByte); Arrays.fill(kp.decapsulationKey, 0.toByte)
      finally Arrays.fill(p, 0.toByte)

  def decryptToString(json: String, passphrase: Array[Char]): String =
    new String(decrypt(EncryptedVault.fromJson(json), passphrase), java.nio.charset.StandardCharsets.UTF_8)
