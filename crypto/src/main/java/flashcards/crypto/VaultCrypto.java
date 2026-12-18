package flashcards.crypto;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.security.spec.KeySpec;
import java.time.Instant;
import java.util.Arrays;
import javax.crypto.AEADBadTagException;
import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Vault encryption: PBKDF2-HMAC-SHA256 key derivation and AES-256-GCM authenticated encryption.
 *
 * <p>The parameters are chosen so the browser can do exactly the same thing with the WebCrypto API:
 * 16-byte random salt, 12-byte random IV, 128-bit authentication tag appended to the ciphertext,
 * and the ASCII additional-authenticated-data string {@code flashvault/v1}.
 */
public final class VaultCrypto {
    public static final int DEFAULT_ITERATIONS = 600_000;
    public static final int SALT_BYTES = 16;
    public static final int IV_BYTES = 12;
    public static final int TAG_BITS = 128;
    public static final int KEY_BITS = 256;
    public static final byte[] AAD = "flashvault/v1".getBytes(StandardCharsets.US_ASCII);

    private static final SecureRandom RANDOM = new SecureRandom();

    private VaultCrypto() {}

    public static SecretKey deriveKey(char[] passphrase, byte[] salt, int iterations) {
        try {
            KeySpec spec = new PBEKeySpec(passphrase, salt, iterations, KEY_BITS);
            byte[] raw = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
            try {
                return new SecretKeySpec(raw, "AES");
            } finally {
                Arrays.fill(raw, (byte) 0);
            }
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("PBKDF2 unavailable", e);
        }
    }

    public static byte[] randomBytes(int n) {
        byte[] b = new byte[n];
        RANDOM.nextBytes(b);
        return b;
    }

    /** Encrypt with a fresh salt and IV. */
    public static EncryptedVault encrypt(byte[] plaintext, char[] passphrase, int iterations) {
        byte[] salt = randomBytes(SALT_BYTES);
        return encryptWithKey(plaintext, deriveKey(passphrase, salt, iterations), salt, iterations);
    }

    public static EncryptedVault encrypt(String plaintext, char[] passphrase) {
        return encrypt(plaintext.getBytes(StandardCharsets.UTF_8), passphrase, DEFAULT_ITERATIONS);
    }

    /** Encrypt with an already-derived key (fresh IV every time). */
    public static EncryptedVault encryptWithKey(byte[] plaintext, SecretKey key, byte[] salt, int iterations) {
        try {
            byte[] iv = randomBytes(IV_BYTES);
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, iv));
            c.updateAAD(AAD);
            return new EncryptedVault(iterations, salt, iv, c.doFinal(plaintext), Instant.now().toString());
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("AES-GCM unavailable", e);
        }
    }

    public static byte[] decrypt(EncryptedVault v, char[] passphrase) throws WrongPassphraseException {
        return decryptWithKey(v, deriveKey(passphrase, v.salt(), v.iterations()));
    }

    public static byte[] decryptWithKey(EncryptedVault v, SecretKey key) throws WrongPassphraseException {
        try {
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, v.iv()));
            c.updateAAD(AAD);
            return c.doFinal(v.ciphertext());
        } catch (AEADBadTagException e) {
            throw new WrongPassphraseException();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("AES-GCM unavailable", e);
        }
    }

    public static String decryptToString(String envelopeJson, char[] passphrase) throws WrongPassphraseException {
        return new String(decrypt(EncryptedVault.fromJson(envelopeJson), passphrase), StandardCharsets.UTF_8);
    }
}
