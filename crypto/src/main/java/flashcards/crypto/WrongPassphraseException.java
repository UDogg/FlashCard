package flashcards.crypto;

/** Thrown when authenticated decryption fails: wrong passphrase or a tampered/corrupted file. */
public final class WrongPassphraseException extends Exception {
    private static final long serialVersionUID = 1L;

    public WrongPassphraseException() {
        super("Wrong passphrase, or the vault file has been modified or corrupted.");
    }
}
