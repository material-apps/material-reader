# Material Reader — Plan
> Plan of record for Material Reader (`com.materialapps.reader`). This document records the product vision, feature
> designs, data and engine strategy, phased roadmap, constraints, and decisions. It supersedes the earlier v1 plan
> (scroll-first, slices S2–S8) where the two conflict. Nothing here claims an unbuilt feature is done. Items are marked
> **Current** (shipped), **Planned** (designed, not yet built), or **Proposed** (awaiting a user decision, see §7).

| Item | Value |
| --- | --- |
| App | Material Reader |
| Package | `com.materialapps.reader` |
| Current state | Working reader app (scroll mode, EPUB/TXT, annotations foundation, system TTS, in-app audio player, backup, OpenLibrary Book Info). Homescreen v2 / paged reader / audiobook library v2 are planned (§5), not shipped |
| Language / UI | Kotlin + Jetpack Compose, `androidx.compose.material3` (`MaterialExpressiveTheme`) |
| Design seed | `#FFC107` (default), Roboto Flex for UI. A serif face for book text is **proposed** (§7), not yet bundled |
| minSdk / targetSdk | 26 / 37 |
| Size target | < 10 MB release APK. Pre-polish dry-run measured 2,064,807 bytes (~2.06 MB); polished build reported ~2.3 MB — re-verify at the next release dry-run (§5 Phase 0) |
| Locales | 15 locales, no hardcoded strings (English ships with each phase; other locales batch after features stabilize, §5) |
| Form factor | Phone-first. Tablets/foldables not optimized (see §6) |
| License | GPL-3.0 unless stated otherwise in the app repository |
| Build | GitHub Actions cloud builds only (`assembleRelease`). No local builds, no local Gradle wrapper assumed |
| Signing | GitHub Secrets in CI (names only here, never values): `ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD`. Keys stay local-only under `keys/<app>/`, never committed |

---

## 1. Vision, target user, core loop
### Vision
Material Reader is a small, fast, private, offline book reader for books the user already owns or is free to use. It imports local
files the user picks themselves, shows a simple library, and lets the user continue reading or listening exactly where they left off
— with comfortable typography, themes, highlights, notes, text-to-speech, and (later) a fuller audiobook player. No account, no ads,
no tracking, no sync, no built-in store, no bundled pirate sources.

### Target user
- Reads on a phone, often in short sessions and in places without connectivity.
- Has book files on the device (downloaded, transferred, or created by the user) and wants one calm place to open them.
- Wants large, readable text controls, per-book comfort settings, and a reliable "continue where I stopped" flow.
- Values privacy: files and notes stay on the device unless the user exports them.

### Core loop
```text
Import -> Library -> Continue -> Read / Listen -> Resume
```

1. **Import** — pick book or audio files with the system file picker (SAF). Today the app copies EPUB/TXT books into its own
private storage and streams a single audio file from the picker `Uri` only (audio folders/library are **Planned, Phase 6**).
No storage or all-files permission is needed. 2. **Library** — books appear today; audiobooks join the same library in Phase 6,
with covers, title, author, progress, and (later) shelves, filters, and sort. 3. **Continue** — a hero card offers the most recent
item and position in one tap. 4. **Read / listen** — open the item, page or scroll, adjust comfort settings, bookmark, highlight,
take notes, search, or listen (TTS or audiobook files). 5. **Resume** — position, bookmarks, highlights, and per-book settings are
saved automatically. Reopening lands at the same place.

### Product principles (collection-wide, not renegotiated here)
- [x] Offline-first: every core feature works without a network connection.
- [ ] Zero/low permissions by default. The one implemented exception is a manual, consent-based `INTERNET` lookup for Book Info
  (§2.6, §6). Any further exception is logged in §6 and needs an explicit decision first.
- [ ] No ads, analytics, trackers, cloud sync, or background services by default.
- [ ] Local storage + user-controlled export/import only.
- [ ] Local user-imported files only (SAF picker). No built-in stores. Future catalogue access, if any, is user-added URLs only
  (§2.6). No DRM stripping. Public-domain, own, and DRM-free books are the safe content model.
- [ ] Small and fast: < 10 MB release APK target, cold start under 500 ms on mid-range devices, 60 Hz minimum, standard Material
  components and vector icons.
- [ ] Avoid new dependencies unless necessary and justified (see §4).

### Inspiration verdicts (ideas only — no code copied)
| Source | Taken | Not taken |
| --- | --- | --- |
| Episteme | Material 3 Expressive shell ideas (AGPL — ideas only, no code) | Code, licensing surface |
| Book's Story | SAF library approach, theme ideas (GPL — ideas) | Code |
| Lithium | EPUB-only discipline for v1 scope | — |
| Readest | Annotations data model ideas | Sync/cloud features |
| KOReader | Per-book typography settings, dwell-time stats ideas | Lua/plugin ecosystem, weight |
| Mihon | Categories/search/backup *concepts* (as shelves, §2.1) | Tracker/source ecosystem |

Aperire was studied and rejected as a base: ~14.7 MB, extra permissions, minSdk 31 (all conflict with collection rules).

---

## 2. Feature design
This section replaces the old v1 §2. Designs are research-backed targets for §5 phases. **Current** notes say what already ships;
everything else is planned.

### 2.1 Homescreen / Library
**Current:** library with Continue card, recent/all books in a `LazyColumn` list only (no grid view today; grid is
**Planned, Phase 1**), title/author search, sort basics, SAF import, empty state, covers derived from EPUB files with a
generated placeholder otherwise.

**Planned (Phase 1, §5):**

- [ ] **Top search pill, persistent** — a search pill pinned at the top of the homescreen, always visible. Live local filtering by
  title and author as the user types. Tapping it focuses search; clearing restores the library.
- [ ] **Continue hero** — one big card for the most recent book: large cover, title, %, current chapter, and time left (from stats,
  §2.7). One tap resumes at the saved anchor.
- [ ] **Recent rail** — a horizontal scrolling rail of recently opened/imported books below the hero, newest first, with small
  covers and progress.
- [ ] **Collections chips row** — chips across the top of the book area: All, Continue, Favorites, To Read, Audiobooks, plus custom
  shelves. A book may belong to **several collections at once** (multi-home membership, proposed default §7). Smart shelves
  (Favorites, To Read, Continue, Audiobooks) are computed, not stored per book.
- [ ] **Cover grid <-> list toggle** — grid defaults to 3 columns; a toggle switches to a list (cover thumb, title, author, progress
  bar, format badge). Choice and cover size/density persist across launches.
- [ ] **Filter chips** — by status (reading / finished / not started) and by format (EPUB, TXT, audio, later PDF/FB2…). Filters
  combine with the active collection chip.
- [ ] **Sort menu** — Title, Author, Date read (last opened), Added, Progress, Time-left. Choice persists.
- [ ] **FAB import** — a prominent import button (FAB) opening import choices: files, a folder (mainly audiobooks, §2.5), and "share
  landing" (books shared into the app from other apps). Import shows scan progress, de-duplication by file hash (same file again →
  offer/use the existing entry, do not silently duplicate), and a failures list naming files that could not be imported and why. SAF
  only — no all-files permission.
- [ ] **Item actions** — tap a cover/title opens the book. An info icon opens Book Info (§2.6). An overflow menu offers: edit
  metadata/cover, add to a shelf, share/export the file, remove from library (deletes the app's private copy plus its
  metadata/annotations, after confirmation).
- [ ] **Multi-select** — long-press enters selection mode with a bulk-action bar: add to shelf, mark finished, delete, export.
  Selection clears on back.
- [ ] **Empty state** — friendly message + Import call-to-action button, shown only when the library is empty. Existing empty state
  is kept and refined.

**Shelves data model (planned, §3):** a `shelves` table plus a `book_shelves` join table (`bookId`, `shelfId`) so one book can sit
on many shelves. Built-in collections (Favorites, To Read, Audiobooks…) can be flag-based smart shelves computed at query time
instead of join rows.

Notes:

- Covers come from the book file when available (EPUB cover, audio artwork); otherwise a generated placeholder from title/author
  initials in the seed color.
- Large-screen layouts are **not** optimized yet (phone-first, §6). The grid must not break on larger screens, but no tablet design
  is promised.

### 2.2 Reader
**Current:** scroll reader (TXT + EPUB text model), themes (Light, Dark, Sepia, OLED, dynamic color), font size / line height /
margins / alignment, brightness override for the session, TOC/chapter jump, bookmark button, paragraph highlights, notes, global
reader settings.

**Planned (Phases 2–5, §5):**

- [ ] **Paged mode default for EPUB/PDF/CBZ, scroll as alternate.** Proposed rule (§7): paged default for EPUB, PDF, and CBZ; scroll
  default for TXT. Mode is remembered per book, with a global default for new books. Both modes stay available either way.
- [ ] **Page turns** — slide or fade transitions only. No curl/page-curl in v1 of paged mode (cost and jank risk for no reading
  gain).
- [ ] **Tap zones** — tap left/right edges (or the edge strips) to turn pages; tap center toggles the chrome (bars auto-hide while
  reading); tap the top-right corner toggles a bookmark at the current position.
- [ ] **Volume-key paging** — optional setting (off by default) to turn pages with the volume buttons while reading. No permission
  needed.
- [ ] **Progress scrubber** — a bottom scrubber with chapter ticks, overall %, chapter title, and time-left (from stats, §2.7).
  Dragging previews the target chapter; releasing jumps there and saves the anchor.
- [ ] **TOC sheet** — a bottom sheet (not a dialog) listing chapters hierarchically (parts/sections where the book provides them),
  current chapter highlighted, tap jumps. A **"Go back" pill** appears after a jump so the reader can return to where they were.
- [ ] **Display sheet** — reader comfort controls in one sheet with sections: *Font* (family, size), *Typography* (line height,
  letter spacing), *Layout* (margins, alignment, max width), *Theme* (Light/Dark/Sepia/ OLED/dynamic), *Behavior* (mode
  paged/scroll, tap zones, volume keys, keep-screen-on, orientation). A bundled serif default for book text is **proposed** (§7);
  Roboto Flex remains the UI font. Custom font import is a later phase, only if the size budget allows.
- [ ] **Per-book settings** — every display-sheet choice can be overridden per book. Precedence: **book override > global default >
  app default.** New books inherit the global default. Reset-to-default per book exists.
- [ ] **Footnote popups** — tapping a footnote reference shows the footnote text in a popup/sheet without leaving the page; a link
  jumps to the footnote location in paged mode (Phase 5 richness, §4).
- [ ] **Inline images** — images render in flow with the text (not alt-text placeholders); tap to zoom fullscreen, pinch/pan, tap to
  dismiss.
- [ ] **Selection toolbar** — selecting text offers: copy, highlight (color choices), add note, define/look up (link out to a
  dictionary/search — only from an explicit tap), share selection, read selection aloud (TTS). Arbitrary-range highlights replace
  today's paragraph-only highlights (§2.3).
- [ ] **In-book search** — search the open book; options for case-sensitive and whole-word matching are planned; regex search is
  deferred (complexity and accidental-hang risk). Results are grouped by chapter with snippets; tap jumps to the match and briefly
  highlights it. The "Go back" pill applies here too.
- [ ] **Keep screen on while reading** — optional setting (on while the reader is open), so pages do not time out mid-read.
- [ ] **Orientation lock** — a later setting to lock portrait/landscape per session or per book. Not in the first paged slice.
- [ ] Chapter-end behavior: seamless continuation to the next chapter (scroll) or a clean turn to the next chapter's first page
  (paged); a clear end-of-book "Finished" state with restart / back-to-library actions.
- [ ] Resume: reopening restores anchor (chapter + offset; in paged mode the char offset, not a page number — §4), mode, and
  per-book settings.

Explicitly out of the reader: WebView rendering, store/catalogue links inside pages, translation/dictionary panels built in, and any
automatic network lookup. Script content in books is disabled (§4).

### 2.3 Annotations / Study
**Current:** bookmarks (anchor save/jump), paragraph highlights with colors, notes on both, stored in **separate**
`bookmarks` and `highlights` tables in database v2 (the merged annotations view is UI-level only, in the cross-book Notes
hub — not one merged table), and Markdown/text export of annotations via SAF.

**Planned (Phase 3, §5):**

- [ ] **Bookmarks** — by button and by gesture (top-right corner tap, §2.2); optional note text; list/jump/delete from the reader
  and the hub.
- [ ] **Highlights on any selection** — user-selected ranges (not only whole paragraphs), multiple colors, optional note. Edit note,
  recolor, move, or delete a highlight by tapping it or long-pressing it.
- [ ] **Notes hub filters** — filter the cross-book list by book, by color, and by type (bookmark / highlight / note). Tap an entry
  to open the book at its anchor with the range briefly highlighted. This hub is the "Study" surface together with export.
- [ ] **Export** — user-initiated export via SAF to **Markdown, JSON, and CSV** (grouped by book/chapter; JSON/CSV are the
  machine-readable forms). Nothing leaves the device automatically.
- [ ] **Quote sharing** — share a selected passage (highlight + book title + author) through the system share sheet or to a
  user-chosen file.
- [ ] **No spaced repetition** — deliberately out. Research found no sensible fit for a general book reader of this size/privacy
  scope; flashcards/SRS would need its own design and is not planned.

### 2.4 Text-to-speech (TTS)
**Current:** system `TextToSpeech`, offline voices only, sentence-chunked queue continuing across chapters, sentence highlight while
speaking, rate and pitch settings, prev/next sentence and chapter skip, saved position follows playback, graceful message when no
engine/voice exists. No bundled voices (a single bundled voice is ~20 MB and breaks the budget), no network TTS.

**Planned (Phase 7, §5):**

- [ ] **Voice picker** — a picker grouped by the book's language, showing the device's installed voices with **offline badges** (and
  network voices excluded or clearly marked non-offline, never silently used). Choice is remembered **per language**, so an English
  book and a Japanese book can use different saved voices.
- [ ] **Speed and pitch** — sliders in the reader/TTS controls and in Settings, applied live where the engine allows.
- [ ] **Highlight sync** — sentence highlight now; **word-level timing where the engine provides it** (`onRangeStart`-style
  callbacks), degrading to sentence highlight otherwise. Must tolerate late/missing callbacks (§6).
- [ ] **Follow / auto-scroll toggle** — while speaking, the reader page/scroll follows the spoken sentence; toggleable, off means
  the page stays put.
- [ ] **Sleep timer** — stop TTS after N minutes or at chapter end, with a gentle fade where the engine allows.
- [ ] **Background service = the audio decision** — playing TTS/audio with the screen off needs the same foreground-service decision
  as audiobooks (§2.5, §6, §7). No background service ships before that decision.
- [ ] **Pronunciation replacements** — a later phase: user word→pronunciation pairs applied before synthesis. Not in the picker
  slice.
- [ ] **Record-to-audio excluded in v1** — rendering TTS to an audio file is out (engine-dependent, large, and rarely reliable
  across devices).

### 2.5 Audiobooks
**Current:** in-memory single-file playback streamed from a SAF-picker `Uri` each time (play/pause, seek slider, speed
only; state held in `remember` only — no ±30 s controls, no persisted/remembered position, no library, and no copy into
internal storage), foreground only, no background service. ±30 s controls and remembered positions are **Planned
(Phase 6, §5)**.

**Planned (Phase 6, §5): a folder = a book.**

- [ ] **Folder-as-book model** — the user picks a folder; the folder is one audiobook. Multi-file books become chapters in
  filename/natural order ("2.mp3" before "10.mp3"); single-file books (one long M4B/MP3) work too. Chapter titles from ID3 tags
  where present, else cleaned file names.
- [ ] **Embedded chapters, cheaply** — if `MediaMetadataRetriever` exposes M4B/MP3 chapter metadata easily, use it as chapter marks;
  never a heavy parser dependency for this.
- [ ] **Unified library** — audio entries live in the main grid/list with a headphone badge and their own progress; a dedicated
  **Audiobooks** tab/nav destination shows the same items filtered. Mini-progress on cards; one Continue target whether the last
  item was a book or audio.
- [ ] **Mini-player** — a persistent mini-player above the bottom navbar once anything has played: cover/title, play-pause, ±30 s,
  tap to open the full player. It survives navigation between tabs.
- [ ] **Position memory per book** — resume at the exact chapter + offset, per audiobook (including multi-file position), saved on
  pause/exit/skip.
- [ ] **Sleep timer** — stop after N minutes (with fade-out where the player allows) or at the end of the current chapter.
- [ ] **Named bookmarks** — user-named positions (e.g. "start of chapter 9", "the good part") listed in the player; tap jumps.
- [ ] **Speed 0.5×–3×** — plus skip-silence and volume boost **only if** the framework player/any already-present API allows them
  cheaply; otherwise they stay out rather than adding a heavy audio stack.
- [ ] **Lock-screen / media-button controls** — via a background playback service. **Decision-gated** (§6, §7): no service and no
  `FOREGROUND_SERVICE_MEDIA_PLAYBACK` permission before the user decides.
- [ ] **Listening stats** — play sessions feed the same local stats as reading (§2.7): per-book and total listening time, time-left
  from position/rate.

**Data model (planned, §3, SQLite):**

- [ ] `audio_books` — `id`, `title`, `author`, `coverPath`, `folderPath`/root file, `addedAt`, `lastPlayedAt`, `lastFileIndex`,
  `lastPositionMs`, `durationMs` (total), `chapterCount`, `finishedAt` (nullable).
- [ ] `audio_files` — `id`, `audioBookId` (FK), `filePath`, `index` (natural order), `title` (tag or file name), `durationMs`,
  `sizeBytes`.
- [ ] `audio_bookmarks` — `id`, `audioBookId` (FK), `fileIndex`, `positionMs`, `name`, `createdAt`.
- [ ] `play_sessions` — `id`, `itemId` (book or audiobook), `kind` (read/listen), `startedAt`, `endedAt`,
  `secondsListened`/`secondsRead`, `fromPosition`, `toPosition` (see §2.7/§3 for the shared session model).

No streaming, no store: local files only, same content rules as books (§1).

### 2.6 Book Info / Discovery
**Current (implemented, keep as-is): OpenLibrary manual lookup.** This is the one implemented `INTERNET` exception (§6): the user
taps "Book Info" and explicitly asks; nothing is fetched automatically.

- [x] Manual lookup only, with a one-time consent explanation before the first network call. Offline books keep working with no
  network at all.
- [x] Lookup by ISBN (from the book file where present) or by title + author.
- [x] Candidate list shown to the user; the user confirms the match before anything is saved. No silent auto-matching.
- [x] Results cached locally (database v2 `book_info_cache`, §3) including a downloaded cover into the cover cache; cached info
  works offline after.
- [x] Ratings shown as an aggregate from the lookup source, with link-outs (open the source page in the browser) — the app itself
  stays store-free.

**Planned / future discovery (no bundled catalogues):**

- [ ] **OPDS (future, decision-gated)** — user-added OPDS server URLs only: the user types/pastes a feed URL they trust; the app
  browses/downloads from it. This needs its own explicit `INTERNET`-for-downloads decision, **separate** from the Book Info
  exception (§6, §7).
- [ ] **Project Gutenberg preconfigured feed — candidate only.** A single preconfigured public-domain source is attractive, but it
  is **pending** the same explicit downloads decision; it is not bundled by default.
- [ ] **Standard Ebooks** — only as a user-added source (the user adds their own patron login/URL); no preconfigured account, no
  scraping.
- [ ] **Internet Archive lending excluded** — lending is DRM-controlled (LCP); out of scope entirely. No DRM stripping anywhere.
- [ ] **No bundled pirate sources, no catalogue scraping.** Anything in this section ships only with a logged permission/privacy
  decision (§6).

### 2.7 Stats / Accessibility / Backup
**Planned (Phase 4 foundation, §5): stats from local sessions.**

- [ ] **Session events, dwell-filtered** — record local reading/listening sessions (page turns, positions, timestamps). Pages/time
  count only when actually dwelled on, using a KOReader-style window (roughly 5–90 s per page turn counts as reading; instant flips
  and long-idle gaps do not).
- [ ] **Derived numbers** — time-remaining estimates (Continue hero, scrubber), per-book reading/listening time, and total time
  across the library. Settings show a quiet totals screen; nothing is uploaded, ever.
- [ ] **Calendar/streaks — optional, undecided (§7).** Proposed default: quiet totals only, no streaks/goals/shame mechanics. If
  built later, still local-only.

**Accessibility (planned alongside Phases 1–2):**

- [ ] **TalkBack custom actions** in the reader: next page, previous page, toggle bookmark, open contents — as custom actions on the
  reader surface, plus correct labels on all icon buttons.
- [ ] **Letter spacing** control in the display sheet (§2.2 Typography).
- [ ] **OpenDyslexic (OFL)** — an optional bundled font is a **decision** (§7), applied later if size budget allows; never fetched
  over the network.
- [ ] **System font scale respected** — UI scales with the device setting; book text size combines sensibly with it instead of
  fighting it.
- [ ] **RTL** — layouts mirror correctly in RTL locales (smoke-tested, QA §7).

**Backup (current v1 retained):**

- [x] One user-chosen local backup zip via SAF in shipped BookBackup v1 format: a single `backup.json` embedding
  settings + books + bookmarks + highlights JSON, plus `books/` and `covers/` entries whenever those files exist (no
  `reader.db` entry, no separate manifest/settings files), restore with confirmation and graceful failure on a bad archive
  (§3.5).
- [ ] Annotation exports gain JSON/CSV forms later (§2.3); the zip stays the full-backup format.
- [ ] **KOReader-hash progress interop — optional study only.** Whether the app can cheaply recognize KOReader's file-hash progress
  files is a research question, not a commitment; local-only either way.

### Settings — where global defaults live
Global defaults from the old §2.4 are folded into §2.2 (display sheet + reading defaults), §2.4 (TTS), and §2.7 (backup/data). In
short: reading defaults for new books, TTS voice/rate/pitch, backup/restore, remove-book data actions (a clear-extracted-cache
action is **Planned** with the extraction cache, §3.4 — it does not exist today), and an
About/privacy/licenses screen (version, GPL-3.0 notice, license list, one-line privacy statement). No settings screen may require a
network connection or an account. Language follows the system locale across the 15 shipped locales (§5 i18n rule).

---

## 3. Data and storage architecture
### 3.1 Book files (internal copied storage); audio streamed from picker
- [x] On import of a book, the user picks an EPUB/TXT file via the **SAF picker**. The app **copies** it into private internal
  storage (`filesDir/books/<uuid>.<ext>`, covers under a covers path). Audio is **not** imported or copied today: it is
  streamed from the picker `Uri` only (§2.5) — no audio library, no preserved audio folders.
- [x] After the copy of an EPUB/TXT book, the app never needs the original location or any storage permission. The uuid is the
  stable book identity inside the app.
- [ ] Removing a book deletes its copied files plus its metadata and annotations, after user confirmation. (When an
  extracted-EPUB cache lands — **Planned**, §3.4 — removing a book will delete that too.)
- [ ] Hash-based de-duplication at import (§2.1): identical files map to the existing entry instead of a silent second copy; a
  failures list reports anything that could not be imported (corrupt, encrypted, unsupported).
- [x] Supported today as copied/imported library books: `.epub`, `.txt` only (`BookImporter` accepts only TXT/EPUB and copies
  those). MP3/M4B audio is streamed-from-picker only — not imported, copied, or supported as a library today.
  PDF/FB2/HTML/CBZ join only in their §5 phases. Unsupported book files are rejected with a clear message.

### 3.2 Metadata, annotations, and app store (SQLite)
Use the Android framework SQLite (`SQLiteOpenHelper` / `SQLiteDatabase`) — **no ORM dependency** — to protect the size budget. One
local database (`reader.db`).

**Current schema: database v2.** Shipped tables include `books` (metadata and anchor progress) and **separate** `bookmarks`
and `highlights` tables (the merged annotations view is UI-level only, in the Notes hub — not a single merged table), plus
`book_info_cache` for OpenLibrary results (§2.6). Exact current columns are whatever the shipped migrations created; this plan
does not re-litigate them.

**Planned schema: v3 (Phase 1+4+6, non-destructive migrations only):**

- [ ] `shelves` + `book_shelves` join (`bookId`, `shelfId`) for custom shelves (§2.1). Favorites/To Read/Continue/Audiobooks are
  computed smart shelves.
- [ ] Audio tables: `audio_books`, `audio_files`, `audio_bookmarks`, `play_sessions` (field lists in §2.5).
- [ ] Stats storage: raw session events short-lived, rolled up into daily totals (per item derived from sessions) so the database
  stays small.
- [ ] `book_info_cache` — **done in v2**, kept as-is.
- [ ] **Per-book settings storage — open choice, decide in Phase 4:** either (a) a preferences file keyed by `bookId`, or (b)
  columns on the `books` row. Either is fine; the migration (if columns) and the backup format (§3.4) must carry the choice
  consistently. Precedence is book > global > default (§2.2) regardless of storage.

**Migration discipline (hard rule, learned the hard way):**

- [ ] Every schema change bumps the version integer with an explicit, **non-destructive** migration path. Never drop user books,
  annotations, shelves, or stats in a migration. Test the upgrade path with a copy of a v2 database before shipping v3.

### 3.3 Anchors (planned upgrade before pagination lands)
- [x] **Current anchors:** `chapterIndex:charOffset` over the chapter's plain text. Progress, highlights, and TTS position share
  it. In-book search jumps are **Planned (Phase 3, §5)** and will use the same anchor when they land — search is not shipped
  today.
- [ ] **Planned dual anchors:** each position also stores a **block id + intra-paragraph offset + excerpt hash** (a short hash of
  the surrounding text). This survives re-pagination and reflow, and lets the app re-find a highlight/bookmark if a book is
  re-imported with slightly different normalization. The dual-anchor migration lands at the **start of Phase 2 (Slice 2.0, §5)**,
  before paged-reader/annotation expansion — pagination must not be built on anchors that break when layout changes. Phase 3
  selection highlights then build on these dual anchors; Phase 5 no longer "completes" them (§5).
- [ ] If a file is re-imported differently and no anchor matches, degrade to chapter-level position with a quiet note, never a crash
  or a wrong-page jump presented as exact.

### 3.4 Extracted EPUB cache
- [x] **Current:** `EpubParser` parses in memory via `ZipInputStream`. There is **no** on-disk extracted-EPUB cache in
  `cacheDir` (keyed by uuid or otherwise), and no Settings clear-cache action for extracted EPUBs.
- [ ] **Planned (Phase 5-ish, §5):** an extracted-EPUB cache under internal storage, keyed by book uuid, **disposable** and
  regenerable from the copied `.epub`, with delete-with-book cleanup and a Settings "clear extracted cache" action, tolerating
  the system purging `cacheDir` by re-extracting instead of crashing. Until that phase lands, none of that exists.
- [ ] Chapter text for anchors comes from the parsed model (§4); a future cache would be an optimization, not the source of
  truth. Lazy per-chapter parsing keeps memory bounded for huge books (§6).

### 3.5 Backup format and evolution rules
**Current (v1, retained):**

```text
material-reader-backup.zip   (shipped BookBackup v1)
  backup.json          (settings + books + bookmarks + highlights JSON, in that single file)
  books/<uuid>.<ext>   (book file, included whenever it exists on device)
  covers/<cover>       (cover file, included whenever it exists on device)
```
No `reader.db` entry and no separate manifest/settings entries in the shipped format.

- [x] Restore reads `backup.json`, checks version compatibility, confirms before overwriting, and fails gracefully (no partial
  corrupt state) on a bad zip.
- [ ] **Evolution rules:** new backup keys are additive and optional (old app versions ignore them); the format version recorded
  in `backup.json` bumps **only** when a change is breaking. Annotation JSON/CSV exports (§2.3) are separate user-chosen files,
  not part of the zip format.

### 3.6 What is never stored
- No accounts, tokens, or cloud IDs. No analytics events. No crash-report uploads.
- No book content is sent anywhere except the single user-initiated Book Info lookup (§2.6). Importing, reading, annotating, TTS
  (system), audio playback, stats, and backup all work offline with no permission beyond that exception.

---

## 4. Reader engine strategy
### 4.1 One text model: `ParsedBook` (keep the native pipeline)
All text parsers produce the same in-memory model. The reader UI renders only this model. The **jsoup-based native pipeline stays**
— it is proven, small, and keeps anchors/search/TTS/editing in one model.

```text
ParsedBook
  metadata: title, author, cover (optional image)
  chapters: List<Chapter>          (spine order)
    Chapter
      title (optional)
      blocks: List<Block>
        Block = Paragraph(text, inlineSpans)     (links, emphasis, footnote refs)
              | Heading(text, level)
              | Image(source/cache path, altText?)
              | Footnote(id, text)               (planned)
              | ListBlock / Quote / Rule         (planned, flattened if cheap)
      plainText: String            (concatenation used for anchors/search/TTS)
```

- [x] Anchors are offsets into `Chapter.plainText` (§3.3). Renderers keep a mapping from plain-text offset to displayed position so
  highlights, search, TTS, and resume agree.
- [ ] **Planned block investments (Phase 5):** inline spans (bold/italic/links as ranges over plain text, not a new anchor scheme),
  real inline images with zoom, footnote blocks + reference popups, and list/quote/rule blocks where they survive parsing cheaply.
  Anything fancier is flattened into Paragraph/Heading/Image or dropped.
- [ ] Parse **lazily per chapter** where practical: load chapter-by-chapter on navigation instead of materializing an entire huge
  book at once (§6).

### 4.2 TXT parser (shipped)
Read the copied `.txt` as text with encoding sniffing (UTF-8 default; common legacy encodings fallback — keep it simple, document
limits). Blank-line blocks become paragraphs; common chapter-heading patterns (`Chapter N`, `CHAPTER N`, numerals) become
headings/chapter breaks; no heading found means one chapter. TXT proved the model → reader → progress → anchors pipeline first.

### 4.3 EPUB parser (shipped text model, richness planned)
- [x] `.epub` is a zip: `META-INF/container.xml` → OPF → manifest + spine. Title/author from OPF metadata; cover extracted to the
  covers path. Each spine XHTML item is parsed with **jsoup** (chosen over hand-rolled stripping: tolerant of broken markup, small
  pure-JVM footprint — the size decision from v1, settled). Scripts and styles are stripped; **scripts in EPUBs are disabled,
  always.**
- [x] DRM'd/corrupt EPUBs are rejected gracefully with a user-readable message and no half-book left in the library.
- [ ] Fixed-layout (FXL) EPUBs: **detect and show a notice.** Text is still extracted best-effort per spine item; if extraction
  yields near-empty text, show a clear "fixed-layout book — limited support" notice rather than a blank reader. No promise of FXL
  layout fidelity.
- [ ] Media Overlays (audio+text sync inside EPUB) are a **later optional**: only if they map onto the existing model cheaply. Not
  scheduled.

### 4.4 Pagination (planned, Phase 2)
Paged mode is built on **measured text**, not on fixed page guesses:

- [ ] Measure chapter text with Compose `TextMeasurer` using the book's actual font/size/margins, **per chapter, lazily** (only
  nearby chapters measured).
- [ ] Cache pages by a **layout signature** (font, size, line height, margins, width, density). Same signature → reuse; any change →
  re-measure.
- [ ] **Restore by char offset, never by page index.** Turning back to a book re-measures and finds the page containing the saved
  char offset, so a font change never strands the reader at the wrong place.
- [ ] Re-pagination on settings change is **debounced** (wait until the user stops dragging sliders) and shows the new position
  immediately when ready.
- [ ] The ReaderScreen that hosts scroll mode today is a **monolith**; it is decomposed (scroll host / paged host / chrome / sheets)
  **before** pagination work starts (§6).

### 4.5 PDF (planned, Phase 8)
- [ ] PDF enters via **`androidx.pdf`** (AndroidX PDF library) as a separate fixed-layout mode — page images first, no text reflow.
- [ ] On API < 35 (where the library needs newer platform support), fall back to framework `PdfRenderer` bitmap rendering: page
  images, pan/zoom pinch, page-based progress/resume. Same user experience tier, older API path.
- [ ] Search and text selection in PDF are used **where the library/platform provides them**; where it does not, PDF stays
  render-only and says so.
- [ ] Known `PdfRenderer` limits are accepted and documented: no reflow, no reliable text layer on all files, encrypted PDFs
  rejected gracefully. PDF picker support lands only with Phase 8; before that `.pdf` is rejected.
- [ ] PDF progress/bookmarks are page-based (a separate scheme from text anchors, §3), kept out of the text model on purpose.

### 4.6 CBZ, FB2, HTML (planned, Phase 9)
- [ ] **CBZ gets its own pipeline later:** unzip → ordered page images → a paged image reader (zoom, fit-width/fit-page). It shares
  the library/ shelves/progress shell, not the text model. **CBR is skipped** (RAR extraction cost/licensing, no cheap framework
  path).
- [ ] **FB2 and single-file HTML are cheap extensions**: both map onto `ParsedBook` (FB2 via XML pull parsing — no new dependency
  planned; HTML via the existing jsoup path). Nothing here promises fidelity beyond readable text + images where trivial.

### 4.7 Explicitly rejected / gated engines
- [ ] **No MuPDF** — AGPL licensing plus APK size blow the budget and the license posture. Not reconsidered without new evidence.
- [ ] **No WebView rendering** — heavy, and text selection/highlight sync fights the anchor model.
- [ ] **Readium — spike only, gated.** Readium is reconsidered **only if** CSS fidelity fails device QA (Phase 0/5 evidence: real
  books rendering unreadably). Even then: measure a stripped build first (no LCP, no OPDS, no PDFium), and it must still fit < 10
  MB. Until that gate trips, the native pipeline (§4.1) is the engine. E-book scripts stay disabled either way.

### 4.8 Formats summary
| Format | When | How |
| --- | --- | --- |
| TXT | Shipped | §4.2 parser → text model |
| EPUB (reflowable) | Shipped (richness Phase 5) | §4.3 jsoup parser → text model |
| MP3 / M4B audiobooks | Streamed single-file playback today from picker `Uri` (no import/copy/library); folder library Phase 6 | Framework player, §2.5 model |
| PDF | Phase 8 | `androidx.pdf`, `PdfRenderer` fallback < API 35 (§4.5) |
| CBZ | Phase 9 | Own image pipeline; CBR skipped (§4.6) |
| FB2 / single-file HTML | Phase 9 | Cheap `ParsedBook` extensions (§4.6) |
| MOBI / AZW3 | **Out** | Parser/DRM/size costs; revisit only with new evidence |
| FXL EPUB | Detect + notice (Phase 5) | Best-effort text, honest message (§4.3) |
| Media Overlays | Later optional | Only if cheap (§4.3) |

---

## 5. Roadmap phases 0–10
This replaces the old S2–S8 slice list. Each phase is shippable on its own; phases are ordered so foundations (QA, homescreen,
pagination, anchors) land before features that depend on them.

### Cross-phase rules
- [ ] **i18n:** English strings ship **with each phase** (no hardcoded strings — everything via `strings.xml`). The other locales
  already exist for the current app; new strings batch into all 15 locales after each phase's features stabilize. Do not block a
  phase on translations, and do not ship a phase with unlocalized user-visible text.
- [ ] Every phase: no new permission without updating §6's exception log first; release APK size checked on the CI artifact;
  existing tests still pass; docs/QA updated when behavior changes.
- [ ] Cloud builds only; no local Gradle wrapper is introduced by any phase.

### Completed foundations (already shipped — not redone by §5)
- [x] Current app: navigation shell, library, SAF import, scroll reader for TXT + EPUB (jsoup), covers, TOC, themes, brightness,
  global settings.
- [x] Annotations foundation: bookmarks, paragraph highlights, notes, Notes hub, Markdown/text annotation export, backup/restore
  zip.
- [x] System TTS (sentence queue + highlight) and in-app single-file audio player.
- [x] Database **v2**, including `book_info_cache` for Book Info.
- [x] **Book Info implemented**: manual OpenLibrary lookup with consent (§2.6).
- [x] 15 locales complete; unit tests in CI (parser/splitter/anchor coverage).
- [x] Release dry-run verified pre-polish at 2,064,807 bytes (~2.06 MB, run `48819438353`). Polished build reported ~2.3 MB —
  **release size** **re-verification is owed at the next dry-run (Phase 0)** before any "current size" claim is treated as measured.

### Phase 0 — Device QA gates
Goal: the user tests the current APK on a real phone; the resulting bug list gates everything below. Checking `docs/QA.md` §§2–7
(library/import, reader, annotations, TTS, audiobook, accessibility) on device, plus §1 automated items still green in CI.

Key slices: (1) user device pass with a bug list filed against QA sections; (2) fix-or-defer triage — shipblockers fixed now, others
become phase input; (3) release dry-run re-run to re-verify the polished APK size.

Acceptance:

- [ ] QA §§2–7 device pass recorded (device, Android version, app version, date).
- [ ] Bug list exists; each item is fixed, deferred to a named phase, or accepted as a known limitation in QA §10.
- [ ] CSS-fidelity verdict recorded (feeds the Readium gate, §4.7).
- [ ] Release dry-run re-verified; measured size recorded here and in QA.

Impact: no new code size expected; no permission change.

### Phase 1 — Homescreen v2 (grid/list, recent rail, shelves + filters)
Goal: the §2.1 library design — persistent search pill, Continue hero, recent rail, collections chips with custom shelves, grid/list
toggle, filters, sort, FAB import with dedupe + failures, item actions, multi-select.

Key slices: (1) search pill + hero + recent rail + grid/list + cover density, persisted; (2) shelves schema v3 step 1
(`shelves`/`book_shelves`) + chips + filters + sort menu; (3) FAB import (files/folder/share landing, hash dedupe, failures list) +
item overflow actions + multi-select bulk bar + empty state.

Acceptance:

- [ ] All §2.1 items usable on a phone with a mixed library (books + audio).
- [ ] View mode, density, sort, and active filters persist across relaunch.
- [ ] Duplicate import does not create a second copy; failures name the file.
- [ ] TalkBack labels on pill, chips, FAB, and bulk bar (QA §7 style).

Impact: small (UI + one join table). No new permission (SAF only).

### Phase 2 — Paged reader (pagination, tap zones, scrubber, TOC go-back)
Goal: §2.2 paged mode on measured text (§4.4) with tap zones, slide/fade turns, progress scrubber, TOC sheet with Go-Back pill.
Scroll mode remains the alternate, per-book memory included. This phase **starts** with the dual-anchor migration (Slice 2.0) as
a prerequisite, before paged-reader/annotation expansion (§3.3).

Key slices: (0) **Slice 2.0 — dual-anchor migration first:** add block-id + intra-paragraph offset + excerpt hash alongside the
existing `chapterIndex:charOffset`; migrate `bookmarks`/`highlights` rows non-destructively, preserving `chapter:charOffset`
compat or mapping it to the dual anchor (old anchors still resolvable); (1) ReaderScreen decomposition + per-chapter measured
pagination with layout-signature cache and char-offset restore; (2) tap zones (edges/ center/top-right bookmark), volume-key
setting, auto-hide chrome; (3) scrubber with chapter ticks + TOC sheet (hierarchical, current highlight, Go-Back pill).

Acceptance:

- [ ] Slice 2.0: existing bookmarks/highlights land correctly after the dual-anchor migration — migrated rows preserve
  `chapter:charOffset` compat or map to it (verified against a v2 backup restore).
- [ ] EPUB and TXT open paged or scroll per the per-book/global rule (§7 proposal).
- [ ] Changing font size mid-book lands back at the same char offset (±1 page).
- [ ] Scrubber jump and TOC jump both offer Go-Back to the prior spot. (Search jumps join in Phase 3.)
- [ ] No curl transitions; swipe/tap paging holds 60 Hz on a large chapter.

Impact: moderate code, near-zero size. No new permission.

### Phase 3 — Search + selection annotations
Goal: in-book search (§2.2) and arbitrary-range highlights with the selection toolbar (§2.3), replacing paragraph-only highlighting.
Builds on the dual anchors landed in **Phase 2 Slice 2.0** (§3.3) — selection highlights here build on dual anchors; Phase 5 keeps
book richness (images/footnotes/spans) and no longer "completes" dual anchors.

Key slices: (1) in-book search (case/whole-word options; grouped results, jump + temporary highlight); (2) selection toolbar
(copy/highlight colors/ note/define-link-out/share/read-aloud) on any range; (3) hub filters by book/color/type +
recolor/edit/delete any highlight.

Acceptance:

- [ ] Highlight a mid-paragraph phrase; it survives close/reopen and backup/restore.
- [ ] Search finds matches in TXT and EPUB; result tap lands ±a few words of hit.
- [ ] Hub filters narrow correctly; quote-share produces title + author + passage.

Impact: small. No new permission ("define" is an explicit-tap link-out only).

### Phase 4 — Per-book settings + stats foundation
Goal: per-book display overrides (§2.2 precedence) plus the local session/stats foundation (§2.7) that time-left estimates stand on.
Decides the §3 per-book-settings storage choice (prefs-by-bookId vs columns) once, non-destructively.

Key slices: (1) per-book settings storage + migration + display-sheet wiring; (2) session events with dwell filtering + daily
rollup; (3) time-left on hero/ scrubber, per-book and total time in Settings.

Acceptance:

- [ ] Two books keep different font/theme/mode; a third inherits global defaults.
- [ ] Rapid page-flipping does not inflate reading time (dwell window enforced).
- [ ] Backup/restore round-trips per-book settings and stats with no data loss.

Impact: small. No new permission; all stats stay on-device.

### Phase 5 — Book richness (images, footnotes, inline spans)
Goal: real book fidelity on the native pipeline (§4.1): inline images with zoom, footnote popups, inline emphasis/link spans, and
FXL detect-notice. Dual anchors already landed in **Phase 2 Slice 2.0** (§3.3) — this phase builds richness on them and does not
complete/move the dual-anchor migration.

Key slices: (1) inline spans + inline images + zoom viewer; (2) footnotes (blocks, references, popup, jump) + FXL notice;
(3) extracted-EPUB cache (Phase 5-ish, §3.4) keyed by book uuid with delete-with-book + Settings clear action.

Acceptance:

- [ ] EPUB with images, footnotes, and emphasis renders recognizably; tap-zoom works.
- [ ] FXL book shows the honest limited-support notice, never a blank reader.
- [ ] CSS-fidelity evidence from QA/Phase 0 re-checked against the §4.7 gate.

Impact: moderate code. Watch APK size if any asset additions land (§6).

### Phase 6 — Audiobook library + player v2
Goal: §2.5 folder = book — unified library, mini-player, chapterized playback, named bookmarks, sleep timer, speed, listening stats
from sessions.

Key slices: (1) audio tables (§2.5/§3) + folder import (natural order, ID3/ `MediaMetadataRetriever` chapters if cheap) + unified
grid/tab presentation; (2) full player + persistent mini-player + position memory per audiobook; (3) named bookmarks, sleep timer
(fade/end-of-chapter), listening stats.

Acceptance:

- [ ] A 12-file MP3 folder imports as one book, chapters in natural order.
- [ ] Mini-player survives tab switches; resume lands at the saved file+offset.
- [ ] **Background decision gate:** lock-screen/media-button controls and any background service ship here **only if** §7 approves
  the `FOREGROUND_SERVICE_MEDIA_PLAYBACK` exception first (§6).

Impact: moderate code; no new dependency planned. Permission impact is decision-gated (foreground-only is the default scope).

### Phase 7 — TTS picker, sleep, background decision
Goal: §2.4 upgrades — voice picker by book language with per-language memory and offline badges, word timing where available, follow
auto-scroll, sleep timer. Background TTS rides the same §7 decision as Phase 6.

Key slices: (1) voice picker (grouped by language, offline badges, per-language memory) + speed/pitch live controls; (2) word-timing
highlight with sentence fallback + follow auto-scroll toggle; (3) sleep timer; pronunciation replacements only if trivial after
(1)–(3).

Acceptance:

- [ ] Switching books between languages restores each language's saved voice.
- [ ] No-voice/no-engine devices show the clear localized message, never crash.
- [ ] Sentence highlight still works on engines without word timing.

Impact: near-zero size. Permission impact follows the Phase 6 gate only.

### Phase 8 — PDF mode
Goal: §4.5 — `androidx.pdf` fixed-layout books (API < 35: `PdfRenderer` bitmap fallback), page search/selection where available,
page-based progress.

Key slices: (1) PDF import + badge + page rendering/pan-zoom + resume; (2) fallback path for API < 35 behind the same UI; (3)
search/select where the platform offers it, honest "render only" messaging where it does not.

Acceptance:

- [ ] Encrypted/corrupt PDFs rejected with a readable message; library unaffected.
- [ ] A multi-hundred-page PDF pages smoothly within memory limits.
- [ ] Release APK re-measured and still < 10 MB with the PDF path included.

Impact: **size watch** — measure the library's cost in the release build (§6). No new permission.

### Phase 9 — FB2 / HTML / CBZ
Goal: §4.6 formats — FB2 and single-file HTML into the text model; CBZ via its own image pipeline with paged zoom. CBR stays
skipped.

Key slices: (1) FB2 parser (framework XML) + HTML-file import; (2) CBZ pipeline (zip → ordered images → paged reader shell reuse).

Acceptance:

- [ ] FB2/HTML books read, highlight, search, and resume like EPUB/TXT books.
- [ ] CBZ opens paged, zoomable, with per-issue progress; corrupt zips fail cleanly.
- [ ] Unsupported/mislabeled files rejected without partial library entries.

Impact: small-to-moderate. No new permission (SAF only).

### Phase 10 — OPDS user-added + Gutenberg (decision-gated)
Goal: §2.6 discovery — user-added OPDS URLs the user controls; a preconfigured Gutenberg source **only if** the downloads decision
says yes.

Key slices: (1) **decision recorded in §6/§7 first** — `INTERNET` for downloads is a separate exception from Book Info; (2) OPDS
browse (feeds, search, entries) over user-added URLs; (3) download → library import (same dedupe/failure flow as Phase 1), with
Gutenberg preconfigured only per the decision.

Acceptance:

- [ ] Nothing in this phase ships before the §6 exception is logged and approved.
- [ ] No preconfigured source exists if the decision was "no"; user-added URLs still work if that narrower scope was approved.
- [ ] Downloaded books land through the same SAF-copy/hash-dedupe path.

Impact: **permission-gated.** Size re-measured; network code stays manual-download only (no background sync, no accounts).

---

## 6. Constraints and risks
- [ ] **< 10 MB release APK budget, watched every phase.** Headroom today is roughly 7.7 MB against the reported ~2.3 MB polished
  build (re-verify in Phase 0). Every phase records its CI release-artifact size; any new dependency must show before/after numbers.
  Phases 5, 8, and 10 carry the real size risk (assets, PDF library, OPDS stack).
- [ ] **Permission exceptions log:**
  - [x] `INTERNET` — **implemented**, manual Book Info lookup only, consent first, cached offline after (§2.6). This is the one
    exception today.
  - [ ] `FOREGROUND_SERVICE_MEDIA_PLAYBACK` — **pending decision** (§7) for background audio/TTS with lock-screen controls (Phases
    6–7). Foreground playback works with no permission; nothing background ships before the decision is logged here with
    justification.
  - [ ] OPDS/download `INTERNET` expansion — **pending, separate decision** (Phase 10). Book Info approval does not imply download
    approval.
  - [x] SAF picker, internal storage, system TTS, `PdfRenderer`, volume keys, and `MediaMetadataRetriever` need no permissions. No
    all-files, notification, or storage permission is ever requested for import.
- [ ] **Offline / privacy** — no analytics, ads, trackers, sync, or background services by default; data stays local; export is
  user-initiated. Network use is limited to the manual Book Info lookup today (§2.6).
- [ ] **EPUB memory / streaming caps** — today the parser holds a whole-zip working map in memory; huge books risk OOM. Mitigations
  before they bite: per-chapter lazy loading (§4.1), streaming zip entry reads, downscaled image decode, and a size cap with a
  readable failure message. Test with an oversized sample when feasible.
- [ ] **ReaderScreen monolith** — the current reader is one large composable hosting scroll mode. Decompose it (scroll host / paged
  host / chrome / sheets) **before** pagination (Phase 2), or pagination will weld itself to scroll assumptions.
- [ ] **DB migration discipline** — never destructive again (§3.2). Every bump ships an explicit, tested, non-destructive path; a v2
  backup must restore cleanly onto the v3 schema.
- [ ] **Anchor drift / EPUB normalization** — re-importing a differently normalized copy of the "same" book can shift offsets. Dual
  anchors with excerpt hashes (§3.3) shrink this risk; copy-once import remains the norm.
- [ ] **TTS engine variance** — OEM engines differ in voices, rate/pitch ranges, offline flags, and utterance-callback reliability
  (§2.4). Highlight sync must tolerate late/missing callbacks; unavailable engines fail with a clear message, not a crash.
- [ ] **PDF engine variance** — `androidx.pdf` needs newer platform pieces; API < 35 falls back to `PdfRenderer` bitmaps with real
  limits (§4.5). Never promise PDF text features the fallback path cannot deliver.
- [ ] **EPUB edge cases:** DRM'd files rejected gracefully; FXL detected with an honest notice (§4.3); malformed XHTML handled by
  jsoup; zip entries with `../` paths or zip bombs handled defensively in memory via `ZipInputStream` (never extracted to a
  cache dir today, §3.4).
- [ ] **TXT edge cases:** legacy encodings misread (best-effort sniffing); single-line/no-chapter files; very long lines. Degrade to
  readable.
- [ ] **No-tablet testing limitation** — phone-first. CI/emulator large-screen configs cannot truly validate large-screen UX; record
  what was eyeballed (QA §8) and never claim tablet support from CI alone.
- [ ] **Signing/secrets:** keys stay in `keys/<app>/` locally, never in the repo; CI uses GitHub Secrets. No passwords in logs,
  docs, or commits.
- [ ] **No local builds / no wrapper:** all verification is CI (`assembleRelease`).
- [ ] **minSdk 26 floor:** SAF, `PdfRenderer`, `TextToSpeech`, framework SQLite, `TextMeasurer`, and `MediaMetadataRetriever` paths
  must be checked against API 26 behavior; nothing may quietly require API 31+ (the Aperire rejection reason, §1). API-gated
  features degrade, they do not crash.

---

## 7. Decisions
### Decided
- [x] **PDF is in** — as a separate fixed-layout mode, Phase 8 (§4.5). Not a text-model format; picker accepts `.pdf` only then.
- [x] **Book Info `INTERNET` exception is in** — manual OpenLibrary lookup with consent, candidate confirmation, and local caching
  (§2.6). Implemented.
- [x] **Scroll and paged modes both ship** — paged for measured-text books, scroll retained as a first-class alternate (§2.2, Phase
  2).
- [x] **Local-only sources** — user-imported files via SAF; any future feed is user-added only (§2.6). No bundled pirate sources, no
  catalogue scraping.
- [x] **No accounts, cloud sync, AI features, or DRM anything** — no account system, no sync, no AI summaries/recommendations, no
  DRM stripping, no lending. Exports are local files the user chooses.
- [x] **Native jsoup pipeline stays** the reader engine (§4.1); no MuPDF, no WebView; Readium only through the §4.7 QA gate.
- [x] Spaced repetition / flashcards are out (§2.3); record-to-audio TTS is out for v1 (§2.4); curl page turns are out for paged v1
  (§2.2).

### Proposed defaults — awaiting user confirmation
- [ ] **Paged default for EPUB/PDF/CBZ, scroll default for TXT**, remembered per book over a global default (§2.2). Proposed, not
  yet shipped.
- [ ] **Multi-home shelves** — one book on many collections at once (§2.1).
- [ ] **Audiobooks unified** — main grid with headphone badge *plus* a filtered Audiobooks tab, one Continue target (§2.5). Proposed
  shape, Phase 6.
- [ ] **Serif font bundled as the book-text default**, Roboto Flex stays the UI font (§2.2). Must pass the §6 size budget with
  measured numbers.
- [ ] **Background-audio permission** (`FOREGROUND_SERVICE_MEDIA_PLAYBACK`) — proposed for decision, **yes/no undecided**. Phases
  6–7 scope depends on it.
- [ ] **OPDS Gutenberg preconfiguration** — **undecided**, gated on the separate downloads `INTERNET` decision (§2.6, Phase 10).
- [ ] **Stats streaks/goals — undecided.** Proposed default: quiet per-book and total time only, no streaks or goals (§2.7).
- [ ] **Custom font import and OpenDyslexic** — later-phase decisions (§2.2, §2.7), only if the size budget allows; OpenDyslexic is
  OFL-licensed.

---

## Appendix — phase index
| Phase | Theme | § | Status |
| --- | --- | --- | --- |
| Foundations | Scaffold, scroll reader, jsoup EPUB, annotations base, TTS, single-file audio, DB v2, Book Info, 15 locales, tests, release dry-run | §2, §3, §4 | DONE (historical S1–S6 foundations + partial S7 audio) |
| 0 | Device QA gates on the current APK; bug list; release size re-verify | §5, QA §§1–7 | NEXT |
| 1 | Homescreen v2: search pill, hero, recent rail, shelves, filters, FAB import | §2.1, §3.2 | Planned |
| 2 | Paged reader: Slice 2.0 dual-anchor migration first, then measured pagination, tap zones, scrubber, TOC go-back | §2.2, §3.3, §4.4 | Planned |
| 3 | In-book search + any-range selection annotations, hub filters | §2.2, §2.3 | Planned |
| 4 | Per-book settings + session stats foundation, time-left | §2.2, §2.7, §3.2 | Planned |
| 5 | Book richness: images/zoom, footnotes, inline spans, FXL notice (dual anchors already landed in Phase 2 Slice 2.0) | §3.3, §4.1, §4.3 | Planned |
| 6 | Audiobook library + player v2 (folder = book, mini-player) | §2.5, §3.2 | Planned (background gated) |
| 7 | TTS voice picker by language, word timing, sleep timer | §2.4 | Planned (background gated) |
| 8 | PDF mode (`androidx.pdf`, `PdfRenderer` fallback) | §4.5 | Planned |
| 9 | FB2 / single-file HTML / CBZ (CBR skipped) | §4.6 | Planned |
| 10 | OPDS user-added URLs (+ Gutenberg candidate) | §2.6 | Decision-gated |

Notes carried from v1's appendix, for the record:

- Predecessor slices S1–S3 shipped as recorded in git history (`c43061d` scaffold; library/EPUB work in `0c6b261`/`91d9185`). S4–S6
  shipped partially to fully as the foundations listed above; their remaining gaps are absorbed by Phases 1–7 rather than tracked as
  separate slices.
- Translations: 15 locales complete (`8c13054` + zh dir fix `f5be2d6`, CI `48823046072`); unit tests in CI (`e2849f0`, 16 tests);
  release dry-run verified APK 2,064,807 bytes pre-polish (run `48819438353`).
- QA phase references: `docs/QA.md` §2 library/import, §3 reader, §4 annotations, §5 TTS, §6 audiobook, §7 accessibility/i18n, §8
  large screen, §10 known limitations (paged mode, any-range highlights, and background audio listed there move out of §10 only when
  their phases ship).
