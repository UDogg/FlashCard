package flashcards.cli;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import flashcards.crypto.EncryptedVault;
import flashcards.crypto.MiniJson;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Loopback HTTP server behind the desktop app and {@code flashcards serve}.
 *
 * <p>Serves the web app (from a directory or from the jar's {@code webapp/} resources) and, in desktop mode,
 * a tiny storage API that reads and writes encrypted vault files in a local data folder:
 *
 * <pre>
 *   GET  /api/info                 {"desktop":true,"dataDir":"…","version":"…"}
 *   GET  /api/vaults               [{"name":"x.vault.json","size":123,"modified":1700000000000}, …]
 *   GET  /api/vaults/{name}        the encrypted envelope
 *   PUT  /api/vaults/{name}        store an encrypted envelope (anything else is rejected)
 *   POST /api/reveal               open the data folder in the system file manager
 * </pre>
 *
 * <p>Security: binds to 127.0.0.1 only; every API call must carry the per-launch random token in the
 * {@code X-FlashVault-Token} header (a custom header cannot be sent cross-origin without a CORS
 * pre-flight, which this server never approves); the Host header must be loopback (DNS-rebinding guard);
 * file names are whitelisted; and only well-formed ciphertext envelopes are ever written to disk.
 * Every overwrite keeps a rolling backup in {@code .backups/}.
 */
public final class LocalServer {
    public static final String VERSION = "2.1.0";
    static final int MAX_BODY = 64 * 1024 * 1024;
    static final int BACKUPS_KEPT = 10;
    static final Pattern NAME = Pattern.compile("^[A-Za-z0-9][A-Za-z0-9._-]{0,120}\\.vault\\.json$");

    private static final Map<String, String> TYPES = Map.of(
        "html", "text/html; charset=utf-8",
        "js", "text/javascript; charset=utf-8",
        "css", "text/css; charset=utf-8",
        "json", "application/json; charset=utf-8",
        "webmanifest", "application/manifest+json",
        "svg", "image/svg+xml",
        "png", "image/png",
        "ico", "image/x-icon");

    private final Path dataDir;      // null = static only (no storage API)
    private final Path siteDir;      // null = serve from classpath webapp/
    private final String token;
    private final Consumer<Path> reveal;
    private HttpServer server;
    private int port;

    public LocalServer(Path dataDir, Path siteDir, String token, Consumer<Path> reveal) {
        this.dataDir = dataDir == null ? null : dataDir.toAbsolutePath().normalize();
        this.siteDir = siteDir == null ? null : siteDir.toAbsolutePath().normalize();
        this.token = token;
        this.reveal = reveal;
    }

    public URI start(int requestedPort) throws IOException {
        if (dataDir != null) Files.createDirectories(dataDir);
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), requestedPort), 0);
        server.setExecutor(Executors.newFixedThreadPool(4, r -> {
            Thread t = new Thread(r, "flashvault-http");
            t.setDaemon(true);
            return t;
        }));
        server.createContext("/", this::handle);
        server.start();
        port = server.getAddress().getPort();
        return URI.create("http://127.0.0.1:" + port + "/");
    }

    public int port() { return port; }

    public void stop() {
        if (server != null) server.stop(0);
    }

    public Path dataDir() { return dataDir; }

    /** True when the app's files are available (directory or bundled resources). */
    public static boolean hasBundledSite() {
        return LocalServer.class.getClassLoader().getResource("webapp/index.html") != null;
    }

    // ---- request handling ------------------------------------------------------------------------

    private void handle(HttpExchange ex) throws IOException {
        try {
            ex.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
            ex.getResponseHeaders().set("Referrer-Policy", "no-referrer");
            ex.getResponseHeaders().set("Cross-Origin-Resource-Policy", "same-origin");
            if (!loopbackHost(ex.getRequestHeaders().getFirst("Host"))) {
                send(ex, 421, "text/plain", "Misdirected request");
                return;
            }
            String path = ex.getRequestURI().getPath();
            if (path.startsWith("/api/")) api(ex, path);
            else staticFile(ex, path);
        } catch (Exception e) {
            send(ex, 500, "text/plain", "Internal error");
        } finally {
            ex.close();
        }
    }

    private boolean loopbackHost(String host) {
        if (host == null) return false;
        String h = host.toLowerCase();
        return h.equals("127.0.0.1:" + port) || h.equals("localhost:" + port) || h.equals("[::1]:" + port);
    }

    private boolean authorized(HttpExchange ex) {
        String given = ex.getRequestHeaders().getFirst("X-FlashVault-Token");
        return given != null && MessageDigest.isEqual(given.getBytes(StandardCharsets.UTF_8), token.getBytes(StandardCharsets.UTF_8));
    }

    private void api(HttpExchange ex, String path) throws IOException {
        ex.getResponseHeaders().set("Cache-Control", "no-store");
        if (dataDir == null) { send(ex, 404, "text/plain", "No storage API in this mode"); return; }
        if (!authorized(ex)) { send(ex, 403, "application/json", "{\"error\":\"missing or wrong token\"}"); return; }
        String method = ex.getRequestMethod();
        if (path.equals("/api/info") && method.equals("GET")) {
            send(ex, 200, "application/json", "{\"desktop\":true,\"version\":" + MiniJson.quote(VERSION)
                + ",\"dataDir\":" + MiniJson.quote(dataDir.toString()) + "}");
        } else if (path.equals("/api/vaults") && method.equals("GET")) {
            send(ex, 200, "application/json", listJson());
        } else if (path.equals("/api/reveal") && method.equals("POST")) {
            reveal.accept(dataDir);
            send(ex, 200, "application/json", "{}");
        } else if (path.startsWith("/api/vaults/")) {
            String name = path.substring("/api/vaults/".length());
            if (!NAME.matcher(name).matches()) { send(ex, 400, "application/json", "{\"error\":\"invalid file name\"}"); return; }
            Path file = dataDir.resolve(name);
            switch (method) {
                case "GET":
                    if (!Files.isRegularFile(file)) send(ex, 404, "application/json", "{\"error\":\"not found\"}");
                    else send(ex, 200, "application/json", Files.readString(file, StandardCharsets.UTF_8));
                    break;
                case "PUT":
                    byte[] body = readBody(ex);
                    if (body == null) { send(ex, 413, "application/json", "{\"error\":\"too large\"}"); return; }
                    String json = new String(body, StandardCharsets.UTF_8);
                    try {
                        EncryptedVault.fromJson(json); // refuse anything that is not an encrypted envelope
                    } catch (RuntimeException e) {
                        send(ex, 422, "application/json", "{\"error\":" + MiniJson.quote("not an encrypted vault: " + e.getMessage()) + "}");
                        return;
                    }
                    write(file, json);
                    send(ex, 200, "application/json", "{\"saved\":" + MiniJson.quote(name) + "}");
                    break;
                default:
                    send(ex, 405, "text/plain", "Method not allowed");
            }
        } else {
            send(ex, 404, "application/json", "{\"error\":\"unknown endpoint\"}");
        }
    }

    private String listJson() throws IOException {
        List<String> items = new ArrayList<>();
        try (Stream<Path> s = Files.list(dataDir)) {
            List<Path> files = s.filter(p -> NAME.matcher(p.getFileName().toString()).matches() && Files.isRegularFile(p))
                .sorted(Comparator.comparing(p -> p.getFileName().toString())).toList();
            for (Path p : files) {
                items.add("{\"name\":" + MiniJson.quote(p.getFileName().toString()) + ",\"size\":" + Files.size(p)
                    + ",\"modified\":" + Files.getLastModifiedTime(p).toMillis() + "}");
            }
        }
        return "[" + String.join(",", items) + "]";
    }

    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss-SSS").withZone(ZoneOffset.UTC);

    /** Atomic write with a rolling backup of the previous version. */
    synchronized void write(Path file, String json) throws IOException {
        if (Files.exists(file)) {
            Path backups = dataDir.resolve(".backups");
            Files.createDirectories(backups);
            String base = file.getFileName().toString();
            Files.copy(file, backups.resolve(base + "." + STAMP.format(Instant.now())), StandardCopyOption.REPLACE_EXISTING);
            try (Stream<Path> s = Files.list(backups)) {
                List<Path> old = s.filter(p -> p.getFileName().toString().startsWith(base + "."))
                    .sorted(Comparator.comparing((Path p) -> p.getFileName().toString()).reversed()).toList();
                for (int i = BACKUPS_KEPT; i < old.size(); i++) Files.deleteIfExists(old.get(i));
            }
        }
        Path tmp = Files.createTempFile(dataDir, ".write", ".tmp");
        Files.writeString(tmp, json, StandardCharsets.UTF_8);
        Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
    }

    private static byte[] readBody(HttpExchange ex) throws IOException {
        try (InputStream in = ex.getRequestBody()) {
            byte[] b = in.readNBytes(MAX_BODY + 1);
            return b.length > MAX_BODY ? null : b;
        }
    }

    private void staticFile(HttpExchange ex, String path) throws IOException {
        if (!ex.getRequestMethod().equals("GET") && !ex.getRequestMethod().equals("HEAD")) { send(ex, 405, "text/plain", "Method not allowed"); return; }
        if (path.endsWith("/")) path += "index.html";
        String rel = path.substring(1);
        if (rel.contains("..") || rel.contains("\\")) { send(ex, 404, "text/plain", "Not found"); return; }
        byte[] body = null;
        if (siteDir != null) {
            Path f = siteDir.resolve(rel).normalize();
            if (f.startsWith(siteDir) && Files.isRegularFile(f)) body = Files.readAllBytes(f);
        } else {
            try (InputStream in = LocalServer.class.getClassLoader().getResourceAsStream("webapp/" + rel)) {
                if (in != null) body = in.readAllBytes();
            }
        }
        if (body == null) { send(ex, 404, "text/plain", "Not found"); return; }
        String ext = rel.substring(rel.lastIndexOf('.') + 1);
        ex.getResponseHeaders().set("Cache-Control", "no-cache");
        send(ex, 200, TYPES.getOrDefault(ext, "application/octet-stream"), body);
    }

    private static void send(HttpExchange ex, int status, String type, String body) throws IOException {
        send(ex, status, type, body.getBytes(StandardCharsets.UTF_8));
    }

    private static void send(HttpExchange ex, int status, String type, byte[] body) throws IOException {
        ex.getResponseHeaders().set("Content-Type", type);
        if (ex.getRequestMethod().equals("HEAD")) {
            ex.sendResponseHeaders(status, -1);
            return;
        }
        ex.sendResponseHeaders(status, body.length == 0 ? -1 : body.length);
        try (OutputStream os = ex.getResponseBody()) {
            os.write(body);
        }
    }
}
