package flashcards.cli;

import flashcards.core.Card;
import flashcards.core.Csv;
import flashcards.core.Deck;
import flashcards.core.QueueCounts;
import flashcards.core.StatsSummary;
import flashcards.core.StudyItem;
import flashcards.core.Vault;
import flashcards.crypto.EncryptedVault;
import flashcards.crypto.PassphrasePolicy;
import flashcards.crypto.VaultCrypto;
import flashcards.crypto.WrongPassphraseException;
import flashcards.jvm.Vaults;

import java.io.BufferedReader;
import java.io.Console;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * {@code flashcards} — command-line companion for encrypted flashcard vaults.
 *
 * <p>Written in Java on top of the Scala core (via {@link Vaults}); the vault format is identical to the
 * one the web app reads and writes, so the same file can be edited from the terminal, the browser, or both.
 */
public final class Main {
    static final String ENV_PASSPHRASE = "FLASHVAULT_PASSPHRASE";
    static final String ENV_NEW_PASSPHRASE = "FLASHVAULT_NEW_PASSPHRASE";

    private final PrintStream out;
    private final PrintStream err;
    private final BufferedReader in;
    private final Map<String, String> env;

    Main(PrintStream out, PrintStream err, BufferedReader in, Map<String, String> env) {
        this.out = out;
        this.err = err;
        this.in = in;
        this.env = env;
    }

    public static void main(String[] args) {
        BufferedReader in = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8));
        PrintStream out = new PrintStream(new java.io.FileOutputStream(java.io.FileDescriptor.out), true, StandardCharsets.UTF_8);
        PrintStream err = new PrintStream(new java.io.FileOutputStream(java.io.FileDescriptor.err), true, StandardCharsets.UTF_8);
        int code = new Main(out, err, in, System.getenv()).run(args);
        System.exit(code);
    }

    // ---- argument parsing ------------------------------------------------------------------------

    static final class Args {
        final List<String> positional = new ArrayList<>();
        final Map<String, String> options = new HashMap<>();

        static Args parse(String[] argv, int from) {
            Args a = new Args();
            for (int i = from; i < argv.length; i++) {
                String s = argv[i];
                if (s.startsWith("--")) {
                    String key = s.substring(2);
                    int eq = key.indexOf('=');
                    if (eq >= 0) a.options.put(key.substring(0, eq), key.substring(eq + 1));
                    else if (i + 1 < argv.length && !argv[i + 1].startsWith("--")) a.options.put(key, argv[++i]);
                    else a.options.put(key, "true");
                } else a.positional.add(s);
            }
            return a;
        }

        String pos(int i, String name) {
            if (i >= positional.size()) throw new UsageException("Missing argument: " + name);
            return positional.get(i);
        }

        String opt(String k, String def) { return options.getOrDefault(k, def); }
        boolean flag(String k) { return "true".equals(options.get(k)); }
    }

    static final class UsageException extends RuntimeException {
        private static final long serialVersionUID = 1L;
        UsageException(String m) { super(m); }
    }

    int run(String[] argv) {
        if (argv.length == 0 && LocalServer.hasBundledSite() && !java.awt.GraphicsEnvironment.isHeadless()) {
            argv = new String[] {"desktop"}; // double-clicking the jar starts the desktop app
        }
        if (argv.length == 0 || argv[0].equals("help") || argv[0].equals("--help") || argv[0].equals("-h")) {
            usage();
            return 0;
        }
        Args a = Args.parse(argv, 1);
        try {
            switch (argv[0]) {
                case "init": return init(a);
                case "info": return info(a);
                case "list": return list(a);
                case "decks": return decks(a);
                case "add": return add(a);
                case "import": return importCsv(a);
                case "export": return export(a);
                case "decrypt": return decrypt(a);
                case "encrypt": return encrypt(a);
                case "passwd": return passwd(a);
                case "upgrade": return upgrade(a);
                case "verify": return verify(a);
                case "check": return check(a);
                case "stats": return stats(a);
                case "study": return study(a);
                case "merge": return merge(a);
                case "serve": return serve(a);
                case "desktop": return new DesktopApp(out, Path.of(a.opt("data", DesktopApp.defaultDataDir().toString())))
                    .run(Integer.parseInt(a.opt("port", "0")), a.options.containsKey("dir") ? Path.of(a.opt("dir", "site")) : null,
                        !a.flag("no-open"), !a.flag("no-window"));
                case "version": out.println("flashcards " + LocalServer.VERSION); return 0;
                default:
                    err.println("Unknown command: " + argv[0]);
                    usage();
                    return 2;
            }
        } catch (UsageException e) {
            err.println("error: " + e.getMessage());
            return 2;
        } catch (WrongPassphraseException e) {
            err.println("error: " + e.getMessage());
            return 3;
        } catch (Exception e) {
            err.println("error: " + e.getMessage());
            return 1;
        }
    }

    private void usage() {
        out.println(String.join("\n",
            "flashcards — encrypted flashcard vault tool",
            "",
            "Usage: flashcards <command> [args] [--options]",
            "",
            "  init    <vault> [--name N] [--samples]        create a new encrypted vault (optionally with sample decks)",
            "  info    <vault>                               show envelope + vault summary",
            "  decks   <vault>                               list decks with due counts",
            "  list    <vault> [--query Q] [--limit N]       search cards (same syntax as the web app)",
            "  add     <vault> --front F [--back B] [--deck D] [--kind basic|reversed|cloze|typein] [--tags T]",
            "  import  <vault> <file.csv|tsv> [--deck D]     bulk import (front,back,tags,deck,notes,kind)",
            "  export  <vault> <out.csv|out.tsv>             export cards as plaintext CSV/TSV",
            "  decrypt <vault> <out.json>                    write decrypted JSON (handle with care!)",
            "  encrypt <in.json> <vault>                     encrypt a plaintext JSON vault",
            "  passwd  <vault>                               change the passphrase (re-encrypts)",
            "  upgrade <vault>                               re-encrypt an older vault with post-quantum ML-KEM-768",
            "  verify  <vault>                               check the file decrypts and parses",
            "  check   <file...>                             validate encrypted envelopes (no passphrase; for CI)",
            "  stats   <vault>                               learning statistics",
            "  study   <vault> [--deck D]                    review due cards in the terminal",
            "  merge   <a> <b> --out <vault>                 conflict-free merge of two copies",
            "  desktop [--data DIR] [--no-open] [--no-window] run the desktop app (vault files in ~/FlashVault)",
            "  serve   [--dir site] [--port 8080]            serve the web app locally (static, like GitHub Pages)",
            "",
            "Run the jar without arguments to start the desktop app.",
            "",
            "The passphrase is read from $" + ENV_PASSPHRASE + " if set, otherwise prompted for.",
            "For passwd, the new passphrase may be given in $" + ENV_NEW_PASSPHRASE + "."));
    }

    // ---- passphrases -----------------------------------------------------------------------------

    char[] readSecret(String prompt, String envVar) throws IOException {
        String fromEnv = env.get(envVar);
        if (fromEnv != null && !fromEnv.isEmpty()) return fromEnv.toCharArray();
        Console console = System.console();
        if (console != null) {
            char[] p = console.readPassword("%s", prompt);
            if (p == null) throw new UsageException("No passphrase given");
            return p;
        }
        err.print(prompt);
        err.flush();
        String line = in.readLine();
        if (line == null) throw new UsageException("No passphrase given");
        return line.toCharArray();
    }

    char[] newPassphrase(Args a, String envVar) throws IOException {
        char[] p = readSecret("New passphrase: ", envVar);
        if (env.get(envVar) == null && System.console() != null) {
            char[] again = readSecret("Repeat passphrase: ", "__none__");
            if (!Arrays.equals(p, again)) throw new UsageException("Passphrases do not match");
        }
        PassphrasePolicy.Strength s = PassphrasePolicy.strength(new String(p));
        if (s == PassphrasePolicy.Strength.WEAK && !a.flag("allow-weak"))
            throw new UsageException("Passphrase is too weak (use 4+ random words or 12+ mixed characters, or pass --allow-weak)");
        err.println("Passphrase strength: " + s.name().toLowerCase(Locale.ROOT));
        return p;
    }

    private Vault open(Path p, char[] pass) throws IOException, WrongPassphraseException {
        if (!Files.exists(p)) throw new UsageException("No such vault: " + p);
        try {
            return Vaults.load(p, pass);
        } catch (RuntimeException e) {
            if (e.getCause() instanceof WrongPassphraseException) throw (WrongPassphraseException) e.getCause();
            throw e;
        }
    }

    private Vault open(Path p) throws IOException, WrongPassphraseException {
        return open(p, readSecret("Passphrase for " + p.getFileName() + ": ", ENV_PASSPHRASE));
    }

    // ---- commands --------------------------------------------------------------------------------

    private int init(Args a) throws IOException {
        Path p = Path.of(a.pos(0, "vault"));
        if (Files.exists(p) && !a.flag("force")) throw new UsageException(p + " already exists (use --force to overwrite)");
        String name = a.opt("name", p.getFileName().toString().replace(".vault.json", ""));
        char[] pass = newPassphrase(a, ENV_PASSPHRASE);
        int iterations = Integer.parseInt(a.opt("iterations", String.valueOf(VaultCrypto.DEFAULT_ITERATIONS)));
        Vaults.save(p, a.flag("samples") ? Vaults.createWithSamples(name) : Vaults.create(name), pass, iterations);
        out.println("Created encrypted vault '" + name + "' at " + p);
        return 0;
    }

    private int info(Args a) throws Exception {
        Path p = Path.of(a.pos(0, "vault"));
        EncryptedVault env = EncryptedVault.fromJson(Files.readString(p));
        out.printf("File:        %s (%,d bytes)%n", p, Files.size(p));
        if (env.version() >= 2)
            out.printf("Encryption:  %s, %s (%,d iterations) + %s (FIPS 203) via %s, format v%d%n",
                EncryptedVault.CIPHER, EncryptedVault.KDF, env.iterations(), EncryptedVault.KEM, EncryptedVault.COMBINER, env.version());
        else
            out.printf("Encryption:  %s, %s (%,d iterations), format v1: no post-quantum layer yet (run 'upgrade')%n",
                EncryptedVault.CIPHER, EncryptedVault.KDF, env.iterations());
        out.printf("Saved at:    %s%n", env.savedAt());
        Vault v = open(p);
        out.printf("Vault:       %s%n", v.name());
        out.printf("Decks:       %d%n", v.decks().size());
        out.printf("Cards:       %d%n", v.cards().size());
        out.printf("Reviews:     %d%n", v.reviews().size());
        QueueCounts c = Vaults.counts(v, null);
        out.printf("Due now:     %d new, %d learning, %d review%n", c.newCount(), c.learning(), c.review());
        return 0;
    }

    private int decks(Args a) throws Exception {
        Vault v = open(Path.of(a.pos(0, "vault")));
        out.printf("%-40s %6s %6s %6s %6s%n", "DECK", "CARDS", "NEW", "LEARN", "DUE");
        for (Deck d : Vaults.decks(v)) {
            long n = Vaults.cards(v).stream().filter(c -> c.deckId().equals(d.id())).count();
            QueueCounts c = Vaults.counts(v, d.id());
            out.printf("%-40s %6d %6d %6d %6d%s%n", d.name(), n, c.newCount(), c.learning(), c.review(), d.archived() ? "  (archived)" : "");
        }
        return 0;
    }

    private int list(Args a) throws Exception {
        Vault v = open(Path.of(a.pos(0, "vault")));
        List<Card> cards = Vaults.search(v, a.opt("query", ""));
        int limit = Integer.parseInt(a.opt("limit", "50"));
        cards.stream().limit(limit).forEach(c -> out.printf("%-20s %-18s %-45s %-30s %s%n",
            c.id(), trunc(Vaults.deckName(v, c.deckId()), 18), Vaults.plain(c.front(), 45), Vaults.plain(c.back(), 30), Vaults.tags(c)));
        out.printf("%d card(s)%s%n", cards.size(), cards.size() > limit ? " (showing " + limit + ")" : "");
        return 0;
    }

    private int add(Args a) throws Exception {
        Path p = Path.of(a.pos(0, "vault"));
        char[] pass = readSecret("Passphrase: ", ENV_PASSPHRASE);
        Vault v = open(p, pass);
        Object[] r = Vaults.ensureDeck(v, a.opt("deck", "Default"));
        v = (Vault) r[0];
        Deck d = (Deck) r[1];
        String front = a.options.get("front");
        if (front == null) throw new UsageException("--front is required");
        v = Vaults.addCard(v, d.id(), a.opt("kind", "basic"), front, a.opt("back", ""), a.opt("tags", ""));
        Vaults.save(p, v, pass, Vaults.iterationsOf(p));
        out.println("Added card to '" + d.name() + "'");
        return 0;
    }

    private int importCsv(Args a) throws Exception {
        Path p = Path.of(a.pos(0, "vault"));
        Path file = Path.of(a.pos(1, "file"));
        char[] pass = readSecret("Passphrase: ", ENV_PASSPHRASE);
        Vault v = open(p, pass);
        Object[] r = Vaults.ensureDeck(v, a.opt("deck", "Default"));
        Csv.ImportResult res = Vaults.importCsv((Vault) r[0], Files.readString(file), ((Deck) r[1]).id());
        Vaults.save(p, res.vault(), pass, Vaults.iterationsOf(p));
        out.printf("Imported %d card(s), skipped %d, created %d deck(s)%n", res.added(), res.skipped(), res.decksCreated());
        return 0;
    }

    private int export(Args a) throws Exception {
        Path p = Path.of(a.pos(0, "vault"));
        Path target = Path.of(a.pos(1, "output"));
        Vault v = open(p);
        char delim = target.toString().endsWith(".tsv") ? '\t' : ',';
        Files.writeString(target, Vaults.exportCsv(v, delim));
        err.println("warning: " + target + " is NOT encrypted. Do not commit it.");
        out.println("Exported " + v.cards().size() + " card(s) to " + target);
        return 0;
    }

    private int decrypt(Args a) throws Exception {
        Vault v = open(Path.of(a.pos(0, "vault")));
        Path target = Path.of(a.pos(1, "output"));
        Files.writeString(target, Vaults.toJson(v, true));
        err.println("warning: " + target + " is NOT encrypted. Do not commit it.");
        return 0;
    }

    private int encrypt(Args a) throws Exception {
        Path src = Path.of(a.pos(0, "input"));
        Path target = Path.of(a.pos(1, "vault"));
        Vault v = Vaults.fromJson(Files.readString(src));
        char[] pass = newPassphrase(a, ENV_PASSPHRASE);
        Vaults.save(target, v, pass, Integer.parseInt(a.opt("iterations", String.valueOf(VaultCrypto.DEFAULT_ITERATIONS))));
        out.println("Encrypted " + v.cards().size() + " card(s) into " + target);
        return 0;
    }

    private int passwd(Args a) throws Exception {
        Path p = Path.of(a.pos(0, "vault"));
        Vault v = open(p);
        char[] fresh = newPassphrase(a, ENV_NEW_PASSPHRASE);
        v = Vaults.audit(v, "vault.passwd", "passphrase changed (cli)");
        Vaults.save(p, v, fresh, Integer.parseInt(a.opt("iterations", String.valueOf(Vaults.iterationsOf(p)))));
        out.println("Passphrase changed; vault re-encrypted with a new salt and IV.");
        return 0;
    }

    private int upgrade(Args a) throws Exception {
        Path p = Path.of(a.pos(0, "vault"));
        EncryptedVault before = EncryptedVault.fromJson(Files.readString(p));
        char[] pass = readSecret("Passphrase: ", ENV_PASSPHRASE);
        Vault v = Vaults.load(p, pass);
        if (before.version() >= 2 && !a.flag("force")) {
            out.println(p + " already uses ML-KEM-768 (format v" + before.version() + "); nothing to do.");
            return 0;
        }
        Vaults.save(p, Vaults.audit(v, "vault.upgrade", "re-encrypted with ML-KEM-768 (cli)"), pass, before.iterations());
        out.println("Upgraded " + p + " to format v2: AES-256-GCM keyed by your passphrase and ML-KEM-768.");
        return 0;
    }

    private int verify(Args a) throws Exception {
        Path p = Path.of(a.pos(0, "vault"));
        Vault v = open(p);
        int dupes = Vaults.duplicates(v);
        long orphans = Vaults.cards(v).stream().filter(c -> Vaults.findDeck(v, c.deckId()) == null).count();
        out.printf("OK: %s decrypts and parses (%d decks, %d cards)%n", p, v.decks().size(), v.cards().size());
        if (dupes > 0) out.printf("note: %d group(s) of duplicate cards%n", dupes);
        if (orphans > 0) out.printf("warning: %d card(s) reference a missing deck%n", orphans);
        return orphans > 0 ? 4 : 0;
    }

    /** Structural check without the passphrase: is every file a well-formed encrypted envelope? */
    private int check(Args a) throws IOException {
        if (a.positional.isEmpty()) throw new UsageException("Give one or more vault files");
        int bad = 0;
        for (String f : a.positional) {
            try {
                EncryptedVault ev = EncryptedVault.fromJson(Files.readString(Path.of(f)));
                if (ev.salt().length < 16 || ev.iv().length != 12 || ev.ciphertext().length < 17)
                    throw new IllegalArgumentException("parameters too small");
                if (ev.iterations() < 100_000) throw new IllegalArgumentException("fewer than 100,000 PBKDF2 iterations");
                out.printf("ok    %s (%,d iterations, %,d bytes ciphertext)%n", f, ev.iterations(), ev.ciphertext().length);
            } catch (RuntimeException e) {
                bad++;
                out.printf("FAIL  %s: %s%n", f, e.getMessage());
            }
        }
        return bad == 0 ? 0 : 5;
    }

    private int stats(Args a) throws Exception {
        Vault v = open(Path.of(a.pos(0, "vault")));
        StatsSummary s = Vaults.stats(v);
        out.printf("Cards: %d (%d items: %d new, %d learning, %d review, %d mature), %d suspended%n",
            s.totalCards(), s.totalItems(), s.newItems(), s.learningItems(), s.reviewItems(), s.matureItems(), s.suspendedCards());
        out.printf("Today: %d reviews in %.1f min · streak %d day(s)%n", s.reviewsToday(), s.timeTodayMs() / 60000.0, s.streakDays());
        out.printf("Retention (30d): %s · average recall probability now: %s%n",
            s.trueRetention30d().isDefined() ? String.format("%.1f%%", 100 * (Double) s.trueRetention30d().get()) : "n/a",
            s.averageRetrievability().isDefined() ? String.format("%.1f%%", 100 * (Double) s.averageRetrievability().get()) : "n/a");
        StringBuilder f = new StringBuilder("Due next 7 days:");
        for (int i = 0; i < 7; i++) f.append(' ').append(s.forecast().apply(i));
        out.println(f);
        return 0;
    }

    private int study(Args a) throws Exception {
        Path p = Path.of(a.pos(0, "vault"));
        char[] pass = readSecret("Passphrase: ", ENV_PASSPHRASE);
        Vault v = open(p, pass);
        String deckId = null;
        if (a.options.containsKey("deck")) {
            Deck d = Vaults.findDeck(v, a.opt("deck", ""));
            if (d == null) throw new UsageException("No such deck: " + a.opt("deck", ""));
            deckId = d.id();
        }
        int done = 0;
        try {
            while (true) {
                StudyItem item = Vaults.nextItem(v, deckId);
                if (item == null) { out.println("\nCongratulations — nothing more is due right now."); break; }
                String[] faces = Vaults.faces(item);
                QueueCounts c = Vaults.counts(v, deckId);
                out.printf("%n[%d new · %d learning · %d review]  %s%n", c.newCount(), c.learning(), c.review(), Vaults.deckName(v, item.card().deckId()));
                out.println("Q: " + faces[0]);
                out.print("   (Enter to reveal, q to quit) ");
                out.flush();
                long start = System.currentTimeMillis();
                String line = in.readLine();
                if (line == null || line.trim().equalsIgnoreCase("q")) break;
                out.println("A: " + faces[1]);
                out.println("   " + String.join("  ", Vaults.previewLabels(v, item)));
                int rating = -1;
                while (rating < 1 || rating > 4) {
                    out.print("   rating> ");
                    out.flush();
                    String r = in.readLine();
                    if (r == null || r.trim().equalsIgnoreCase("q")) { rating = 0; break; }
                    try { rating = Integer.parseInt(r.trim()); } catch (NumberFormatException ignored) { rating = -1; }
                }
                if (rating == 0) break;
                v = Vaults.answer(v, item, rating, Math.min(System.currentTimeMillis() - start, 60_000));
                done++;
            }
        } finally {
            if (done > 0) {
                Vaults.save(p, v, pass, Vaults.iterationsOf(p));
                out.printf("Saved %d review(s).%n", done);
            }
        }
        return 0;
    }

    private int merge(Args a) throws Exception {
        Path pa = Path.of(a.pos(0, "a"));
        Path pb = Path.of(a.pos(1, "b"));
        Path outPath = Path.of(a.opt("out", pa.toString()));
        char[] pass = readSecret("Passphrase: ", ENV_PASSPHRASE);
        Vault merged = Vaults.merge(open(pa, pass), open(pb, pass));
        Vaults.save(outPath, merged, pass, Vaults.iterationsOf(pa));
        out.printf("Merged into %s: %d decks, %d cards, %d reviews%n", outPath, merged.decks().size(), merged.cards().size(), merged.reviews().size());
        return 0;
    }

    private int serve(Args a) throws IOException {
        Path dir = a.options.containsKey("dir") || !LocalServer.hasBundledSite() ? Path.of(a.opt("dir", "site")) : null;
        if (dir != null && !Files.isDirectory(dir)) throw new UsageException(dir + " does not exist. Build it with: sbt web/buildSite");
        LocalServer s = new LocalServer(null, dir, "", p -> { });
        java.net.URI uri = s.start(Integer.parseInt(a.opt("port", "8080")));
        out.println("Serving " + (dir == null ? "bundled web app" : dir.toAbsolutePath()) + " at " + uri.toString().replace("127.0.0.1", "localhost") + "  (Ctrl+C to stop)");
        try {
            Thread.currentThread().join();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        return 0;
    }

    private static String trunc(String s, int n) {
        return s.length() <= n ? s : s.substring(0, n - 1) + "…";
    }
}
