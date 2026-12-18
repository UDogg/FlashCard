# FlashVault user manual

FlashVault is a spaced-repetition flashcard app. It schedules each card for the moment you are about
to forget it, so you spend your study time on the cards that need it. Everything you write is
encrypted with your passphrase before it is stored anywhere.

This manual covers every feature, every keyboard shortcut and how the app behaves on each platform.
Section 22, [Study hacks](#22-study-hacks-and-workflows), collects practical ways to use it all.

**Contents**

1. [The 60-second version](#1-the-60-second-version)
2. [Platforms and how they differ](#2-platforms-and-how-they-differ)
3. [Getting in: vaults, passphrases, locking](#3-getting-in-vaults-passphrases-locking)
4. [Finding your way around](#4-finding-your-way-around)
5. [Decks](#5-decks)
6. [Cards and the card editor](#6-cards-and-the-card-editor)
7. [Studying](#7-studying)
8. [How scheduling works](#8-how-scheduling-works)
9. [Browse and search](#9-browse-and-search)
10. [Outline (Org mode)](#10-outline-org-mode)
11. [Mind map](#11-mind-map)
12. [Scratch editor (Vim / Emacs keys, Org mode)](#12-scratch-editor)
13. [Dashboard and statistics](#13-dashboard-and-statistics)
14. [Import, export, merge and clean-up](#14-import-export-merge-and-clean-up)
15. [Sync with GitHub](#15-sync-with-github)
16. [Settings](#16-settings)
17. [Command palette, global shortcuts and links](#17-command-palette-global-shortcuts-and-links)
18. [Desktop app (Windows, macOS, Linux)](#18-desktop-app)
19. [Android app](#19-android-app)
20. [iPhone and iPad](#20-iphone-and-ipad)
21. [Command-line tool](#21-command-line-tool)
22. [Study hacks and workflows](#22-study-hacks-and-workflows)
23. [Security and privacy](#23-security-and-privacy)
24. [Troubleshooting and FAQ](#24-troubleshooting-and-faq)
25. [Shortcut cheat sheet](#25-shortcut-cheat-sheet)
26. [Glossary](#26-glossary)

---

## 1. The 60-second version

1. Open the app (web: `https://udogg.github.io/FlashCard/`, or install it, see [section 2](#2-platforms-and-how-they-differ)).
2. Click **Try the demo** to look around (passphrase `flashcards-demo`), or **Create my own vault**.
3. Press **n** to add a card. Press **Ctrl+Enter** to save it.
4. On the dashboard, click **Study now**. Press **Space** to see the answer, then **1** (Again),
   **2** (Hard), **3** (Good) or **4** (Easy). Space on its own means Good.
5. Come back tomorrow. The dashboard tells you how much is due.

Everything else in this manual makes that loop faster, smarter or more comfortable.

---

## 2. Platforms and how they differ

The same app runs everywhere. Every platform reads and writes the same encrypted file format
(`*.vault.json`), so a vault can move freely between them.

| | Web (browser) | Installed web app (PWA) | Desktop app | Android app | Command line |
|---|---|---|---|---|---|
| **Get it** | Open the site | Browser menu → *Install* / *Add to Home Screen* | [Releases](https://github.com/UDogg/FlashCard/releases/latest): Windows zip, macOS dmg, Linux tar.gz, or `flashvault.jar` | `FlashVault-android.apk` from Releases | `flashvault.jar` (Java 17+) |
| **Where vaults live** | Inside the browser (local storage) | Same as web | Real files in `~/FlashVault` | Files in the app's private storage | Any file path you give |
| **Backups** | You download them | You download them | Automatic: last 10 versions in `~/FlashVault/.backups/` | Automatic: last 10 versions | Your own (git) |
| **Works offline** | After the first visit | Yes | Yes | Yes | Yes |
| **Clearing browser data deletes vaults** | **Yes** | **Yes** | No | No (uninstalling does) | No |
| **Show my vault files** | No | No | Settings → Show vault files; tray menu | Settings → *Share vault files* (Drive, email…) | — |
| **Exports (CSV, backups)** | Browser download | Browser download | Browser download | System *Save as* dialog | Written to the path you give |
| **Keyboard shortcuts** | All | All | All, and Ctrl+W/N/T are not lost to tabs (see below) | With a hardware keyboard; on-screen buttons otherwise | Terminal prompts |
| **Text-to-speech** | Uses the system voices | Same | Same (Chromium) | Android voices | — |
| **GitHub sync** | Yes | Yes | Yes | Yes | Through git itself |
| **Auto-update** | Always the latest | Updates on next start | Download a new release | Install the new APK over the old one | Download a new jar |

**Things that differ in practice:**

- **Browser storage is fragile.** On the web, your vault lives in the browser's storage for that site.
  Clearing site data, private windows, and some browsers' clean-up policies (Safari deletes data of
  sites you haven't opened for about 7 days unless the app is on your Home Screen) can remove it. Use
  GitHub sync, or download the encrypted vault file now and then (Import / Export → *Encrypted
  vault file*). The desktop and Android apps keep real files with automatic backups.
- **Storage size.** Browsers allow roughly 5–10 MB per site, so a vault with many pasted images can
  outgrow it. Images are shrunk to at most 1024 px and about 400 KB each, but they add up. The
  desktop and Android apps have no practical limit.
- **Browser-reserved keys.** In a normal browser tab, **Ctrl+W** (close tab), **Ctrl+N** (new window)
  and **Ctrl+T** (new tab) belong to the browser. This matters only for the Emacs keys in the
  [scratch editor](#12-scratch-editor). The desktop app also runs in a Chromium window, so it has the
  same limitation for Ctrl+W.
- **Touch screens.** The Android app and phones have no Esc/Tab keys. The scratch editor adds
  on-screen **Esc**, **Tab** and **C-z** buttons, and every study action has a button.
- **The Mac's ⌘ key.** The command palette also opens with **⌘K**. Everywhere else, **Ctrl** means the
  Control key on a Mac too (Ctrl+`, Ctrl+Enter, Ctrl+S, Ctrl+Z also accepts ⌘Z).
- **Back button on Android** goes back a page. At the dashboard it sends the app to the background
  without closing your unlocked vault.

---

## 3. Getting in: vaults, passphrases, locking

### What a vault is

A **vault** is one encrypted file containing your decks, cards, review history, notes, settings and
an audit log. You can have several vaults (say one for languages and one for work). Each has its own
passphrase.

### First visit

A first-time visitor sees a short welcome:

- **Try the demo** opens a public sample vault (passphrase `flashcards-demo`). Don't put real cards
  there: its passphrase is public.
- **Create my own vault** asks for:
  - a **vault name**;
  - a **passphrase** (typed twice), with a strength meter;
  - whether to include **sample decks**.
- **I already have a vault file…** goes to the Open tab.

### Passphrases

- The passphrase is the only key. **There is no recovery.** If you forget it, nobody, including the
  developer, can open the vault.
- Weak passphrases are refused. The meter rates them weak / fair / good / strong from length and
  character variety. Use **4 or more random words** (e.g. `velvet orbit cactus lantern`) or 12+
  mixed characters. This matters because a vault synced to a public GitHub repository can be
  downloaded by anyone, so only the passphrase protects it.
- Change it any time: Settings → **Change passphrase…** re-encrypts the vault.

### Opening a vault

The **Open vault** tab lists every vault the app can see:

| Icon | Source |
|---|---|
| 🖥 / 📱 | Vault files on disk (desktop app) or in app storage (Android) |
| 💻 | Vaults saved in this browser. The 🗑 button removes the browser copy only |
| 📦 | Vaults published in the repository with the website (the demo, for instance) |
| 📄 | A file you picked with **Open a .vault.json file…** |

Select one, type the passphrase and press **Enter**. Unlocking takes a moment on purpose: the key is
derived with 600,000 rounds of PBKDF2, which makes guessing passphrases slow.

### Locking

- **Shift+L**, the 🔒 button, or *Lock vault* in the command palette locks immediately. Pending
  changes are saved first.
- **Auto-lock** locks after a period without keyboard, mouse or touch activity. The default is 15
  minutes; change it in Settings (0 = never).
- Locking wipes the decrypted data from memory. The vault itself stays saved.

---

## 4. Finding your way around

### Top bar

| Element | What it does |
|---|---|
| ☰ (phones) | Opens the menu |
| **FlashVault** / vault name | Back to the dashboard |
| **● Saved / Unsaved / Saving… / Save failed** | Save status. Changes save automatically about 0.6 s after you stop. On desktop it says which file; click it to reveal the file |
| **☁ off / ready / syncing… / pushed / error** | GitHub sync status; click for the Sync page |
| **+ Card** | New card (**n**) |
| **✎** | Scratch editor (**Ctrl+`** or **Alt+X**) |
| **⌘K** | Command palette (**Ctrl+K** / **⌘K**) |
| **◐** | Cycle theme: dark → light → system |
| **⛶** | Focus mode: hides the menu and chrome (Esc leaves) |
| **🔒** | Lock (**Shift+L**) |

### Menu (left side, or ☰ on phones)

Dashboard · Study · Browse · Outline · Mind map · Statistics · Import / Export · Sync · Settings ·
Audit log · Help · **Scratch notes**. The footer shows how many cards and decks the vault holds.

### Undo

Almost every change can be undone with **Ctrl+Z** (or ⌘Z) outside text fields, or with the **Undo**
button on the toast that appears after a change. The last 50 changes are remembered. Notes in the
scratch editor have their own undo (`u` / `C-/`), so undoing a card change never rolls back a note.

### Toasts

Messages appear at the bottom right. Many have an **Undo** button. They disappear on their own;
✕ closes them.

---

## 5. Decks

- **Create:** dashboard → **+ Deck**, or the palette's *New deck*.
- **Nested decks:** use `::` in the name: `Languages::Spanish::Verbs`. A parent deck includes its
  sub-decks when you study or search it.
- **Deck options** (⚙ next to a deck on the dashboard):

| Option | Meaning |
|---|---|
| Name, Description | Shown on the dashboard |
| New cards per day | How many never-seen cards this deck introduces per day (default 20) |
| Reviews per day | Cap on review cards per day (default 200) |
| Speech language | Voice for text-to-speech, e.g. `es-ES`, `ja-JP` (blank = browser default) |
| Colour | Dot colour in lists, study screen and mind map |
| Archived | Hidden from study but kept, with all progress |
| Delete deck… | Choose to **move** its cards to another deck or **delete** them too |

Dashboard row buttons: **Study**, **Cram**, **Quiz**, **+** (add a card to this deck) and ⚙. On
narrow screens some are hidden; use the palette (*Cram Spanish*, *Quiz Spanish*…).

---

## 6. Cards and the card editor

### Card types

| Type | You see | Variants scheduled separately |
|---|---|---|
| **Basic** | Front → back | 1 |
| **Basic + reversed** | Front → back *and* back → front | 2 |
| **Cloze** | A sentence with one gap at a time | 1 per cloze number |
| **Type-in** | Front, then you type the back, which is checked | 1 |

### Cloze syntax

```
{{c1::Paris}} is the capital of {{c2::France::country}}.
```

- `c1`, `c2`… create separate cards. Reuse a number (`{{c1::a}} … {{c1::b}}`) to hide both at once.
- The text after a second `::` is a **hint** shown in the gap: `[country]`.
- In the editor, select text and click **[…] Cloze**. It wraps the selection with the next free
  number and switches the card to cloze.
- The *back* field of a cloze card is extra information shown with the answer.

### The editor (**n**, **+ Card**, or **e** while studying)

| Part | Use |
|---|---|
| Deck, Type | Where it goes and which type it is |
| **B**, *I*, `</>` | Wrap the selection in bold / italic / code |
| **[…] Cloze** | Turn the selection into the next cloze deletion |
| **🖼 Image** | Insert pictures. You can also **paste** (Ctrl+V) or **drag and drop** images into the front or back |
| Front, Back | Markdown supported (see below) |
| Tags | Space-separated; suggestions come from tags you already use |
| Notes | Private notes, shown under the answer while studying |
| **Preview** | Shows the card exactly as it will be studied (first 3 variants) |
| **Add another** | Keeps the editor open after saving, for fast entry |
| **Ctrl+Enter** (⌘+Enter) | Save |

Images are resized to at most 1024 px, compressed (WebP or JPEG, about 400 KB at most) and stored
**inside the encrypted vault**. They are never uploaded anywhere.

### Formatting (Markdown subset)

| Write | Get |
|---|---|
| `**bold**`, `*italic*`, `_italic_`, `~~strike~~`, `==highlight==` | bold, italic, ~~strike~~, highlight |
| `` `code` `` and fenced ```` ``` ```` blocks | code |
| `# Heading` | heading |
| `- item`, `1. item` | lists |
| `> quote` | quote |
| `[text](https://…)` | link (opens in a new tab) |
| `![alt](https://…)` | image from the web (pasted images are embedded) |
| `[[Other card]]`, `[[Other card\|label]]` | **wiki-link** to the card whose front matches, or to a deck with that name; shown on the mind map |

Everything else is shown as plain text. HTML is never executed, so pasted content is safe.

---

## 7. Studying

### Starting a session

- **Study now** on the dashboard: every deck.
- **Study** on a deck row: that deck and its sub-decks.
- The palette: *Study X*, *Cram X*, *Quiz X*.
- A link: `#/study/<deck-id>/<mode>` (see [section 17](#17-command-palette-global-shortcuts-and-links)).

The header shows **new · learning · review** counts (blue · orange · green), a progress bar, and a mode
switcher.

### The four modes

| Mode | Changes the schedule? | What happens |
|---|---|---|
| **Review** | Yes | Spaced repetition: due reviews, cards being learnt, and today's new cards |
| **Type** | Yes | Like Review, but you type every answer first. You get a letter-by-letter comparison and a **suggested rating**: exact match (ignoring case and extra spaces) → Good, more than 80 % similar → Hard, otherwise Again |
| **Cram** | No | Every card in the deck, shuffled. **Again** puts the card back at the end of this session, **Got it** removes it. Good before an exam |
| **Quiz** | No | Multiple choice: the right answer plus three from other cards (same deck first). Pick with **1–4** |

Type-in cards always ask you to type, even in Review mode.

### Keys while studying

| Key | Before the answer | After the answer |
|---|---|---|
| **Space** / **Enter** | Show answer | Rate with the suggestion (type mode) or **Good**; in cram/quiz, *Got it* / *Next* |
| **1 2 3 4** | Quiz: choose an option | Again / Hard / Good / Easy (cram: 1 = again later, 2–4 = got it) |
| **Enter** in the answer box | Check the typed answer | — |
| **e** | Edit this card (keeps your place) | |
| **f** | Cycle flag: none → red → orange → green → blue | |
| **t** | Read the question aloud | Read the answer aloud |
| **b** | Bury: hide until tomorrow | |
| **s** | Suspend: hide until you unsuspend it in Browse | |
| **u**, **z** or **Ctrl+Z** | Undo the last answer (Review/Type) | |
| **Esc** | Leave the session | |

The buttons under the card (Edit, Flag, 🔊 Speak, Bury, Suspend, Undo) do the same with a mouse or
touch. Answer buttons show the **next interval** for each rating, e.g. *Good · 4d* (Settings can hide
this).

### What the four ratings mean

| Rating | Use when | Effect |
|---|---|---|
| **Again** (1) | You didn't remember | Card goes back to short relearning steps; counts as a lapse |
| **Hard** (2) | You remembered with real effort | Shorter interval than Good |
| **Good** (3) | You remembered normally | The standard interval for your target retention |
| **Easy** (4) | Instant and effortless | Longer interval |

Be honest: the scheduler learns from your answers. Using **Good** for "yes, after some thought" and
**Again** for "no" works well. Hard and Easy are optional refinements.

### What gets shown, and in what order

1. **Learning cards** whose step is due right now always come first.
2. **Reviews** due today, **most at-risk first** (lowest predicted recall), up to each deck's
   reviews-per-day limit.
3. **New cards**, in the order they were created, up to each deck's new-per-day limit, mixed in evenly
   among the reviews instead of all at the end.
4. When nothing else is left, learning cards due within the **learn-ahead** window (default 20
   minutes) are shown early, so you don't wait for them.

More rules:

- **Siblings are buried:** once you answer one variant of a card (one side of a reversed card, or one
  cloze), its other variants wait until tomorrow.
- **The day starts at 4 am** by default (Settings → *Next day starts at*). Studying at 1 am still counts
  as "yesterday".
- **Leeches:** a review card you have forgotten 8 times gets the tag `leech`. Search `is:leech` to
  find and rewrite them.
- Suspended cards and buried cards are never shown; archived decks are skipped.

### Session summary

At the end you see cards answered, % correct, **time spent**, **seconds per card**, and progress
toward the **daily goal**, with shortcuts to cram the deck or add cards.

---

## 8. How scheduling works

FlashVault uses **FSRS-4.5**, a modern memory model, with Anki-style learning steps.

- Each card variant has a **stability** (how many days until your chance of recall drops to 90 %)
  and a **difficulty** (1–10).
- From those, the app predicts your **retrievability**: the probability you would remember the card
  right now.
- After each answer, stability and difficulty are updated. The next review is scheduled for when
  retrievability falls to your **desired retention** (default 90 %).

Settings that shape it ([section 16](#16-settings)):

| Setting | Effect |
|---|---|
| **Desired retention** (70–97 %) | Higher = you remember more and do more reviews. 85–92 % is the sweet spot for most people; exam cramming can justify 95 % |
| **Learning steps** (default `1 10` minutes) | New cards are shown again after 1 min, then 10 min, then graduate to a day or more. Easy graduates immediately |
| **Relearning steps** (default `10`) | After you forget a review card |
| **Maximum interval** | The longest gap between reviews (default 100 years, i.e. no cap) |
| **Interval fuzz** | Adds ±5 % to intervals of 3+ days so cards added together don't keep coming back on the same day |
| **FSRS weights** | The 17+ model parameters. Leave them unless you know what you're doing; *Reset to defaults* restores them |

Hard < Good < Easy intervals are always strictly increasing, so the buttons never collapse onto the
same day.

---

## 9. Browse and search

**Browse** (`/` from anywhere) lists cards with a search box, filter chips, sorting and bulk actions.

### Search language

Words are AND-ed together. All matching ignores case.

| Query | Finds |
|---|---|
| `capital france` | Cards whose front, back, notes or a tag contains both words |
| `"the capital"` | The exact phrase |
| `deck:Spanish` | Deck name starting with *Spanish* (includes sub-decks) |
| `tag:verbs` | A tag starting with *verbs* |
| `tag:none` | Untagged cards |
| `front:hola`, `back:hello` | Text in one side only |
| `is:new` / `is:learning` / `is:review` | By state |
| `is:due` | Due now (not suspended) |
| `is:suspended`, `is:buried`, `is:flagged`, `is:leech` | By status |
| `flag:1` … `flag:4`, `flag:any` | By flag colour (1 red, 2 orange, 3 green, 4 blue) |
| `kind:cloze`, `kind:reversed`, `kind:typein`, `kind:basic` | By type |
| `created:7` | Added in the last 7 days (`created:1` = today) |
| `rated:1` | Reviewed today (`rated:3` = in the last 3 days) |
| `-tag:done`, `-is:new` | A leading `-` negates any term |
| `deck:Spanish OR deck:French` | Alternatives: `OR` (capitals) separates groups |

Combine freely: `deck:Bio is:due -tag:easy`, `is:leech OR flag:1`, `created:7 kind:cloze`.

### Chips, sorting and tags

- **Chips** toggle common filters into the query: `is:due`, `is:new`, `is:learning`, `is:flagged`,
  `is:suspended`, `is:leech`, `created:7`, `rated:1`. Your tags appear as chips too.
- **Sort:** Newest, Oldest, Recently edited, Due date, Front A–Z, Deck, Most lapses. The choice is
  remembered.
- Click a row to edit the card. Results are paginated (‹ ›).

### Bulk actions (tick cards, or the header box for the whole page)

Move to deck · Add tag · Remove tag · Suspend · Unsuspend · Flag… · **Due today** (pull forward,
keeping memory state) · **Forget** (reset to new) · Export CSV · Delete · Clear selection. Each one
can be undone.

---

## 10. Outline (Org mode)

**Outline** shows a whole deck tree as one indented plain-text document, in the format used by
Emacs Org mode. It is the fastest way to write many cards, reorganise decks or paste lecture notes.

### Format

```org
#+TITLE: My vault
* Languages                       ← a heading with child headings is a deck
** Spanish
*** hola                          ← a leaf heading is a card: the heading is the front
    :PROPERTIES:
    :ID:       lx2k9…             ← ties it to an existing card (keeps its schedule)
    :END:
    hello                         ← the body is the back
*** {{c1::Madrid}} is the capital of Spain   :geography:
* Empty deck                      :deck:
```

- **Tags** at the end of a heading (`:geography:verbs:`) become card tags.
- **Card type:** tag `:reversed:`, `:typein:`, `:basic:` or `:cloze:`, or `:KIND: reversed` in the
  properties drawer. Cloze is detected automatically from `{{c1::…}}`.
- **Multi-line fronts:** the body lines above a `-----` line continue the front; the lines below it
  are the back.
- **Notes:** a `:NOTES:` … `:END:` drawer.
- **`:deck:`** marks a heading as a deck even if it has no cards yet.
- Org TODO keywords, priorities `[#A]`, `#` comments, other drawers and org-drill's `:drill:` tag are
  understood and ignored, so existing Org files import cleanly.

### Using it

- Pick a deck (or *All decks*) at the top.
- Type. The **Changes** panel previews what applying would do (new, updated, unchanged, missing
  cards, decks to create) and reports problems with their **line numbers**.
- **Apply** (**Ctrl+S** or **Ctrl+Enter**). Cards keep their IDs and review history; the result can
  be undone from the toast.
- **Delete cards not in outline**: off by default. When ticked, cards of the chosen decks that you
  removed from the text are deleted on apply.
- **Revert** throws away your edits. **Import .org** appends a file. **Export .org** saves the text
  (unencrypted; you are warned).

| Key | Action |
|---|---|
| **Tab** / **Shift+Tab** on a heading | Demote / promote it (add or remove a `*`) |
| **Alt+Enter** | New heading at the same level |
| **Ctrl+S** or **Ctrl+Enter** | Apply |

---

## 11. Mind map

**Mind map** draws the vault as a two-sided tree: the vault in the centre, decks as branches, cards
as leaves.

- **Card dots** fill in by how well you currently remember them: solid = strong, pale = fading,
  hollow = new. Weak spots stand out at a glance.
- **Dashed curves** are `[[wiki-links]]` between cards.
- **Drag** to pan. **Scroll** to zoom around the pointer. **+ / − / 0** zoom in, zoom out and fit.
  **Esc** clears the selection.
- **Highlight…** box: dims everything that doesn't match.
- **Cards** and **[[Links]]** checkboxes hide cards or links. **Collapse all** / **Expand all**. The
  small circle on a deck folds that branch. A `+N` badge shows hidden cards, and big decks show a
  "+N more" node.
- **Click a card** to see its front and back, **Links to**, **Linked from**, **Edit** and
  **Study deck**.
- **Click a deck** for **Study**, **+ Card**, **Collapse/Expand**, **Outline** and **Map this deck**.

---

## 12. Scratch editor

A popup note taker and buffer reader that behaves like a Vim-keys Emacs (in the style of Doom Emacs)
with Org mode, using the gruber-darker colours. Use it for lecture notes, to-do lists, drafting cards,
or reading and editing a deck as text.

### Opening and closing

| How | |
|---|---|
| **Ctrl+`** (anywhere) | Open / close |
| **Alt+X** (when closed) | Open (inside the editor Alt+X is `M-x`) |
| ✎ in the top bar, **Scratch notes** in the menu, or the palette | Open |
| Palette → *Note: title* | Open straight to that note |
| `:q`, `ZZ`, `SPC q`, `C-x C-c`, ✕, clicking outside | Save every note and close |
| `ZQ`, `:q!` | Close without saving the current buffer's last changes |

It reopens on the buffer you left. On touch screens the tab bar has **Esc**, **Tab** and **C-z**
buttons; tap the text to place the cursor.

### Buffers and notes

- **`*scratch*`**: always there, saved in the vault.
- **Notes** (`title.org`): create with `SPC b N`, `SPC n n`, `:e name`, `C-x C-f name`. Rename with
  `SPC f r`, `:rename`, `C-x C-w`; a `#+TITLE:` line also sets the name. Delete with `SPC f D` or
  `:delete`.
- **`*outline: Deck*`**: every deck (and *All decks*) as [Outline](#10-outline-org-mode) text. Edit
  it, then `:w` / `C-x C-s` / `C-c C-c` to **apply it to your cards**. The buffer reloads with the
  new IDs.
- **`*help*`**: the full key reference as a foldable Org document (`SPC h`, `?` button). `q` closes it.

Notes are **encrypted with the vault**, sync with GitHub, merge across devices (newest edit wins, a
delete on any device sticks), and appear in the command palette. They save about 1.5 seconds after
you stop typing, on `:w`, when you close, and before the vault locks. A ● in the tab or `**` in the
mode line means unsaved changes.

Switch buffers with `SPC ,` / `C-x b` (open buffers, then notes, then deck outlines), `SPC TAB` (last
buffer), `]b` / `[b`, `gt` / `gT`, or click a tab. The list narrows as you type: space-separated
words can come in any order.

### Two keyboard schemes

| | Vim keys (default) | Emacs keys |
|---|---|---|
| Normal / visual state | Vim | — |
| Typing (insert state) | **Emacs keys**: `C-a` `C-e` `C-k` `C-n` `C-p` `C-f` `C-b` `M-f` `M-b` `C-y` `C-w` `C-d` … | Emacs everywhere |
| Leader | `SPC` (normal), `M-SPC` (insert) | `C-c SPC` |
| Mode line tag | `<N>` `<I>` `<V>` `<VL>`; `<E>` after `C-z` | `Emacs` |

- **`C-z`**: flip the *current buffer* between Vim keys and Emacs keys (evil's Emacs state).
- **`C-c v`** or **`SPC t e`**: Vim keys off / on *everywhere* (your choice is remembered).
- In the browser `M-` means **Alt** (Option on a Mac) and `C-` means **Ctrl**.

### Leader keys (`SPC` in normal state, `M-SPC` in insert, `C-c SPC` with Emacs keys)

Press the leader and wait: a which-key panel lists the next keys.

| Keys | Does | Keys | Does |
|---|---|---|---|
| `SPC SPC`, `SPC .`, `SPC f f`, `SPC n f` | Find a note | `SPC ,`, `SPC <`, `SPC b b` | Switch buffer |
| `SPC TAB`, ``SPC ` `` | Previous buffer | `SPC x`, `SPC b x` | `*scratch*` |
| `SPC /`, `SPC s s` | Search the buffer | `SPC :` | `M-x` |
| `SPC b k`, `SPC b d` | Close buffer | `SPC b n` / `SPC b p` | Next / previous buffer |
| `SPC b N`, `SPC n n`, `SPC o c` | New note | `SPC b s`, `SPC f s` | Save |
| `SPC b S` | Save all | `SPC b r`, `SPC f r` | Rename note |
| `SPC f D` | Delete note | `SPC t e` | Vim keys on / off |
| `SPC t l` | Line numbers | `SPC t v` | Wrap long lines |
| `SPC t r` | Read-only | `SPC m t` | Cycle TODO |
| `SPC m x`, `SPC m a`, `SPC m b a` | `C-c C-c` (checkbox, table, apply) | `SPC m h` | New heading / item |
| `SPC m o` | Open link | `SPC m d t` | Insert today's date |
| `SPC m s h` / `l` | Promote / demote subtree | `SPC m s k` / `j` | Move subtree up / down |
| `SPC h`, `SPC ?` | Help | `SPC q`, `SPC q q` | Save all and close |

### Vim keys (normal and visual state)

| Group | Keys |
|---|---|
| Move | `h j k l`, arrows, `w b e W B E ge`, `0 ^ $ g_`, `gg G` (with a count: go to line), `{ }`, `%`, `+ -`, `C-d C-u` (half page), `C-f C-b` (page) |
| Find on line | `f t F T` + character, `;` and `,` to repeat |
| Search | `/` and `?` (lowercase = case-insensitive; Vim regex `\(…\)`, `\|`, `\<word\>` works), `n N`, `*` `#` (word under cursor), `ESC` clears highlighting |
| Operators | `d` delete, `c` change, `y` copy, `>` `<` indent (on headings: demote / promote), `g~` `gu` `gU` case. Each one with any motion or text object, e.g. `dw`, `c$`, `y}`, `>j` |
| Doubled | `dd cc yy >> << g~~ guu gUU` (with counts: `3dd`) |
| Text objects | `iw aw iW aW`, `i" a" i' a' i\` a\``, `i( a( ib`, `i[ a[`, `i{ a{ iB`, `i< a<`, `ip ap` |
| Single-key edits | `x X s S D C Y` (Y = to end of line), `r`+char, `J` `gJ` join, `~` toggle case, `p P` paste |
| Insert | `i a I A o O` (o/O keep the indentation), `ESC` or `C-[` back to normal |
| Visual | `v` characters, `V` lines, `o` other end; then `d x y c s > < ~ u U J p`, `gc` comment, `:` for a range, `i`/`a` + object to select it |
| Undo / repeat | `u`, `C-r`, `.` repeats the last change (including what you typed), counts everywhere |
| Comment | `gcc` toggles `# ` on the line, `gc` on a visual selection |
| Folding (Org) | `TAB` cycle heading, `S-TAB` cycle buffer, `za` toggle, `zc` close, `zo` open, `zR` open all, `zM` overview |
| Other | `RET` Org "do what I mean" (tick a checkbox, follow a link, cycle TODO), `gx` open link, `ZZ` save and close, `ZQ` close, `q` closes `*help*` |

**Ex commands (`:`)**

| Command | Does |
|---|---|
| `:w`, `:wa`, `:q`, `:wq`, `:x`, `:q!` | Save, save all, close (saves), close without saving |
| `:e name`, `:new name` | Open or create a note |
| `:b name`, `:ls`, `:bn`, `:bp`, `:bd` | Buffers |
| `:42` | Go to line 42 |
| `:s/old/new/`, `:s/old/new/g`, `:%s/…/…/g`, `:'<,'>s/…/…/gi` | Substitute: `&` = whole match, `\1` = group, `i` ignores case |
| `:d`, `:3,7d` | Delete lines |
| `:sort`, `:'<,'>sort` | Sort lines |
| `:noh` | Clear search highlighting |
| `:set nu` / `nonu`, `wrap` / `nowrap`, `ro` / `noro` | Options |
| `:rename name`, `:delete` | Rename / delete the note |
| `:scratch`, `:help`, `:emacs` | `*scratch*`, help, toggle Vim keys |

### Emacs keys (Emacs state, and typing in Vim's insert state)

| Keys | Does |
|---|---|
| `C-f C-b C-n C-p`, arrows | Move by character / line |
| `C-a` | First non-blank character; again for column 0 |
| `C-e`, `M-f`, `M-b`, `M-<`, `M->`, `M-{`, `M-}` | End of line, words, buffer start / end, paragraphs |
| `C-v`, `M-v`, PageUp/PageDown | Page down / up |
| `C-d`, Delete, `DEL`, `C-h` | Delete forward / backward |
| `M-d`, `M-DEL` | Kill word forward / backward |
| `C-k` | Kill to end of line (again to append the next line) |
| `C-SPC`, then move | Select (set mark); `C-x C-x` swaps point and mark, `C-x h` selects all |
| `C-w`, `M-w` | Kill (cut) region, or the previous word; copy region, or the whole line |
| `C-y` | Paste the last kill |
| `C-/`, `C-_`, `C-x u` / `C-?` | Undo / redo |
| `C-s`, `C-r` | Incremental search (again for the next / previous match, `RET` to stop, `C-g` to go back) |
| `C-o`, `C-S-o` | Open a line below / above |
| `M-p`, `M-n` | Move the line up / down |
| `C-,` | Duplicate the line |
| `C-t` | Swap two characters |
| `M-u`, `M-l`, `M-c` | Upper / lower / capitalise word |
| `C-x C-s`, `C-x s` | Save, save all |
| `C-x b`, `C-x C-b`, `C-x C-f`, `C-x k`, `C-x C-w` | Switch, find / create, close, rename |
| `C-x ←` / `C-x →`, `C-c b` | Previous / next buffer, toggle last buffer |
| `C-x C-c`, `C-x 0` | Save all and close |
| `M-x` | Run any command by name (with descriptions) |
| `C-c T` | Insert a `(20261218-143012)` timestamp |
| `C-g` | Cancel anything |

Every `C-x …` and `C-c …` binding also works from Vim's normal state.

### Org mode (in every buffer)

| Keys (Vim / Emacs) | Does |
|---|---|
| `TAB` on a heading | Cycle: folded → children → whole subtree |
| `S-TAB` | Cycle the buffer: overview → contents → show all |
| `M-RET` | New item (in a list, keeps `[ ]` checkboxes and numbering) or heading of the same level |
| `C-RET` | New heading after the whole subtree |
| `M-h` / `M-l` or `M-←` / `M-→` | Promote / demote the heading (indent a list item) |
| `M-H` / `M-L` or `M-S-←` / `M-S-→` | Promote / demote the whole subtree |
| `M-k` / `M-j` or `M-↑` / `M-↓` | Move the subtree up / down past its sibling |
| `C-c C-t`, `S-→`, `S-←` | Cycle `TODO` → `DONE` → none (`SPC m t`) |
| `S-↑` / `S-↓` | Priority `[#A]` `[#B]` `[#C]` |
| `C-c C-c` | Tick a checkbox and update the heading's `[1/3]` or `[33%]` counter; align a table; in an outline buffer, apply it |
| `TAB` in a table | Align the table and go to the next cell (adds a row at the end). Start a table with `\| a \| b \|` and a `\|-` rule line |
| `C-c C-o`, `gx`, `RET` | Follow the link: `[[Other note]]` opens it, `[[https://…][text]]` opens the page, other targets search your cards |
| `C-c .` | Insert `<2026-12-18 Fri>` |

Org syntax is highlighted: heading levels, `TODO`/`DONE`, tags, `[#A]`, `[2/5]` counters, `#+TITLE:`
and other keywords, drawers, `# comments`, `#+begin_src … #+end_src` blocks, lists, checkboxes,
tables, timestamps, links, and `*bold*` `/italic/` `=verbatim=` `~code~` `+strike+` `_underline_`.
Folded headings end with `…`.

### Minibuffer

`:`, `/`, `M-x`, the buffer switcher and the note finder all use the bottom line. `TAB` completes,
`C-n`/`C-p` or ↓/↑ move, `RET` accepts, `ESC`/`C-g` cancels, `C-w` deletes a word, `C-u` clears. Paste
works there too.

### Mode line

`<N>` state · `**` modified (`%%` read-only, `--` saved) · buffer name · line:column and position ·
`Org` · a hint for the next useful key.

---

## 13. Dashboard and statistics

### Dashboard

- **Due now**: new · learning · review counts.
- **Daily goal**: a ring showing reviews done today against your goal, and minutes studied.
- **Streak**: consecutive days with at least one review.
- **Retention (30d)**: share of review answers that were not *Again*.
- **Due tomorrow**: tomorrow's review load.
- **Study now** button, then a table of decks with New / Due counts and row actions.

### Statistics

Choose a deck (or all) at the top. **Table view** turns every chart into a data table (useful with
screen readers, or to copy numbers).

| Tile / chart | Meaning |
|---|---|
| Cards | Total, and how many are suspended |
| Mature | Card variants with an interval of 21 days or more |
| Reviews today | Count and minutes |
| Retention (30d) | Your *true* retention, compared to your target |
| Recall now | Average predicted probability of recalling your cards right now |
| Streak | Current streak and total study days |
| Reviews per day | A 12-month heatmap |
| Due forecast | Reviews due over the next 30 days |
| Review items by state | New / learning / review / relearning / suspended |
| Review intervals | How far out your cards are scheduled |
| Answer buttons | How often you press Again / Hard / Good / Easy |

**Audit log** (menu) lists every change to the vault, such as cards added, imports, settings and
sync, with time and device. You can export it.

---

## 14. Import, export, merge and clean-up

All of this is under **Import / Export**.

### Import CSV / TSV

- Paste text or **Choose file…** (`.csv`, `.tsv`, `.txt`). The separator (comma, tab, semicolon) is
  detected automatically.
- Columns: `front, back, tags, deck, notes, kind`. A header row is recognised if it names at least two
  of them (in any order). Without a header, that column order is assumed.
- `deck` creates decks as needed (`A::B` nests). Rows without a deck go to the **Default deck** you
  pick.
- `kind`: `basic`, `reversed` (or Anki's "Basic (and reversed card)"), `cloze`, `typein` / `type-in` /
  `type`. Cards with `{{c1::…}}` become cloze automatically.
- **Add tags** tags every imported card (e.g. `imported`), which makes undoing a bad import easy.
- **Duplicates** (same front in the same deck) are skipped. A preview shows the first rows.

**From Anki:** File → Export → *Notes in Plain Text* (tab-separated) → import here.
**From Quizlet:** Export with *Tab* between term and definition and *New line* between rows → paste.

### Merge a vault

Pick another copy of *this* vault (an encrypted `.vault.json` with the same passphrase, or a plaintext
JSON backup). It is merged: newest edits win, deletions are kept, and both review histories are
combined. Use this to bring together copies edited offline on two devices without GitHub.

### Export

| Button | File | Encrypted? |
|---|---|---|
| Encrypted vault file | `name.vault.json` | **Yes.** Your real backup; open it on any platform |
| Cards as CSV | `.csv` | No |
| Cards as TSV (Anki-compatible) | `.txt` | No |
| Outline as Org mode | `.org` | No |
| Full backup as plaintext JSON | `.json` | No: everything, readable by anyone |

Plaintext exports show a warning. Never commit them to a repository.

### Maintenance

**Duplicate finder**: groups of cards with the same front; **Delete newer duplicates** keeps the
oldest of each group.

---

## 15. Sync with GitHub

Sync stores your **encrypted** vault as a file in a GitHub repository. You get version history, a
copy off your device, and the same vault on every device.

### Setting it up (once per device)

1. **Repository:** owner, repository, branch and path (for example `vaults/mine.vault.json`). The
   fields are pre-filled when the app is served from GitHub Pages. Save.
2. **Token:** GitHub → Settings → Developer settings → *Fine-grained tokens* → Generate.
   - Repository access: *Only select repositories* → your repository.
   - Permissions: **Contents: Read and write**. Nothing else is needed.
   - Paste it, **Save token**, then **Test access**.
3. The token is stored **only on this device, encrypted with your vault key**. **Forget token**
   removes it.

### Using it

- **⬇ Pull & merge**: fetch the repository copy and merge it into what you have.
- **⬆ Push**: pulls and merges first, then commits the encrypted file. Nothing is lost if another
  device pushed in the meantime: both sides' edits and reviews are combined.
- **Auto-push**: pushes about 8 seconds after your last change.
- Each push is an ordinary commit, so you can roll back with git. Pushing to the default branch also
  redeploys the website, so the newest vault is served everywhere.

**Another device:** open the site there. If the vault is published with the site, it shows in the
Open list (📦). Otherwise use **Open a .vault.json file…** with a downloaded copy. Then set up Sync on
that device too.

---

## 16. Settings

| Setting | Default | Notes |
|---|---|---|
| Desired retention | 90 % | See [section 8](#8-how-scheduling-works) |
| Learning steps (minutes) | `1 10` | Space-separated |
| Relearning steps (minutes) | `10` | |
| Maximum interval (days) | 36500 | |
| Learn-ahead limit (minutes) | 20 | Show learning cards early when nothing else is due |
| Interval fuzz | On | |
| Advanced: FSRS weights | FSRS-4.5 defaults | *Reset to defaults* |
| Vault name | — | Shown in the top bar; part of the encrypted data |
| Next day starts at (hour) | 4 | When "today" rolls over for limits, streaks and burying |
| Theme | System | Light / Dark / System |
| Daily goal (reviews) | 50 | The dashboard ring |
| Text size | 100 % | 85–140 %, applies everywhere |
| Show next intervals on answer buttons | On | |
| Auto-lock after (minutes) | 15 | 0 = never |
| Storage | — | Where this vault is saved; *Show vault files* on desktop, *Share vault files* on Android |
| Change passphrase… | — | Re-encrypts the vault |
| Reset all review progress… | — | Every card becomes new again (cards are kept) |
| Remove this vault from this device… | — | Deletes the local copy only |

Press **Save settings** to keep changes.

---

## 17. Command palette, global shortcuts and links

### Command palette: **Ctrl+K** / **⌘K**

Type a few letters (fuzzy match), then **↑ ↓** and **Enter**; **Esc** closes. It covers:

- **Go to**: any page, including the scratch editor.
- **Actions**: new card, new deck, undo, download a backup, push / pull, lock, show vault files.
- **Per deck**: Study, Cram, Quiz, Outline, Mind map, Browse, Add card.
- **Notes**: open any scratch note.
- **Card search**: matching cards; Enter edits.

### Global shortcuts (not while typing in a field)

| Key | Action |
|---|---|
| **n** | New card |
| **/** | Browse and focus the search box |
| **?** | Help |
| **Shift+L** | Lock |
| **Ctrl+K** / **⌘K** | Command palette |
| **Ctrl+Z** / **⌘Z** | Undo the last change |
| **Ctrl+`** or **Alt+X** | Scratch editor |
| **Esc** | Close a dialog; leave focus mode |

### Links you can bookmark

Every page has an address after `#`, so you can bookmark exactly what you study:

| Link | Opens |
|---|---|
| `#/dashboard` | Dashboard |
| `#/study` | Study everything |
| `#/study/<deckId>` | Study one deck |
| `#/study/<deckId>/type`, `/cram`, `/quiz` | A specific mode (`all` for every deck) |
| `#/browse?q=is:leech` | A saved search |
| `#/outline/<deckId>`, `#/map/<deckId>` | Outline / mind map of a deck (`all` for everything) |
| `#/stats`, `#/data`, `#/sync`, `#/settings`, `#/audit`, `#/help` | Other pages |

The deck ID is in the address bar when you open that deck's study page.

---

## 18. Desktop app

### Installing

| System | Download | Run |
|---|---|---|
| Windows | `FlashVault-windows-x64.zip` | Unzip, run `FlashVault\FlashVault.exe`. If SmartScreen warns about an unknown publisher: *More info → Run anyway* |
| macOS (Apple silicon / Intel) | `FlashVault-macos-arm64.dmg` / `-x64.dmg` | Open, drag to Applications. First launch: **right-click → Open** (the app is not notarised) |
| Linux (x64 / arm64) | `FlashVault-linux-*.tar.gz` | `tar xzf …`, run `FlashVault/bin/FlashVault` |
| Any OS with Java 21+ | `flashvault.jar` | `java -jar flashvault.jar` |

The packaged apps bundle their own Java runtime; nothing else is needed.

### How it works

- A local server on `127.0.0.1` serves the app to a chromeless window. It uses Chrome, Edge, Brave or
  Chromium in app mode with a private profile, or your default browser if none is installed.
- A small **control window** and a **tray icon** offer *Open FlashVault*, *Control window*, *Show
  vault files* and *Quit*. Closing the control window keeps the app in the tray.
- Vaults are **files** in `~/FlashVault`. Every save is atomic, and the **10 previous versions** are
  kept in `~/FlashVault/.backups/`. Encryption still happens in the app window, so the files are
  ciphertext.
- The save indicator shows the file name; click it to reveal the file.
- The local server requires a per-launch token, accepts only loopback requests, and only writes
  well-formed encrypted vault files.

### Options

```bash
java -jar flashvault.jar desktop --data ~/Dropbox/FlashVault   # keep vaults in a synced folder
java -jar flashvault.jar desktop --no-window --no-open         # headless: prints the URL
FLASHVAULT_HOME=/path/to/vaults java -jar flashvault.jar       # same as --data
```

**Hack:** point `--data` at Dropbox, OneDrive, iCloud Drive or Syncthing to sync files between
computers without GitHub. If two computers edit at the same time, use *Merge a vault*
([section 14](#14-import-export-merge-and-clean-up)) on the conflicting copy.

---

## 19. Android app

- **Install:** download `FlashVault-android.apk` on the phone and open it; allow installing from that
  source. Android 8 or newer.
- **Updates:** install the new APK over the old one. Releases are signed with the same key, so your
  vaults stay.
- **Storage:** vaults are files in the app's private storage, written atomically with 10 backups.
- **Share vault files** (Settings, or the palette) sends the encrypted files to Drive, email, a
  computer, etc. This is your backup and how you move a vault to another device.
- **Exports** (CSV, backups, `.org`) open the system **Save as** dialog, so you choose where they go.
- **Opening a file:** *Open a .vault.json file…* uses the system file picker.
- **Back button:** goes back a page; at the dashboard it moves the app to the background and keeps the
  vault unlocked until auto-lock.
- Links to other websites open in your browser.
- Text-to-speech uses the phone's voices. Install extra language voices in Android's settings
  (*Text-to-speech output*).
- A Bluetooth or USB keyboard enables every shortcut in this manual.

---

## 20. iPhone and iPad

There is no App Store app. Instead:

1. Open the site in **Safari**.
2. Share button → **Add to Home Screen**.

It then runs full-screen and offline like an app. Because the vault lives in Safari's storage for
the site, set up **GitHub sync** or regularly **download the encrypted vault file** to Files. Safari
can clear website data that hasn't been used for a while; the Home Screen app is much less affected,
but don't rely on it alone.

---

## 21. Command-line tool

The same jar is a command-line tool. It reads the passphrase from `$FLASHVAULT_PASSPHRASE`, or asks
for it.

```bash
alias flashcards='java -jar flashvault.jar'
```

| Command | Does |
|---|---|
| `flashcards init <vault> [--name N] [--samples] [--force]` | Create a vault (refuses weak passphrases unless `--allow-weak`) |
| `flashcards info <vault>` | Envelope details and a summary |
| `flashcards decks <vault>` | Decks with total / new / learning / review counts |
| `flashcards list <vault> [--query Q] [--limit N]` | Search with the same [query language](#9-browse-and-search) |
| `flashcards add <vault> --front F [--back B] [--deck D] [--kind basic\|reversed\|cloze\|typein] [--tags T]` | Add one card |
| `flashcards import <vault> <file.csv\|tsv> [--deck D]` | Bulk import (same columns as the app) |
| `flashcards export <vault> <out.csv\|out.tsv>` | Plaintext export |
| `flashcards decrypt <vault> <out.json>` / `encrypt <in.json> <vault>` | Plaintext JSON round trip (handle with care) |
| `flashcards passwd <vault>` | Change the passphrase |
| `flashcards verify <vault>` | Check it decrypts and parses |
| `flashcards check <file…>` | Validate envelopes without a passphrase (for CI) |
| `flashcards stats <vault>` | Statistics |
| `flashcards study <vault> [--deck D]` | Study in the terminal: **Enter** reveals, then type **1–4** and Enter; **q** quits and saves |
| `flashcards merge <a> <b> --out <vault>` | Merge two copies |
| `flashcards serve [--dir site] [--port 8080]` | Serve the web app locally |
| `flashcards desktop [--data DIR] [--no-open] [--no-window]` | Run the desktop app |
| `flashcards version` | Version |

**Hack:** `flashcards study` works over SSH on any machine with Java, for example a quick review on a
server or a Raspberry Pi. Commit the vault file afterwards to sync it.

---

## 22. Study hacks and workflows

### Daily routine

- **Study a little every day.** Spaced repetition works best when daily. Set a realistic **daily
  goal** and keep the **streak** alive.
- **Keyboard-only loop:** `Space` (show) → `Space` (Good) → … Press `1` only when you forgot. That is
  one hand on the keyboard and about 3 seconds per card.
- **Focus mode** (⛶) hides everything but the card. Pair it with the desktop app's chromeless window
  for zero distractions.
- **Night owl?** Set *Next day starts at* to 5 or 6 so a late session counts for the right day.
- **Pre-load tomorrow:** if you have time now, `#/browse?q=is:due` won't show tomorrow's cards, but
  **Due today** in Browse (bulk) can pull a selection forward without losing their memory state.

### Making better cards

- **One fact per card.** Split long answers into several cards or clozes.
- **Cloze for sentences and definitions**; add hints for ambiguous gaps: `{{c1::1789::year}}`.
- **Reversed cards for vocabulary** so you learn both directions; each side is scheduled separately.
- **Type-in for spelling**, formulas and anything where "almost" isn't good enough. The diff shows
  exactly which letters you missed.
- **Pictures:** paste a screenshot straight into a card (diagrams, maps, anatomy). It stays encrypted.
- **Speech:** set a deck's speech language (`fr-FR`, `ja-JP`…) and press `t` to hear the card in
  that language; very good for pronunciation.
- **Use Notes** for mnemonics or sources. They appear under the answer without cluttering it.
- **Link related cards** with `[[…]]`; the mind map then shows the clusters, and clicking a link while
  studying finds the related card.

### Writing many cards fast

- **Outline page:** type a whole chapter as headings (front) and indented text (back), then Ctrl+S.
- **Scratch editor:** take lecture notes in `*scratch*` or a note, then copy the useful parts into an
  `*outline: Deck*` buffer and `:w`. With Vim keys, `V}y` yanks a paragraph and `SPC ,` switches
  buffers.
- **Editor's *Add another*** box keeps the dialog open for rapid entry. Ctrl+Enter saves each card.
- **Import CSV** from a spreadsheet: columns `front, back, tags, deck`.
- **Tag imports** (`imported-2026-12`) so you can find or bulk-fix them later.

### Before an exam

- **Cram mode** goes through every card of a deck without disturbing the long-term schedule.
- **Quiz mode** gives multiple-choice recognition practice for a quick warm-up.
- Temporarily raise **desired retention** to 95 % for the weeks before the exam, then lower it again.
- `#/browse?q=deck:Bio is:review` with **Sort: Due date** shows what's coming.

### Fixing weak spots

- `is:leech`: cards you keep forgetting. Rewrite them (shorter, add a mnemonic, add a picture) or
  split them. **Forget** (bulk) restarts them as new cards.
- `rated:1`: everything you reviewed today. Re-read the ones you got wrong.
- **Sort: Most lapses** in Browse ranks your hardest cards.
- **Mind map:** pale dots are cards you're forgetting. Click one to edit or study its deck.
- **Flags as to-do markers:** press `f` while studying to mark "fix later" (red), then search
  `flag:1` afterwards. Bury (`b`) a card you can't face right now; it comes back tomorrow.
- **Suspend** (`s`) cards that are no longer relevant instead of deleting them; their history is kept.

### Organising

- `deck:A::B` sub-decks keep related material together while letting you study a parent deck at once.
- Use **per-deck new card limits** to pace a big deck (e.g. 10/day) while keeping 20/day for others.
- **Archive** decks you've finished; they stay in the vault without appearing in study.
- `tag:none` finds untagged cards to tidy up. Bulk **Add tag** fixes them in one go.
- **Command palette** typing *cram span* or *quiz bio* starts those sessions immediately.

### Several devices

- GitHub sync with **auto-push** on, and **Pull & merge** when you start on another device. Reviews
  from both devices are combined, never lost.
- Or keep vault files in a synced folder with the desktop app (`--data`).
- The Android app's **Share vault files** and the web's encrypted download let you move a vault
  manually.

---

## 23. Security and privacy

- **Encryption:** AES-256-GCM with a key derived from your passphrase by PBKDF2-HMAC-SHA256 (600,000
  iterations). Everything is inside the ciphertext: cards, deck names, notes, review history, settings,
  even the vault's name.
- **Where decryption happens:** only in the app (your browser, the desktop window, the Android app or
  the CLI). Web servers, GitHub and the desktop/Android storage layers only ever see ciphertext.
- **The GitHub token** is encrypted with your vault key and kept on that device only.
- **No tracking, no accounts, no server.** The site only talks to itself and to `api.github.com`
  (for sync).
- **Card content is safe to paste:** HTML is escaped, and links and images must be `http(s)` or
  embedded images.
- **Plaintext exports** (CSV, TSV, Org, JSON) are clearly labelled. Keep them out of repositories.
- **No recovery:** keep your passphrase in a password manager.

---

## 24. Troubleshooting and FAQ

| Problem | Fix |
|---|---|
| "Wrong passphrase" | Check Caps Lock and the keyboard layout. There is no reset; try a backup only if you changed the passphrase recently (older backups use the old passphrase) |
| My vault vanished from the browser | Browser data was cleared. Open a downloaded vault file, or pull from GitHub. On desktop / Android check the backups folder |
| **Save failed** | Browser storage may be full (large images). Download the encrypted vault, then remove big images, or use the desktop / Android app |
| Push fails with 401 / 403 | Token expired or lacks *Contents: read & write* on that repository. Create a new one |
| Push fails with 404 | Wrong owner / repository / branch, or the token can't see the repository |
| Two devices disagree | Pull & merge on each; merging is safe and never drops reviews |
| macOS says the app can't be opened | Right-click → Open (once), or System Settings → Privacy & Security → *Open anyway* |
| Windows SmartScreen | *More info → Run anyway* |
| Android refuses to update | An APK signed with a different key (very early builds). Share your vault files, uninstall, install the new APK, open the files |
| Ctrl+W closed my tab in the scratch editor | Browsers keep Ctrl+W/N/T. Notes are saved continuously; reopen the site. Use `M-x kill-region` or Vim keys instead |
| Desktop app opened in a normal browser tab | No Chromium-based browser was found. Install Chrome, Edge, Brave or Chromium for the chromeless window |
| Speech is silent | The system has no voice for that language. Install one, or clear the deck's speech language |
| Too many reviews | Lower *desired retention* slightly, lower *new cards per day*, or suspend low-value cards |
| A card keeps coming back | It's a leech. Rewrite or split it |
| Nothing is due but I want to study | Cram or Quiz mode, or raise the learn-ahead limit |

---

## 25. Shortcut cheat sheet

**Anywhere:** `n` new card · `/` search · `?` help · `Shift+L` lock · `Ctrl/⌘+K` palette · `Ctrl/⌘+Z`
undo · ``Ctrl+` `` / `Alt+X` scratch editor · `Esc` close / leave focus mode

**Studying:** `Space`/`Enter` reveal, then Good (or the suggestion) · `1 2 3 4` Again Hard Good Easy ·
`e` edit · `f` flag · `t` speak · `b` bury · `s` suspend · `u`/`z` undo · `Esc` leave

**Card editor:** `Ctrl+Enter` save · paste / drop images

**Outline:** `Tab`/`Shift+Tab` demote / promote · `Alt+Enter` new heading · `Ctrl+S`/`Ctrl+Enter` apply

**Mind map:** drag pan · wheel zoom · `+ − 0` zoom / fit · `Esc` deselect

**Palette:** `↑ ↓` move · `Enter` run · `Esc` close

**Scratch editor:** see [section 12](#12-scratch-editor); `SPC h` inside the editor shows them all.

**Terminal (`flashcards study`):** `Enter` reveal · `1–4` + Enter rate · `q` quit and save

---

## 26. Glossary

| Term | Meaning |
|---|---|
| **Vault** | One encrypted file with your decks, cards, history, notes and settings |
| **Deck** | A group of cards; `A::B` makes B a sub-deck of A |
| **Card / variant** | A card can produce several variants (reversed sides, cloze numbers), each scheduled on its own |
| **New / learning / review / relearning** | Never seen; in short steps; on a day-based schedule; forgotten and relearning |
| **Due** | Scheduled for now or earlier |
| **Interval** | Days until the next review |
| **Stability** | Days until recall probability drops to 90 % |
| **Retrievability / recall** | Current probability of remembering a card |
| **Desired retention** | The recall probability at which reviews are scheduled |
| **Lapse** | Forgetting a review card (answering Again) |
| **Leech** | A card forgotten 8+ times; tagged `leech` |
| **Bury / suspend** | Hide until tomorrow / until you unsuspend it |
| **Cram / quiz** | Practice modes that don't change the schedule |
| **Cloze** | A fill-in-the-gap card made from `{{c1::…}}` |
| **Outline** | The Org-mode text view of decks and cards |
| **Buffer** | A document open in the scratch editor |
| **Leader** | The key that starts editor commands: `SPC` (Vim keys) or `C-c SPC` (Emacs keys) |
| **Evil / Emacs state** | Vim keys / Emacs keys in the scratch editor (`C-z` switches per buffer) |
