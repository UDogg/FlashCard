# FlashVault — encrypted flashcards in Scala & Java

A spaced-repetition flashcard app that runs entirely in the browser and keeps its data
**encrypted in this repository**. It is written in **Scala 3** (shared core and a Scala.js web UI)
and **Java** (crypto library and command-line tool). Both read and write the same vault files.

> The project began as a ScalaFX desktop app that stalled on JavaFX packaging (see git history).
> It keeps the original idea of mixing Java and Scala, the `Flashcard` model and the five original cards,
> and moves to the web, where none of the JavaFX issues apply.

**Live app:** `https://udogg.github.io/FlashCard/` (once GitHub Pages is enabled; see [Deploying](#deploying)).
Open the bundled demo vault with the passphrase **`flashcards-demo`**.

## Features

| Area | What you get |
|---|---|
| **Security** | AES-256-GCM, with the key derived by PBKDF2-HMAC-SHA256 (600,000 iterations). Data is decrypted only in the browser or the CLI. The repo, the web server and GitHub only ever see ciphertext. Includes a strict CSP, auto-lock after inactivity, passphrase change with re-encryption, and a passphrase strength meter. |
| **Scheduling** | FSRS-4.5 memory model with configurable desired retention, learning and relearning steps, and interval fuzz. Also: siblings buried until tomorrow, daily new/review limits per deck, a learn-ahead window, and leech detection. |
| **Card types** | Basic; basic + reversed (each direction scheduled separately); cloze (`{{c1::answer::hint}}`, one card per deletion); type-in, with a character-level diff of your answer |
| **Study modes** | Spaced review, type-the-answer, cram (no schedule changes) and multiple-choice quiz. Full keyboard control. Undo, edit, flag, bury and suspend from the study screen. |
| **Organisation** | Nested decks (`Languages::Spanish`), tags, 4 flag colours, suspend/bury, deck colours and descriptions |
| **Browser** | Query language (`deck:`, `tag:`, `is:due`, `flag:`, `kind:`, `created:`, `rated:`, `-negation`, `OR`, quoted phrases), sorting, pagination, and bulk move/tag/flag/suspend/reschedule/forget/delete/export, all undoable |
| **Statistics** | 12-month review heatmap, 30-day due forecast, card states, interval distribution, answer buttons, true retention, average recall probability, streak. Table view for every chart. |
| **Import/export** | CSV/TSV (Anki/Quizlet text exports, header detection, auto-created decks, duplicate skipping). Plaintext JSON backup. Encrypted vault download. Duplicate finder. |
| **Sync** | Optional GitHub sync through the Contents API: every push is a commit of the encrypted file. Conflicts merge without data loss: the newest edit wins, deletions are kept, and review histories are combined. |
| **Audit** | Every change is written to an audit log inside the vault (exportable), plus a full review history |
| **App** | Installable PWA that works offline. Light/dark/system themes, responsive mobile layout, accessible controls, Markdown on cards (HTML-escaped, so it is XSS-safe). |
| **CLI (Java)** | `init`, `info`, `decks`, `list`, `add`, `import`, `export`, `decrypt`, `encrypt`, `passwd`, `verify`, `check`, `stats`, terminal `study`, `merge`, `serve` |

## Architecture

```
core/     Scala 3, cross-compiled to JVM + JS: model, FSRS, study queue, query language,
          stats, CSV, merge, Markdown, envelope codec       ← shared by browser and CLI
crypto/   Java 17: AES-GCM/PBKDF2 VaultCrypto, envelope reader/writer (no dependencies)
cli/      Java CLI (flashcards.cli.Main) + a Scala facade (flashcards.jvm.Vaults) over core
web/      Scala.js + Laminar single-page app; WebCrypto implementation of the same format
vaults/   *.vault.json — the encrypted flashcards that live in the repo and ship with the site
```

The browser (`web/WebCrypto.scala`) and Java (`crypto/VaultCrypto.java`) implementations are
byte-compatible. A test decrypts a Java-produced file on Node's WebCrypto, and the end-to-end run
verified browser-written files with the Java CLI.

### Vault file format

```json
{ "format": "flashvault", "version": 1,
  "kdf":    { "name": "PBKDF2-SHA256", "iterations": 600000, "salt": "<16 bytes, base64>" },
  "cipher": { "name": "AES-256-GCM", "iv": "<12 bytes, base64>" },
  "ciphertext": "<base64 of ciphertext‖128-bit tag>",
  "savedAt": "2026-12-18T08:00:00Z" }
```

The additional authenticated data (AAD) is `flashvault/v1`. The plaintext is the JSON-encoded `Vault`
(decks, cards, schedules, review log, audit log and settings). Nothing about the content is visible
without the passphrase, not even the vault's name.

## Getting started

Requirements: JDK 17+, [sbt](https://www.scala-sbt.org/download), and Node 18+ (only for running Scala.js tests).

```bash
sbt test                 # 66 tests: core (JVM + JS), Java crypto, Java CLI, browser crypto
sbt web/buildSite        # optimised static site in ./site (includes vaults/*.vault.json)
sbt cli/assembleJar      # runnable CLI: cli/target/flashcards-cli.jar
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

## Deploying

`.github/workflows/pages.yml` tests, builds the optimised site and deploys it to GitHub Pages on
every push to `main`. One-time setup: **Settings → Pages → Build and deployment → Source: GitHub Actions**.
`ci.yml` runs the tests on every branch and uploads the CLI jar as an artifact.

The site is static, so the `site/` folder can also go to Netlify, Cloudflare Pages, S3 or any web server.

## Security notes

- There is **no passphrase recovery**. A vault in a public repository is only as strong as its passphrase,
  so use 4 or more random words. The app and the CLI both refuse weak passphrases.
- The demo vault's passphrase is public on purpose. Don't put real cards in it.
- Card Markdown is HTML-escaped before rendering. Links and images must be `http(s)`. The CSP allows
  network calls only to this site and `api.github.com`.
- Plaintext exports (CSV/JSON) are offered with warnings and are git-ignored by name.
