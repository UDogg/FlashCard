package flashcards.cli;

import static org.junit.Assert.*;

import flashcards.crypto.EncryptedVault;
import flashcards.crypto.VaultCrypto;
import flashcards.crypto.WrongPassphraseException;
import flashcards.jvm.VaultCipher;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import org.junit.Test;

/** Hybrid (passphrase + ML-KEM-768) vault encryption, version 2. */
public class VaultCipherTest {
    private static final char[] PASS = "correct horse battery staple".toCharArray();
    private static final byte[] TEXT = "{\"hello\":\"wörld\"}".getBytes(StandardCharsets.UTF_8);

    private static EncryptedVault fresh() {
        return VaultCipher.encrypt(TEXT, PASS, 1000);
    }

    @Test
    public void roundTripThroughJson() throws Exception {
        EncryptedVault ev = EncryptedVault.fromJson(fresh().toJson());
        assertEquals(2, ev.version());
        assertEquals(1184, ev.kem().encapsulationKey().length);
        assertEquals(1088, ev.kem().ciphertext().length);
        assertArrayEquals(TEXT, VaultCipher.decrypt(ev, PASS));
    }

    @Test
    public void readsVersionOne() throws Exception {
        byte[] salt = VaultCrypto.randomBytes(16);
        byte[] iv = VaultCrypto.randomBytes(12);
        byte[] ct = VaultCrypto.aesGcmEncrypt(VaultCrypto.passphraseKey(PASS, salt, 1000), iv, TEXT, VaultCrypto.AAD_V1);
        assertArrayEquals(TEXT, VaultCipher.decrypt(EncryptedVault.v1(1000, salt, iv, ct, ""), PASS));
    }

    @Test(expected = WrongPassphraseException.class)
    public void wrongPassphraseFails() throws Exception {
        VaultCipher.decrypt(fresh(), "nope".toCharArray());
    }

    @Test
    public void everySaveHasFreshKeysAndCiphertexts() {
        EncryptedVault a = fresh(), b = fresh();
        assertFalse(Arrays.equals(a.salt(), b.salt()));
        assertFalse(Arrays.equals(a.iv(), b.iv()));
        assertFalse(Arrays.equals(a.kem().encapsulationKey(), b.kem().encapsulationKey()));
        assertFalse(Arrays.equals(a.kem().ciphertext(), b.kem().ciphertext()));
    }

    /** Changing any part of the file fails decryption, exactly like a wrong passphrase. */
    @Test
    public void tamperingAnywhereIsDetected() {
        EncryptedVault v = fresh();
        EncryptedVault other = fresh();
        EncryptedVault.Kem k = v.kem();
        EncryptedVault[] changed = {
            new EncryptedVault(2, v.iterations(), v.salt(), k, v.iv(), flip(v.ciphertext()), v.savedAt()),
            new EncryptedVault(2, v.iterations(), v.salt(), new EncryptedVault.Kem(k.encapsulationKey(), k.wrappedSeed(), flip(k.ciphertext())), v.iv(), v.ciphertext(), v.savedAt()),
            new EncryptedVault(2, v.iterations(), v.salt(), new EncryptedVault.Kem(k.encapsulationKey(), flip(k.wrappedSeed()), k.ciphertext()), v.iv(), v.ciphertext(), v.savedAt()),
            new EncryptedVault(2, v.iterations(), v.salt(), new EncryptedVault.Kem(other.kem().encapsulationKey(), k.wrappedSeed(), k.ciphertext()), v.iv(), v.ciphertext(), v.savedAt()),
            new EncryptedVault(2, v.iterations(), v.salt(), new EncryptedVault.Kem(k.encapsulationKey(), k.wrappedSeed(), other.kem().ciphertext()), v.iv(), v.ciphertext(), v.savedAt()),
            new EncryptedVault(2, v.iterations(), flip(v.salt()), k, v.iv(), v.ciphertext(), v.savedAt()),
            new EncryptedVault(2, v.iterations(), v.salt(), k, flip(v.iv()), v.ciphertext(), v.savedAt()),
        };
        for (int i = 0; i < changed.length; i++) {
            try {
                VaultCipher.decrypt(changed[i], PASS);
                fail("change " + i + " was not detected");
            } catch (WrongPassphraseException expected) {
                // ok
            }
        }
    }

    private static byte[] flip(byte[] b) {
        byte[] c = b.clone();
        c[c.length / 2] ^= 1;
        return c;
    }
}
