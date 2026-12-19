package flashcards.cli;

import java.awt.AWTException;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Desktop;
import java.awt.Font;
import java.awt.GraphicsEnvironment;
import java.awt.Image;
import java.awt.MenuItem;
import java.awt.PopupMenu;
import java.awt.RenderingHints;
import java.awt.SystemTray;
import java.awt.TrayIcon;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.io.PrintStream;
import java.net.URI;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JFileChooser;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import javax.swing.WindowConstants;

/**
 * FlashVault Desktop: the same web app, served from the jar on 127.0.0.1 and shown in a chromeless
 * browser window, with vaults stored as encrypted files in a local folder (default {@code ~/FlashVault}).
 *
 * <p>No embedded browser engine is bundled — the app reuses an installed Chromium-family browser in
 * "app" mode (separate profile, no tabs or address bar) and falls back to the default browser. A small
 * Swing control window and a tray icon provide open / reveal / change-folder / quit.
 */
final class DesktopApp {
    private final PrintStream out;
    private Path dataDir;
    private LocalServer server;
    private URI appUrl;
    private final String token = newToken();
    private JLabel folderLabel;
    private JLabel statusLabel;

    DesktopApp(PrintStream out, Path dataDir) {
        this.out = out;
        this.dataDir = dataDir;
    }

    static Path defaultDataDir() {
        String override = System.getenv("FLASHVAULT_HOME");
        if (override != null && !override.isBlank()) return Path.of(override);
        return Path.of(System.getProperty("user.home"), "FlashVault");
    }

    static String newToken() {
        byte[] b = new byte[24];
        new SecureRandom().nextBytes(b);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(b);
    }

    /** Start the server; returns the URL (including the one-time token) the window should open. */
    URI start(int port, Path siteDir) throws IOException {
        if (siteDir == null && !LocalServer.hasBundledSite())
            throw new Main.UsageException("This jar does not contain the web app. Build it with: sbt cli/assembleJar (or pass --dir site)");
        server = new LocalServer(dataDir, siteDir, token, DesktopApp::reveal);
        URI base = server.start(port);
        appUrl = URI.create(base + "?desktop=" + token + "#/dashboard");
        return appUrl;
    }

    int run(int port, Path siteDir, boolean open, boolean window) throws IOException {
        start(port, siteDir);
        out.println("FlashVault Desktop " + LocalServer.VERSION);
        out.println("Data folder: " + dataDir.toAbsolutePath());
        out.println("Open:        " + appUrl);
        boolean headless = GraphicsEnvironment.isHeadless();
        if (open) openWindow();
        if (window && !headless) SwingUtilities.invokeLater(this::showControlWindow);
        else out.println("Press Ctrl+C to stop.");
        try {
            Thread.currentThread().join();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        return 0;
    }

    // ---- browser window --------------------------------------------------------------------------

    void openWindow() {
        Path profile = dataDir.resolve(".app-profile");
        for (String exe : browserCandidates()) {
            if (!new File(exe).canExecute() && !onPath(exe)) continue;
            try {
                new ProcessBuilder(exe, "--app=" + appUrl, "--user-data-dir=" + profile, "--window-size=1240,860",
                    "--no-first-run", "--no-default-browser-check").redirectErrorStream(true)
                    .redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
                status("Opened in app window (" + new File(exe).getName() + ")");
                return;
            } catch (IOException ignored) {
                // try the next candidate
            }
        }
        try {
            if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
                Desktop.getDesktop().browse(appUrl);
                status("Opened in your default browser");
                return;
            }
        } catch (IOException | UnsupportedOperationException ignored) {
            // fall through
        }
        status("Open this address in a browser: " + appUrl);
    }

    static List<String> browserCandidates() {
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        List<String> c = new ArrayList<>();
        if (os.contains("win")) {
            for (String root : new String[] {System.getenv("ProgramFiles"), System.getenv("ProgramFiles(x86)"), System.getenv("LOCALAPPDATA")}) {
                if (root == null) continue;
                c.add(root + "\\Microsoft\\Edge\\Application\\msedge.exe");
                c.add(root + "\\Google\\Chrome\\Application\\chrome.exe");
                c.add(root + "\\BraveSoftware\\Brave-Browser\\Application\\brave.exe");
                c.add(root + "\\Chromium\\Application\\chrome.exe");
            }
        } else if (os.contains("mac")) {
            c.add("/Applications/Google Chrome.app/Contents/MacOS/Google Chrome");
            c.add("/Applications/Microsoft Edge.app/Contents/MacOS/Microsoft Edge");
            c.add("/Applications/Brave Browser.app/Contents/MacOS/Brave Browser");
            c.add("/Applications/Chromium.app/Contents/MacOS/Chromium");
        } else {
            c.add("google-chrome");
            c.add("google-chrome-stable");
            c.add("chromium");
            c.add("chromium-browser");
            c.add("microsoft-edge");
            c.add("brave-browser");
        }
        return c;
    }

    private static boolean onPath(String exe) {
        if (exe.contains(File.separator)) return false;
        String path = System.getenv("PATH");
        if (path == null) return false;
        for (String dir : path.split(File.pathSeparator)) {
            if (new File(dir, exe).canExecute()) return true;
        }
        return false;
    }

    static void reveal(Path dir) {
        try {
            if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.OPEN)) Desktop.getDesktop().open(dir.toFile());
        } catch (IOException | UnsupportedOperationException ignored) {
            // nothing sensible to do headless
        }
    }

    // ---- Swing control window + tray -------------------------------------------------------------

    private void status(String s) {
        out.println(s);
        if (statusLabel != null) SwingUtilities.invokeLater(() -> statusLabel.setText(s));
    }

    private void showControlWindow() {
        try {
            UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
        } catch (Exception ignored) {
            // default look and feel is fine
        }
        JFrame f = new JFrame("FlashVault Desktop");
        f.setIconImage(icon(64));
        f.setDefaultCloseOperation(SystemTray.isSupported() ? WindowConstants.HIDE_ON_CLOSE : WindowConstants.EXIT_ON_CLOSE);

        JPanel p = new JPanel();
        p.setLayout(new BoxLayout(p, BoxLayout.Y_AXIS));
        p.setBorder(BorderFactory.createEmptyBorder(18, 20, 18, 20));
        JLabel title = new JLabel("▦ FlashVault");
        title.setFont(title.getFont().deriveFont(Font.BOLD, 20f));
        title.setForeground(new Color(0x4a5cf0));
        p.add(title);
        p.add(Box.createVerticalStrut(4));
        p.add(new JLabel("Encrypted flashcards · vaults are AES-256-GCM + ML-KEM-768 files on this computer"));
        p.add(Box.createVerticalStrut(12));
        folderLabel = new JLabel("Data folder: " + dataDir.toAbsolutePath());
        p.add(folderLabel);
        statusLabel = new JLabel("Running at " + appUrl.getScheme() + "://" + appUrl.getAuthority());
        statusLabel.setForeground(Color.GRAY);
        p.add(statusLabel);
        p.add(Box.createVerticalStrut(14));

        JPanel buttons = new JPanel();
        JButton open = new JButton("Open FlashVault");
        open.addActionListener(e -> openWindow());
        JButton folder = new JButton("Show vault files");
        folder.addActionListener(e -> reveal(dataDir));
        JButton change = new JButton("Change folder…");
        change.addActionListener(e -> changeFolder(f));
        JButton quit = new JButton("Quit");
        quit.addActionListener(e -> quit());
        buttons.add(open);
        buttons.add(folder);
        buttons.add(change);
        buttons.add(quit);
        buttons.setAlignmentX(0f);
        p.add(buttons);

        f.getContentPane().add(p, BorderLayout.CENTER);
        f.pack();
        f.setLocationRelativeTo(null);
        f.setVisible(true);
        installTray(f);
    }

    private void changeFolder(JFrame parent) {
        JFileChooser chooser = new JFileChooser(dataDir.toFile());
        chooser.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
        chooser.setDialogTitle("Folder for encrypted vault files");
        if (chooser.showOpenDialog(parent) == JFileChooser.APPROVE_OPTION) {
            try {
                server.stop();
                dataDir = chooser.getSelectedFile().toPath();
                server = new LocalServer(dataDir, null, token, DesktopApp::reveal);
                URI base = server.start(appUrl.getPort());
                appUrl = URI.create(base + "?desktop=" + token + "#/dashboard");
                folderLabel.setText("Data folder: " + dataDir.toAbsolutePath());
                status("Folder changed — reopen the app window");
                openWindow();
            } catch (IOException e) {
                status("Could not switch folder: " + e.getMessage());
            }
        }
    }

    private void installTray(JFrame f) {
        if (!SystemTray.isSupported()) return;
        PopupMenu menu = new PopupMenu();
        MenuItem open = new MenuItem("Open FlashVault");
        open.addActionListener(e -> openWindow());
        MenuItem show = new MenuItem("Control window");
        show.addActionListener(e -> { f.setVisible(true); f.toFront(); });
        MenuItem folder = new MenuItem("Show vault files");
        folder.addActionListener(e -> reveal(dataDir));
        MenuItem quit = new MenuItem("Quit");
        quit.addActionListener(e -> quit());
        menu.add(open);
        menu.add(show);
        menu.add(folder);
        menu.addSeparator();
        menu.add(quit);
        TrayIcon ti = new TrayIcon(icon(32), "FlashVault", menu);
        ti.setImageAutoSize(true);
        ti.addActionListener(e -> openWindow());
        try {
            SystemTray.getSystemTray().add(ti);
        } catch (AWTException ignored) {
            // tray not available: the control window stays the only GUI
        }
    }

    private void quit() {
        if (server != null) server.stop();
        System.exit(0);
    }

    static Image icon(int size) {
        BufferedImage img = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        var g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setColor(new Color(0x5b6cff));
        g.fillRoundRect(0, 0, size, size, size / 4, size / 4);
        g.setColor(new Color(255, 255, 255, 150));
        g.fillRoundRect(size / 6, size / 4, size / 2, size * 3 / 8, size / 12, size / 12);
        g.setColor(Color.WHITE);
        g.fillRoundRect(size * 2 / 7, size / 3, size / 2, size * 3 / 8, size / 12, size / 12);
        g.dispose();
        return img;
    }
}
