# FlashVault — encrypted flashcards in Scala & Java

A spaced-repetition flashcard app that runs entirely in the browser and keeps its data
**encrypted in this repository**. It is written in **Scala 3** (shared core and a Scala.js web UI)
and **Java** (crypto library and command-line tool). Both read and write the same vault files.

> The project began as a ScalaFX desktop app that stalled on JavaFX packaging (see git history).
> It keeps the original idea of mixing Java and Scala, the `Flashcard` model and the five original cards,
> and moves to the web, where none of the JavaFX issues apply.

**Live app:** `https://udogg.github.io/FlashCard/` (once GitHub Pages is enabled; see [Deploying](#deploying)).
Open the bundled demo vault with the passphrase **`flashcards-demo`**.

**Apps:** [releases/latest](https://github.com/UDogg/FlashCard/releases/latest) has Linux tarballs (x64, arm64),
a Windows zip, macOS dmgs (Apple silicon, Intel), an Android APK and a plain `flashvault.jar`. Each is the same app,
saving vaults as encrypted `*.vault.json` files. See [Desktop app](#desktop-app) and [Android app](#android-app).

**Manual:** [docs/MANUAL.md](docs/MANUAL.md) documents every feature and shortcut, how each platform differs, and study tips.

## Features

| Area | What you get |
|---|---|
| **Security** | AES-256-GCM. Each save's key combines your passphrase (PBKDF2-HMAC-SHA256, 600,000 iterations) with a fresh **ML-KEM-768** shared secret (NIST FIPS 203, post-quantum), through HKDF-SHA256. Data is decrypted only in the browser or the CLI. The repo, the web server and GitHub only ever see ciphertext. Includes a strict CSP, auto-lock after inactivity, passphrase change with re-encryption, and a passphrase strength meter. |
| **Scheduling** | FSRS-4.5 memory model with configurable desired retention, learning and relearning steps, and interval fuzz. Also: siblings buried until tomorrow, daily new/review limits per deck, a learn-ahead window, and leech detection. |
| **Card types** | Basic; basic + reversed (each direction scheduled separately); cloze (`{{c1::answer::hint}}`, one card per deletion); type-in, with a character-level diff of your answer |
| **Study modes** | Spaced review, type-the-answer, cram (no schedule changes) and multiple-choice quiz. Full keyboard control. Undo, edit, flag, bury and suspend from the study screen. |
| **Outline (Org mode)** | Edit a whole deck tree as one indented plain-text outline: `*` headings are decks, leaf headings are card fronts and their bodies are the backs. Tags (`:reversed:`, `:typein:`, `:cloze:`), a `:PROPERTIES:` drawer and `:NOTES:` are understood. Tab/Shift+Tab demote and promote, Ctrl+S applies. Edits keep each card's ID and schedule, every change is undoable, and you can import or export `.org` files. |
| **Mind map** | Zoomable, pannable two-sided map of the deck tree. Each card's dot fills in as you remember it better; new cards are hollow. Collapse or expand branches, highlight search, and a detail panel with links and backlinks. |
| **Wiki-links** | Write `[[Photosynthesis]]` or `[[target\|label]]` on any card to link to another card or deck. Links show as dashed edges on the mind map and open a search when clicked. |
| **Scratch editor** | A popup note taker and buffer reader (Ctrl+` or Alt+X, or Scratch notes in the menu) set up like a Vim-keys Emacs, following [this config](https://github.com/EnsuretechInsuranceBrokers/emacs). Vim normal/visual state with a Doom-style `SPC` leader and which-key hints. Emacs keys while typing in insert state. `C-z` flips one buffer to Emacs keys, `C-c v` turns Vim keys off everywhere. Org mode: folding, TODO cycling, checkboxes with `[1/3]` cookies, tables, links and timestamps. Notes are stored in the encrypted vault, and every deck opens as an editable `*outline: Deck*` buffer. Gruber-darker theme. |
| **Organisation** | Nested decks (`Languages::Spanish`), tags, 4 flag colours, suspend/bury, deck colours and descriptions |
| **Browser** | Query language (`deck:`, `tag:`, `is:due`, `flag:`, `kind:`, `created:`, `rated:`, `-negation`, `OR`, quoted phrases), sorting, pagination, and bulk move/tag/flag/suspend/reschedule/forget/delete/export, all undoable |
| **Statistics** | 12-month review heatmap, 30-day due forecast, card states, interval distribution, answer buttons, true retention, average recall probability, streak. Table view for every chart. |
| **Import/export** | CSV/TSV (Anki/Quizlet text exports, header detection, auto-created decks, duplicate skipping). Plaintext JSON backup. Encrypted vault download. Duplicate finder. |
| **Sync** | Optional GitHub sync through the Contents API: every push is a commit of the encrypted file. Conflicts merge without data loss: the newest edit wins, deletions are kept, and review histories are combined. |
| **Audit** | Every change is written to an audit log inside the vault (exportable), plus a full review history |
| **App** | Installable PWA that works offline. Light/dark/system themes, responsive mobile layout, accessible controls, Markdown on cards (HTML-escaped, so it is XSS-safe). |
| **GUI extras** | Command palette (Ctrl/⌘+K) for pages, actions, decks and card search. Focus mode. Daily-goal ring. Session progress bar and summary (time spent, seconds per card). Text-to-speech per deck language (key `t`). Images pasted or dropped into cards, downscaled and stored inside the encrypted vault. Adjustable text size. |
| **Desktop** | One ~9 MB jar (or a self-contained app with a bundled JRE). It opens the web app in a chromeless window and saves vaults as encrypted files on disk, with rolling backups. |
| **CLI (Java)** | `init`, `info`, `decks`, `list`, `add`, `import`, `export`, `decrypt`, `encrypt`, `passwd`, `verify`, `check`, `stats`, terminal `study`, `merge`, `serve`, `desktop` |

## Architecture

```
core/     Scala 3, cross-compiled to JVM + JS: model, FSRS, study queue, query language,
          stats, CSV, merge, Markdown, envelope codec       ← shared by browser and CLI
crypto/   Java 17: PBKDF2/HKDF/AES-GCM building blocks, envelope reader/writer (no dependencies; Android uses it too)
cli/      Java CLI (flashcards.cli.Main), desktop app (DesktopApp + LocalServer)
          and a Scala facade (flashcards.jvm.Vaults) over core
web/      Scala.js + Laminar single-page app; WebCrypto implementation of the same format
vaults/   *.vault.json — the encrypted flashcards that live in the repo and ship with the site
```

The browser (`web/WebCrypto.scala`) and desktop/CLI (`cli/.../VaultCipher.scala`) implementations are
byte-compatible and share one ML-KEM-768 implementation (`core/.../pq/MlKem.scala`, written from FIPS 203,
with SHA-3/SHAKE from FIPS 202). It passes all of NIST's ACVP test vectors for ML-KEM-768 (key generation,
encapsulation, decapsulation including implicit rejection, and key checks) and interoperates with
BouncyCastle in both directions; the same tests run on the JVM and in JavaScript.

### Vault file format (version 2)

```json
{ "format": "flashvault", "version": 2,
  "kdf":    { "name": "PBKDF2-SHA256", "iterations": 600000, "salt": "<16 bytes, base64>" },
  "kem":    { "name": "ML-KEM-768", "combiner": "HKDF-SHA256",
              "encapsulationKey": "<1184 bytes>", "wrappedSeed": "<12B IV ‖ AES-GCM(64B seed) ‖ tag>",
              "ciphertext": "<1088 bytes, new on every save>" },
  "cipher": { "name": "AES-256-GCM", "iv": "<12 bytes, base64>" },
  "ciphertext": "<base64 of ciphertext‖128-bit tag>",
  "savedAt": "2026-12-18T08:00:00Z" }
```

1. `P = PBKDF2-HMAC-SHA256(passphrase, salt, 600000)`.
2. The vault's ML-KEM-768 key pair comes from a 64-byte seed, sealed with AES-256-GCM under
   `HKDF(P, info "flashvault/v2 seed")`.
3. Each save encapsulates to the vault's key: `(S, kemCiphertext) = ML-KEM-768.Encaps(encapsulationKey)`,
   and encrypts the vault with `HKDF-SHA256(ikm P, salt S, info "flashvault/v2 content" ‖ SHA3-256(encapsulationKey ‖ kemCiphertext))`,
   AAD `flashvault/v2`.

Reading needs the passphrase (to open the seed) *and* ML-KEM decapsulation, so the content key falls only
if both halves do. Version 1 files (passphrase key used directly, AAD `flashvault/v1`) are still read and
are upgraded on their next save, or with `flashcards upgrade FILE`. The plaintext is the JSON-encoded
`Vault` (decks, cards, schedules, review log, audit log and settings). Nothing about the content is
visible without the passphrase, not even the vault's name.

## Getting started

Requirements: JDK 17+, [sbt](https://www.scala-sbt.org/download), and Node 18+ (only for running Scala.js tests).

```bash
sbt test                 # 72 tests: core (JVM + JS), Java crypto, CLI + desktop server, browser crypto
sbt web/buildSite        # optimised static site in ./site (includes vaults/*.vault.json)
sbt cli/assembleJar      # CLI + desktop app (bundles the site): cli/target/flashcards-cli.jar
java -jar cli/target/flashcards-cli.jar                                # desktop app
java -jar cli/target/flashcards-cli.jar serve --dir site --port 8080   # http://localhost:8080
```

For development, `sbt ~web/devSite` rebuilds quickly on every change.

### Keeping your own flashcards in the repo

**From the web app:** choose **Create new** and pick a strong passphrase. Then open **Sync**, enter this
repository and a path such as `vaults/mine.vault.json`, and paste a
[fine-grained token](https://github.com/settings/personal-access-tokens/new) that has *Contents: read & write*
on this repo only. **Push** commits the encrypted file. The token is stored only in your browser,
encrypted with your vault key.

**From the terminal:**

```bash
alias flashcards='java -jar cli/target/flashcards-cli.jar'
flashcards init vaults/mine.vault.json --name "My cards"
flashcards import vaults/mine.vault.json words.csv --deck "Languages::Spanish"
flashcards add vaults/mine.vault.json --deck Geo --front "Capital of Peru?" --back Lima --tags south-america
flashcards study vaults/mine.vault.json
git add vaults/mine.vault.json && git commit -m "Add cards" && git push
```

The CLI reads the passphrase from `$FLASHVAULT_PASSPHRASE` if it is set, otherwise it prompts.
`check` validates envelopes without a passphrase, and CI runs it on every vault in the repo.
CI also fails the build if a `*.plain.json` or `*.decrypted.json` export is ever committed.

## Desktop app

`java -jar flashvault.jar` (Java 21+), or the self-contained `FlashVault` app from the release, starts:

1. A local server bound to `127.0.0.1` on a free port. It serves the bundled web app and a small storage API.
2. A chromeless window: Chrome, Edge, Brave or Chromium in `--app` mode with a private profile. If none is
   installed, your default browser opens instead.
3. A small control window and a tray icon with *Open*, *Show vault files*, *Change folder…* and *Quit*.

Vaults are files in `~/FlashVault` (override with `--data DIR` or `$FLASHVAULT_HOME`). They use exactly
the same encrypted envelope as the web app and the repository. Encryption and decryption still happen
in the app's WebCrypto code, so the server only ever receives ciphertext. Every save goes to disk
atomically, and the 10 previous versions are kept in `.backups/`. The storage API:

- requires a random per-launch token;
- rejects requests whose `Host` is not loopback, which blocks DNS rebinding;
- allows only `name.vault.json` file names;
- refuses to write anything that is not a well-formed encrypted envelope.

```bash
java -jar flashvault.jar desktop --data ~/Dropbox/FlashVault   # keep vault files in a synced folder
java -jar flashvault.jar desktop --no-window --no-open         # headless: prints the URL to open
```

## Android app

`android/` is a small Java app (no frameworks besides AndroidX WebKit/Core) that ships the built
web app inside the APK. It serves it through `WebViewAssetLoader` on a secure `https://` origin, so
WebCrypto works exactly as in a browser. Vaults are stored by `NativeBridge.java`, which the web app
uses instead of the desktop app's loopback API. Like the desktop server, the bridge:

- keeps vaults as encrypted files in the app's private storage, written atomically, with 10 backups;
- accepts only well-formed encrypted envelopes, checked by the shared Java code in `crypto/`.

**Share vault files** sends them to Drive, email or a computer. Exports and backups open the system
"save as" dialog. Links to other sites open in the browser.

```bash
sbt web/buildSite && (cd android && ./gradlew assembleRelease)   # needs the Android SDK
```

**Signing.** Android only installs an update over an existing app when both are signed with the same
key. Create a key once and add it as repository secrets. Until then, each release APK is signed with a
throwaway key, and moving to a newer build means exporting your vaults and reinstalling.

```bash
keytool -genkeypair -v -keystore flashvault.jks -alias flashvault -keyalg RSA -keysize 4096 -validity 36500
base64 -w0 flashvault.jks   # → secret ANDROID_KEYSTORE_BASE64
# plus secrets ANDROID_KEYSTORE_PASSWORD, ANDROID_KEY_ALIAS (flashvault), ANDROID_KEY_PASSWORD
```

## Deploying and automation

| Workflow | Runs | What it does |
|---|---|---|
| `ci.yml` | every push and PR, weekly | `sbt test`, builds site + jar, checks committed vaults are encrypted, smoke-tests the desktop server, builds and lints the Android APK |
| `pages.yml` | push to `main`, twice a month, manual | tests, builds the optimised site, deploys to GitHub Pages |
| `release.yml` | push to `main`, `v*` tags, manual | builds Linux tarballs (x64, arm64), a Windows zip, macOS dmgs (arm64, x64), the Android APK and `flashvault.jar`, and publishes them to the rolling **latest-build** release (plus a versioned release for tags) |
| Dependabot | weekly | updates GitHub Actions, the Android Gradle plugin, AndroidX and the Gradle wrapper |
| `scala-steward.yml` | weekly, manual | updates Scala/Java libraries, sbt and plugins, then starts CI on its branches |
| `automerge.yml` | after CI | when CI passes on a Dependabot or Scala Steward branch, squash-merges the PR, then redeploys Pages and the desktop release |

Updates get merged and redeployed without anyone touching the repository. Their commits also count as
activity, so GitHub does not pause the scheduled workflows.

One-time repository settings:

1. **Settings → Pages → Build and deployment → Source: GitHub Actions.**
2. **Settings → Actions → General → Workflow permissions:** tick *Allow GitHub Actions to create and approve
   pull requests*. Scala Steward needs this to open PRs with the built-in token. Optionally, add a PAT as
   the secret `STEWARD_TOKEN` instead.
3. If `main` has branch protection, let GitHub Actions merge to it, or require the `test` check.

The site is static, so the `site/` folder can also go to Netlify, Cloudflare Pages, S3 or any web server.

## Security notes

- There is **no passphrase recovery**. A vault in a public repository is only as strong as its passphrase,
  so use 4 or more random words. The app and the CLI both refuse weak passphrases.
- The demo vault's passphrase is public on purpose. Don't put real cards in it.
- Card Markdown is HTML-escaped before rendering. Links and images must be `http(s)`. The CSP allows
  network calls only to this site and `api.github.com`.
- Plaintext exports (CSV/JSON) are offered with warnings and are git-ignored by name.
