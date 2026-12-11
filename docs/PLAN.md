# Material Reader — Plan

> Plan of record for Material Reader (`com.materialapps.reader`) before feature slices begin.
> This document records the product vision, screens, architecture, reader engine strategy,
> slice roadmap, constraints, and still-open decisions. It does not change the shipped scaffold.

| Item | Value |
| --- | --- |
| App | Material Reader |
| Package | `com.materialapps.reader` |
| Current state | Slice 1 placeholder scaffold (commit `c43061d`): empty-library home, Material 3 Expressive, zero permissions, cloud CI only |
| Language / UI | Kotlin + Jetpack Compose, `androidx.compose.material3` (`MaterialExpressiveTheme`) |
| Design seed | `#FFC107` (default), Roboto Flex, expressive motion |
| minSdk / targetSdk | 26 / 37 |
| Size target | < 10 MB release APK |
| Locales | 15 locales, no hardcoded strings (see §5 i18n note) |
| Form factor | Phone-first. Tablets/foldables not yet optimized (see §6) |
| License | GPL-3.0 unless stated otherwise in the app repository |
| Build | GitHub Actions cloud builds only (`assembleRelease`). No local builds, no local Gradle wrapper assumed |
| Signing | GitHub Secrets in CI: `ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD`. Keys stay local-only under `keys/<app>/`, never committed |

---

## 1. Vision, target user, core loop

### Vision

Material Reader is a small, fast, private, offline book reader for books the user
already owns or is free to use. It imports local files the user picks themselves,
shows a simple library, and lets the user continue reading exactly where they
left off — with comfortable typography, themes, highlights, notes, and (later)
listening options. No account, no ads, no tracking, no sync, no built-in store.

### Target user

- Reads on a phone, often in short sessions and in places without connectivity.
- Has book files on the device (downloaded, transferred, or created by the user)
  and wants one calm place to open them.
- Wants large, readable text controls, per-book comfort settings, and a reliable
  "continue where I stopped" flow.
- Values privacy: files and notes stay on the device unless the user exports them.

### Core loop

```text
Import -> Library -> Continue -> Read -> Resume
```

1. **Import** — pick a book file with the system file picker (SAF). The app copies
   it into its own private storage. No storage permission is needed.
2. **Library** — the book appears in All / Recent. Covers, title, author, and
   progress are visible at a glance.
3. **Continue** — a Continue card offers the most recent book and position in one tap.
4. **Read** — open the book, scroll (later: page), adjust comfort settings,
   bookmark, highlight, take notes, search, or listen via TTS.
5. **Resume** — progress (chapter + offset), bookmarks, highlights, and per-book
   settings are saved automatically. Reopening lands at the same place.

### Product principles (collection-wide, not renegotiated here)

- [ ] Offline-first: every core feature works without a network connection.
- [ ] Zero permissions by default. Any future exception is logged in §6 and needs
      an explicit decision before it ships.
- [ ] No ads, analytics, trackers, cloud sync, or background services by default.
- [ ] Local storage + user-controlled export/import only.
- [ ] Local user-imported files only (SAF picker). No built-in sources, catalogues,
      extensions, or OPDS presets. No DRM stripping. Public-domain, own, and
      DRM-free books are the safe content model.
- [ ] Small and fast: < 10 MB release APK target, cold start under 500 ms on
      mid-range devices, 60 Hz minimum, standard Material components and vector icons.
- [ ] Avoid new dependencies unless necessary and justified (see §4 for the
      one open dependency decision).

### Inspiration verdicts (ideas only — no code copied)

| Source | Taken | Not taken |
| --- | --- | --- |
| Episteme | Material 3 Expressive shell ideas (AGPL — ideas only, no code) | Code, licensing surface |
| Book's Story | SAF library approach, theme ideas (GPL — ideas) | Code |
| Lithium | EPUB-only discipline for v1 scope | — |
| Readest | Annotations data model ideas | Sync/cloud features |
| KOReader | Per-book typography settings model | Lua/plugin ecosystem, weight |
| Mihon | Categories/search/backup *concepts* (deferred — see below) | Tracker/source ecosystem |

Aperire was studied and rejected as a base: ~14.7 MB, extra permissions, minSdk 31
(all conflict with collection rules).

### MVP defaults already decided

- **Scroll reading first.** Paged mode comes only after the text model is proven,
  because paged mode needs measured pagination.
- **Highlights + notes are in MVP** — not bookmarks-only.
- **TTS before the audiobook-file player** (see §2.5 / §2.6).
- **Library = All + Search + Recent/Continue.** No folders/tags in v1.
  Categories are deferred (open decision, §7).

---

## 2. Screens and features

### 2.1 Library / home

The home screen is the library. Slice 1 already ships an empty-library home;
the items below complete it.

- [ ] **Continue card** — most recently read book: cover, title, chapter,
      progress %, one tap resumes at the saved anchor.
- [ ] **Recent shelf/section** — recently opened or recently imported books,
      newest first.
- [ ] **All books** — grid and list toggle. Grid shows covers; list shows
      title, author, progress bar, and format badge.
- [ ] **Progress display** — per-book % (and chapter/total chapters where known).
- [ ] **Search** — by title and author, local only, live filtering as the user types.
- [ ] **Sort** — recent (last opened), title, author, progress. Sort choice persists.
- [ ] **Book actions** — open, resume, remove from library (deletes the app's
      private copy and its metadata/annotations after confirmation), maybe
      "details" (file name, format, chapters, added date).
- [ ] **Import entry point** — prominent button opening the SAF picker; also
      reachable from the empty state.
- [ ] **Empty state** — exists since slice 1: friendly message + Import button.
      Keep it; refine copy/visuals only via strings/theme.
- [ ] **Tabs/sections v1** — All, Recent/Continue, Search. No folders/tags in v1;
      categories deferred (§7).

Notes:

- Covers are derived from the book file when available (EPUB cover image, slice S3);
  otherwise a generated placeholder from title/author initials in the theme seed color.
- Large-screen layouts are **not** optimized yet (phone-first, §6). The grid must
  still not break on larger screens, but no tablet-specific design is promised.

### 2.2 Reader

The reader is where most time is spent, so comfort controls matter more than features.

- [ ] **Scroll mode first (MVP).** Continuous vertical scroll through chapters.
      Paged mode is added later, after text measurement/pagination is proven (§4, §7).
- [ ] **Chapters / table of contents** — chapter list drawer/panel; tap jumps to
      the chapter; current chapter highlighted. For TXT, chapters are derived
      heuristically (see §4); for EPUB, from the spine/TOC.
- [ ] **Progress %** — visible in the reader chrome (top/bottom bar), based on the
      current anchor within the whole book.
- [ ] **Tap controls** — tap center toggles bars (title, progress, controls);
      tap edges / swipe navigate chapters (scroll mode: jump prev/next chapter).
      Bars auto-hide while reading.
- [ ] **Brightness** — in-reader slider that overrides screen brightness for the
      reading session only; "system default" restores the device setting on exit.
- [ ] **Themes** — Light, Dark, Sepia, OLED (true-black dark), plus dynamic color
      (Material You system palette) as a theme option following the system.
      Theme choice is global by default and overridable per book (§2.2 last item, S5).
- [ ] **Typography controls** — font size, line height, page margins, text alignment
      (start / justify). Font family: Roboto Flex by default; any bundled font must
      pass the size budget (§6) — system fonts preferred.
- [ ] **Per-book settings remembered** — font size, line height, margins, alignment,
      theme, and brightness override are stored per book and restored on reopen.
      Global defaults in Settings apply to new books.
- [ ] **Full-text search** — search within the open book; results list (chapter +
      snippet); tap jumps to the match anchor and highlights it briefly.
- [ ] **Chapter-end behavior** — seamless continuation to the next chapter in scroll
      mode; clear end-of-book state with "Finished" + restart/return-to-library actions.
- [ ] **Resume** — reopening a book restores chapter + character offset anchor,
      scroll/paged position, and per-book settings.

Explicitly out of the reader for v1: WebView rendering, Readium, store/catalogue
links, dictionaries/translations, and any network lookup.

### 2.3 Annotations

MVP includes real annotations, not bookmarks alone (§1 defaults).

**Model:**

- [ ] **Bookmark** — a saved anchor (chapter + offset) with optional note text.
- [ ] **Highlight** — a saved text range (start anchor + end anchor, or
      chapter + start/end offsets into the chapter's plain text) with a color
      and optional note text.
- [ ] **Merge model** — bookmarks and highlights share one annotations table/model:
      type (`bookmark` | `highlight`), chapter index, char offsets, color (for
      highlights), note text, timestamps. A bookmark with a note and a highlight
      with a note are the same kind of object with different rendering. This keeps
      the Notes hub, export, and backup simple.
- [ ] **Anchor format** — `chapterIndex:charOffset` over the chapter's plain text
      (see §3). Anchors must survive reopening the same file version.
      If a file is re-imported differently, anchors may drift — acceptable for v1,
      documented here rather than solved silently.

**Surfaces:**

- [ ] **In-reader actions** — select text → highlight (color choices) / add note;
      bookmark button; long-press or annotation tap → edit note, change color, delete.
- [ ] **Notes hub (cross-book)** — one screen listing all bookmarks, highlights,
      and notes across the library: book title, chapter, snippet, color dot,
      note preview, date. Filter by color; optionally filter by book.
      Tap an entry → opens the book at its anchor.
- [ ] **Color filters** — filter the hub by highlight color; colors also shown
      as chips/dots in the hub and (later) in-book search results.
- [ ] **Export** — export annotations to a local file chosen by the user via SAF:
      Markdown (`.md`, grouped by book/chapter, readable) or plain text (`.txt`).
      Export is user-initiated only; nothing leaves the device automatically.
- [ ] **Jump to anchor** — tapping any annotation opens the book at the exact
      chapter/offset and briefly highlights the target range.

### 2.4 Settings

- [ ] **Reading defaults** — default font size, line height, margins, alignment,
      theme (incl. dynamic color), brightness mode. New books inherit these;
      per-book overrides win (§2.2).
- [ ] **TTS settings** — voice (from on-device system voices), speech rate, pitch
      (§2.5). Persisted globally; per-book voice/rate is a later refinement only if
      the global version proves awkward.
- [ ] **Backup / restore** — create one local backup archive and restore from one,
      via SAF-chosen files (§3.4). Backup includes metadata, bookmarks, highlights,
      settings; book files optional (user choice if implementation allows,
      otherwise a documented fixed choice in S5).
- [ ] **Data management** — clear extracted-EPUB cache (§3.3); remove a book and
      its annotations from the library.
- [ ] **About / privacy / licenses** — app version, GPL-3.0 notice, open-source
      licenses list, and a short privacy statement ("Files and notes stay on this
      device. No ads, no tracking, no sync, no network permission."). All strings localized.
- [ ] **Language** — follows system locale; 15 shipped locales with English fallback (§5).

No settings screen may require a network connection or an account.

### 2.5 TTS reader

Text-to-speech uses Android's **system** `TextToSpeech` engine.

- [ ] **On-device voices only by default** — uses voices already installed on the
      device; offline voices only. No bundled voice engine (Piper/sherpa rejected:
      a single voice is ~20 MB and breaks the < 10 MB budget).
- [ ] **0 MB added** — system engine, no voice downloads bundled by the app.
      If the system engine has no suitable voice, show a clear message pointing
      to device TTS settings.
- [ ] **Sentence-chunked queue** — text is split into sentences; sentences are
      queued in order so playback can be paused/resumed and position is tracked
      per sentence → mapped back to chapter/offset anchors.
- [ ] **Highlight as it speaks** — current sentence highlighted in the reader
      (`onDone` utterance callback advances the highlight and the saved position).
      This is the core sync mechanism; it must degrade gracefully if the engine
      batches or drops callbacks.
- [ ] **Controls** — play/pause, stop, previous/next sentence, chapter skip,
      rate and pitch from Settings (§2.4), jump-to-anchor when tapped in text.
- [ ] **Never default network TTS** — Edge/cloud neural TTS is a possible later
      **explicit opt-in only**, because it adds an `INTERNET` permission plus
      privacy and reliability costs. It is not in slices S2–S6 and is not default
      under any slice in this plan.

Known variance risk: system TTS engines differ per device/OEM (voice quality,
callback reliability, rate/pitch ranges). See §6.

### 2.6 Audiobook file player (later slice)

Playing user-provided audiobook files (MP3 / M4B) is a **later** slice (S7), after TTS (S6).

- [ ] **Scope** — open one audio file via SAF (or a folder/file the user picks),
      play with Android `MediaPlayer`, remember position per book/audio file.
- [ ] **Library integration** — audiobooks appear alongside books with their own
      progress (position/duration), cover placeholder, and Continue card.
- [ ] **Controls** (minimum) — play/pause, seek bar, ±30 s skip, playback speed
      if `MediaPlayer` settings allow simply, chapter/track list if the file is
      a playlist the user picked.
- [ ] **Background playback needs a permission decision** — playing in the
      background requires a foreground service, i.e. a documented
      `FOREGROUND_SERVICE_MEDIA_PLAYBACK` permission exception (§6, §7).
      No background service ships before that decision is made and logged.
      Foreground-only playback needs no new permission.
- [ ] **No streaming, no store** — local files only, same content rules as books (§1).

### 2.7 Statistics (post-MVP)

Simple stats only; explicitly **post-MVP** (slice S5 may include the simplest
totals if cheap; rich stats wait).

- [ ] Per-book reading time and progress progress-over-time (current reading
      position already gives progress; time needs a simple session accumulator).
- [ ] Total reading time across the library.
- [ ] Maybe: books finished, pages/chapters read — only if stored data makes it free.
- [ ] Streaks/goals: **not** planned in MVP; listed as an open desire in §7,
      not a commitment.

Stats must stay local; nothing is uploaded, ever.

---

## 3. Data and storage architecture

### 3.1 Book files (internal copied storage)

- [ ] On import, the user picks a file via the **SAF picker** (`OpenDocument` /
      equivalent contract). The app **copies** the file into private internal storage:

      ```text
      filesDir/books/<uuid>.<ext>
      ```

      e.g. `filesDir/books/9f2c….epub`, `filesDir/books/41ab….txt`.
- [ ] After the copy, the app never needs the original location or any storage
      permission. The uuid is the stable book identity inside the app.
- [ ] Duplicate imports are allowed as separate books in v1 (simple, predictable);
      de-duplication by hash is a later nicety only if it stays cheap.
- [ ] Removing a book deletes its file under `filesDir/books/` plus its metadata
      and annotations, after user confirmation.
- [ ] Supported v1 extensions are checked by the picker filter and by the parser:
      `.epub`, `.txt`. Unsupported files are rejected with a clear message.

### 3.2 Metadata and annotations store (SQLite framework)

Use the Android framework SQLite (`SQLiteOpenHelper` / `SQLiteDatabase`) — **no ORM
dependency** — to protect the size budget. One local database, e.g. `reader.db`.

Tables (conceptual; exact columns settled in the slice that creates them):

- [ ] **`books`** — `id` (uuid), `filePath` (relative/internal path),
      `extension/format`, `title`, `author`, `coverPath` (nullable),
      `addedAt`, `lastOpenedAt`, `lastChapterIndex`, `lastCharOffset`,
      `progress` (0.0–1.0, cached from anchor), `chapterCount`,
      `perBookSettings` (encoded font/theme/brightness overrides, nullable = use defaults).
- [ ] **`annotations`** (merged bookmark/highlight model, §2.3) — `id`,
      `bookId` (FK), `type` (`bookmark` | `highlight` | `note-only` if ever needed),
      `chapterIndex`, `charOffset` (start), `endCharOffset` (nullable; null for bookmarks),
      `color` (nullable), `note` (nullable), `createdAt`, `updatedAt`.
- [ ] **Anchors** — positions are `chapterIndex:charOffset` over the chapter's
      **plain text** extracted by the parser (§4). Both progress and annotations
      use the same anchor scheme so resume, highlights, and TTS position agree.
- [ ] **Settings persistence** — global defaults (theme, font size, line height,
      margins, alignment, brightness mode, TTS voice/rate/pitch, sort order,
      last-used grid/list) stored in app preferences (`SharedPreferences` or the
      framework DataStore-equivalent already in the stack — no new dependency
      without justification). Per-book overrides live in `books.perBookSettings`.

Schema versioning: bump a database version integer with an explicit migration path
for every change; never silently drop user annotations.

### 3.3 Extracted EPUB cache

- [ ] EPUB parsing extracts chapter XHTML/images to a cache directory under
      internal storage (e.g. `cacheDir/epub/<bookUuid>/…`), keyed by book uuid.
- [ ] The cache is **disposable**: it can be regenerated from the copied `.epub`
      in `filesDir/books/`. Cleanup rules:
  - [ ] Delete a book's cache when the book is removed.
  - [ ] Settings action: "Clear extracted cache" (§2.4).
  - [ ] On low-storage pressure the system may purge `cacheDir` — the app must
        tolerate a missing cache by re-extracting, never by crashing.
- [ ] Chapter text used for anchors (§3.2) comes from the parsed model (§4);
      the cache is an optimization, not the source of truth. Lazy per-chapter
      parsing (§4, §6) keeps memory bounded for huge books.

### 3.4 Backup format (concept)

One user-chosen local archive file (SAF `CreateDocument`), containing:

```text
material-reader-backup.zip
  backup.json          (manifest: app/db version, createdAt, included flags)
  reader.db            (metadata + annotations, or exported tables as JSON)
  settings.*           (global settings export)
  books/<uuid>.<ext>   (OPTIONAL — book files, only if the user includes them)
```

- [ ] Restore reads the manifest, checks version compatibility, restores the DB
      and settings, and (if included) copies book files back to `filesDir/books/`.
- [ ] Restore must confirm before overwriting existing data, and must fail
      gracefully (no partial corrupt state) on a bad/foreign zip.
- [ ] Book-files-optional is the concept; S5 either implements the choice or
      documents the fixed behavior it ships. (§2.4, §5.)

### 3.5 What is never stored

- No accounts, tokens, or cloud IDs. No analytics events. No crash-report uploads.
- No book content is sent anywhere. The app has **zero permissions** today (§6);
  importing, reading, annotating, TTS (system), and backup all work without any.

---

## 4. Reader engine strategy

### 4.1 One text model: `ParsedBook`

All parsers produce the same in-memory model. The reader UI renders only this model.

```text
ParsedBook
  metadata: title, author, cover (optional image)
  chapters: List<Chapter>          (spine order)
    Chapter
      title (optional)
      blocks: List<Block>
        Block = Paragraph(text)
              | Heading(text, level)
              | Image(source/cache path, altText?)
              | (later, only if needed: ListBlock / Quote / Rule)
      plainText: String            (concatenation used for anchors/search/TTS)
```

- [ ] **Anchors are offsets into `Chapter.plainText`** (§3.2). Renderers must keep a
      mapping from plain-text offset → displayed position (scroll) so highlights,
      search jumps, TTS highlight, and resume all agree.
- [ ] Paragraph/Heading/Image is the whole v1 block set. Anything fancier is
      flattened into these or dropped (with the edge-case handling in §6).
- [ ] Parse **lazily per chapter** where practical: load chapter-by-chapter on
      navigation instead of materializing an entire huge book at once (§6 memory risk).

### 4.2 TXT parser first (slice S2)

- [ ] Read the copied `.txt` as text with encoding sniffing (UTF-8 default;
      common legacy encodings fallback — keep it simple, document limits).
- [ ] Split into chapters heuristically: blank-line blocks → paragraphs;
      common chapter-heading patterns (`Chapter N`, `CHAPTER N`, numerals) →
      headings/chapter breaks. No heading found → one chapter (or fixed large
      chunks as chapters — pick one behavior in S2 and document it).
- [ ] TXT proves the whole pipeline early: model → scroll reader → progress →
      per-book settings → bookmarks/highlights anchors — before EPUB complexity.

### 4.3 EPUB parser next (slice S3)

- [ ] Treat `.epub` as a zip. Read `META-INF/container.xml` → OPF path → OPF
      manifest + spine. Title/author/cover from OPF metadata (`dc:title`,
      `dc:creator`, cover image item).
- [ ] For each spine XHTML/HTML item: parse to blocks (§4.1), strip scripts/styles,
      resolve local image references into the extracted cache (§3.3).
- [ ] Extract the cover image to `filesDir` (stable path stored in `books.coverPath`)
      for library grid/list.
- [ ] DRM'd EPUBs and unreadable/corrupt EPUBs are **rejected gracefully** with a
      user-readable message; import either fails cleanly (no half-book in the library)
      or keeps a minimal entry only if a usable spine exists — decided in S3, tested
      with a DRM'd sample if licensing allows a test file, else by synthetic corrupt zip.
- [ ] Fixed-layout EPUBs: text is still extracted per spine item in v1; layout fidelity
      is not promised. If extraction yields near-empty text, show the graceful message
      above rather than a blank reader.

**Dependency decision point (flagged, not yet decided): HTML parsing.**

| Option | Upside | Downside / cost |
| --- | --- | --- |
| **jsoup** (pure-JVM HTML parser) | Robust XHTML handling, tolerant of broken markup, small pure-Java footprint | Adds a dependency against the "avoid deps" rule; must measure APK size in release build before committing |
| Hand-rolled regex/tag stripping | Zero deps, tiny | Brittle on real-world EPUB XHTML (entities, nested tags, malformed markup); high bug tail |

- [ ] **Estimate before deciding:** jsoup is roughly ~400 KB of bytecode (order of
      magnitude; verify with the release APK size check in §6). If the release APK
      stays comfortably under 10 MB **with** jsoup, prefer it; if it threatens the
      budget, fall back to a minimal parser and accept weaker XHTML tolerance.
      Record the measured sizes both ways in the S3 slice report.
- [ ] No other parser/network/image dependencies are planned. Image decoding uses
      framework `BitmapFactory` paths only.

### 4.4 Explicitly rejected for v1

- [ ] **WebView rendering** — rejected: heavy, pagination/highlight-sync is painful,
      text selection belongs to the WebView not our anchor model.
- [ ] **Readium** — rejected for v1: excellent engine, but weight + complexity far
      beyond a < 10 MB, chapter-lazy, anchor-based v1. Revisit only if EPUB edge
      cases prove unmanageable. (Decision recorded here so it isn't re-litigated per slice.)

### 4.5 PDF later — separate fixed-layout mode

- [ ] PDF is **not** a text-model format in v1. If added (S8 decision, §5/§7), it is
      a **separate fixed-layout mode** via Android's built-in `PdfRenderer`
      (framework API, no dependency, no text reflow).
- [ ] Fixed-layout mode is render-only: page images, pan/zoom, page progress.
      Highlights/bookmarks in PDF mode, if ever, are page-number based — a
      different anchor scheme, kept out of the text model.
- [ ] PDF in/out for v1 is an open decision (§7); until decided, the picker accepts
      only `.epub` and `.txt`.

### 4.6 Formats summary

| Format | When | How |
| --- | --- | --- |
| TXT | v1 (S2) | §4.2 parser → text model |
| EPUB (reflowable) | v1 (S3) | §4.3 parser → text model |
| PDF | Later, if decided (S8) | `PdfRenderer` fixed-layout mode (§4.5) |
| FB2 / HTML (single file) | Later, maybe | Only if trivially mapped to the text model; not scheduled |
| MOBI / AZW3 / CBZ | **Out** | Parser/DRM/size costs; revisit only with new evidence |
| MP3 / M4B audiobooks | Later (S7) | `MediaPlayer`, separate player (§2.6) |

---

## 5. Slice roadmap S2–S8

Slice 1 (done, `c43061d`): placeholder scaffold — empty-library home,
Material 3 Expressive shell, zero permissions, cloud CI. Nothing below rewrites
slice 1's constraints (zero permissions, < 10 MB, phone-first, offline).

### Cross-slice rules

- [ ] **i18n:** English strings ship **with each slice** (no hardcoded strings in code —
      everything via `strings.xml`). The other 14 locales are translated in a batch
      **after** the features stabilize. All 15 locales (`en` + 14) is the collection
      target; do not block a feature slice on translations.
- [ ] Every slice: no new permission without updating §6's exception log first;
      release APK size checked on the CI artifact; existing tests still pass;
      docs updated when behavior changes.
- [ ] Cloud builds only; no local Gradle wrapper is introduced by any slice.

### S2 — Navigation shell + library + SAF import + TXT scroll reader

Status: DONE — implemented `0c6b261`, CI success `48817724129` after fix `91d9185`.

Acceptance criteria:

- [ ] Navigation shell (bottom bar / nav rail phone pattern) with Library, Notes
      (placeholder until S4 if needed), Settings destinations — all localized.
- [ ] Library: All + Recent/Continue card + grid/list toggle + sort
      (recent/title/author/progress) + search by title/author (§2.1).
      Empty state from slice 1 remains for an empty library.
- [ ] SAF import: pick `.txt`, copy to `filesDir/books/<uuid>.txt` (§3.1),
      metadata row created, book appears in library; unsupported/corrupt files
      rejected with a readable message, no partial entry.
- [ ] TXT parser (§4.2) → `ParsedBook` text model (§4.1), chapters + paragraphs.
- [ ] Scroll reader (§2.2 MVP subset): continuous scroll, TOC/chapter jump,
      progress %, tap-to-toggle chrome, brightness slider (session-scoped),
      themes Light/Dark/Sepia/OLED + dynamic color, font size / line height /
      margins / alignment, resume at saved anchor.
- [ ] Progress + last-position persisted (§3.2) and restored on reopen.
- [ ] Bookmarks (anchor save/list/jump, minimal form) — full annotations land in S4,
      but the anchor plumbing is proven here.
- [ ] Settings screen: reading defaults (font/theme/brightness) persisted (§2.4).
- [ ] Zero permissions still. `strings.xml` (en) complete for everything added.

### S3 — EPUB parser + covers + TOC

Status: DONE (text-model EPUB, cover extraction to `covers/<id>.cover`, TOC
dialog) — same commits `0c6b261` / `91d9185`, CI `48817724129`.

Acceptance criteria:

- [ ] `.epub` accepted by the picker; copy-to-internal-storage flow (§3.1) for EPUB.
- [ ] EPUB parser (§4.3): container/OPF/spine → chapters of Paragraph/Heading/Image
      blocks; jsoup-or-fallback decision made and recorded with measured APK sizes (§4.3).
- [ ] Metadata (title/author) from OPF; cover extracted, stored, shown in grid/list
      and Continue card; placeholder cover when none exists.
- [ ] TOC/chapter list works for EPUB (spine order; OPF toc/nav if present, else spine titles).
- [ ] Images render from the extracted cache (§3.3); cache cleanup on book removal works.
- [ ] DRM'd/corrupt/fixed-layout edge cases (§6) fail gracefully with a readable message.
- [ ] Scroll reader acceptance from S2 holds for EPUB; resume/progress identical mechanics.
- [ ] Release APK still < 10 MB (CI artifact measured); en strings complete.

### S4 — Bookmarks, highlights, notes hub, export, in-book search

Status: PARTIAL — bookmarks, paragraph highlights, hub, Markdown export done;
in-book full-text search NOT yet implemented.

Acceptance criteria:

- [ ] Full annotation model (§2.3): bookmarks + highlights merged in one table,
      highlights with colors, notes on both, edit/delete from reader.
- [ ] Text selection in reader → highlight (color pick) / add note flows work in
      scroll mode; highlights render stably across reopen (anchor = chapter plain text).
- [ ] Notes hub (§2.3): cross-book list, grouped/filterable by color (and book),
      tap jumps to anchor in the right book/chapter/offset.
- [ ] Export annotations via SAF to `.md` and `.txt`, grouped by book + chapter (§2.3).
- [ ] In-book full-text search (§2.2): query → results (chapter + snippet) → tap
      jumps to match; works for TXT and EPUB.
- [ ] en strings complete; zero permissions still (SAF only).

### S5 — Per-book settings + statistics (simple) + backup/restore

Status: PARTIAL — global reader/TTS settings + backup/restore zip done;
per-book settings and reading stats NOT yet implemented.

Acceptance criteria:

- [ ] Per-book settings remembered (§2.2): font size, line height, margins,
      alignment, theme, brightness override stored per book; "reset to defaults"
      per book available.
- [ ] Simple statistics (§2.7): per-book and total reading time + progress totals,
      local only. (Streaks/goals remain out — §7.)
- [ ] Backup/restore (§3.4): export one zip via SAF (manifest + DB + settings;
      book files optional per §3.4 decision), restore with confirmation and
      graceful failure on bad archives; round-trip test: backup → wipe → restore → library intact.
- [ ] Extracted-cache clear action in Settings (§3.3).
- [ ] About/privacy/licenses screen complete (§2.4).
- [ ] en strings complete; zero permissions still.

### S6 — TTS reader

Status: DONE — system TTS, offline voices, sentence queue + block/sentence
highlight.

Acceptance criteria:

- [ ] System `TextToSpeech` playback (§2.5): sentence-chunked queue from the open
      chapter (continuing across chapters), onDone-driven sentence highlight in reader.
- [ ] Controls: play/pause/stop, prev/next sentence, chapter skip; rate/pitch and
      offline voice selection in Settings (§2.4).
- [ ] Position while listening updates the saved anchor (resume = where TTS stopped).
- [ ] No-device-voice / engine-missing case shows a clear, localized message.
- [ ] Offline voices only; no `INTERNET` permission; no bundled engine/voices; APK size unchanged materially.

### S7 — Audiobook files + background-permission decision

Status: PARTIAL — in-app MP3/M4B player done; background playback/service +
`FOREGROUND_SERVICE_MEDIA_PLAYBACK` permission NOT implemented (undecided).

Acceptance criteria:

- [ ] **Decision first:** accept or reject the `FOREGROUND_SERVICE_MEDIA_PLAYBACK`
      permission exception (§6 log, §7). If rejected → foreground-only playback is
      the shipped scope, stated in the UI/docs. If accepted → exception logged with
      justification before code lands.
- [ ] MP3/M4B import via SAF into internal storage (same copy pattern, §3.1);
      appear in library with duration-based progress; Continue card support.
- [ ] `MediaPlayer` playback (§2.6): play/pause, seek, ±30 s, position remembered
      per file; released correctly on exit (no leaked player).
- [ ] No streaming/network code; en strings complete.

### S8 — PDF mode decision

Status: NOT DONE — undecided, no PDF code.

Acceptance criteria:

- [ ] **Decision first:** PDF in or out (§7). If out → record rationale here and close
      the slice with only docs/tests cleanup. If in → implement §4.5 fixed-layout mode:
- [ ] `PdfRenderer` page rendering (built-in, no dependency), page navigation,
      page-based progress + resume, pinch/pan tolerance.
- [ ] PDF books clearly distinguished in the library (badge; no text-model features
      promised: no reflow, no in-page search/highlight unless later designed).
- [ ] Picker extended to `.pdf` only with this slice; graceful rejection of encrypted/corrupt PDFs.
- [ ] Release APK still < 10 MB; en strings complete.

### After S8 (not scheduled)

- Paged reading mode (after measured pagination proves out, §4/§7) — could slot
  into S3–S8 if a slice finishes early, but it is not promised by any slice above.
- FB2 / single-file HTML import, categories/tags (§7), cloud-TTS opt-in (§2.5),
  tablet/foldable optimization (§6). Each needs its own decision + slice.

---

## 6. Constraints and risks checklist

- [ ] **< 10 MB release APK budget** — watched every slice:
  - [ ] Measure the CI release artifact size per slice; record it in the slice report.
  - [ ] Any new dependency (jsoup decision in S3, §4.3) must show its before/after size.
  - [ ] Release build verification happens on tag via GitHub Actions (cloud only).
- [ ] **Zero-permission exceptions log** — current exceptions: **none**.
  - [ ] App ships with zero permissions through S6.
  - [ ] Future candidate: `FOREGROUND_SERVICE_MEDIA_PLAYBACK` for background
        audiobook playback (S7 decision, §7). It is logged here *before* it can ship,
        with justification. No other permission is anticipated; `INTERNET` would
        additionally require the cloud-TTS opt-in decision (§2.5).
  - [ ] SAF picker, internal storage, system TTS, and `PdfRenderer` need no permissions.
- [ ] **Offline / privacy** — no analytics, ads, trackers, sync, or background
      services by default; data stays local; export is user-initiated (§1, §3.5).
- [ ] **Large-screen non-optimized statement** — tablets/foldables are not yet
      optimized (README already states this; keep that statement accurate per slice).
      Phone-first layouts must not break on large screens, but no tablet design,
      testing, or support promise is made.
- [ ] **No-tablet testing limitation** — CI emulator large-screen configs cannot
      truly validate large-screen UX. Large-screen behavior is therefore a manual
      note only: record what was eyeballed (if anything) and never claim tablet support from CI alone.
- [ ] **EPUB edge cases:**
  - [ ] DRM'd EPUBs rejected gracefully (readable message, no partial library entry) — §4.3.
  - [ ] Fixed-layout EPUBs: text extraction best-effort; empty result → graceful message — §4.3.
  - [ ] Huge books: memory risk — stream/chapter-lazy parsing caution (§4.1); never
        hold a whole giant book's images + text in memory at once; test with an oversized sample if feasible.
  - [ ] Malformed XHTML (common in real EPUBs) is why §4.3 flags the parser decision.
  - [ ] Zip entries with `../` paths or zip bombs: extract defensively into the cache dir (§3.3).
- [ ] **TXT edge cases:** legacy encodings misread (best-effort sniffing, §4.2);
      single-line/no-chapter files; very long lines. Degrade to readable, don't crash.
- [ ] **TTS engine variance:** OEM engines differ in voices, rate/pitch ranges, and
      utterance callback reliability (§2.5). Highlight sync must tolerate late/missing
      `onDone`; unavailable engine/voices must fail with a clear message, not a crash.
- [ ] **Anchor drift:** re-importing a differently-encoded/parsed copy of the "same"
      book can shift `charOffset` anchors (§3.2). Accepted for v1; import is copy-once.
- [ ] **Signing/secrets:** keys stay in `keys/<app>/` locally, never in the repo;
      CI uses GitHub Secrets (§0 table). No passwords in logs, docs, or commits.
- [ ] **No local builds / no wrapper:** all verification is CI (`assembleRelease`);
      slices must not add a local-wrapper assumption.
- [ ] **minSdk 26 floor:** APIs used (SAF, `PdfRenderer`, `TextToSpeech`, framework
      SQLite) must be checked against API 26 behavior; nothing may quietly require
      API 31+ (the Aperire rejection reason, §1).

---

## 7. Open decisions remaining for the user

Short list only — everything else in this plan is decided. Each item can unblock or
reshape the slice noted.

1. **Page-turn default timing** — when should paged mode (after scroll) become
   available/default? Shapes S3–S8 sequencing and the pagination work in §4.
2. **PDF in or out** — ship the §4.5 `PdfRenderer` fixed-layout mode in S8, or
   declare PDF out of scope? (Picker does not accept `.pdf` until decided.)
3. **Categories/tags priority** — keep deferred past v1 (current plan), or pull
   folders/tags/categories into an earlier slice at the cost of other features?
4. **Background-audio permission acceptability** — is the documented
   `FOREGROUND_SERVICE_MEDIA_PLAYBACK` exception (§6) acceptable for S7
   audiobooks, or must playback stay foreground-only?
5. **Statistics / streaks desire** — beyond simple per-book + total time/progress
   (§2.7, post-MVP), are streaks/goals wanted at all, or explicitly never?

---

## Appendix — slice index

| Slice | Theme | § | Status |
| --- | --- | --- | --- |
| S1 (done) | Placeholder scaffold, empty library, zero permissions | §0 | DONE |
| S2 | Navigation shell, library, SAF TXT import, scroll reader | §5 | DONE (`0c6b261`, CI `48817724129` after `91d9185`) |
| S3 | EPUB parser, covers, TOC (parser dependency decision) | §5, §4.3 | DONE — text-model EPUB, cover extraction to `covers/<id>.cover`, TOC dialog (`0c6b261` / `91d9185`) |
| S4 | Annotations, Notes hub, export, in-book search | §5, §2.3 | PARTIAL — bookmarks, paragraph highlights, hub, Markdown export done; in-book full-text search NOT yet implemented |
| S5 | Per-book settings, simple stats, backup/restore | §5, §2.4, §3.4 | PARTIAL — global reader/TTS settings + backup/restore zip done; per-book settings and reading stats NOT yet implemented |
| S6 | System TTS reader | §5, §2.5 | DONE — system TTS, offline voices, sentence queue + block/sentence highlight |
| S7 | Audiobook files + background-permission decision | §5, §2.6 | PARTIAL — in-app MP3/M4B player done; background playback/service + `FOREGROUND_SERVICE_MEDIA_PLAYBACK` permission NOT implemented (undecided) |
| S8 | PDF mode decision (`PdfRenderer`) | §5, §4.5 | NOT DONE — undecided, no PDF code |

Translations: 15 locales complete (`8c13054` + zh dir fix `f5be2d6`, CI
`48823046072`); unit tests in CI (`e2849f0`, 16 tests); release dry-run
verified APK 2064807 bytes (run `48819438353`).
