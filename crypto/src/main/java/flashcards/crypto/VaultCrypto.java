package flashcards.crypto;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.security.spec.KeySpec;
import java.util.Arrays;
import javax.crypto.AEADBadTagException;
import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * The classical building blocks of vault encryption, byte-compatible with the browser's WebCrypto:
 * PBKDF2-HMAC-SHA256, HKDF-SHA256 (RFC 5869) and AES-256-GCM (12-byte IV, 128-bit tag appended).
 *
 * <p>Version 2 files combine these with post-quantum ML-KEM-768; see {@code flashcards.jvm.VaultCipher}.
 * {@link #decryptV1} reads files written before that.
 */
public final class VaultCrypto {
    public static final int DEFAULT_ITERATIONS = 600_000;
    public static final int SALT_BYTES = 16;
    public static final int IV_BYTES = 12;
    public static final int TAG_BITS = 128;
    public static final int KEY_BYTES = 32;
    public static final byte[] AAD_V1 = "flashvault/v1".getBytes(StandardCharsets.US_ASCII);
    public static final byte[] AAD = "flashvault/v2".getBytes(StandardCharsets.US_ASCII);
    public static final byte[] SEED_INFO = "flashvault/v2 seed".getBytes(StandardCharsets.US_ASCII);
    public static final byte[] CONTENT_INFO = "flashvault/v2 content".getBytes(StandardCharsets.US_ASCII);

    private static final SecureRandom RANDOM = new SecureRandom();

    private VaultCrypto() {}

    public static byte[] randomBytes(int n) {
        byte[] b = new byte[n];
        RANDOM.nextBytes(b);
        return b;
    }

    /** PBKDF2-HMAC-SHA256, 32 bytes: the passphrase key. */
    public static byte[] passphraseKey(char[] passphrase, byte[] salt, int iterations) {
        try {
            KeySpec spec = new PBEKeySpec(passphrase, salt, iterations, KEY_BYTES * 8);
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("PBKDF2 unavailable", e);
        }
    }

    /** HKDF-SHA256 (RFC 5869). An empty {@code salt} means the RFC's default of 32 zero bytes. */
    public static byte[] hkdf(byte[] ikm, byte[] salt, byte[] info, int length) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(salt.length == 0 ? new byte[32] : salt, "HmacSHA256"));
            byte[] prk = mac.doFinal(ikm);
            mac.init(new SecretKeySpec(prk, "HmacSHA256"));
            byte[] out = new byte[length];
            byte[] t = new byte[0];
            int pos = 0;
            for (int i = 1; pos < length; i++) {
                mac.update(t);
                mac.update(info);
                mac.update((byte) i);
                t = mac.doFinal();
                int n = Math.min(t.length, length - pos);
                System.arraycopy(t, 0, out, pos, n);
                pos += n;
            }
            Arrays.fill(prk, (byte) 0);
            return out;
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("HMAC-SHA256 unavailable", e);
        }
    }

    public static byte[] aesGcmEncrypt(byte[] key, byte[] iv, byte[] plaintext, byte[] aad) {
        try {
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(TAG_BITS, iv));
            c.updateAAD(aad);
            return c.doFinal(plaintext);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("AES-GCM unavailable", e);
        }
    }

    public static byte[] aesGcmDecrypt(byte[] key, byte[] iv, byte[] ciphertext, byte[] aad) throws WrongPassphraseException {
        try {
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(TAG_BITS, iv));
            c.updateAAD(aad);
            return c.doFinal(ciphertext);
        } catch (AEADBadTagException e) {
            throw new WrongPassphraseException();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("AES-GCM unavailable", e);
        }
    }

    /** Seal 64 bytes of ML-KEM seed under the passphrase key: IV || ciphertext || tag. */
    public static byte[] wrapSeed(byte[] passphraseKey, byte[] seed) {
        byte[] iv = randomBytes(IV_BYTES);
        byte[] ct = aesGcmEncrypt(hkdf(passphraseKey, new byte[0], SEED_INFO, KEY_BYTES), iv, seed, SEED_INFO);
        byte[] out = Arrays.copyOf(iv, iv.length + ct.length);
        System.arraycopy(ct, 0, out, iv.length, ct.length);
        return out;
    }

    public static byte[] unwrapSeed(byte[] passphraseKey, byte[] wrapped) throws WrongPassphraseException {
        return aesGcmDecrypt(hkdf(passphraseKey, new byte[0], SEED_INFO, KEY_BYTES),
            Arrays.copyOfRange(wrapped, 0, IV_BYTES), Arrays.copyOfRange(wrapped, IV_BYTES, wrapped.length), SEED_INFO);
    }

    /** Read a version 1 (passphrase-only) file. */
    public static byte[] decryptV1(EncryptedVault v, char[] passphrase) throws WrongPassphraseException {
        if (v.version() != 1) throw new IllegalArgumentException("not a version 1 vault file");
        byte[] key = passphraseKey(passphrase, v.salt(), v.iterations());
        try {
            return aesGcmDecrypt(key, v.iv(), v.ciphertext(), AAD_V1);
        } finally {
            Arrays.fill(key, (byte) 0);
        }
    }
}
