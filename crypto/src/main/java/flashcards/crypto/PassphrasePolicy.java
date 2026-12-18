package flashcards.crypto;

/** Rough passphrase strength estimate (character-class entropy), shared with the web UI's meter. */
public final class PassphrasePolicy {
    public enum Strength { WEAK, FAIR, GOOD, STRONG }

    private PassphrasePolicy() {}

    public static double entropyBits(String p) {
        if (p == null || p.isEmpty()) return 0;
        int pool = 0;
        if (p.chars().anyMatch(Character::isLowerCase)) pool += 26;
        if (p.chars().anyMatch(Character::isUpperCase)) pool += 26;
        if (p.chars().anyMatch(Character::isDigit)) pool += 10;
        if (p.chars().anyMatch(ch -> !Character.isLetterOrDigit(ch))) pool += 33;
        long distinct = p.chars().distinct().count();
        double effectiveLength = Math.min(p.length(), distinct * 2.0);
        return effectiveLength * (Math.log(Math.max(pool, 1)) / Math.log(2));
    }

    public static Strength strength(String p) {
        double bits = entropyBits(p);
        if (bits < 40) return Strength.WEAK;
        if (bits < 60) return Strength.FAIR;
        if (bits < 80) return Strength.GOOD;
        return Strength.STRONG;
    }
}
