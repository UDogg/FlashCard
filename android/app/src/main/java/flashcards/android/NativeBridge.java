package flashcards.android;

import android.webkit.JavascriptInterface;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

import flashcards.crypto.EncryptedVault;
import flashcards.crypto.MiniJson;

/**
 * Storage for the web app, exposed to JavaScript as {@code window.FlashVaultNative}.
 *
 * <p>The Android counterpart of the desktop app's loopback API ({@code cli/LocalServer.java}):
 * vaults are encrypted {@code *.vault.json} files in the app's private storage, written
 * atomically with the 10 previous versions kept in {@code .backups/}. Only well-formed
 * encrypted envelopes are accepted, so plaintext can never be written by mistake.
 * Encryption itself happens in the web app (WebCrypto), exactly as on the web and desktop.
 */
final class NativeBridge {
    static final Pattern NAME = Pattern.compile("^[A-Za-z0-9][A-Za-z0-9._-]{0,120}\\.vault\\.json$");
    static final long MAX_BYTES = 64L * 1024 * 1024;
    static final int KEEP_BACKUPS = 10;

    private final MainActivity activity;
    private final File dir;
    private final File backups;

    NativeBridge(MainActivity activity, File dir) {
        this.activity = activity;
        this.dir = dir;
        this.backups = new File(dir, ".backups");
        //noinspection ResultOfMethodCallIgnored
        backups.mkdirs();
    }

    @JavascriptInterface
    public String info() {
        return "{\"platform\":\"android\",\"dataDir\":\"app storage\"}";
    }

    @JavascriptInterface
    public String list() {
        File[] files = dir.listFiles((d, n) -> NAME.matcher(n).matches());
        if (files == null) files = new File[0];
        Arrays.sort(files, (a, b) -> Long.compare(b.lastModified(), a.lastModified()));
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < files.length; i++) {
            if (i > 0) sb.append(',');
            sb.append("{\"name\":").append(MiniJson.quote(files[i].getName()))
              .append(",\"size\":").append(files[i].length())
              .append(",\"modified\":").append(files[i].lastModified()).append('}');
        }
        return sb.append(']').toString();
    }

    /** The file's text, or null if the name is invalid or the file is missing. */
    @JavascriptInterface
    public String read(String name) {
        File f = resolve(name);
        if (f == null || !f.isFile()) return null;
        try {
            return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
        } catch (IOException e) {
            return null;
        }
    }

    /** Returns "" on success, otherwise an error message. */
    @JavascriptInterface
    public String write(String name, String json) {
        File target = resolve(name);
        if (target == null) return "invalid file name";
        if (json == null || json.length() > MAX_BYTES) return "file too large";
        try {
            EncryptedVault.fromJson(json); // refuse anything that is not an encrypted envelope
        } catch (RuntimeException e) {
            return "not an encrypted vault: " + e.getMessage();
        }
        synchronized (this) {
            try {
                if (target.isFile()) backup(target);
                File tmp = new File(dir, "." + name + ".tmp");
                try (FileOutputStream out = new FileOutputStream(tmp)) {
                    out.write(json.getBytes(StandardCharsets.UTF_8));
                    out.getFD().sync();
                }
                Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
                return "";
            } catch (IOException e) {
                return e.getMessage() == null ? e.toString() : e.getMessage();
            }
        }
    }

    /** Opens the share sheet with all vault files (e.g. to save them to Drive or send to a computer). */
    @JavascriptInterface
    public void reveal() {
        File[] files = dir.listFiles((d, n) -> NAME.matcher(n).matches());
        List<File> list = files == null ? new ArrayList<>() : Arrays.asList(files);
        activity.runOnUiThread(() -> activity.shareFiles(list));
    }

    /** "Download": lets the user pick where to save an export or backup. */
    @JavascriptInterface
    public void saveFile(String filename, String mime, String content) {
        activity.runOnUiThread(() -> activity.saveDocument(filename, mime, content));
    }

    private File resolve(String name) {
        return name != null && NAME.matcher(name).matches() ? new File(dir, name) : null;
    }

    private void backup(File f) throws IOException {
        String stamp = new SimpleDateFormat("yyyyMMdd-HHmmss-SSS", Locale.ROOT).format(new Date());
        Files.copy(f.toPath(), new File(backups, f.getName() + "." + stamp).toPath(), StandardCopyOption.REPLACE_EXISTING);
        File[] old = backups.listFiles((d, n) -> n.startsWith(f.getName() + "."));
        if (old != null && old.length > KEEP_BACKUPS) {
            Arrays.sort(old, (a, b) -> a.getName().compareTo(b.getName()));
            for (int i = 0; i < old.length - KEEP_BACKUPS; i++) {
                //noinspection ResultOfMethodCallIgnored
                old[i].delete();
            }
        }
    }
}
