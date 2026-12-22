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
derived with 600,000 rounds of PBKDF2, which makes guessing passphrases slow. Vaults saved by older
versions open as before and are upgraded to post-quantum encryption the next time they save.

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

You never need the mouse: **g** then a letter opens any page (`g b` Browse, `g s` Study, …), **[** / **]**
step through the menu, and **f** labels everything clickable with letters to type. **Ctrl+/** shows
every shortcut. See [Mouse-free navigation](#mouse-free-navigation).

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
- **Keyboard:** **h j k l** or the **arrows** jump to the nearest node in that direction (the first
  press selects the centre) and pan to keep it in view. **Space** folds or unfolds the selected deck,
  **Enter** studies the selected deck or edits the selected card, **e** edits the selected card.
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
| `SPC q`, `C-x C-c`, ✕, clicking outside | Save every note and close |
| `:q`, `ZZ`, `C-w q` | Close the window; in the last window, save every note and close |
| `ZQ`, `:q!` | Close without saving the current buffer's last changes |

It reopens on the buffer you left. On touch screens the tab bar has **Esc**, **Tab** and **C-z**
buttons; tap the text to place the cursor.

### Buffers and notes

- **`*scratch*`**: always there, saved in the vault.
- **Notes** (`title.org`): create with `SPC b N`, `SPC n n`, `:e name`, `C-x C-f name`. Rename with
  `SPC f r`, `:rename`, `C-x C-w`; a `#+TITLE:` line also sets the name. Delete with `SPC f D`,
  `:delete` (with no line range), `:Delete` or `:rm`; `:d` and `:3,5delete` still delete lines.
- **`*outline: Deck*`**: every deck (and *All decks*) as [Outline](#10-outline-org-mode) text. Edit
  it, then `:w` / `C-x C-s` / `C-c C-c` to **apply it to your cards**. The buffer reloads with the
  new IDs.
- **`*help*`**: the full key reference as a foldable Org document (`SPC h`, `F1 ?`, `?` button). `q` closes it.
- **`*Notes*`**, **`*Buffer List*`**, **`*Registers*`**, **`*Marks*`**, **`*Lookup*`**, **`*Shell Command Output*`**: read-only lists; `RET` opens the entry, `q` closes them.

Notes are **encrypted with the vault**, sync with GitHub, merge across devices (newest edit wins, a
delete on any device sticks), and appear in the command palette. They save about 1.5 seconds after
you stop typing, on `:w`, when you close, and before the vault locks. A ● in the tab or `**` in the
mode line means unsaved changes.

Switch buffers with `SPC ,` / `C-x b` / `C-x C-b` / `:ls` (open buffers, then notes, then deck outlines), `SPC TAB` (last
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

### Copy and paste with other apps

- **Ctrl+V** (Cmd+V on a Mac, also Ctrl+Shift+V and Shift+Insert) pastes from the system clipboard in
  every state. In Vim's normal state it pastes like `p` (after the cursor; text ending in a newline goes
  below as whole lines), in visual state it replaces the selection, and while typing or in the
  minibuffer it inserts at the cursor. One `u` undoes it.
- **`p`, `P`, `gp`, `gP`, visual `p` and `C-y`** paste text you copied in another app first, and
  otherwise the newest kill, as Doom Emacs does. The first time, the browser may ask to let the page see
  the clipboard. If you refuse (or the browser can't), they paste the editor's own kill ring.
- Every yank (`y`, `M-w`) and kill (`d`, `C-k`, `C-w`) also goes to the system clipboard, so you can
  paste it into other apps. Named registers (`"ap`) never touch the clipboard; `"+p` always reads it.
- Ctrl+V used to start a visual block, which is now on **`C-q`** (Vim's own alternative). With Emacs keys
  it used to scroll down a screen: use **PageDown** (and `M-v` or PageUp to go back). `C-x C-v` is unchanged.

### Split windows

Show two buffers side by side, or the same note twice, each with its own cursor.

| Vim keys | Emacs keys | Ex | Does |
|---|---|---|---|
| `C-w v`, `SPC w v` | `C-x 3` | `:vs [note]` | Split to the right |
| `C-w s`, `SPC w s` | `C-x 2` | `:sp [note]` | Split below |
| `C-w w`, `C-w h/j/k/l` | `C-x o` | `:wincmd w` | Go to the next / a neighbouring window (or click it) |
| `C-w c`, `C-w q` | `C-x 0` | `:close`, `:q` | Close this window (`:q` or `C-x 0` in the last window saves and closes the editor) |
| `C-w o` | `C-x 1` | `:only` | Close the other windows |
| `C-w =`, `C-w + - < >` | `C-x +`, `C-x ^ { }` | | Balance / resize |
| `C-w x`, `C-w r`, `C-w H/J/K/L` | | | Swap, rotate, move a window to an edge |
| | `C-x 4 b`, `C-x 4 f`, `C-M-v` | | Buffer or note in the other window; scroll the other window |

Vim splits move the cursor to the new window; Emacs splits leave it where it was. Up to 8 windows.
`SPC b 3` is not a binding; `SPC w v` (or `C-w v`) is the Doom key for a side-by-side split.

### Mode line

Each window has its own mode line: state (`<N>` `<I>` `<V>` `<VL>` `<VB>` `<R>`, `<E>` after `C-z`,
`Emacs` with Vim keys off) · `**` modified (`%%` read-only, `--` saved) · buffer name · line:column
and position · the buffer's language (`Org`, `Python`, `Java`, `C++`, `C`, `Markdown`, `Text`; ` Abbrev`
is added with abbrev mode on) · in code files, `✓` or the number of problems (`✗ 2`, `⚠ 1`) · `⎇ path` once
the file has been pushed to GitHub · `recording @q` or `Def` while a macro is being recorded · the pending
prefix argument · a hint. The selected window's mode line is brighter.

### Coding mode: Python, Java, C++ and C

Give a note a file name and the editor treats it as a source file. `SPC .` (or `C-x C-f`, `:e`) and
then `hello.py`, `Main.java`, `algo.cpp`, `util.h` or `sum.c` creates one. The extension picks the
language: `.py .pyw .pyi` Python · `.java` Java · `.cpp .cc .cxx .hpp .hh .h .ino` C++ · `.c` C. The
file is still a note: it is saved encrypted in your vault like every other note, it shows up under
**Scratch notes**, and you can rename it (`:rename`, `SPC f r`). Renaming changes its language.

**Starting a file.** A new code file starts from a short template with the cursor where you'll type
first: a `main()` guarded by `if __name__ == "__main__":` for Python, a class named after the file with
`public static void main` for Java (a file that isn't a valid class name gets `Main`), `#include
<iostream>` and `int main()` for C++, `#include <stdio.h>` for C, and `#pragma once` for headers.

**Colours.** Keywords, types, strings (including Python triple quotes and f-strings, Java text blocks
and C++ raw strings), numbers, comments, function names, decorators and annotations, preprocessor
lines and built-ins each get their own colour. The bracket that matches the one at the cursor is boxed.

**Indentation.** The editor works out where each line belongs from the code above it:

| Key | Does |
|---|---|
| `RET` (`C-j`), `o`, `O` | New line at the right indentation: one level in after `:` in Python or an opening `{ ( [`, back out after `return`, `pass`, `break`, `continue` or `raise` |
| `RET` between `{}` / `()` / `[]` | Opens the pair onto three lines with the cursor on the indented middle one |
| `TAB` | Indents the line where it belongs (then jumps to its first character). In Python, where more than one level is valid, pressing it again cycles through them |
| `S-TAB`, `M-<left>`, `M-h` | One level out |
| `}`, `)`, `]`, `else`, `elif`, `except`, `finally`, `case`, `default:`, `public:` | Snap to their column as you type them |
| `DEL` in leading spaces | Back one indentation step instead of one space |
| `==`, `=` + motion, `gg=G`, `C-M-\` | Reindent lines (in Python, a line keeps its indentation when that is still valid) |
| `>>` `<<` `:>` `:<` | Shift by the indentation step (4 spaces in code and text files, 2 in Org notes) |

Continuation lines inside brackets line up after the opening bracket, or one level in when the bracket
ends its line. C and C++ preprocessor lines stay at column 0, `switch` cases sit at the switch's level
with their bodies one level in, and braces on their own line (Allman style) are understood.

**Pairs.** Typing `(`, `[`, `{`, `"` or `'` adds the closing half. Typing the closing half when it's
already there steps over it, and `DEL` between an empty pair removes both. Quotes don't pair inside
comments, after a letter (so `don't` works) or inside a string. A bracket typed in front of a word
doesn't pair either.

**Comments.** `gcc` (one line), `gc` + any motion (`gcap`, `gcj`, `gcG`), visual `gc`, `M-;` (region or
line) and `C-x C-;` (line, then down; repeat it) comment or uncomment with `#` (Python) or `//` (Java,
C, C++). The comment marker goes at the lines' shared indentation.

**Problems.** As you type, the editor checks for unmatched, mismatched or unclosed brackets;
unterminated strings, block comments and triple-quoted strings; Python indentation errors (unexpected
indent, a missing indented block, a dedent to a level that doesn't exist, tabs mixed with spaces); and a
public Java class whose name doesn't match its file. Problem lines get a dot in the margin and a wavy
underline, and hovering over the line shows the message. Then:

| Key | Does |
|---|---|
| `]e` `[e`, `M-g n` `M-g p`, `:cn` `:cp`, `C-c ! n` `C-c ! p` | Next / previous problem (the message appears in the echo area) |
| `SPC c x`, `:make`, `:clist`, `C-c ! l`, `M-x flycheck-list-errors` | List them in `*Problems*`; `RET` jumps to one |

This is a checker for typing mistakes, not a compiler: it does not know about types, imports or names.

**Definitions.**

| Key | Does |
|---|---|
| `SPC c j`, `SPC s i`, `M-g i`, `:Symbols`, `M-x imenu` | Jump to a function, method, class or struct by name, with completion |
| `gd`, `M-.`, `SPC c d` | Jump to the definition of the name under the cursor (in this file); `M-,` comes back |
| `[[` `]]`, `C-M-a` `C-M-e` | Previous / next definition; start / end of the current one |
| `C-M-h` | Mark the whole definition |
| `TAB` in Vim normal state, `%` | Jump to the matching bracket |
| `SPC c f`, `:Format` | Reindent the whole file and remove trailing spaces |
| `SPC c w`, `M-x delete-trailing-whitespace` | Remove trailing spaces only |

**Running code.** The editor checks and indents code but does not run or compile it.

### Plain-text files

Any other file name with an extension (`notes.txt`, `todo.md`, `data.csv`, `config.json`, `deploy.sh`,
`query.sql`, …) is a plain-text file. It has no Org folding, headings or links: `RET` keeps the current
line's indentation, `TAB` inserts spaces and `>>` shifts by 4. Markdown (`.md`) also colours headings,
emphasis, inline code and fenced code blocks. Names without an extension stay Org notes, as before.

### Saving files to the GitHub repository

Every file is kept encrypted in your vault. To put a copy into the repository as an ordinary,
**unencrypted** file (to share code, keep a README, or run it elsewhere), use the repository and token
you set up on the **Sync** page ([section 15](#15-sync-with-github)). The token needs *Contents: read
and write* on that repository.

| Key | Does |
|---|---|
| `SPC g w`, `:Gwrite`, `C-x v v`, `M-x my/repo-push` | Commit this file to `files/NAME` in the repository |
| `:Gwrite PATH` | Commit it to another path, such as `src/main.py`; later pushes reuse that path |
| `:Gwrite!` | Overwrite the repository's copy even if it changed on GitHub |
| `SPC g o`, `:Gread PATH`, `C-x v f` | Open a repository file (it becomes a new note, encrypted in your vault). Completion lists the repository's files |
| `SPC g r`, `:Gread`, `C-x v u` | Reload this file from the repository (`:Gread!` or `C-u` first throws away unsaved changes) |
| `SPC g l`, `:Gls`, `C-x v d` | List the repository's files in `*Repo files*`; `RET` opens one |

The first push to a path asks `(y or n)`, because the copy on GitHub is plain text that anyone who can
read the repository can read. Each commit is named `Add PATH` or `Update PATH`. The editor remembers
which version of the file it last pushed or read. If someone has changed the file on GitHub since then,
the push stops and tells you: `:Gread!` takes GitHub's copy, `:Gwrite!` keeps yours. Pushing a file
that already matches GitHub makes no commit.

To protect the vault, the editor refuses absolute paths, `..`, anything under `.git` or `.github`, the
vault's own sync file and any `*.vault.json`, and binary types such as images or archives. Vault files
are left out of the file list. Reading a file works without a token when the repository is public.

### Everything you can't do in a browser, and what happens instead

| On the Emacs / Vim cards | Here |
|---|---|
| Shell commands (`M-!`, `M-\|`, `:!`, `:r !cmd`, `:{range}!cmd`) | Built-in text tools you can pipe: `sort uniq tac rev nl head tail wc grep tr cut column fmt sed seq shuf bc echo date ls cat`. `M-! help` lists them |
| Lisp (`M-:`, `C-x C-e`, `C-M-x`) | A calculator: `+ - * / % ^`, brackets, `sqrt sin cos tan log ln exp abs floor ceil round min max pi e` |
| Tags tables (`M-.`, `M-,`) | `M-.` follows an Org link or jumps to a heading that names the word; `M-,` jumps back |
| Dired (`C-x d`) | `*Notes*`: your notes, newest first; `RET` opens one |
| Frames (`C-x 5 …`) | Windows |
| Spelling (`M-$`, `ispell`) | Your browser's own spell checker (right-click a word) |
| Info (`C-h i`, here `F1 i`), customize, `global-set-key` | The `*help*` buffer; settings and bindings are fixed by design |
| Suspend (`C-z` with Vim keys off) | Saves every note and hides the editor |
| `C-s` / `C-q` terminal flow control | Not a terminal: `C-s` searches and `C-q` inserts the next key literally |
| Ctrl+W, Ctrl+N, Ctrl+T (the browser keeps them) | `M-x kill-region` (or `ESC w` to copy); the arrow keys for `C-n`; `C-x C-t` or `M-t` |
| Recover session | Nothing to recover: notes save themselves every 1.5 seconds |

### Complete key reference

This is the same text as the `*help*` buffer (`SPC h`, `F1 ?`, the **?** button), generated from
the editor's own key tables. Ask the editor about any single key with `SPC H k` / `F1 k`, find the key
for a command with `SPC H w` / `F1 w`, and search commands with `SPC H a` / `F1 a`.

#### Opening and closing

- Ctrl+` or Alt+X anywhere in FlashVault opens the editor on the last buffer
- SPC x (Vim) / C-c SPC x (Emacs) jumps to *scratch*
- :q, ZZ and C-w q close the window; the last one saves every note and closes the editor (also SPC q, C-x C-c)
- Notes are stored inside your encrypted vault and synced with it
- Browsers keep Ctrl+W, Ctrl+N and Ctrl+T: use the arrows for C-n, M-x kill-region for C-w, ESC w for M-w if Alt is taken
- ESC then a key is the same as Alt and the key in Emacs keys: ESC x is M-x, ESC C-f is C-M-f

#### Vim and Emacs keys

Vim keys are on by default, set up so you learn the Emacs keys along the way:
- Normal and visual state are Vim, with a Doom-style SPC leader
- Insert state uses Emacs keys: C-a/C-e line start/end, C-k kill to end,
  C-n/C-p/C-f/C-b move, M-f/M-b words, C-y paste, C-w kill word, C-u to the line start,
  C-r x inserts register x, C-q inserts the next key literally
- Ctrl+V pastes from the system clipboard in every state (Cmd+V on a Mac); p, P and C-y also paste
  text copied in another app (the browser may ask once). Visual block moved to C-q
- C-z flips the current buffer to pure Emacs keys and back
- C-c v (SPC t e) turns Vim keys off and on everywhere
- M-SPC is the leader from insert state, C-c SPC the leader without Vim keys
- Help: SPC h (Vim), C-c SPC h (Emacs keys) or F1 ?; describe a key with SPC H k or F1 k
- C-h deletes backward (in Emacs keys and insert state) and moves left in normal state
- Prefix arguments (Emacs keys): C-u (×4), C-u 12, M-5, M-- (negative); C-u 3 C-f moves 3, C-u 8 - types 8 dashes

#### Windows

Each window shows a buffer with its own cursor; the same note in two windows stays in step.
- Emacs: C-x 2 below, C-x 3 right, C-x 0 close, C-x 1 only this one, C-x o next, C-x ^ / C-x } / C-x { / C-x + resize and balance
- C-x 4 b, C-x 4 f, C-x 4 C-o, C-x 4 r, C-x 4 0: the same in another window; C-x 5 2 / 5 0 / 5 o: frames are windows here
- C-M-v scrolls the other window (C-M-S-v back); click a window to select it
- Ex: :sp [note], :vs [note], :new, :vnew, :close, :only, :wincmd C

| Key | Does |
|---|---|
| `C-w s` | Split: new window below, cursor goes there |
| `C-w v` | Split: new window to the right, cursor goes there |
| `C-w n` | New note in a window below |
| `C-w c` | Close this window |
| `C-w q` | Close this window; the last one closes the editor |
| `C-w o` | Close every other window |
| `C-w w` | Next window |
| `C-w W` | Previous window |
| `C-w p` | The window you were in before |
| `C-w t` | Top-left window |
| `C-w b` | Bottom-right window |
| `C-w h` | Window to the left |
| `C-w j` | Window below |
| `C-w k` | Window above |
| `C-w l` | Window to the right |
| `C-w H` | Move this window to the far left, full height |
| `C-w J` | Move this window to the bottom, full width |
| `C-w K` | Move this window to the top, full width |
| `C-w L` | Move this window to the far right, full height |
| `C-w x` | Swap buffers with the next window |
| `C-w r` | Rotate buffers through the windows |
| `C-w R` | Rotate buffers the other way |
| `C-w =` | Make every window the same size |
| `C-w +` | Taller |
| `C-w -` | Shorter |
| `C-w >` | Wider |
| `C-w <` | Narrower |
| `C-w _` | As tall as possible |
| `C-w \|` | As wide as possible |

#### Leader (SPC with Vim keys, M-SPC in insert, C-c SPC without Vim keys)

| Key | Does |
|---|---|
| `SPC ,` | Switch buffer: open buffers, notes, deck outlines |
| `SPC .` | Open or create a note |
| `SPC /` | Search forward as you type |
| `SPC :` | M-x |
| `SPC ;` | Evaluate arithmetic (C-u: insert the result) |
| `SPC <` | Switch buffer: open buffers, notes, deck outlines |
| `SPC ?` | Vim → Emacs cheat sheet |
| `SPC H a` | List commands whose name or description matches |
| `SPC H b` | Every key, in *help* |
| `SPC H f` | Say what a command does and where it is |
| `SPC H h` | Key reference (*help*) |
| `SPC H k` | Say what a key does |
| `SPC H m` | How the editor works, in *help* |
| `SPC H t` | The key reference is the tutorial: *help* |
| `SPC H w` | Say which keys run a command |
| `SPC SPC` | Open or create a note |
| `SPC TAB` | Toggle to the previous buffer |
| SPC ` | Toggle to the previous buffer |
| `SPC b B` | List buffers in another window; RET opens one |
| `SPC b N` | Create a note |
| `SPC b R` | Throw away unsaved changes (Vim :e!) |
| `SPC b S` | Save every modified note |
| `SPC b b` | Switch buffer: open buffers, notes, deck outlines |
| `SPC b d` | Close this buffer (saves it first) |
| `SPC b i` | List buffers in another window; RET opens one |
| `SPC b k` | Close this buffer (saves it first) |
| `SPC b n` | Next buffer |
| `SPC b p` | Previous buffer |
| `SPC b r` | Rename this note |
| `SPC b s` | Save the note (or apply the deck outline) |
| `SPC b x` | Open the *scratch* buffer |
| `SPC c d` | Code: jump to the definition of the name under the cursor |
| `SPC c f` | Code: reindent the whole file and drop trailing spaces |
| `SPC c j` | Jump to a definition (or Markdown heading) in this file, by name |
| `SPC c w` | Remove the spaces at the ends of lines |
| `SPC c x` | Code: list problems (brackets, strings, comments, Python indentation) |
| `SPC f D` | Delete this note from the vault |
| `SPC f R` | Rename this note |
| `SPC f f` | Open or create a note |
| `SPC f i` | Insert a whole note at point |
| `SPC f r` | Rename this note |
| `SPC f s` | Save the note (or apply the deck outline) |
| `SPC g l` | List the files in the GitHub repository; RET opens one |
| `SPC g o` | Open a file from the GitHub repository |
| `SPC g r` | Replace this file with its copy in the repository (C-u: even with unsaved changes) |
| `SPC g w` | Commit this file to the GitHub repository as plain text (asks the first time) |
| `SPC h` | Key reference (*help*) |
| `SPC i r` | Show every register |
| `SPC i s` | Expand the abbrev before point |
| `SPC i y` | Choose any older kill to paste |
| `SPC m a` | Toggle checkbox, align table, or apply outline |
| `SPC m b a` | Toggle checkbox, align table, or apply outline |
| `SPC m d t` | Insert today's date <2026-01-01 Thu> |
| `SPC m h` | New item or heading below |
| `SPC m o` | Follow the link at point |
| `SPC m s h` | Promote the subtree |
| `SPC m s j` | Move the subtree down |
| `SPC m s k` | Move the subtree up |
| `SPC m s l` | Demote the subtree |
| `SPC m t` | Cycle TODO → DONE → none |
| `SPC m x` | Toggle checkbox, align table, or apply outline |
| `SPC n f` | Open or create a note |
| `SPC n n` | Create a note |
| `SPC o -` | List your notes, newest first (instead of a directory) |
| `SPC o c` | Create a note |
| `SPC o e` | Open *shell*, a buffer for the built-in commands |
| `SPC o t` | Open *shell*, a buffer for the built-in commands |
| `SPC q` | Save notes and close the editor |
| `SPC s R` | Replace one match at a time: SPC yes, DEL no, ! all, ^ back, , replace and stay, . replace and stop, RET quit |
| `SPC s i` | Jump to a definition (or Markdown heading) in this file, by name |
| `SPC s j` | Show the jump list |
| `SPC s r` | Show the marks |
| `SPC s s` | Search forward as you type |
| `SPC t a` | Expand abbrevs as you type |
| `SPC t e` | Vim keys off / on everywhere |
| `SPC t l` | Line numbers on / off |
| `SPC t r` | Read-only on / off |
| `SPC t v` | Wrap long lines on / off |
| `SPC t w` | Wrap long lines on / off |
| `SPC w d` | Close this window |
| `SPC w m m` | Close every other window |
| `SPC w u` | Make every window the same size |
| `SPC x` | Open the *scratch* buffer |
| `SPC w …` | the C-w window keys: SPC w v, SPC w s, SPC w w… |

#### Vim normal state

##### Motion

| Key | Does |
|---|---|
| `h j k l` | Left, down, up, right (also the arrows, C-h, C-j, C-n, C-p) |
| `w W` | Next word / WORD (WORD = anything between spaces) |
| `b B` | Previous word / WORD |
| `e E` | End of word / WORD |
| `ge gE` | End of the previous word / WORD |
| `0 ^ $` | Line start, first non-blank, line end |
| `g_` | Last non-blank of the line |
| `+ - _` | First non-blank of the next / previous / current line (also C-m) |
| `\|` | Column N (3\| is column 3) |
| `gg G` | First / last line, or line N (5G) |
| `go` | Character N of the buffer |
| `( )` | Previous / next sentence |
| `{ }` | Previous / next paragraph |
| `[[ ]]` | Previous / next Org heading ([] and ][ end of section) |
| `[( ])` | Unmatched ( before / ) after; [{ ]} for braces |
| `%` | Matching bracket |
| `H M L` | Top, middle, bottom line of the window |
| `gm gM` | Middle of the line |
| `f F t T` | To / till a character on the line; ; repeats, , reverses |
| `C-d C-u` | Half a screen down / up |
| `C-f C-b` | A screen down / up |
| `C-e C-y` | Scroll the window a line without moving the cursor |

##### Search

| Key | Does |
|---|---|
| `/ ?` | Search forward / backward (smartcase, Vim regexps) |
| `n N` | Next / previous match |
| `* #` | Search for the word under the cursor (g* g# without word boundaries) |
| `gd gD` | First use of the word in this subtree / buffer |
| `K` | Find every line in your notes that mentions the word |

##### Marks and jumps

| Key | Does |
|---|---|
| `m{a-z}` | Set a mark (A-Z work across buffers) |
| `{a-z} | Jump to a mark (`` back to where you jumped from, `. last change, `^ last insert, `[ `] last change's ends, `< `> last selection) |
| `'{a-z}` | Jump to a mark's line |
| `C-o C-i` | Back / forward through the jump list |
| `g; g,` | Back / forward through the change list |
| `C-] C-t` | Follow the link at point / come back |
| `C-^` | The alternate (previous) buffer (also C-6) |

##### Operators

| Key | Does |
|---|---|
| `d c y` | Delete, change, yank, followed by a motion or text object (dw, c$, yip); doubled for lines (dd) |
| `> < =` | Indent, outdent (headings: demote, promote), reindent |
| `g~ gu gU g?` | Toggle case, lowercase, uppercase, ROT13 |
| `gq gw` | Refill to the text width (gw keeps the cursor) |
| `!` | Filter lines through a built-in command: !ip then sort |

##### Text objects

| Key | Does |
|---|---|
| `iw aw iW aW` | A word / WORD (a… includes the space) |
| `is as ip ap` | A sentence, a paragraph |
| i" i' i` i( i[ i{ i< | Inside quotes or brackets (a… includes them; ib = i(, iB = i{) |

##### Editing

| Key | Does |
|---|---|
| `i a I A` | Insert before, after, at first non-blank, at line end |
| `o O` | Open a line below / above |
| `gi gI` | Insert where you last stopped / at column 0 |
| `x X` | Delete the character under / before the cursor |
| `s S` | Change a character / the line |
| `D C Y` | Delete, change, yank to the line end |
| `r R` | Replace one character / replace mode (DEL restores) |
| `J gJ` | Join lines (gJ without a space) |
| `~` | Toggle the case of the character |
| `p P gp gP` | Paste after / before (g… leaves the cursor after the text); text copied in another app comes first |
| `C-v` | Paste from the system clipboard, like p (visual block: C-q) |
| `"{reg}` | Use a register for the next delete, yank or paste: "ayy, "Ayy appends, "ap, "_d deletes for good, "+y the clipboard |
| `u C-r U` | Undo, redo, undo every change on the line |
| `.` | Repeat the last change |
| `& g&` | Repeat the last :s on this line / every line |
| `C-a g= g-` | Add 1 to the number at or after the cursor (g- subtracts; C-x is Emacs's prefix) |
| `gcc` | Comment or uncomment the line |
| `[SPC ]SPC` | Add blank lines above / below |

##### Code

| Key | Does |
|---|---|
| `gc` | Comment or uncomment over a motion: gcap paragraph, gcj two lines, gcG to the end |
| `gd` | In code: the definition of the name under the cursor (elsewhere: its first use) |
| `]e` | Next problem (brackets, strings, Python indentation) |
| `[e` | Previous problem |
| `==` | Reindent the line (= with a motion: gg=G reindents the file) |
| `TAB` | In code: jump to the matching bracket (in Org: fold the heading) |

##### Visual

| Key | Does |
|---|---|
| `v V C-q` | Select characters, lines, a block (Ctrl+V pastes instead); gv reselects |

##### Macros

| Key | Does |
|---|---|
| `q{a-z}` | Record a macro into a register; q stops |
| `@{a-z} @@` | Run a macro (3@a three times); @@ repeats, @: repeats the last ex command |

##### Folding

| Key | Does |
|---|---|
| `TAB S-TAB` | Fold a heading / everything |
| `za zA` | Toggle a fold / recursively |
| `zc zC zo zO` | Close / open (C, O: the whole subtree) |
| `zR zM zr zm` | Open all, close all, one level more / less |
| `zj zk zv zx` | Next / previous heading, show the cursor, refold |

##### Scrolling

| Key | Does |
|---|---|
| `zt zz zb` | Cursor line to the top, centre, bottom (z RET, z., z- also go to the first non-blank) |
| `zh zl zs ze` | Scroll sideways when lines don't wrap |

##### Info

| Key | Does |
|---|---|
| `C-g g C-g` | Buffer name and position / word count |
| `ga g8` | The character's code / its UTF-8 bytes |
| `C-l` | Redraw and clear the message |

##### Buffers and windows

| Key | Does |
|---|---|
| `C-w` | Window commands (C-w s, C-w v, C-w w…) |
| `]b [b gt gT` | Next / previous buffer |
| `gf gx` | Open the note named under the cursor / follow a link |
| `ZZ ZQ` | Save and close the window (or the editor) / close without saving |
| `Q gQ` | Ex mode: run : commands until :vi |

##### Org

| Key | Does |
|---|---|
| `RET` | Tick a checkbox, follow a link, cycle TODO |
| `M-RET C-RET` | New item or heading / after the subtree |
| `M-h M-l M-H M-L` | Promote / demote heading or subtree |
| `M-k M-j` | Move the subtree up / down |
| `S-arrows` | TODO state and priority |

#### Vim visual state

##### Visual

| Key | Does |
|---|---|
| `o O` | Other end of the selection (O: other corner of a block) |
| `d x y c s` | Delete, yank, change the selection |
| `> < = !` | Indent, outdent, reindent, filter through a command |
| `~ u U g?` | Toggle case, lower, upper, ROT13 |
| `gq J gJ` | Refill, join lines |
| `r{c}` | Replace every selected character with c |
| `p` | Replace the selection with the newest kill (or text copied in another app) |
| `C-v` | Replace the selection with the system clipboard |
| `C-a` | Add 1 to the first number on each line (g- subtracts) |
| `:` | Ex command on the selected lines ('<,'>) |
| `gc` | Comment or uncomment the lines |

##### Visual block

| Key | Does |
|---|---|
| `I A` | Type on every line of the block (before / after it); ESC copies it down |
| `$` | Extend the block to every line's end |

#### Ex commands

| Key | Does |
|---|---|
| `:w :wa` | Save the note / every note (outline buffers apply to your cards) |
| `:q :wq :x ZZ` | Close the window; the last one closes the editor (saving first) |
| `:q! :qa` | Close without saving / close the editor |
| `:e NOTE :e! :new NOTE` | Open or create a note (:new, :enew, :vnew too); revert |
| `:sp [NOTE] :vs [NOTE]` | Split the window below / to the right |
| `:close :only :wincmd C` | Close the window, close the others, run C-w C |
| `:b NAME :ls :bn :bp :bd` | Buffers (:ls opens the switcher) |
| `:42 :d :3,7d :m 0 :t $ :j` | Go to line 42, delete, move, copy, join lines |
| `:> :< :y :pu :k a` | Indent, outdent, yank, put, mark lines |
| `:s/a/b/gci :%s :'<,'>s :& :&&` | Substitute (c asks each time, i ignores case); repeat |
| `:g/re/cmd :v/re/cmd` | Run d, s, m0, t$, j or normal on matching (or other) lines |
| `:normal KEYS` | Run normal-state keys on each line of the range |
| `:sort [n] [u] [i] [!]` | Sort lines (numeric, unique, ignoring case, reversed) |
| `:r NOTE :r !CMD :!CMD :{range}!CMD` | Read a note or a command's output; run a command; filter lines |
| `:ab X Y :una X :abc` | Define, remove, clear abbreviations (also C-x a g) |
| `:reg :marks :jumps :changes` | Show registers, marks, the jump list, the change list |
| `:set nu wrap ro tw=72` | Line numbers, wrapping, read-only, text width for gq (no… turns off) |
| `:echo 2*3+1` | Calculator |
| `:noh :f :sh :help :scratch` | Clear highlight, file info, *shell*, *help*, *scratch* |
| `:rename NAME :delete :emacs` | Rename or delete the note (:delete with no range; also :Delete, :rm); toggle Vim keys |
| `:make :clist :cn :cp` | Code: list problems, next / previous problem |
| `:Format :Symbols` | Code: reindent the file; jump to a definition |
| `:Gwrite [PATH] :Gwrite!` | Commit this file to the GitHub repository in plain text (! overwrites a newer copy) |
| `:Gread [PATH] :Gread! :Gls` | Open a repository file, or reload this one from it (! drops unsaved changes); list files |

- Ranges: % whole buffer, . this line, $ last, 42, 'a mark a, '<,'> the selection, /pat/ next match, ?pat? previous; +N and -N offsets
- Patterns are Vim style: \< \> word ends, \( \) groups, \{n,m}; lowercase searches ignore case

#### Emacs keys (Emacs state, and typing in insert state)

##### Motion

| Key | Does |
|---|---|
| `C-f` | Forward a character |
| `C-b` | Back a character |
| `C-n` | Down a line (browsers keep Ctrl+N: use the down arrow there) |
| `C-p` | Up a line |
| `M-f` | Forward a word |
| `M-b` | Back a word |
| `C-a` | First non-blank, then column 0 |
| `C-e` | End of the line |
| `M-a` | Back to the start of the sentence |
| `M-e` | Forward to the end of the sentence |
| `M-{` | Back a paragraph |
| `M-}` | Forward a paragraph |
| `C-M-b` | Back over a balanced expression: (…), […], "…" or a word |
| `C-M-f` | Forward over a balanced expression |
| `C-M-a` | Previous Org heading (a note's "function") |
| `C-M-e` | End of this heading's subtree |
| `M-<` | Start of the buffer |
| `M->` | End of the buffer |
| `C-v` | Paste from the system clipboard, as in other apps (a screen down: PageDown; back up: M-v) |
| `M-v` | Up a screen |
| `C-l` | Put the cursor line at the centre, then top, then bottom |
| `C-x [` | Back to the previous page break (C-q C-l inserts one) |
| `C-x ]` | Forward to the next page break |
| `C-x <` | Scroll sideways when lines don't wrap |
| `C-x >` | Scroll back sideways |

##### Killing and deleting

| Key | Does |
|---|---|
| `C-d` | Delete the next character |
| `DEL C-h` | Delete the previous character (help is on F1) |
| `M-d` | Kill to the end of the word |
| `M-DEL` | Kill back to the start of the word |
| `C-k` | Kill to the end of the line; C-u 3 C-k three lines, M-0 C-k back to the line start |
| `M-k` | Kill to the end of the sentence |
| `C-M-k` | Kill the next balanced expression (M-- C-M-k the previous one) |
| `C-w` | Kill the region, or the previous word (browsers keep Ctrl+W: M-x kill-region) |
| `M-w` | Copy the region, or the whole line |
| `M-z` | Kill through the next occurrence of a character |
| `C-y` | Paste the newest kill, or text copied in another app (C-u 2 C-y the one before) |
| `M-y` | Right after C-y: swap it for the next older kill |
| `C-/` | Undo (also C-_ and C-x u) |
| `C-?` | Redo |
| `C-x DEL` | Kill back to the start of the sentence |
| `C-x u` | Undo |

##### Marking

| Key | Does |
|---|---|
| `C-SPC` | Set the mark (also C-@); C-u C-SPC jumps back to the previous mark |
| `M-@` | Mark to the end of the word (again to extend) |
| `M-h` | Mark the paragraph |
| `C-M-@` | Mark the next balanced expression (also C-M-SPC) |
| `C-M-h` | Mark this heading's subtree |
| `C-x h` | Select everything |
| `C-x C-x` | Swap point and mark |
| `C-x C-p` | Mark the page (text between form feeds) |

##### Incremental search

| Key | Does |
|---|---|
| `C-s` | Search forward as you type; again for the next match |
| `C-r` | Search backward as you type |
| `C-M-s` | Regular-expression search forward |
| `C-M-r` | Regular-expression search backward |

##### Query replace

| Key | Does |
|---|---|
| `M-%` | Replace one match at a time: SPC yes, DEL no, ! all, ^ back, , replace and stay, . replace and stop, RET quit |
| `C-M-%` | The same with a regular expression (\1 and \& in the replacement) |

##### Transposing

| Key | Does |
|---|---|
| `C-t` | Swap the two characters around point |
| `M-t` | Swap the words around point |
| `C-M-t` | Swap the balanced expressions around point |
| `C-x C-t` | Swap this line with the one above |

##### Case change

| Key | Does |
|---|---|
| `M-u` | Uppercase the word |
| `M-l` | Lowercase the word |
| `M-c` | Capitalise the word |
| `C-x C-u` | Uppercase the region |
| `C-x C-l` | Lowercase the region |

##### Formatting

| Key | Does |
|---|---|
| `TAB` | Fold a heading, next table cell, or indent; in code, indent the line (Python: again to cycle levels) |
| `C-o` | Open a line after point |
| `C-S-o` | Open a line above, keeping the indentation |
| `C-M-o` | Move the rest of the line straight down |
| `C-M-\` | Reindent the region to match the lines around it |
| `M-^` | Join this line to the previous one |
| `M-\` | Delete the spaces around point |
| `M-SPC` | Leave exactly one space (with Vim keys on, M-SPC is the leader) |
| `M-q` | Refill the paragraph to the fill column (C-x f sets it) |
| `M-p` | Move the line up |
| `M-n` | Move the line down |
| `C-,` | Duplicate the line |
| `C-q` | Insert the next key literally: C-q TAB a tab, C-q C-l a page break |
| `C-x C-o` | Delete blank lines around point (leaves one) |
| `C-x TAB` | Shift the region's lines right by 2 (C-u -2 left, C-u 4 by 4) |
| `C-x f` | Set the fill column for M-q (the cursor's column, or C-u N) |
| `C-x .` | Use the text before point as the prefix of filled lines |

##### Abbrevs

| Key | Does |
|---|---|
| `M-/` | Complete the word from other words in your buffers; repeat for the next |
| `C-x a g` | Make an abbrev for the word before point (or the region) |
| `C-x a l` | Same as add-global-abbrev (every buffer is Org) |
| `C-x a i g` | The word before point is an abbrev: ask for its expansion |
| `C-x a i l` | Same as inverse-add-global-abbrev |
| `C-x a e` | Expand the abbrev before point |

##### Shell

| Key | Does |
|---|---|
| `M-!` | Run a built-in command (C-u M-! inserts its output) |
| `M-\|` | Pipe the region through a command (C-u M-\| replaces the region) |

##### Calculator

| Key | Does |
|---|---|
| `M-:` | Evaluate arithmetic: 2^10/3, sqrt(2), max(3,7) |
| `C-M-x` | Evaluate the current line |
| `C-x C-e` | Evaluate the arithmetic before point (C-u: insert the result) |

##### Links

| Key | Does |
|---|---|
| `M-.` | Follow the link at point, or jump to a heading that mentions the word; in code, the definition of the name |
| `M-,` | Back to where M-. started |

##### Code

| Key | Does |
|---|---|
| `M-;` | Comment or uncomment the region's lines, or this line (# in Python and Org, // in Java and C++) |

##### Multiple windows

| Key | Does |
|---|---|
| `C-M-v` | Scroll the other window down (C-M-S-v up) |
| `C-x 2` | Split the window: new one below, cursor stays |
| `C-x 3` | Split the window: new one to the right, cursor stays |
| `C-x 0` | Close this window; in the last one, save every note and close the editor |
| `C-x 1` | Close every other window |
| `C-x o` | Go to the next window (C-u N: N on) |
| `C-x ^` | Make the window taller |
| `C-x {` | Make the window narrower |
| `C-x }` | Make the window wider |
| `C-x +` | Make every window the same size |
| `C-x 4 b` | Switch buffer in another window |
| `C-x 4 f` | Open a note in another window |
| `C-x 4 C-o` | Show a buffer in another window, staying here |
| `C-x 4 r` | Open a note read-only in another window |
| `C-x 4 0` | Close this buffer and its window |
| `C-x 4 d` | List your notes in another window |
| `C-x 4 .` | Follow the link at point in another window |
| `C-x 5 2` | New frame: a window to the right here |
| `C-x 5 0` | Close this frame (window) |
| `C-x 5 o` | Next frame (window) |

##### Org

| Key | Does |
|---|---|
| `RET` | New line (runs the line in *shell*, opens the entry in a list) |
| `<backtab>` | Fold everything: overview, contents, show all |
| `M-RET` | New item or heading of the same level |
| `C-RET` | New heading after this subtree |
| `M-<left>` | Promote the heading (M-<right> demotes) |
| `M-S-<left>` | Promote the subtree (M-S-<right> demotes) |
| `M-<up>` | Move the subtree up (M-<down> down) |
| `S-<right>` | Cycle TODO / DONE (S-<left> backwards) |
| `S-<up>` | Raise priority (S-<down> lowers) |
| `C-c C-c` | Toggle checkbox, align table, or apply outline |
| `C-c C-t` | Cycle TODO → DONE → none |
| `C-c C-o` | Follow the link at point |
| `C-c .` | Insert today's date <2026-01-01 Thu> |
| `C-c T` | Insert (20261110-130512) |
| `C-c v` | Vim keys off / on everywhere |

##### Error recovery

| Key | Does |
|---|---|
| `C-g` | Cancel the pending key, prompt or region |
| `ESC` | ESC then a key is the same as Alt+key: ESC f is M-f, ESC C-f is C-M-f |

##### Leaving

| Key | Does |
|---|---|
| `C-z` | Hide the editor (with Vim keys on, C-z toggles Emacs keys in this buffer) |
| `C-x C-c` | Save notes and close the editor |

##### Prefix argument

| Key | Does |
|---|---|
| `C-u` | Prefix argument: ×4 each time, or C-u then digits; also M-0…M-9 and M-- |

##### Files

| Key | Does |
|---|---|
| `C-x C-f` | Open or create a note |
| `C-x C-s` | Save the note (or apply the deck outline) |
| `C-x s` | Save every modified note |
| `C-x i` | Insert a whole note at point |
| `C-x C-v` | Open another note instead of this one |
| `C-x C-w` | Rename this note |
| `C-x C-q` | Read-only on / off |
| `C-x d` | List your notes, newest first (instead of a directory) |

##### Buffers

| Key | Does |
|---|---|
| `C-x b` | Switch buffer: open buffers, notes, deck outlines |
| `C-x C-b` | Switch buffer: open buffers, notes, deck outlines |
| `C-x k` | Close this buffer (saves it first) |
| `C-x <left>` | Previous buffer |
| `C-x <right>` | Next buffer |
| `C-c b` | Toggle to the previous buffer |

##### Rectangles

| Key | Does |
|---|---|
| `C-x r r` | Copy the rectangle to a register |
| `C-x r k` | Kill the rectangle between mark and point |
| `C-x r y` | Insert the last killed rectangle at point |
| `C-x r o` | Shift the rectangle right, leaving blanks |
| `C-x r c` | Blank out the rectangle |
| `C-x r t` | Replace each line of the rectangle with a string |
| `C-x r d` | Delete the rectangle without saving it |
| `C-x r M-w` | Copy the rectangle |
| `C-x r N` | Number the lines of the rectangle |

##### Registers

| Key | Does |
|---|---|
| `C-x r s` | Copy the region to a register (C-u also deletes it) |
| `C-x r i` | Insert a register's text |
| `C-x r SPC` | Save the cursor position in a register |
| `C-x r j` | Jump to a position saved in a register |

##### Keyboard macros

| Key | Does |
|---|---|
| `C-x (` | Start recording keys (C-u: append to the last macro) |
| `C-x )` | Stop recording |
| `C-x e` | Run the last macro (C-u N: N times); e runs it again |
| `<f3>` | Start recording keys |
| `<f4>` | Stop recording, or run the last macro |

##### Minibuffer

| Key | Does |
|---|---|
| `C-x ESC ESC` | Repeat the last M-x command |
| `M-x` | M-x |

##### Help

| Key | Does |
|---|---|
| `<f1> k` | Say what a key does |
| `<f1> f` | Say what a command does and where it is |
| `<f1> a` | List commands whose name or description matches |
| `<f1> w` | Say which keys run a command |
| `<f1> b` | Every key, in *help* |
| `<f1> m` | How the editor works, in *help* |
| `<f1> t` | The key reference is the tutorial: *help* |
| `<f1> ?` | Key reference (*help*) |

##### Extended commands (M-x NAME)

| Key | Does |
|---|---|
| `revert-buffer` | Throw away unsaved changes (Vim :e!) |
| `recover-session` | Notes save themselves every 1.5 s, so there is nothing to recover |
| `abbrev-mode` | Expand abbrevs as you type (on once you define one) |
| `list-abbrevs` | Show the abbrev table |
| `kill-all-abbrevs` | Forget every abbrev |
| `name-last-kbd-macro` | Name the last keyboard macro; then M-x NAME runs it |
| `insert-kbd-macro` | Insert a macro's definition as text |
| `eval-region` | Evaluate each line of the region as arithmetic |
| `shell` | Open *shell*, a buffer for the built-in commands |
| `yank-from-kill-ring` | Choose any older kill to paste |
| `view-registers` | Show every register |
| `evil-show-marks` | Show the marks |
| `evil-show-jumps` | Show the jump list |
| `delete-rectangle` | Delete a rectangle without saving it |
| `rectangle-number-lines` | Number the lines of a rectangle |

##### In the minibuffer

- TAB completes the highlighted candidate; C-n / C-p choose; space-separated words match in any order
- M-p / M-n walk the history (also the arrows at : and / prompts); RET accepts; C-g quits
- In I-search: C-s / C-r next and previous match, DEL undoes a character, C-w adds the next word, C-y the kill,
  C-g goes back to the last match (twice: back where you started), RET or any other key stops there
- Query replace: SPC or y replace, DEL or n skip, , replace and stay, ! all the rest, ^ back, . replace and quit, RET or q quit, ? help

#### Regular expressions (search, query-replace-regexp, :s)

- . any character; ^ and $ line start and end; \b a word boundary
- * + ? repeat 0 or more, 1 or more, 0 or 1; {2,4} a range of repeats
- [a-z] and [^0-9] character classes; \s \S whitespace or not; \w \W word characters or not
- ( ) or \( \) groups, \1 in the replacement (or \& for the whole match); a\|b or a|b alternatives

#### Org mode

- TAB on a heading: folded → children → subtree; S-TAB: overview → contents → all
- zc zo za zA zC zO zR zM zr zm fold in Vim normal state ([[ ]] zj zk move between headings)
- M-RET new item or heading, C-RET new heading after the subtree
- M-h / M-l (M-<left> / M-<right>) promote / demote; M-H / M-L the subtree
- M-k / M-j (M-<up> / M-<down>) move the subtree
- C-c C-t or S-<right> cycle TODO → DONE; S-<up>/<down> priority [#A]
- C-c C-c toggles a checkbox and updates [1/3] and [33%] cookies; aligns a table
- RET in normal state: toggle checkbox, follow link, or cycle TODO
- Tables: start a line with | and press TAB to align and jump to the next cell
- Links: [[Other note]] opens that note; [[https://example.com][text]] opens the page (C-c C-o, gx, M-. or C-])
- C-c . inserts today's date as <2026-01-01 Thu>
- Markup: *bold* /italic/ =verbatim= ~code~ +strike+ _underline_

#### Coding mode (Python, Java, C, C++) and plain-text files

A note whose name ends in a file extension is a file: SPC . hello.py (C-x C-f, :e) makes one.
- .py Python; .java Java; .cpp .cc .h .hpp C++; .c C: colours, smart indentation, checks
- .txt .md .json .csv .sh and other text files: plain text (Markdown gets headings and code colours)
- A new code file starts from a template (a main function, or the class named after a .java file)
- RET indents the new line; between brackets it opens a block. o and O indent too
- TAB indents the line where it belongs; in Python press it again to cycle the valid levels
- S-TAB (M-h, M-<left>) one level out; >> << shift by the language's indent (4 spaces)
- Brackets and quotes come in pairs; typing the closing one steps over it; DEL deletes an empty pair
- In leading spaces DEL goes back one indentation step; } else: case: snap to the right column
- == or = with a motion reindents (gg=G the file); SPC c f or :Format also drops trailing spaces
- gcc, gc{motion}, visual gc, M-;, C-x C-; comment and uncomment (# or //)
- The bracket matching the one at the cursor is highlighted; % (TAB in Vim normal state) jumps to it
- [[ ]] (C-M-a C-M-e) previous and next definition; C-M-h marks one; SPC c j, SPC s i, M-g i jump by name
- gd, M-., SPC c d: the definition of the name under the cursor in this file
- Problems: unbalanced brackets, unterminated strings and comments, Python indentation errors,
  a public Java class in the wrong file. The mode line counts them; ]e [e, M-g n M-g p step through,
  SPC c x, :make, C-c ! l list them (RET jumps)
- The editor checks and indents but does not run or compile code

#### Repository files (plain text on GitHub)

Files are notes, so they are saved encrypted in your vault. To share one as an ordinary file:
- SPC g w, :Gwrite [path], C-x v v commit this file to the repository GitHub sync uses,
  as files/NAME unless you give a path; the first push to a path asks, as GitHub's copy is NOT encrypted
- Pushing again updates it; if it changed on GitHub since, you're told: :Gwrite! overwrites
- SPC g o, :Gread PATH, C-x v f open a repository file (as a new note); SPC g r, :Gread, C-x v u reload this one
- SPC g l, :Gls, C-x v d list the repository's files; RET opens one
- Needs the repository and a token with Contents: write on the Sync page; vault files and .github are off limits

#### Deck outlines

Switch to a buffer named *outline: Deck* to edit that deck as Org text
(the same format as the Outline page). C-x C-s, :w or C-c C-c applies it to your cards.

#### What a browser editor can't do, and what happens instead

| Key | Does |
|---|---|
| `Shell commands (M-!, :!)` | Built-in text tools: sort, uniq, grep, tr, cut, wc, sed s///, seq, bc, date… (M-! help lists them) |
| `Lisp (M-:, C-x C-e)` | A calculator: + - * / % ^, sqrt, sin, log, min, max… |
| `Tags tables (M-.)` | Follows Org links, or jumps to a heading that names the word |
| `Dired (C-x d)` | *Notes*, your notes newest first; RET opens one |
| `Frames (C-x 5)` | Windows |
| `Spelling (M-$)` | Your browser's own spell checker (right-click a word) |
| `Info, customize, rebinding` | This buffer; settings and bindings are fixed by design |
| `Suspend (C-z)` | Hides the editor (with Vim keys on, C-z is evil's Emacs-state toggle) |
| `Ctrl+W, Ctrl+N, Ctrl+T` | Browsers keep these: M-x kill-region, the arrows, M-t or C-x C-t |
| `C-s / C-q flow control` | Not a terminal: C-s searches, C-q inserts the next key literally |
| `Recover session` | Nothing to recover: notes save themselves every 1.5 s |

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
| **Ctrl+/** or **g ?** | Shortcut sheet: every key on one screen (also on the Help page) |
| **Esc** | Close a dialog; leave a text box; leave focus mode |

### Mouse-free navigation

Every page, dialog and button can be reached from the keyboard. None of these keys fire while you
type in a field (press **Esc** to leave it first) or while the scratch editor is open.

**Link hints.** Press **f** and every button, link, field and clickable row on screen gets a small
yellow label of one or two letters. Type a label to click that thing (a text box or menu gets the
cursor instead). **Backspace** takes back a letter, **Esc** cancels. With a dialog open, only the
dialog is labelled. In study, **f** flags the card, so use **F** (it works on every page). Hints
also work on the unlock screen.

**Go to a page** with **g** then a letter, Gmail style:

| Keys | Page | Keys | Page |
|---|---|---|---|
| `g d` | Dashboard | `g i` | Import / Export |
| `g s` | Study | `g y` | Sync |
| `g b` | Browse | `g ,` | Settings |
| `g o` | Outline | `g a` | Audit log |
| `g m` | Mind map | `g h` | Help |
| `g t` | Statistics | `g n` | Scratch notes |

**[** and **]** step to the previous or next page in menu order. **g g** and **G** go to the top and
bottom of the page (in a list, the first and last row).

**Lists.** On the dashboard deck table and the browse table, **j** / **k** (or **↓** / **↑** once a
row is picked) move a highlighted row. **Enter** or **o** opens it: on the dashboard it studies the
deck (or browses it when nothing is due), in browse it edits the card. **O** browses the deck's
cards from the dashboard, **x** ticks a browse row for bulk actions, and **<** / **>** turn the browse
pages.

**Dialogs** take focus when they open: **Tab** and **Shift+Tab** cycle inside them, **Esc** closes
them, and focus goes back to where you were.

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
| `flashcards upgrade <vault>` | Re-encrypt an older (format v1) vault with post-quantum ML-KEM-768 |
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

- **Encryption:** AES-256-GCM. Every save gets its own key, made by combining (HKDF-SHA256) two secrets:
  - your **passphrase key**, from PBKDF2-HMAC-SHA256 with 600,000 iterations, and
  - a fresh shared secret from **ML-KEM-768**, the post-quantum key exchange NIST standardised in
    FIPS 203 (August 2024). Each vault has its own ML-KEM key pair; its private half is sealed under
    your passphrase key and travels inside the vault file, so every device and the CLI can open it.

  Everything is inside the ciphertext: cards, deck names, notes, review history, settings, even the
  vault's name.
- **What the post-quantum layer does and doesn't do:** AES-256 and PBKDF2 were already considered safe
  against quantum computers (the best known quantum attack, Grover's algorithm, only halves AES-256 to
  an effective 128 bits). ML-KEM-768 adds a standardised post-quantum key exchange on top, so the
  content key falls only if both the passphrase layer and ML-KEM are broken. Your passphrase is still
  the one secret that protects everything: a weak passphrase remains the weakest link.
- **Older vaults:** files written before version 2.2 (format v1, passphrase only) still open, and are
  re-encrypted with ML-KEM-768 the next time they save. On the command line, `flashcards upgrade FILE`
  does it at once and `flashcards info FILE` shows which format a file uses.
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
undo · ``Ctrl+` `` / `Alt+X` scratch editor · `Ctrl+/` shortcut sheet · `Esc` close / leave a text box /
leave focus mode

**Navigate:** `f` (or `F`) link hints · `g d/s/b/o/m/t/i/y/,/a/h/n` go to a page · `[` `]` previous /
next page · `g g` / `G` top / bottom · lists: `j` `k` move, `Enter`/`o` open, `O` browse deck, `x` tick,
`<` `>` pages

**Studying:** `Space`/`Enter` reveal, then Good (or the suggestion) · `1 2 3 4` Again Hard Good Easy ·
`e` edit · `f` flag · `t` speak · `b` bury · `s` suspend · `u`/`z` undo · `Esc` leave

**Card editor:** `Ctrl+Enter` save · paste / drop images

**Outline:** `Tab`/`Shift+Tab` demote / promote · `Alt+Enter` new heading · `Ctrl+S`/`Ctrl+Enter` apply

**Mind map:** `h j k l` / arrows move between nodes · `Space` fold · `Enter` study / edit · `e` edit · drag pan · wheel zoom · `+ − 0` zoom / fit · `Esc` deselect

**Palette:** `↑ ↓` move · `Enter` run · `Esc` close

**Scratch editor:** see [section 12](#12-scratch-editor); `SPC h` (or `F1 ?`) inside the editor shows them all. `Ctrl+V` pastes from other apps in every state; `C-q` starts a visual block.

**Coding mode (files named `x.py`, `X.java`, `x.cpp`, `x.c`):** `RET`/`TAB` smart indent · `gcc` / `M-;`
comment · `]e` `[e` problems · `SPC c x` list problems · `gd` / `M-.` definition · `SPC c j` jump to a
symbol · `SPC c f` format · `%` matching bracket

**Repository files:** `SPC g w` / `:Gwrite` push (plain text) · `SPC g o` / `:Gread PATH` open ·
`SPC g r` reload · `SPC g l` / `:Gls` list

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
