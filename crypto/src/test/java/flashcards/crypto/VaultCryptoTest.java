package flashcards.crypto;

import static org.junit.Assert.*;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import org.junit.Test;

public class VaultCryptoTest {
    private static final char[] PASS = "correct horse battery staple".toCharArray();

    @Test
    public void versionOneFilesStillDecrypt() throws Exception {
        byte[] salt = VaultCrypto.randomBytes(16);
        byte[] iv = VaultCrypto.randomBytes(12);
        byte[] ct = VaultCrypto.aesGcmEncrypt(VaultCrypto.passphraseKey(PASS, salt, 10_000), iv,
            "{\"hello\":\"wörld\"}".getBytes(StandardCharsets.UTF_8), VaultCrypto.AAD_V1);
        EncryptedVault parsed = EncryptedVault.fromJson(EncryptedVault.v1(10_000, salt, iv, ct, "").toJson());
        assertEquals(1, parsed.version());
        assertNull(parsed.kem());
        assertFalse(parsed.toJson().contains("kem"));
        assertEquals("{\"hello\":\"wörld\"}", new String(VaultCrypto.decryptV1(parsed, PASS), StandardCharsets.UTF_8));
    }

    @Test(expected = WrongPassphraseException.class)
    public void wrongPassphraseFails() throws Exception {
        byte[] salt = VaultCrypto.randomBytes(16);
        byte[] iv = VaultCrypto.randomBytes(12);
        byte[] ct = VaultCrypto.aesGcmEncrypt(VaultCrypto.passphraseKey(PASS, salt, 1000), iv, new byte[] {1}, VaultCrypto.AAD_V1);
        VaultCrypto.decryptV1(EncryptedVault.v1(1000, salt, iv, ct, ""), "nope".toCharArray());
    }

    @Test
    public void seedWrapping() throws Exception {
        byte[] key = VaultCrypto.randomBytes(32);
        byte[] seed = VaultCrypto.randomBytes(64);
        byte[] wrapped = VaultCrypto.wrapSeed(key, seed);
        assertEquals(EncryptedVault.WRAPPED_SEED_BYTES, wrapped.length);
        assertArrayEquals(seed, VaultCrypto.unwrapSeed(key, wrapped));
        wrapped[20] ^= 1;
        try {
            VaultCrypto.unwrapSeed(key, wrapped);
            fail("a changed seed must not unwrap");
        } catch (WrongPassphraseException expected) {
            // ok
        }
    }

    @Test
    public void versionTwoEnvelopeRoundTripsAndIsValidated() {
        EncryptedVault.Kem kem = new EncryptedVault.Kem(new byte[1184], new byte[92], new byte[1088]);
        EncryptedVault v = new EncryptedVault(2, 600_000, new byte[16], kem, new byte[12], new byte[20], "t");
        String json = v.toJson();
        assertTrue(json.contains("\"version\": 2"));
        assertTrue(json.contains("\"name\": \"ML-KEM-768\""));
        assertTrue(json.contains("\"combiner\": \"HKDF-SHA256\""));
        EncryptedVault back = EncryptedVault.fromJson(json);
        assertEquals(2, back.version());
        assertEquals(1184, back.kem().encapsulationKey().length);
        assertThrows(IllegalArgumentException.class, () -> EncryptedVault.fromJson(json.replace("ML-KEM-768", "ML-KEM-512")));
        assertThrows(IllegalArgumentException.class, () -> EncryptedVault.fromJson(json.replace("\"version\": 2", "\"version\": 3")));
        assertThrows(IllegalArgumentException.class, () -> new EncryptedVault.Kem(new byte[1183], new byte[92], new byte[1088]));
        assertThrows(IllegalArgumentException.class, () -> new EncryptedVault(2, 1000, new byte[16], null, new byte[12], new byte[1], ""));
    }

    /** RFC 5869 appendix A.1. */
    @Test
    public void hkdfKnownAnswer() {
        byte[] ikm = new byte[22];
        java.util.Arrays.fill(ikm, (byte) 0x0b);
        byte[] salt = new byte[13];
        for (int i = 0; i < 13; i++) salt[i] = (byte) i;
        byte[] info = new byte[10];
        for (int i = 0; i < 10; i++) info[i] = (byte) (0xf0 + i);
        assertEquals("3cb25f25faacd57a90434f64d0362f2a2d2d0a90cf1a5a4c5db02d56ecc4c5bf34007208d5b887185865",
            hex(VaultCrypto.hkdf(ikm, salt, info, 42)));
    }

    /** Known-answer vector: PBKDF2-HMAC-SHA256("password","salt",1) per RFC 7914 §11. */
    @Test
    public void pbkdf2KnownAnswer() {
        byte[] key = VaultCrypto.passphraseKey("password".toCharArray(), "salt".getBytes(StandardCharsets.US_ASCII), 1);
        assertEquals("120fb6cffcf8b32c43e7225256c4f837a86548c92ccc35480805987cb70be17b", hex(key));
    }

    @Test(expected = IllegalArgumentException.class)
    public void rejectsForeignFiles() {
        EncryptedVault.fromJson("{\"format\":\"something-else\",\"version\":1}");
    }

    @Test
    public void passphraseStrength() {
        assertEquals(PassphrasePolicy.Strength.WEAK, PassphrasePolicy.strength("abc"));
        assertTrue(PassphrasePolicy.strength("Tr0ub4dor & correct horse battery").ordinal() >= PassphrasePolicy.Strength.GOOD.ordinal());
    }

    @Test
    public void miniJsonParsesNestedValues() {
        Object o = MiniJson.parse("{\"a\":[1,2.5,\"x\\n\",true,null],\"b\":{}}");
        assertEquals("{a=[1, 2.5, x\n, true, null], b={}}", o.toString());
        assertEquals("\"q\\\"\\n\"", MiniJson.quote("q\"\n"));
        assertNotNull(Base64.getDecoder());
    }

    private static String hex(byte[] b) {
        StringBuilder sb = new StringBuilder();
        for (byte x : b) sb.append(String.format("%02x", x));
        return sb.toString();
    }
}
