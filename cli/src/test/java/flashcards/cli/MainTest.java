package flashcards.cli;

import static org.junit.Assert.*;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.junit.Test;

public class MainTest {
    private static final Map<String, String> ENV = Map.of(Main.ENV_PASSPHRASE, "a sturdy test passphrase 42");

    private static String[] run(Map<String, String> env, String stdin, String... args) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ByteArrayOutputStream err = new ByteArrayOutputStream();
        int code = new Main(new PrintStream(out, true, StandardCharsets.UTF_8), new PrintStream(err, true, StandardCharsets.UTF_8),
            new BufferedReader(new StringReader(stdin)), env).run(args);
        return new String[] {String.valueOf(code), out.toString(StandardCharsets.UTF_8), err.toString(StandardCharsets.UTF_8)};
    }

    @Test
    public void fullWorkflow() throws Exception {
        Path dir = Files.createTempDirectory("fc");
        String vault = dir.resolve("t.vault.json").toString();

        assertEquals("0", run(ENV, "", "init", vault, "--name", "Test", "--iterations", "2000")[0]);
        assertFalse("vault must not contain plaintext", Files.readString(Path.of(vault)).contains("Test"));

        assertEquals("0", run(ENV, "", "add", vault, "--front", "Capital of France?", "--back", "Paris", "--deck", "Geo", "--tags", "europe")[0]);
        Path csv = dir.resolve("in.csv");
        Files.writeString(csv, "front,back,tags\nH2O?,Water,chem\n{{c1::Au}} is gold,,chem\n");
        String[] imp = run(ENV, "", "import", vault, csv.toString(), "--deck", "Science");
        assertEquals(imp[2], "0", imp[0]);
        assertTrue(imp[1].contains("Imported 2"));

        String[] list = run(ENV, "", "list", vault, "--query", "tag:chem");
        assertTrue(list[1].contains("2 card(s)"));

        String[] study = run(ENV, "\n3\n\n3\nq\n", "study", vault, "--deck", "Geo");
        assertEquals(study[2], "0", study[0]);
        assertTrue(study[1], study[1].contains("Saved 2 review(s)"));

        String[] stats = run(ENV, "", "stats", vault);
        assertTrue(stats[1].contains("Today: 2 reviews"));

        assertEquals("3", run(Map.of(Main.ENV_PASSPHRASE, "wrong"), "", "info", vault)[0]);

        Map<String, String> pw = Map.of(Main.ENV_PASSPHRASE, "a sturdy test passphrase 42", Main.ENV_NEW_PASSPHRASE, "another quite long passphrase 7");
        assertEquals("0", run(pw, "", "passwd", vault)[0]);
        String[] verify = run(Map.of(Main.ENV_PASSPHRASE, "another quite long passphrase 7"), "", "verify", vault);
        assertEquals(verify[2], "0", verify[0]);
        assertTrue(verify[1].contains("3 cards"));
    }

    @Test
    public void weakPassphraseRejected() throws Exception {
        Path dir = Files.createTempDirectory("fc");
        String[] r = run(Map.of(Main.ENV_PASSPHRASE, "abc"), "", "init", dir.resolve("w.vault.json").toString());
        assertEquals("2", r[0]);
        assertTrue(r[2].contains("too weak"));
    }
}
