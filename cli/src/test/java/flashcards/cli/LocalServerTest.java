package flashcards.cli;

import static org.junit.Assert.*;

import flashcards.crypto.VaultCrypto;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Socket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

public class LocalServerTest {
    private Path data;
    private Path site;
    private LocalServer server;
    private URI base;
    private final AtomicReference<Path> revealed = new AtomicReference<>();
    private final HttpClient http = HttpClient.newBuilder().proxy(HttpClient.Builder.NO_PROXY).build();

    @Before
    public void setUp() throws Exception {
        data = Files.createTempDirectory("fv-data");
        site = Files.createTempDirectory("fv-site");
        Files.writeString(site.resolve("index.html"), "<h1>app</h1>");
        server = new LocalServer(data, site, "secret-token", revealed::set);
        base = server.start(0);
    }

    @After
    public void tearDown() {
        server.stop();
    }

    private HttpResponse<String> req(String method, String path, String token, String body) throws Exception {
        HttpRequest.Builder b = HttpRequest.newBuilder(base.resolve(path))
            .method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body));
        if (token != null) b.header("X-FlashVault-Token", token);
        return http.send(b.build(), HttpResponse.BodyHandlers.ofString());
    }

    private static String envelope() {
        return VaultCrypto.encrypt("{\"id\":\"x\",\"name\":\"t\"}".getBytes(StandardCharsets.UTF_8), "pass".toCharArray(), 1000).toJson();
    }

    @Test
    public void servesStaticFilesWithoutToken() throws Exception {
        HttpResponse<String> r = req("GET", "/", null, null);
        assertEquals(200, r.statusCode());
        assertTrue(r.body().contains("app"));
        assertEquals(404, req("GET", "/../etc/passwd", null, null).statusCode());
    }

    @Test
    public void apiRequiresToken() throws Exception {
        assertEquals(403, req("GET", "/api/vaults", null, null).statusCode());
        assertEquals(403, req("GET", "/api/vaults", "wrong", null).statusCode());
        HttpResponse<String> ok = req("GET", "/api/info", "secret-token", null);
        assertEquals(200, ok.statusCode());
        assertTrue(ok.body().contains("\"desktop\":true"));
    }

    @Test
    public void storesOnlyEncryptedEnvelopesAndKeepsBackups() throws Exception {
        assertEquals(422, req("PUT", "/api/vaults/a.vault.json", "secret-token", "{\"cards\":[\"plaintext!\"]}").statusCode());
        assertFalse(Files.exists(data.resolve("a.vault.json")));

        String env = envelope();
        assertEquals(200, req("PUT", "/api/vaults/a.vault.json", "secret-token", env).statusCode());
        assertEquals(env, Files.readString(data.resolve("a.vault.json")));
        assertEquals(env, req("GET", "/api/vaults/a.vault.json", "secret-token", null).body());

        assertEquals(200, req("PUT", "/api/vaults/a.vault.json", "secret-token", envelope()).statusCode());
        try (var s = Files.list(data.resolve(".backups"))) {
            assertEquals(1, s.count());
        }
        String list = req("GET", "/api/vaults", "secret-token", null).body();
        assertTrue(list, list.contains("\"name\":\"a.vault.json\""));
    }

    @Test
    public void rejectsBadNames() throws Exception {
        assertEquals(400, req("PUT", "/api/vaults/..%2Fevil.vault.json", "secret-token", envelope()).statusCode());
        assertEquals(400, req("GET", "/api/vaults/notes.txt", "secret-token", null).statusCode());
        assertEquals(404, req("GET", "/api/vaults/missing.vault.json", "secret-token", null).statusCode());
    }

    @Test
    public void revealOpensDataFolder() throws Exception {
        assertEquals(200, req("POST", "/api/reveal", "secret-token", "").statusCode());
        assertEquals(data.toAbsolutePath().normalize(), revealed.get());
    }

    /** DNS-rebinding guard: a foreign Host header is refused even with the token. */
    @Test
    public void rejectsForeignHostHeader() throws Exception {
        try (Socket sock = new Socket("127.0.0.1", server.port())) {
            OutputStream o = sock.getOutputStream();
            o.write(("GET /api/info HTTP/1.1\r\nHost: evil.example:" + server.port() + "\r\nX-FlashVault-Token: secret-token\r\nConnection: close\r\n\r\n")
                .getBytes(StandardCharsets.US_ASCII));
            o.flush();
            InputStream in = sock.getInputStream();
            String head = new String(in.readNBytes(12), StandardCharsets.US_ASCII);
            assertEquals("HTTP/1.1 421", head);
        }
    }
}
