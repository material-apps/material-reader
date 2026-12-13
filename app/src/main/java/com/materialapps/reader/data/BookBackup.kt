package com.materialapps.reader.data

import android.content.Context
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import org.json.JSONArray
import org.json.JSONObject

/**
 * Whole-library backup as a zip archive (format version 1).
 *
 * Export writes a zip containing:
 * - `backup.json` — one JSON object with format/app/createdAt, settings,
 *   books, bookmarks, highlights, shelves and bookShelves (see the schema
 *   in this KDoc below).
 * - `books/<fileName>` — the book file for every library book whose file
 *   exists (missing files are skipped silently).
 * - `covers/<bookId>.cover` — the deterministic cover at
 *   `filesDir/covers/<bookId>.cover`, plus legacy `covers/<coverFileName>`
 *   entries from `filesDir/books/` when present.
 *
 * `backup.json` schema (v1):
 * ```
 * {
 *  "format": 1, "app": "com.materialapps.reader", "createdAt": <ms>,
 *  "settings": {fontScale, lineHeight, themeMode(name),
 *               brightness(number|null), isScrollMode, ttsRate, ttsPitch,
 *               justifyText, horizontalMarginDp},
 *  "books": [{id, title, author(string|null), format(name), fileName(bare),
 *             coverFileName(string|null), addedAt, lastReadAt(number|null),
 *             progressChapter, progressOffset, progressPercent}],
 *  "bookmarks": [{id, bookId, anchor, excerpt,
 *                 chapterTitle(string|null), createdAt}],
 *  "highlights": [{id, bookId, anchorStart, anchorEnd, text,
 *                  note(string|null), colorIndex, createdAt}],
 *  "shelves": [{id, name, sortOrder, createdAt, pinnedToHome}],
 *  "bookShelves": [{bookId, shelfId}],
 *  "homeShelf": [{kind, id, position}]
 * }
 * ```
 * Nullable fields are written as JSON null ([JSONObject.NULL]).
 *
 * Import is two-phase: the zip entries and `backup.json` are first read and
 * parsed fully into memory models, and only then are book/cover files
 * written and database rows/settings restored. An invalid backup therefore
 * writes nothing. Any structural problem (unreadable zip, missing
 * `backup.json`, wrong format version, malformed JSON, zip-slip entry
 * name, or an entry larger than 50,000,000 bytes) throws
 * `IllegalArgumentException("Invalid backup file")` with the original
 * parse exception preserved as the cause where one exists. Books whose
 * `format` name is unknown are skipped together with their bookmarks and
 * highlights; annotations referencing a non-kept book are skipped.
 * `shelves`/`bookShelves` are optional (older v1 backups without them
 * import as before); assignments referencing a non-kept book, or a shelf
 * absent from the database at restore time, are skipped.
 * `homeShelf` is likewise optional and additive (FORMAT_VERSION stays 1):
 * it carries BOOK entries only — audiobooks are not part of backup v1, so
 * AUDIO home-shelf entries are never exported. When present on import it
 * replaces the existing BOOK home-shelf entries (AUDIO entries untouched);
 * when absent (older backups) the home shelf is left unchanged.
 *
 * Memory caveat (v1): backup.json, book files and cover files are buffered
 * in memory during import so that parsing can complete before any write.
 * Each entry is capped at 50,000,000 bytes, but a backup holding many large
 * books can still use substantial memory. If the write phase itself fails
 * I/O (after a fully valid parse), the restore may be partial.
 *
 * A backup never includes signing keystores, credentials or any other
 * secrets: it contains only library rows, settings and book/cover files.
 *
 * This file performs no Android UI or permission work; callers obtain
 * streams (for example via SAF CreateDocument/OpenDocument) and pass them
 * to [exportBackup] / [importBackup].
 */
object BookBackup {

    const val FORMAT_VERSION = 1

    private const val APP_ID = "com.materialapps.reader"
    private const val MAX_ENTRY_BYTES = 50_000_000L

    /**
     * Writes a v1 zip backup to [output]: `backup.json` plus
     * `books/<fileName>` for every book, `covers/<bookId>.cover` for every
     * existing deterministic cover, and legacy `covers/<coverFileName>`
     * entries. Books/covers whose files are missing are skipped silently.
     */
    fun exportBackup(context: Context, output: OutputStream) {
        var books: List<Book> = emptyList()
        var bookmarks: List<Bookmark> = emptyList()
        var highlights: List<Highlight> = emptyList()
        var shelves: List<Shelf> = emptyList()
        var bookShelfAssignments: List<Pair<String, String>> = emptyList()
        var homeShelfEntries: List<HomeShelfEntry> = emptyList()
        LibraryStore(context).use { store ->
            books = store.listBooks("", BookSort.RECENT)
            bookmarks = store.allBookmarks()
            highlights = store.allHighlights()
            shelves = store.listShelves()
            homeShelfEntries = store.homeShelfEntries()
            val assignments = mutableListOf<Pair<String, String>>()
            for (book in books) {
                for (shelfId in store.shelfIdsForBook(book.id)) {
                    assignments.add(book.id to shelfId)
                }
            }
            bookShelfAssignments = assignments
        }
        val settings = ReaderSettingsStore(context).load()

        val settingsJson = JSONObject().apply {
            put("fontScale", settings.fontScale.toDouble())
            put("lineHeight", settings.lineHeight.toDouble())
            put("themeMode", settings.themeMode.name)
            val brightness = settings.brightness
            if (brightness == null) {
                put("brightness", JSONObject.NULL)
            } else {
                put("brightness", brightness.toDouble())
            }
            put("isScrollMode", settings.isScrollMode)
            put("ttsRate", settings.ttsRate.toDouble())
            put("ttsPitch", settings.ttsPitch.toDouble())
            put("justifyText", settings.justifyText)
            put("horizontalMarginDp", settings.horizontalMarginDp.toDouble())
        }

        val booksJson = JSONArray()
        for (book in books) {
            val bookJson = JSONObject().apply {
                put("id", book.id)
                put("title", book.title)
                val author = book.author
                if (author == null) put("author", JSONObject.NULL) else put("author", author)
                put("format", book.format.name)
                put("fileName", File(book.fileName).name)
                val cover = book.coverFileName
                if (cover == null) {
                    put("coverFileName", JSONObject.NULL)
                } else {
                    put("coverFileName", File(cover).name)
                }
                put("addedAt", book.addedAt)
                val lastReadAt = book.lastReadAt
                if (lastReadAt == null) {
                    put("lastReadAt", JSONObject.NULL)
                } else {
                    put("lastReadAt", lastReadAt)
                }
                put("progressChapter", book.progressChapter)
                put("progressOffset", book.progressOffset)
                put("progressPercent", book.progressPercent.toDouble())
            }
            booksJson.put(bookJson)
        }

        val bookmarksJson = JSONArray()
        for (bookmark in bookmarks) {
            val bookmarkJson = JSONObject().apply {
                put("id", bookmark.id)
                put("bookId", bookmark.bookId)
                put("anchor", bookmark.anchor)
                put("excerpt", bookmark.excerpt)
                val chapterTitle = bookmark.chapterTitle
                if (chapterTitle == null) {
                    put("chapterTitle", JSONObject.NULL)
                } else {
                    put("chapterTitle", chapterTitle)
                }
                put("createdAt", bookmark.createdAt)
            }
            bookmarksJson.put(bookmarkJson)
        }

        val highlightsJson = JSONArray()
        for (highlight in highlights) {
            val highlightJson = JSONObject().apply {
                put("id", highlight.id)
                put("bookId", highlight.bookId)
                put("anchorStart", highlight.anchorStart)
                put("anchorEnd", highlight.anchorEnd)
                put("text", highlight.text)
                val note = highlight.note
                if (note == null) put("note", JSONObject.NULL) else put("note", note)
                put("colorIndex", highlight.colorIndex)
                put("createdAt", highlight.createdAt)
            }
            highlightsJson.put(highlightJson)
        }

        val shelvesJson = JSONArray()
        for (shelf in shelves) {
            val shelfJson = JSONObject().apply {
                put("id", shelf.id)
                put("name", shelf.name)
                put("sortOrder", shelf.sortOrder)
                put("createdAt", shelf.createdAt)
                put("pinnedToHome", shelf.pinnedToHome)
            }
            shelvesJson.put(shelfJson)
        }

        val bookShelvesJson = JSONArray()
        for ((bookId, shelfId) in bookShelfAssignments) {
            val assignmentJson = JSONObject().apply {
                put("bookId", bookId)
                put("shelfId", shelfId)
            }
            bookShelvesJson.put(assignmentJson)
        }

        // Home shelf carries BOOK entries only: audiobooks are not part of
        // backup v1, so AUDIO entries are excluded from export.
        val homeShelfJson = JSONArray()
        for (entry in homeShelfEntries) {
            if (entry.kind != HomeShelfKind.BOOK) continue
            val entryJson = JSONObject().apply {
                put("kind", entry.kind.name)
                put("id", entry.itemId)
                put("position", entry.position)
            }
            homeShelfJson.put(entryJson)
        }

        val root = JSONObject().apply {
            put("format", FORMAT_VERSION)
            put("app", APP_ID)
            put("createdAt", System.currentTimeMillis())
            put("settings", settingsJson)
            put("books", booksJson)
            put("bookmarks", bookmarksJson)
            put("highlights", highlightsJson)
            put("shelves", shelvesJson)
            put("bookShelves", bookShelvesJson)
            put("homeShelf", homeShelfJson)
        }

        val usedEntries = mutableSetOf<String>()
        ZipOutputStream(output).use { zip ->
            usedEntries.add("backup.json")
            zip.putNextEntry(ZipEntry("backup.json"))
            zip.write(root.toString().toByteArray(Charsets.UTF_8))
            zip.closeEntry()

            for (book in books) {
                val file = BookImporter.bookFile(context, book)
                if (!file.isFile) continue
                val bareName = File(book.fileName).name
                if (bareName.isEmpty()) continue
                val entryName = "books/$bareName"
                if (entryName in usedEntries) continue
                usedEntries.add(entryName)
                zip.putNextEntry(ZipEntry(entryName))
                file.inputStream().use { input -> copyStreaming(input, zip) }
                zip.closeEntry()
            }

            for (book in books) {
                val deterministicEntry = "covers/${book.id}.cover"
                val deterministic = File(context.filesDir, "covers/${book.id}.cover")
                if (deterministic.isFile && deterministicEntry !in usedEntries) {
                    usedEntries.add(deterministicEntry)
                    zip.putNextEntry(ZipEntry(deterministicEntry))
                    deterministic.inputStream().use { input -> copyStreaming(input, zip) }
                    zip.closeEntry()
                }
                book.coverFileName?.let { cover ->
                    val bare = File(cover).name
                    if (bare.isEmpty()) return@let
                    val legacy = File(context.filesDir, "books/$bare")
                    val legacyEntry = "covers/$bare"
                    if (legacy.isFile && legacyEntry !in usedEntries &&
                        legacyEntry != deterministicEntry
                    ) {
                        usedEntries.add(legacyEntry)
                        zip.putNextEntry(ZipEntry(legacyEntry))
                        legacy.inputStream().use { input -> copyStreaming(input, zip) }
                        zip.closeEntry()
                    }
                }
            }
        }
    }

    /**
     * Restores a v1 zip backup from [input]: book files, cover files,
     * database rows (CONFLICT_REPLACE, so restoring over an existing book
     * overwrites it) and reader settings. Throws
     * `IllegalArgumentException("Invalid backup file")` on any structural
     * problem; see the type KDoc for the two-phase behavior.
     */
    fun importBackup(context: Context, input: InputStream) {
        // Phase 1: read the zip fully into memory. Nothing is written yet.
        var backupJsonBytes: ByteArray? = null
        val bookFiles = mutableMapOf<String, ByteArray>()
        val coverFiles = mutableMapOf<String, ByteArray>()
        try {
            ZipInputStream(input).use { zip ->
                var entry = zip.nextEntry
                while (entry != null) {
                    val name = entry.name
                    // Zip-slip guard: never trust entry names with parents.
                    if (name.contains("..") || name.startsWith("/")) {
                        throw IllegalArgumentException("Invalid backup file")
                    }
                    when {
                        name == "backup.json" -> backupJsonBytes = readEntryCapped(zip)
                        name.startsWith("books/") -> {
                            val bareName = File(name).name
                            if (bareName.isNotEmpty()) {
                                bookFiles[bareName] = readEntryCapped(zip)
                            }
                        }
                        name.startsWith("covers/") -> {
                            val bareName = File(name).name
                            if (bareName.isNotEmpty()) {
                                coverFiles[bareName] = readEntryCapped(zip)
                            }
                        }
                        else -> Unit
                    }
                    entry = zip.nextEntry
                }
            }
        } catch (e: IllegalArgumentException) {
            throw e
        } catch (e: Exception) {
            throw IllegalArgumentException("Invalid backup file", e)
        }

        // Phase 2: parse backup.json fully into models. Still no writes.
        val keptBooks = mutableListOf<Book>()
        val keptBookmarks = mutableListOf<Bookmark>()
        val keptHighlights = mutableListOf<Highlight>()
        val keptShelves = mutableListOf<Shelf>()
        val shelfAssignmentsByBook = linkedMapOf<String, MutableList<String>>()
        var parsedHomeShelfEntries: List<HomeShelfEntry>? = null
        var parsedSettings: ReaderSettings? = null
        try {
            val jsonBytes = backupJsonBytes
                ?: throw IllegalArgumentException("Invalid backup file")
            val root = JSONObject(jsonBytes.toString(Charsets.UTF_8))
            if (root.optInt("format", -1) != FORMAT_VERSION) {
                throw IllegalArgumentException("Invalid backup file")
            }

            val keptBookIds = mutableSetOf<String>()
            val booksArray = root.optJSONArray("books") ?: JSONArray()
            for (i in 0 until booksArray.length()) {
                val obj = booksArray.getJSONObject(i)
                val format = runCatching {
                    BookFormat.valueOf(obj.getString("format"))
                }.getOrNull() ?: continue
                val fileName = File(obj.getString("fileName")).name
                if (fileName.isEmpty()) continue
                val coverRaw = optNullableString(obj, "coverFileName")
                val book = Book(
                    id = obj.getString("id"),
                    title = obj.getString("title"),
                    author = optNullableString(obj, "author"),
                    format = format,
                    fileName = fileName,
                    coverFileName = coverRaw?.let {
                        File(it).name.takeIf { bare -> bare.isNotEmpty() }
                    },
                    addedAt = obj.getLong("addedAt"),
                    lastReadAt = optNullableLong(obj, "lastReadAt"),
                    progressChapter = obj.getInt("progressChapter"),
                    progressOffset = obj.getInt("progressOffset"),
                    progressPercent = obj.getDouble("progressPercent").toFloat()
                )
                keptBooks.add(book)
                keptBookIds.add(book.id)
            }

            val bookmarksArray = root.optJSONArray("bookmarks") ?: JSONArray()
            for (i in 0 until bookmarksArray.length()) {
                val obj = bookmarksArray.getJSONObject(i)
                val bookId = obj.getString("bookId")
                if (bookId !in keptBookIds) continue
                keptBookmarks.add(
                    Bookmark(
                        id = obj.getString("id"),
                        bookId = bookId,
                        anchor = obj.getString("anchor"),
                        excerpt = obj.getString("excerpt"),
                        chapterTitle = optNullableString(obj, "chapterTitle"),
                        createdAt = obj.getLong("createdAt")
                    )
                )
            }

            val highlightsArray = root.optJSONArray("highlights") ?: JSONArray()
            for (i in 0 until highlightsArray.length()) {
                val obj = highlightsArray.getJSONObject(i)
                val bookId = obj.getString("bookId")
                if (bookId !in keptBookIds) continue
                keptHighlights.add(
                    Highlight(
                        id = obj.getString("id"),
                        bookId = bookId,
                        anchorStart = obj.getString("anchorStart"),
                        anchorEnd = obj.getString("anchorEnd"),
                        text = obj.getString("text"),
                        note = optNullableString(obj, "note"),
                        colorIndex = obj.getInt("colorIndex"),
                        createdAt = obj.getLong("createdAt")
                    )
                )
            }

            // Optional in v1: absent (older backups) -> no shelves restored.
            // Entries are parsed strictly like bookmarks/highlights, so a
            // malformed entry fails the whole import as invalid; unknown
            // book references are skipped below.
            val shelvesArray = root.optJSONArray("shelves") ?: JSONArray()
            for (i in 0 until shelvesArray.length()) {
                val obj = shelvesArray.getJSONObject(i)
                keptShelves.add(
                    Shelf(
                        id = obj.getString("id"),
                        name = obj.getString("name"),
                        sortOrder = obj.getInt("sortOrder"),
                        createdAt = obj.getLong("createdAt"),
                        pinnedToHome = obj.optBoolean("pinnedToHome", false)
                    )
                )
            }

            val bookShelvesArray = root.optJSONArray("bookShelves") ?: JSONArray()
            for (i in 0 until bookShelvesArray.length()) {
                val obj = bookShelvesArray.getJSONObject(i)
                val bookId = obj.getString("bookId")
                if (bookId !in keptBookIds) continue
                val shelfId = obj.getString("shelfId")
                // Shelf existence is enforced at write time by
                // setBookShelves (after shelves are upserted), mirroring
                // the unknown-reference skip for annotations.
                shelfAssignmentsByBook.getOrPut(bookId) { mutableListOf() }
                    .add(shelfId)
            }

            // Optional/additive in v1: absent (older backups) -> home shelf
            // untouched at write time. Entries are parsed strictly like
            // shelves (kind/id/position via getString/getInt, so a malformed
            // entry fails the whole import as invalid), then filtered to
            // BOOK entries referencing kept books and sorted by position.
            root.optJSONArray("homeShelf")?.let { homeShelfArray ->
                val entries = mutableListOf<HomeShelfEntry>()
                for (i in 0 until homeShelfArray.length()) {
                    val obj = homeShelfArray.getJSONObject(i)
                    // Strict fields first (missing/wrong-type -> invalid
                    // backup); unknown kind names are then skipped, like
                    // unknown book formats.
                    val kindName = obj.getString("kind")
                    val id = obj.getString("id")
                    val position = obj.getInt("position")
                    val kind = runCatching {
                        HomeShelfKind.valueOf(kindName)
                    }.getOrNull() ?: continue
                    if (kind != HomeShelfKind.BOOK) continue
                    if (id !in keptBookIds) continue
                    entries.add(HomeShelfEntry(kind = kind, itemId = id, position = position))
                }
                parsedHomeShelfEntries = entries
                    .sortedWith(
                        compareBy<HomeShelfEntry> { it.position }
                            .thenBy { it.kind.name }
                            .thenBy { it.itemId }
                    )
                    .distinctBy { it.itemId }
            }

            if (root.has("settings") && !root.isNull("settings")) {
                val obj = root.getJSONObject("settings")
                val themeMode = runCatching {
                    ReaderThemeMode.valueOf(obj.getString("themeMode"))
                }.getOrDefault(ReaderThemeMode.SYSTEM)
                val brightness: Float? =
                    if (!obj.has("brightness") || obj.isNull("brightness")) {
                        null
                    } else {
                        obj.getDouble("brightness").toFloat()
                    }
                parsedSettings = ReaderSettings(
                    fontScale = obj.optDouble("fontScale", 1.0).toFloat(),
                    lineHeight = obj.optDouble("lineHeight", 1.6).toFloat(),
                    themeMode = themeMode,
                    brightness = brightness,
                    isScrollMode = obj.optBoolean("isScrollMode", true),
                    ttsRate = obj.optDouble("ttsRate", 1.0).toFloat(),
                    ttsPitch = obj.optDouble("ttsPitch", 1.0).toFloat(),
                    justifyText = obj.optBoolean("justifyText", false),
                    horizontalMarginDp = obj.optDouble("horizontalMarginDp", 24.0)
                        .toFloat().coerceIn(16f, 48f)
                )
            }
        } catch (e: IllegalArgumentException) {
            throw e
        } catch (e: Exception) {
            throw IllegalArgumentException("Invalid backup file", e)
        }

        // Phase 3: write files, then DB rows and settings. I/O failures
        // here propagate as-is; a failure mid-phase may leave a partial
        // restore (structural problems above leave nothing written).
        val booksDir = File(context.filesDir, "books")
        for (book in keptBooks) {
            val bytes = bookFiles[book.fileName] ?: continue
            booksDir.mkdirs()
            FileOutputStream(File(booksDir, book.fileName)).use { it.write(bytes) }
        }

        // Covers restore to filesDir/covers/<bare entry name> for kept books;
        // deterministic covers (covers/<bookId>.cover) are independent of legacy coverFileName.
        val keptCoverNames = mutableSetOf<String>()
        for (book in keptBooks) {
            book.coverFileName?.let { keptCoverNames.add(it) }
            keptCoverNames.add("${book.id}.cover")
        }
        val coversDir = File(context.filesDir, "covers")
        for ((bareName, bytes) in coverFiles) {
            if (bareName.isEmpty() || bareName !in keptCoverNames) continue
            coversDir.mkdirs()
            FileOutputStream(File(coversDir, bareName)).use { it.write(bytes) }
        }

        LibraryStore(context).use { store ->
            for (book in keptBooks) store.insertBook(book)
            // Replace-to-match-backup semantics for BOOK home-shelf entries
            // when the backup carries homeShelf (absent -> untouched, and
            // AUDIO entries are never touched by restore): clear existing
            // BOOK entries, then re-add in backed-up position order.
            parsedHomeShelfEntries?.let { backupEntries ->
                val existingBookEntries = store.homeShelfEntries()
                    .filter { it.kind == HomeShelfKind.BOOK }
                for (entry in existingBookEntries) {
                    store.removeFromHomeShelf(entry.kind, entry.itemId)
                }
                for (entry in backupEntries) {
                    store.addToHomeShelf(entry.kind, entry.itemId)
                }
            }
            for (shelf in keptShelves) store.upsertShelf(shelf)
            for ((bookId, shelfIds) in shelfAssignmentsByBook) {
                store.setBookShelves(bookId, shelfIds)
            }
            for (bookmark in keptBookmarks) store.addBookmark(bookmark)
            for (highlight in keptHighlights) store.addHighlight(highlight)
        }

        parsedSettings?.let { ReaderSettingsStore(context).save(it) }
    }

    private fun copyStreaming(input: InputStream, output: OutputStream) {
        val buffer = ByteArray(8192)
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            output.write(buffer, 0, read)
        }
    }

    private fun readEntryCapped(input: InputStream): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        var total = 0L
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            total += read
            if (total > MAX_ENTRY_BYTES) {
                throw IllegalArgumentException("Invalid backup file")
            }
            out.write(buffer, 0, read)
        }
        return out.toByteArray()
    }

    private fun optNullableString(obj: JSONObject, key: String): String? {
        return if (!obj.has(key) || obj.isNull(key)) null else obj.getString(key)
    }

    private fun optNullableLong(obj: JSONObject, key: String): Long? {
        return if (!obj.has(key) || obj.isNull(key)) null else obj.getLong(key)
    }
}
