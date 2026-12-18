package flashcards.crypto;

import java.util.Base64;
import java.util.Map;

/**
 * The on-disk envelope of an encrypted vault. Field names and encoding match
 * {@code flashcards.core.Envelope} used by the web app, so files are interchangeable.
 */
public record EncryptedVault(int iterations, byte[] salt, byte[] iv, byte[] ciphertext, String savedAt) {
    public static final String FORMAT = "flashvault";
    public static final String KDF = "PBKDF2-SHA256";
    public static final String CIPHER = "AES-256-GCM";

    public String toJson() {
        Base64.Encoder b64 = Base64.getEncoder();
        return "{\n"
            + "  \"format\": \"" + FORMAT + "\",\n"
            + "  \"version\": 1,\n"
            + "  \"kdf\": {\n"
            + "    \"name\": \"" + KDF + "\",\n"
            + "    \"iterations\": " + iterations + ",\n"
            + "    \"salt\": \"" + b64.encodeToString(salt) + "\"\n"
            + "  },\n"
            + "  \"cipher\": {\n"
            + "    \"name\": \"" + CIPHER + "\",\n"
            + "    \"iv\": \"" + b64.encodeToString(iv) + "\"\n"
            + "  },\n"
            + "  \"ciphertext\": \"" + b64.encodeToString(ciphertext) + "\",\n"
            + "  \"savedAt\": " + MiniJson.quote(savedAt == null ? "" : savedAt) + "\n"
            + "}\n";
    }

    @SuppressWarnings("unchecked")
    public static EncryptedVault fromJson(String json) {
        Map<String, Object> m = MiniJson.parseObject(json);
        if (!FORMAT.equals(m.get("format"))) throw new IllegalArgumentException("Not a flashvault file");
        Object version = m.get("version");
        if (!(version instanceof Number) || ((Number) version).intValue() != 1)
            throw new IllegalArgumentException("Unsupported vault file version: " + version);
        Map<String, Object> kdf = (Map<String, Object>) m.get("kdf");
        Map<String, Object> cipher = (Map<String, Object>) m.get("cipher");
        if (kdf == null || cipher == null) throw new IllegalArgumentException("Missing kdf/cipher parameters");
        if (!KDF.equals(kdf.get("name")) || !CIPHER.equals(cipher.get("name")))
            throw new IllegalArgumentException("Unsupported encryption parameters");
        Base64.Decoder d = Base64.getDecoder();
        int iterations = ((Number) kdf.get("iterations")).intValue();
        if (iterations < 1000) throw new IllegalArgumentException("Refusing to use fewer than 1000 PBKDF2 iterations");
        Object savedAt = m.get("savedAt");
        return new EncryptedVault(
            iterations,
            d.decode((String) kdf.get("salt")),
            d.decode((String) cipher.get("iv")),
            d.decode((String) m.get("ciphertext")),
            savedAt == null ? "" : savedAt.toString());
    }
}
