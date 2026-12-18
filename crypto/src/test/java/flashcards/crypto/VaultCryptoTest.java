package flashcards.crypto;

import static org.junit.Assert.*;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import org.junit.Test;

public class VaultCryptoTest {
    private static final char[] PASS = "correct horse battery staple".toCharArray();

    @Test
    public void roundTrip() throws Exception {
        EncryptedVault ev = VaultCrypto.encrypt("{\"hello\":\"wörld\"}".getBytes(StandardCharsets.UTF_8), PASS, 10_000);
        EncryptedVault parsed = EncryptedVault.fromJson(ev.toJson());
        assertEquals("{\"hello\":\"wörld\"}", new String(VaultCrypto.decrypt(parsed, PASS), StandardCharsets.UTF_8));
        assertEquals(16, ev.salt().length);
        assertEquals(12, ev.iv().length);
    }

    @Test(expected = WrongPassphraseException.class)
    public void wrongPassphraseFails() throws Exception {
        EncryptedVault ev = VaultCrypto.encrypt("secret".getBytes(StandardCharsets.UTF_8), PASS, 10_000);
        VaultCrypto.decrypt(ev, "nope".toCharArray());
    }

    @Test(expected = WrongPassphraseException.class)
    public void tamperingIsDetected() throws Exception {
        EncryptedVault ev = VaultCrypto.encrypt("secret".getBytes(StandardCharsets.UTF_8), PASS, 10_000);
        byte[] ct = ev.ciphertext().clone();
        ct[0] ^= 1;
        VaultCrypto.decrypt(new EncryptedVault(ev.iterations(), ev.salt(), ev.iv(), ct, ev.savedAt()), PASS);
    }

    @Test
    public void freshIvAndSaltEachTime() {
        EncryptedVault a = VaultCrypto.encrypt("x".getBytes(StandardCharsets.UTF_8), PASS, 10_000);
        EncryptedVault b = VaultCrypto.encrypt("x".getBytes(StandardCharsets.UTF_8), PASS, 10_000);
        assertFalse(java.util.Arrays.equals(a.iv(), b.iv()));
        assertFalse(java.util.Arrays.equals(a.salt(), b.salt()));
    }

    /** Known-answer vector: PBKDF2-HMAC-SHA256("password","salt",1) per RFC 7914 §11. */
    @Test
    public void pbkdf2KnownAnswer() {
        byte[] key = VaultCrypto.deriveKey("password".toCharArray(), "salt".getBytes(StandardCharsets.US_ASCII), 1).getEncoded();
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
