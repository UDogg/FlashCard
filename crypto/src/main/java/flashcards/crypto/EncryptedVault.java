package flashcards.crypto;

import java.util.Base64;
import java.util.Map;

/**
 * The on-disk envelope of an encrypted vault. Field names and encoding match
 * {@code flashcards.core.Envelope} used by the web app, so files are interchangeable.
 *
 * <p>Version 2 carries {@link Kem}: the post-quantum ML-KEM-768 half of the hybrid encryption.
 * Version 1 files (passphrase only) are still read. This class only parses and formats; the
 * hybrid encryption itself lives in {@code flashcards.jvm.VaultCipher} and the web app, which share
 * the ML-KEM implementation in the Scala core.
 */
public record EncryptedVault(int version, int iterations, byte[] salt, Kem kem, byte[] iv, byte[] ciphertext, String savedAt) {
    public static final String FORMAT = "flashvault";
    public static final String KDF = "PBKDF2-SHA256";
    public static final String CIPHER = "AES-256-GCM";
    public static final String KEM = "ML-KEM-768";
    public static final String COMBINER = "HKDF-SHA256";

    public static final int ENCAPSULATION_KEY_BYTES = 1184;
    public static final int KEM_CIPHERTEXT_BYTES = 1088;
    /** 12-byte IV, 64-byte seed, 16-byte tag. */
    public static final int WRAPPED_SEED_BYTES = 12 + 64 + 16;

    /** The ML-KEM-768 parameters of a version 2 file. */
    public record Kem(byte[] encapsulationKey, byte[] wrappedSeed, byte[] ciphertext) {
        public Kem {
            if (encapsulationKey.length != ENCAPSULATION_KEY_BYTES) throw new IllegalArgumentException("ML-KEM-768 encapsulation key must be 1184 bytes");
            if (wrappedSeed.length != WRAPPED_SEED_BYTES) throw new IllegalArgumentException("Wrapped ML-KEM seed must be 92 bytes");
            if (ciphertext.length != KEM_CIPHERTEXT_BYTES) throw new IllegalArgumentException("ML-KEM-768 ciphertext must be 1088 bytes");
        }
    }

    public EncryptedVault {
        if (version != 1 && version != 2) throw new IllegalArgumentException("Unsupported vault file version: " + version);
        if ((version == 2) != (kem != null)) throw new IllegalArgumentException("Version 2 files, and only those, carry ML-KEM parameters");
    }

    /** A version 1 (passphrase-only) envelope. */
    public static EncryptedVault v1(int iterations, byte[] salt, byte[] iv, byte[] ciphertext, String savedAt) {
        return new EncryptedVault(1, iterations, salt, null, iv, ciphertext, savedAt);
    }

    public String toJson() {
        Base64.Encoder b64 = Base64.getEncoder();
        StringBuilder sb = new StringBuilder();
        sb.append("{\n")
            .append("  \"format\": \"").append(FORMAT).append("\",\n")
            .append("  \"version\": ").append(version).append(",\n")
            .append("  \"kdf\": {\n")
            .append("    \"name\": \"").append(KDF).append("\",\n")
            .append("    \"iterations\": ").append(iterations).append(",\n")
            .append("    \"salt\": \"").append(b64.encodeToString(salt)).append("\"\n")
            .append("  },\n");
        if (kem != null) {
            sb.append("  \"kem\": {\n")
                .append("    \"name\": \"").append(KEM).append("\",\n")
                .append("    \"combiner\": \"").append(COMBINER).append("\",\n")
                .append("    \"encapsulationKey\": \"").append(b64.encodeToString(kem.encapsulationKey())).append("\",\n")
                .append("    \"wrappedSeed\": \"").append(b64.encodeToString(kem.wrappedSeed())).append("\",\n")
                .append("    \"ciphertext\": \"").append(b64.encodeToString(kem.ciphertext())).append("\"\n")
                .append("  },\n");
        }
        sb.append("  \"cipher\": {\n")
            .append("    \"name\": \"").append(CIPHER).append("\",\n")
            .append("    \"iv\": \"").append(b64.encodeToString(iv)).append("\"\n")
            .append("  },\n")
            .append("  \"ciphertext\": \"").append(b64.encodeToString(ciphertext)).append("\",\n")
            .append("  \"savedAt\": ").append(MiniJson.quote(savedAt == null ? "" : savedAt)).append("\n")
            .append("}\n");
        return sb.toString();
    }

    @SuppressWarnings("unchecked")
    public static EncryptedVault fromJson(String json) {
        Map<String, Object> m = MiniJson.parseObject(json);
        if (!FORMAT.equals(m.get("format"))) throw new IllegalArgumentException("Not a flashvault file");
        Object versionObj = m.get("version");
        if (!(versionObj instanceof Number)) throw new IllegalArgumentException("Missing vault file version");
        int version = ((Number) versionObj).intValue();
        if (version != 1 && version != 2)
            throw new IllegalArgumentException("Unsupported vault file version " + version + "; please update FlashVault");
        Map<String, Object> kdf = (Map<String, Object>) m.get("kdf");
        Map<String, Object> cipher = (Map<String, Object>) m.get("cipher");
        if (kdf == null || cipher == null) throw new IllegalArgumentException("Missing kdf/cipher parameters");
        if (!KDF.equals(kdf.get("name")) || !CIPHER.equals(cipher.get("name")))
            throw new IllegalArgumentException("Unsupported encryption parameters");
        Base64.Decoder d = Base64.getDecoder();
        int iterations = ((Number) kdf.get("iterations")).intValue();
        if (iterations < 1000) throw new IllegalArgumentException("Refusing to use fewer than 1000 PBKDF2 iterations");
        Kem kem = null;
        Object kemObj = m.get("kem");
        if (version == 2) {
            if (!(kemObj instanceof Map)) throw new IllegalArgumentException("Version 2 vault file without ML-KEM parameters");
            Map<String, Object> k = (Map<String, Object>) kemObj;
            if (!KEM.equals(k.get("name")) || !COMBINER.equals(k.get("combiner")))
                throw new IllegalArgumentException("Unsupported post-quantum parameters");
            kem = new Kem(d.decode((String) k.get("encapsulationKey")), d.decode((String) k.get("wrappedSeed")), d.decode((String) k.get("ciphertext")));
        } else if (kemObj != null) {
            throw new IllegalArgumentException("A version 1 vault file cannot carry ML-KEM parameters");
        }
        Object savedAt = m.get("savedAt");
        return new EncryptedVault(
            version,
            iterations,
            d.decode((String) kdf.get("salt")),
            kem,
            d.decode((String) cipher.get("iv")),
            d.decode((String) m.get("ciphertext")),
            savedAt == null ? "" : savedAt.toString());
    }
}
