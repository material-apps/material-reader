package com.materialapps.reader.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import org.json.JSONArray
import java.io.Closeable
import java.util.UUID

/**
 * SQLite-backed library store (framework SQLiteOpenHelper, no ORM).
 * IDs are supplied by the caller (UUID strings). All queries are parameterized.
 */
class LibraryStore(context: Context) : Closeable {

    private inner class Helper(appContext: Context) :
        SQLiteOpenHelper(appContext, DATABASE_NAME, null, DATABASE_VERSION) {

        override fun onConfigure(db: SQLiteDatabase) {
            super.onConfigure(db)
            db.setForeignKeyConstraintsEnabled(true)
        }

        override fun onCreate(db: SQLiteDatabase) {
            db.execSQL(
                """CREATE TABLE books (
                    id TEXT PRIMARY KEY,
                    title TEXT NOT NULL,
                    author TEXT,
                    format TEXT NOT NULL,
                    file_name TEXT NOT NULL,
                    cover_file_name TEXT,
                    added_at INTEGER NOT NULL,
                    last_read_at INTEGER,
                    progress_chapter INTEGER NOT NULL,
                    progress_offset INTEGER NOT NULL,
                    progress_percent REAL NOT NULL
                )"""
            )
            db.execSQL(
                """CREATE TABLE bookmarks (
                    id TEXT PRIMARY KEY,
                    book_id TEXT NOT NULL,
                    anchor TEXT NOT NULL,
                    excerpt TEXT NOT NULL,
                    chapter_title TEXT,
                    created_at INTEGER NOT NULL
                )"""
            )
            db.execSQL(
                """CREATE TABLE highlights (
                    id TEXT PRIMARY KEY,
                    book_id TEXT NOT NULL,
                    anchor_start TEXT NOT NULL,
                    anchor_end TEXT NOT NULL,
                    "text" TEXT NOT NULL,
                    note TEXT,
                    color_index INTEGER NOT NULL,
                    created_at INTEGER NOT NULL
                )"""
            )
            db.execSQL(CREATE_BOOK_INFO_CACHE)
            db.execSQL(CREATE_SHELVES)
            db.execSQL(CREATE_BOOK_SHELVES)
            db.execSQL(CREATE_HOME_SHELF_ITEMS)
            createSessionsTable(db)
            createAudioTables(db)
            db.execSQL("CREATE INDEX idx_bookmarks_book ON bookmarks (book_id, created_at)")
            db.execSQL("CREATE INDEX idx_highlights_book ON highlights (book_id, created_at)")
        }

        private fun createSessionsTable(db: SQLiteDatabase) {
            db.execSQL(CREATE_READING_SESSIONS)
            db.execSQL(CREATE_INDEX_SESSIONS_BOOK)
        }

        private fun createAudioTables(db: SQLiteDatabase) {
            db.execSQL(CREATE_AUDIO_BOOKS)
            db.execSQL(CREATE_AUDIO_FILES)
            db.execSQL(CREATE_INDEX_AUDIO_FILES_BOOK)
            db.execSQL(CREATE_AUDIO_BOOKMARKS)
            db.execSQL(CREATE_INDEX_AUDIO_BOOKMARKS_BOOK)
        }

        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
            // Non-destructive: v2 only adds book_info_cache, v3 only adds
            // shelves/book_shelves, v4 only adds reading_sessions, v5 only
            // adds audio_books/audio_files/audio_bookmarks, v6 only adds
            // shelves.pinned_to_home, v7 only adds home_shelf_items.
            // (v1 previously dropped all tables here,
            // losing user data; never do that again.)
            if (oldVersion < 2) {
                db.execSQL(CREATE_BOOK_INFO_CACHE)
            }
            if (oldVersion < 3) {
                // CREATE_SHELVES already includes pinned_to_home at v6, so
                // the v6 ALTER below must be skipped on this path.
                db.execSQL(CREATE_SHELVES)
                db.execSQL(CREATE_BOOK_SHELVES)
            } else if (oldVersion < 6) {
                db.execSQL("ALTER TABLE shelves ADD COLUMN pinned_to_home INTEGER NOT NULL DEFAULT 0")
            }
            if (oldVersion < 4) {
                createSessionsTable(db)
            }
            if (oldVersion < 5) {
                createAudioTables(db)
            }
            if (oldVersion < 7) {
                db.execSQL(CREATE_HOME_SHELF_ITEMS)
            }
        }
    }

    private val helper = Helper(context.applicationContext)

    override fun close() {
        helper.close()
    }

    fun listBooks(
        query: String = "",
        sort: BookSort = BookSort.RECENT,
        shelfId: String? = null
    ): List<Book> {
        val trimmed = query.trim()
        val orderBy = when (sort) {
            BookSort.RECENT ->
                "last_read_at IS NULL ASC, last_read_at DESC, added_at DESC"
            BookSort.TITLE ->
                "(CASE WHEN lower(title) LIKE 'the %' THEN substr(title, 5) " +
                    "WHEN lower(title) LIKE 'an %' THEN substr(title, 4) " +
                    "WHEN lower(title) LIKE 'a %' THEN substr(title, 3) " +
                    "ELSE title END) COLLATE NOCASE ASC, " +
                    "title COLLATE NOCASE ASC, " +
                    "CASE WHEN author IS NULL OR TRIM(author) = '' THEN 1 ELSE 0 END ASC, " +
                    "author COLLATE NOCASE ASC"
            BookSort.AUTHOR ->
                "CASE WHEN author IS NULL OR TRIM(author) = '' THEN 1 ELSE 0 END ASC, " +
                    "author COLLATE NOCASE ASC, title COLLATE NOCASE ASC"
            BookSort.PROGRESS ->
                "progress_percent DESC, title COLLATE NOCASE ASC"
        }
        val conditions = mutableListOf<String>()
        val conditionArgs = mutableListOf<String>()
        if (trimmed.isNotEmpty()) {
            val pattern = likePattern(trimmed)
            conditions.add("(title LIKE ? ESCAPE '\\' OR author LIKE ? ESCAPE '\\')")
            conditionArgs.add(pattern)
            conditionArgs.add(pattern)
        }
        if (shelfId != null) {
            conditions.add("book_shelves.shelf_id = ?")
            conditionArgs.add(shelfId)
        }
        val selection = conditions.takeIf { it.isNotEmpty() }?.joinToString(" AND ")
        val selectionArgs =
            conditionArgs.takeIf { it.isNotEmpty() }?.toTypedArray()
        val fromTable = if (shelfId == null) {
            TABLE_BOOKS
        } else {
            "$TABLE_BOOKS INNER JOIN $TABLE_BOOK_SHELVES " +
                "ON books.id = book_shelves.book_id"
        }

        val result = mutableListOf<Book>()
        helper.readableDatabase.query(
            fromTable, null, selection, selectionArgs, null, null, orderBy
        ).use { cursor ->
            while (cursor.moveToNext()) {
                result.add(cursor.toBook())
            }
        }
        return result
    }

    fun bookById(id: String): Book? {
        var found: Book? = null
        helper.readableDatabase.query(
            TABLE_BOOKS, null, "id = ?", arrayOf(id), null, null, null, "1"
        ).use { cursor ->
            if (cursor.moveToFirst()) {
                found = cursor.toBook()
            }
        }
        return found
    }

    fun insertBook(book: Book) {
        helper.writableDatabase.insertWithOnConflict(
            TABLE_BOOKS, null, book.toValues(), SQLiteDatabase.CONFLICT_REPLACE
        )
    }

    fun updateProgress(id: String, chapter: Int, offset: Int, percent: Float, at: Long = System.currentTimeMillis()) {
        val values = ContentValues().apply {
            put(COL_PROGRESS_CHAPTER, chapter)
            put(COL_PROGRESS_OFFSET, offset)
            put(COL_PROGRESS_PERCENT, percent)
            put(COL_LAST_READ_AT, at)
        }
        helper.writableDatabase.update(TABLE_BOOKS, values, "id = ?", arrayOf(id))
    }

    fun deleteBook(id: String): Boolean {
        val db = helper.writableDatabase
        var deleted = false
        db.beginTransaction()
        try {
            db.delete(TABLE_BOOKMARKS, "book_id = ?", arrayOf(id))
            db.delete(TABLE_HIGHLIGHTS, "book_id = ?", arrayOf(id))
            db.delete(TABLE_BOOK_INFO_CACHE, "book_id = ?", arrayOf(id))
            db.delete(TABLE_BOOK_SHELVES, "book_id = ?", arrayOf(id))
            db.delete(
                TABLE_HOME_SHELF_ITEMS, "kind = ? AND item_id = ?",
                arrayOf(HomeShelfKind.BOOK.name, id)
            )
            deleted = db.delete(TABLE_BOOKS, "id = ?", arrayOf(id)) > 0
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return deleted
    }

    // ---- shelves ----

    fun listShelves(): List<Shelf> {
        val result = mutableListOf<Shelf>()
        helper.readableDatabase.query(
            TABLE_SHELVES, null, null, null, null, null,
            "sort_order ASC, name COLLATE NOCASE ASC"
        ).use { cursor ->
            while (cursor.moveToNext()) {
                result.add(cursor.toShelf())
            }
        }
        return result
    }

    fun shelfById(id: String): Shelf? {
        var found: Shelf? = null
        helper.readableDatabase.query(
            TABLE_SHELVES, null, "id = ?", arrayOf(id), null, null, null, "1"
        ).use { cursor ->
            if (cursor.moveToFirst()) {
                found = cursor.toShelf()
            }
        }
        return found
    }

    fun createShelf(name: String): Shelf {
        val db = helper.writableDatabase
        var created: Shelf? = null
        db.beginTransaction()
        try {
            var nextSortOrder = 0
            db.rawQuery(
                "SELECT COALESCE(MAX(sort_order), -1) + 1 FROM shelves", null
            ).use { cursor ->
                if (cursor.moveToFirst()) {
                    nextSortOrder = cursor.getInt(0)
                }
            }
            val shelf = Shelf(
                id = UUID.randomUUID().toString(),
                name = name,
                sortOrder = nextSortOrder,
                createdAt = System.currentTimeMillis()
            )
            db.insert(TABLE_SHELVES, null, shelf.toValues())
            created = shelf
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return checkNotNull(created)
    }

    fun upsertShelf(shelf: Shelf) {
        // ON CONFLICT DO UPDATE (not REPLACE) to avoid FK cascade deleting book_shelves child rows.
        helper.writableDatabase.execSQL(
            "INSERT INTO shelves(id,name,sort_order,created_at,pinned_to_home) VALUES(?,?,?,?,?) " +
                "ON CONFLICT(id) DO UPDATE SET name=excluded.name, " +
                "sort_order=excluded.sort_order, created_at=excluded.created_at, " +
                "pinned_to_home=excluded.pinned_to_home",
            arrayOf<Any>(
                shelf.id, shelf.name, shelf.sortOrder, shelf.createdAt,
                if (shelf.pinnedToHome) 1 else 0
            )
        )
    }

    fun setShelfPinned(id: String, pinned: Boolean): Boolean {
        val values = ContentValues().apply {
            put(COL_SHELF_PINNED_TO_HOME, if (pinned) 1 else 0)
        }
        return helper.writableDatabase.update(
            TABLE_SHELVES, values, "id = ?", arrayOf(id)
        ) > 0
    }

    fun renameShelf(id: String, name: String): Boolean {
        val values = ContentValues().apply {
            put(COL_SHELF_NAME, name)
        }
        return helper.writableDatabase.update(
            TABLE_SHELVES, values, "id = ?", arrayOf(id)
        ) > 0
    }

    fun deleteShelf(id: String): Boolean {
        val db = helper.writableDatabase
        var deleted = false
        db.beginTransaction()
        try {
            db.delete(TABLE_BOOK_SHELVES, "shelf_id = ?", arrayOf(id))
            deleted = db.delete(TABLE_SHELVES, "id = ?", arrayOf(id)) > 0
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return deleted
    }

    fun setBookShelves(bookId: String, shelfIds: List<String>) {
        val distinctShelfIds = shelfIds.distinct()
        val db = helper.writableDatabase
        db.beginTransaction()
        try {
            db.delete(TABLE_BOOK_SHELVES, "book_id = ?", arrayOf(bookId))
            if (distinctShelfIds.isNotEmpty()) {
                val placeholders = distinctShelfIds.joinToString(",") { "?" }
                val existingShelfIds = mutableSetOf<String>()
                db.rawQuery(
                    "SELECT id FROM shelves WHERE id IN ($placeholders)",
                    distinctShelfIds.toTypedArray()
                ).use { cursor ->
                    while (cursor.moveToNext()) {
                        existingShelfIds.add(cursor.getString(0))
                    }
                }
                for (shelfId in distinctShelfIds) {
                    if (shelfId !in existingShelfIds) continue
                    val values = ContentValues().apply {
                        put(COL_BOOK_SHELVES_BOOK_ID, bookId)
                        put(COL_BOOK_SHELVES_SHELF_ID, shelfId)
                    }
                    db.insert(TABLE_BOOK_SHELVES, null, values)
                }
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun shelfIdsForBook(bookId: String): List<String> {
        val result = mutableListOf<String>()
        helper.readableDatabase.rawQuery(
            "SELECT book_shelves.shelf_id FROM book_shelves " +
                "INNER JOIN shelves ON shelves.id = book_shelves.shelf_id " +
                "WHERE book_shelves.book_id = ? " +
                "ORDER BY shelves.sort_order ASC, shelves.name COLLATE NOCASE ASC",
            arrayOf(bookId)
        ).use { cursor ->
            while (cursor.moveToNext()) {
                result.add(cursor.getString(0))
            }
        }
        return result
    }

    fun shelfCounts(): Map<String, Int> {
        val result = mutableMapOf<String, Int>()
        helper.readableDatabase.rawQuery(
            "SELECT shelf_id, COUNT(*) FROM book_shelves GROUP BY shelf_id",
            null
        ).use { cursor ->
            while (cursor.moveToNext()) {
                val shelfId = cursor.getString(0)
                val count = cursor.getInt(1)
                if (shelfId != null && count > 0) {
                    result[shelfId] = count
                }
            }
        }
        return result
    }

    fun getBookInfoCache(bookId: String): BookInfoCache? {
        var found: BookInfoCache? = null
        helper.readableDatabase.query(
            TABLE_BOOK_INFO_CACHE, null, "book_id = ?", arrayOf(bookId), null, null, null, "1"
        ).use { cursor ->
            if (cursor.moveToFirst()) {
                found = cursor.toBookInfoCache()
            }
        }
        return found
    }

    fun upsertBookInfoCache(info: BookInfoCache) {
        helper.writableDatabase.insertWithOnConflict(
            TABLE_BOOK_INFO_CACHE, null, info.toValues(), SQLiteDatabase.CONFLICT_REPLACE
        )
    }

    fun addBookmark(b: Bookmark) {
        helper.writableDatabase.insertWithOnConflict(
            TABLE_BOOKMARKS, null, b.toValues(), SQLiteDatabase.CONFLICT_REPLACE
        )
    }

    fun bookmarksForBook(bookId: String): List<Bookmark> {
        val result = mutableListOf<Bookmark>()
        helper.readableDatabase.query(
            TABLE_BOOKMARKS, null, "book_id = ?", arrayOf(bookId),
            null, null, "created_at DESC"
        ).use { cursor ->
            while (cursor.moveToNext()) {
                result.add(cursor.toBookmark())
            }
        }
        return result
    }

    fun allBookmarks(): List<Bookmark> {
        val result = mutableListOf<Bookmark>()
        helper.readableDatabase.query(
            TABLE_BOOKMARKS, null, null, null, null, null, "created_at DESC"
        ).use { cursor ->
            while (cursor.moveToNext()) {
                result.add(cursor.toBookmark())
            }
        }
        return result
    }

    fun deleteBookmark(id: String): Boolean {
        return helper.writableDatabase.delete(TABLE_BOOKMARKS, "id = ?", arrayOf(id)) > 0
    }

    fun addHighlight(h: Highlight) {
        helper.writableDatabase.insertWithOnConflict(
            TABLE_HIGHLIGHTS, null, h.toValues(), SQLiteDatabase.CONFLICT_REPLACE
        )
    }

    fun highlightsForBook(bookId: String): List<Highlight> {
        val result = mutableListOf<Highlight>()
        helper.readableDatabase.query(
            TABLE_HIGHLIGHTS, null, "book_id = ?", arrayOf(bookId),
            null, null, "created_at DESC"
        ).use { cursor ->
            while (cursor.moveToNext()) {
                result.add(cursor.toHighlight())
            }
        }
        return result
    }

    fun allHighlights(): List<Highlight> {
        val result = mutableListOf<Highlight>()
        helper.readableDatabase.query(
            TABLE_HIGHLIGHTS, null, null, null, null, null, "created_at DESC"
        ).use { cursor ->
            while (cursor.moveToNext()) {
                result.add(cursor.toHighlight())
            }
        }
        return result
    }

    fun updateHighlight(h: Highlight): Boolean {
        return helper.writableDatabase.update(
            TABLE_HIGHLIGHTS, h.toValues(), "id = ?", arrayOf(h.id)
        ) > 0
    }

    fun deleteHighlight(id: String): Boolean {
        return helper.writableDatabase.delete(TABLE_HIGHLIGHTS, "id = ?", arrayOf(id)) > 0
    }

    // ---- reading sessions ----

    fun insertReadingSession(s: ReadingSession) {
        helper.writableDatabase.insertWithOnConflict(
            TABLE_READING_SESSIONS, null, s.toValues(), SQLiteDatabase.CONFLICT_REPLACE
        )
    }

    fun readingSessions(bookId: String? = null): List<ReadingSession> {
        val result = mutableListOf<ReadingSession>()
        val selection = if (bookId != null) "book_id = ?" else null
        val selectionArgs = if (bookId != null) arrayOf(bookId) else null
        helper.readableDatabase.query(
            TABLE_READING_SESSIONS, null, selection, selectionArgs,
            null, null, "started_at DESC"
        ).use { cursor ->
            while (cursor.moveToNext()) {
                result.add(cursor.toReadingSession())
            }
        }
        return result
    }

    fun totalActiveSeconds(bookId: String? = null): Long {
        var total = 0L
        val sql = if (bookId != null) {
            "SELECT COALESCE(SUM(active_seconds),0) FROM reading_sessions WHERE book_id = ?"
        } else {
            "SELECT COALESCE(SUM(active_seconds),0) FROM reading_sessions"
        }
        val args = if (bookId != null) arrayOf(bookId) else null
        helper.readableDatabase.rawQuery(sql, args).use { cursor ->
            if (cursor.moveToFirst()) {
                total = cursor.getLong(0)
            }
        }
        return total
    }

    // ---- audiobooks ----

    fun insertAudioBook(book: AudioBook, files: List<AudioFileRow>) {
        // INSERT (not REPLACE): replacing an existing book row would
        // cascade-delete its files/bookmarks via the FKs. Import always
        // uses a fresh UUID, so a conflict here is a genuine error.
        val db = helper.writableDatabase
        db.beginTransaction()
        try {
            db.insertOrThrow(TABLE_AUDIO_BOOKS, null, book.toValues())
            for (file in files) {
                db.insertOrThrow(TABLE_AUDIO_FILES, null, file.toValues())
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun listAudioBooks(query: String = ""): List<AudioBook> {
        val trimmed = query.trim()
        var selection: String? = null
        var selectionArgs: Array<String>? = null
        if (trimmed.isNotEmpty()) {
            val pattern = likePattern(trimmed)
            selection = "(title LIKE ? ESCAPE '\\' OR author LIKE ? ESCAPE '\\')"
            selectionArgs = arrayOf(pattern, pattern)
        }
        val result = mutableListOf<AudioBook>()
        helper.readableDatabase.query(
            TABLE_AUDIO_BOOKS, null, selection, selectionArgs, null, null,
            "last_played_at IS NULL ASC, last_played_at DESC, added_at DESC"
        ).use { cursor ->
            while (cursor.moveToNext()) {
                result.add(cursor.toAudioBook())
            }
        }
        return result
    }

    fun audioBookById(id: String): AudioBook? {
        var found: AudioBook? = null
        helper.readableDatabase.query(
            TABLE_AUDIO_BOOKS, null, "id = ?", arrayOf(id), null, null, null, "1"
        ).use { cursor ->
            if (cursor.moveToFirst()) {
                found = cursor.toAudioBook()
            }
        }
        return found
    }

    fun audioFilesForBook(bookId: String): List<AudioFileRow> {
        val result = mutableListOf<AudioFileRow>()
        helper.readableDatabase.query(
            TABLE_AUDIO_FILES, null, "audio_book_id = ?", arrayOf(bookId),
            null, null, "order_index ASC"
        ).use { cursor ->
            while (cursor.moveToNext()) {
                result.add(cursor.toAudioFileRow())
            }
        }
        return result
    }

    fun updateAudioPosition(
        bookId: String,
        fileId: String?,
        positionMs: Long,
        speed: Float,
        at: Long = System.currentTimeMillis()
    ) {
        val values = ContentValues().apply {
            if (fileId == null) {
                putNull(COL_AUDIO_CURRENT_FILE_ID)
            } else {
                put(COL_AUDIO_CURRENT_FILE_ID, fileId)
            }
            put(COL_AUDIO_POSITION_MS, positionMs)
            put(COL_AUDIO_SPEED, speed)
            put(COL_AUDIO_LAST_PLAYED_AT, at)
        }
        val db = helper.writableDatabase
        db.beginTransaction()
        try {
            db.update(TABLE_AUDIO_BOOKS, values, "id = ?", arrayOf(bookId))
            // Moving back before the end un-finishes the book; staying at
            // the end keeps the previous finished flag untouched.
            db.execSQL(
                "UPDATE $TABLE_AUDIO_BOOKS SET finished = CASE WHEN ? < duration_ms " +
                    "THEN 0 ELSE finished END WHERE id = ?",
                arrayOf<Any>(positionMs, bookId)
            )
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun markAudioFinished(bookId: String, finished: Boolean = true) {
        val values = ContentValues().apply {
            put(COL_AUDIO_FINISHED, if (finished) 1 else 0)
        }
        helper.writableDatabase.update(
            TABLE_AUDIO_BOOKS, values, "id = ?", arrayOf(bookId)
        )
    }

    fun deleteAudioBook(id: String): Boolean {
        val db = helper.writableDatabase
        var deleted = false
        db.beginTransaction()
        try {
            db.delete(TABLE_AUDIO_BOOKMARKS, "audio_book_id = ?", arrayOf(id))
            db.delete(TABLE_AUDIO_FILES, "audio_book_id = ?", arrayOf(id))
            db.delete(
                TABLE_HOME_SHELF_ITEMS, "kind = ? AND item_id = ?",
                arrayOf(HomeShelfKind.AUDIO.name, id)
            )
            deleted = db.delete(TABLE_AUDIO_BOOKS, "id = ?", arrayOf(id)) > 0
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return deleted
    }

    fun addAudioBookmark(b: AudioBookmark) {
        helper.writableDatabase.insertWithOnConflict(
            TABLE_AUDIO_BOOKMARKS, null, b.toValues(), SQLiteDatabase.CONFLICT_REPLACE
        )
    }

    fun audioBookmarksForBook(bookId: String): List<AudioBookmark> {
        val result = mutableListOf<AudioBookmark>()
        helper.readableDatabase.query(
            TABLE_AUDIO_BOOKMARKS, null, "audio_book_id = ?", arrayOf(bookId),
            null, null, "created_at ASC"
        ).use { cursor ->
            while (cursor.moveToNext()) {
                result.add(cursor.toAudioBookmark())
            }
        }
        return result
    }

    fun deleteAudioBookmark(id: String): Boolean {
        return helper.writableDatabase.delete(
            TABLE_AUDIO_BOOKMARKS, "id = ?", arrayOf(id)
        ) > 0
    }

    // ---- home shelf ----

    fun homeShelfEntries(): List<HomeShelfEntry> {
        val result = mutableListOf<HomeShelfEntry>()
        helper.readableDatabase.query(
            TABLE_HOME_SHELF_ITEMS, null, null, null, null, null,
            "position ASC, kind ASC, item_id ASC"
        ).use { cursor ->
            while (cursor.moveToNext()) {
                result.add(cursor.toHomeShelfEntry())
            }
        }
        return result
    }

    fun addToHomeShelf(kind: HomeShelfKind, itemId: String): Boolean {
        val db = helper.writableDatabase
        var added = false
        db.beginTransaction()
        try {
            var exists = false
            db.rawQuery(
                "SELECT 1 FROM home_shelf_items WHERE kind = ? AND item_id = ?",
                arrayOf(kind.name, itemId)
            ).use { cursor ->
                exists = cursor.moveToFirst()
            }
            if (!exists) {
                var position = 0
                db.rawQuery(
                    "SELECT COALESCE(MAX(position), -1) + 1 FROM home_shelf_items", null
                ).use { cursor ->
                    if (cursor.moveToFirst()) {
                        position = cursor.getInt(0)
                    }
                }
                val values = ContentValues().apply {
                    put(COL_HOME_SHELF_KIND, kind.name)
                    put(COL_HOME_SHELF_ITEM_ID, itemId)
                    put(COL_HOME_SHELF_POSITION, position)
                }
                db.insert(TABLE_HOME_SHELF_ITEMS, null, values)
                added = true
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return added
    }

    fun removeFromHomeShelf(kind: HomeShelfKind, itemId: String): Boolean {
        val db = helper.writableDatabase
        var removed = false
        db.beginTransaction()
        try {
            removed = db.delete(
                TABLE_HOME_SHELF_ITEMS, "kind = ? AND item_id = ?",
                arrayOf(kind.name, itemId)
            ) > 0
            if (removed) {
                val remaining = mutableListOf<HomeShelfEntry>()
                db.query(
                    TABLE_HOME_SHELF_ITEMS, null, null, null, null, null,
                    "position ASC, kind ASC, item_id ASC"
                ).use { cursor ->
                    while (cursor.moveToNext()) {
                        remaining.add(cursor.toHomeShelfEntry())
                    }
                }
                for ((index, entry) in remaining.withIndex()) {
                    val values = ContentValues().apply {
                        put(COL_HOME_SHELF_POSITION, index)
                    }
                    db.update(
                        TABLE_HOME_SHELF_ITEMS, values, "kind = ? AND item_id = ?",
                        arrayOf(entry.kind.name, entry.itemId)
                    )
                }
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return removed
    }

    fun reorderHomeShelf(ordered: List<Pair<HomeShelfKind, String>>): Int {
        val db = helper.writableDatabase
        db.beginTransaction()
        try {
            for ((index, pair) in ordered.withIndex()) {
                val values = ContentValues().apply {
                    put(COL_HOME_SHELF_POSITION, index)
                }
                // Missing rows are ignored (update affects 0 rows).
                db.update(
                    TABLE_HOME_SHELF_ITEMS, values, "kind = ? AND item_id = ?",
                    arrayOf(pair.first.name, pair.second)
                )
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return ordered.size
    }

    fun isOnHomeShelf(kind: HomeShelfKind, itemId: String): Boolean {
        var found = false
        helper.readableDatabase.rawQuery(
            "SELECT 1 FROM home_shelf_items WHERE kind = ? AND item_id = ?",
            arrayOf(kind.name, itemId)
        ).use { cursor ->
            found = cursor.moveToFirst()
        }
        return found
    }

    // ---- mapping helpers ----

    private fun likePattern(raw: String): String {
        val escaped = raw
            .replace("\\", "\\\\")
            .replace("%", "\\%")
            .replace("_", "\\_")
        return "%$escaped%"
    }

    private fun Book.toValues(): ContentValues = ContentValues().apply {
        put(COL_ID, id)
        put(COL_TITLE, title)
        put(COL_AUTHOR, author)
        put(COL_FORMAT, format.name)
        put(COL_FILE_NAME, fileName)
        put(COL_COVER_FILE_NAME, coverFileName)
        put(COL_ADDED_AT, addedAt)
        val lastRead = lastReadAt
        if (lastRead == null) putNull(COL_LAST_READ_AT) else put(COL_LAST_READ_AT, lastRead)
        put(COL_PROGRESS_CHAPTER, progressChapter)
        put(COL_PROGRESS_OFFSET, progressOffset)
        put(COL_PROGRESS_PERCENT, progressPercent)
    }

    private fun Bookmark.toValues(): ContentValues = ContentValues().apply {
        put(COL_ID, id)
        put(COL_BOOKMARK_BOOK_ID, bookId)
        put(COL_ANCHOR, anchor)
        put(COL_EXCERPT, excerpt)
        put(COL_CHAPTER_TITLE, chapterTitle)
        put(COL_CREATED_AT, createdAt)
    }

    private fun Shelf.toValues(): ContentValues = ContentValues().apply {
        put(COL_ID, id)
        put(COL_SHELF_NAME, name)
        put(COL_SORT_ORDER, sortOrder)
        put(COL_CREATED_AT, createdAt)
        put(COL_SHELF_PINNED_TO_HOME, if (pinnedToHome) 1 else 0)
    }

    private fun Highlight.toValues(): ContentValues = ContentValues().apply {
        put(COL_ID, id)
        put(COL_HIGHLIGHT_BOOK_ID, bookId)
        put(COL_ANCHOR_START, anchorStart)
        put(COL_ANCHOR_END, anchorEnd)
        put(COL_TEXT, text)
        put(COL_NOTE, note)
        put(COL_COLOR_INDEX, colorIndex)
        put(COL_CREATED_AT, createdAt)
    }

    private fun ReadingSession.toValues(): ContentValues = ContentValues().apply {
        put(COL_ID, id)
        put(COL_SESSION_BOOK_ID, bookId)
        put(COL_SESSION_STARTED_AT, startedAt)
        put(COL_SESSION_ENDED_AT, endedAt)
        put(COL_SESSION_ACTIVE_SECONDS, activeSeconds)
    }

    private fun AudioBook.toValues(): ContentValues = ContentValues().apply {
        put(COL_ID, id)
        put(COL_TITLE, title)
        putNullableString(COL_AUTHOR, author)
        putNullableString(COL_COVER_FILE_NAME, coverFileName)
        put(COL_AUDIO_DURATION_MS, durationMs)
        put(COL_AUDIO_POSITION_MS, positionMs)
        putNullableString(COL_AUDIO_CURRENT_FILE_ID, currentFileId)
        put(COL_AUDIO_SPEED, speed)
        put(COL_AUDIO_FINISHED, if (finished) 1 else 0)
        val played = lastPlayedAt
        if (played == null) putNull(COL_AUDIO_LAST_PLAYED_AT) else {
            put(COL_AUDIO_LAST_PLAYED_AT, played)
        }
        put(COL_ADDED_AT, addedAt)
    }

    private fun AudioFileRow.toValues(): ContentValues = ContentValues().apply {
        put(COL_ID, id)
        put(COL_AUDIO_BOOK_ID, audioBookId)
        put(COL_FILE_NAME, fileName)
        put(COL_AUDIO_NAME, name)
        put(COL_AUDIO_ORDER_INDEX, orderIndex)
        put(COL_AUDIO_DURATION_MS, durationMs)
        put(COL_AUDIO_SIZE_BYTES, sizeBytes)
    }

    private fun AudioBookmark.toValues(): ContentValues = ContentValues().apply {
        put(COL_ID, id)
        put(COL_AUDIO_BOOK_ID, audioBookId)
        put(COL_AUDIO_FILE_ID, fileId)
        put(COL_AUDIO_POSITION_MS, positionMs)
        putNullableString(COL_TITLE, title)
        putNullableString(COL_NOTE, note)
        put(COL_AUDIO_KIND, kind)
        put(COL_CREATED_AT, createdAt)
    }

    private fun ContentValues.putNullableString(column: String, value: String?) {
        if (value == null) putNull(column) else put(column, value)
    }

    private fun BookInfoCache.toValues(): ContentValues = ContentValues().apply {
        put(COL_INFO_BOOK_ID, bookId)
        putNullableString(COL_OL_KEY, olKey)
        putNullableString(COL_ISBN, isbn)
        putNullableString(COL_TITLE, title)
        putNullableString(COL_AUTHOR, author)
        putNullableString(COL_PUBLISHER, publisher)
        putNullableString(COL_PUBLISH_DATE, publishDate)
        putNullableString(COL_DESCRIPTION, description)
        put(COL_SUBJECTS_JSON, JSONArray(subjects).toString())
        val avg = ratingAvg
        if (avg == null) putNull(COL_RATING_AVG) else put(COL_RATING_AVG, avg)
        val count = ratingsCount
        if (count == null) putNull(COL_RATINGS_COUNT) else put(COL_RATINGS_COUNT, count)
        putNullableString(COL_COVER_URL, coverUrl)
        putNullableString(COL_EDITION_KEY, editionKey)
        put(COL_FETCHED_AT, fetchedAt)
    }

    private fun Cursor.stringOrNull(column: String): String? {
        val index = getColumnIndexOrThrow(column)
        return if (isNull(index)) null else getString(index)
    }

    private fun Cursor.stringValue(column: String): String = stringOrNull(column) ?: ""

    private fun Cursor.toBook(): Book {
        val format = runCatching {
            BookFormat.valueOf(stringValue(COL_FORMAT))
        }.getOrDefault(BookFormat.TXT)
        val lastReadAtIndex = getColumnIndexOrThrow(COL_LAST_READ_AT)
        return Book(
            id = stringValue(COL_ID),
            title = stringValue(COL_TITLE),
            author = stringOrNull(COL_AUTHOR),
            format = format,
            fileName = stringValue(COL_FILE_NAME),
            coverFileName = stringOrNull(COL_COVER_FILE_NAME),
            addedAt = getLong(getColumnIndexOrThrow(COL_ADDED_AT)),
            lastReadAt = if (isNull(lastReadAtIndex)) null else getLong(lastReadAtIndex),
            progressChapter = getInt(getColumnIndexOrThrow(COL_PROGRESS_CHAPTER)),
            progressOffset = getInt(getColumnIndexOrThrow(COL_PROGRESS_OFFSET)),
            progressPercent = getFloat(getColumnIndexOrThrow(COL_PROGRESS_PERCENT))
        )
    }

    private fun Cursor.toBookmark(): Bookmark = Bookmark(
        id = stringValue(COL_ID),
        bookId = stringValue(COL_BOOKMARK_BOOK_ID),
        anchor = stringValue(COL_ANCHOR),
        excerpt = stringValue(COL_EXCERPT),
        chapterTitle = stringOrNull(COL_CHAPTER_TITLE),
        createdAt = getLong(getColumnIndexOrThrow(COL_CREATED_AT))
    )

    private fun Cursor.toHighlight(): Highlight = Highlight(
        id = stringValue(COL_ID),
        bookId = stringValue(COL_HIGHLIGHT_BOOK_ID),
        anchorStart = stringValue(COL_ANCHOR_START),
        anchorEnd = stringValue(COL_ANCHOR_END),
        text = stringValue(COL_TEXT),
        note = stringOrNull(COL_NOTE),
        colorIndex = getInt(getColumnIndexOrThrow(COL_COLOR_INDEX)),
        createdAt = getLong(getColumnIndexOrThrow(COL_CREATED_AT))
    )

    private fun Cursor.toReadingSession(): ReadingSession = ReadingSession(
        id = stringValue(COL_ID),
        bookId = stringValue(COL_SESSION_BOOK_ID),
        startedAt = getLong(getColumnIndexOrThrow(COL_SESSION_STARTED_AT)),
        endedAt = getLong(getColumnIndexOrThrow(COL_SESSION_ENDED_AT)),
        activeSeconds = getLong(getColumnIndexOrThrow(COL_SESSION_ACTIVE_SECONDS))
    )

    private fun Cursor.toAudioBook(): AudioBook {
        val lastPlayedIndex = getColumnIndexOrThrow(COL_AUDIO_LAST_PLAYED_AT)
        return AudioBook(
            id = stringValue(COL_ID),
            title = stringValue(COL_TITLE),
            author = stringOrNull(COL_AUTHOR),
            coverFileName = stringOrNull(COL_COVER_FILE_NAME),
            durationMs = getLong(getColumnIndexOrThrow(COL_AUDIO_DURATION_MS)),
            positionMs = getLong(getColumnIndexOrThrow(COL_AUDIO_POSITION_MS)),
            currentFileId = stringOrNull(COL_AUDIO_CURRENT_FILE_ID),
            speed = getFloat(getColumnIndexOrThrow(COL_AUDIO_SPEED)),
            finished = getInt(getColumnIndexOrThrow(COL_AUDIO_FINISHED)) != 0,
            lastPlayedAt = if (isNull(lastPlayedIndex)) null else getLong(lastPlayedIndex),
            addedAt = getLong(getColumnIndexOrThrow(COL_ADDED_AT))
        )
    }

    private fun Cursor.toAudioFileRow(): AudioFileRow = AudioFileRow(
        id = stringValue(COL_ID),
        audioBookId = stringValue(COL_AUDIO_BOOK_ID),
        fileName = stringValue(COL_FILE_NAME),
        name = stringValue(COL_AUDIO_NAME),
        orderIndex = getInt(getColumnIndexOrThrow(COL_AUDIO_ORDER_INDEX)),
        durationMs = getLong(getColumnIndexOrThrow(COL_AUDIO_DURATION_MS)),
        sizeBytes = getLong(getColumnIndexOrThrow(COL_AUDIO_SIZE_BYTES))
    )

    private fun Cursor.toAudioBookmark(): AudioBookmark = AudioBookmark(
        id = stringValue(COL_ID),
        audioBookId = stringValue(COL_AUDIO_BOOK_ID),
        fileId = stringValue(COL_AUDIO_FILE_ID),
        positionMs = getLong(getColumnIndexOrThrow(COL_AUDIO_POSITION_MS)),
        title = stringOrNull(COL_TITLE),
        note = stringOrNull(COL_NOTE),
        kind = stringValue(COL_AUDIO_KIND),
        createdAt = getLong(getColumnIndexOrThrow(COL_CREATED_AT))
    )

    private fun Cursor.toShelf(): Shelf = Shelf(
        id = stringValue(COL_ID),
        name = stringValue(COL_SHELF_NAME),
        sortOrder = getInt(getColumnIndexOrThrow(COL_SORT_ORDER)),
        createdAt = getLong(getColumnIndexOrThrow(COL_CREATED_AT)),
        pinnedToHome = getInt(getColumnIndexOrThrow(COL_SHELF_PINNED_TO_HOME)) != 0
    )

    private fun Cursor.toHomeShelfEntry(): HomeShelfEntry {
        val kind = runCatching {
            HomeShelfKind.valueOf(stringValue(COL_HOME_SHELF_KIND))
        }.getOrDefault(HomeShelfKind.BOOK)
        return HomeShelfEntry(
            kind = kind,
            itemId = stringValue(COL_HOME_SHELF_ITEM_ID),
            position = getInt(getColumnIndexOrThrow(COL_HOME_SHELF_POSITION))
        )
    }

    private fun Cursor.toBookInfoCache(): BookInfoCache {
        val subjectsJson = stringOrNull(COL_SUBJECTS_JSON)
        val subjects = if (subjectsJson == null) {
            emptyList()
        } else {
            try {
                val array = JSONArray(subjectsJson)
                List(array.length()) { index -> array.optString(index) }
            } catch (e: Exception) {
                emptyList()
            }
        }
        val ratingAvgIndex = getColumnIndexOrThrow(COL_RATING_AVG)
        val ratingsCountIndex = getColumnIndexOrThrow(COL_RATINGS_COUNT)
        return BookInfoCache(
            bookId = stringValue(COL_INFO_BOOK_ID),
            olKey = stringOrNull(COL_OL_KEY),
            isbn = stringOrNull(COL_ISBN),
            title = stringOrNull(COL_TITLE),
            author = stringOrNull(COL_AUTHOR),
            publisher = stringOrNull(COL_PUBLISHER),
            publishDate = stringOrNull(COL_PUBLISH_DATE),
            description = stringOrNull(COL_DESCRIPTION),
            subjects = subjects,
            ratingAvg = if (isNull(ratingAvgIndex)) null else getFloat(ratingAvgIndex),
            ratingsCount = if (isNull(ratingsCountIndex)) null else getInt(ratingsCountIndex),
            coverUrl = stringOrNull(COL_COVER_URL),
            editionKey = stringOrNull(COL_EDITION_KEY),
            fetchedAt = getLong(getColumnIndexOrThrow(COL_FETCHED_AT))
        )
    }

    private companion object {
        const val DATABASE_NAME = "material_reader.db"
        const val DATABASE_VERSION = 7

        const val TABLE_BOOKS = "books"
        const val TABLE_BOOKMARKS = "bookmarks"
        const val TABLE_HIGHLIGHTS = "highlights"
        const val TABLE_BOOK_INFO_CACHE = "book_info_cache"
        const val TABLE_SHELVES = "shelves"
        const val TABLE_BOOK_SHELVES = "book_shelves"
        const val TABLE_READING_SESSIONS = "reading_sessions"
        const val TABLE_AUDIO_BOOKS = "audio_books"
        const val TABLE_AUDIO_FILES = "audio_files"
        const val TABLE_AUDIO_BOOKMARKS = "audio_bookmarks"
        const val TABLE_HOME_SHELF_ITEMS = "home_shelf_items"

        const val CREATE_BOOK_INFO_CACHE =
            "CREATE TABLE book_info_cache (book_id TEXT PRIMARY KEY, ol_key TEXT, " +
                "isbn TEXT, title TEXT, author TEXT, publisher TEXT, publish_date TEXT, " +
                "description TEXT, subjects_json TEXT, rating_avg REAL, " +
                "ratings_count INTEGER, cover_url TEXT, edition_key TEXT, fetched_at INTEGER)"

        const val CREATE_SHELVES =
            "CREATE TABLE shelves (id TEXT PRIMARY KEY, name TEXT NOT NULL, " +
                "sort_order INTEGER NOT NULL, created_at INTEGER NOT NULL, " +
                "pinned_to_home INTEGER NOT NULL DEFAULT 0)"

        const val CREATE_BOOK_SHELVES =
            "CREATE TABLE book_shelves (book_id TEXT NOT NULL, shelf_id TEXT NOT NULL, " +
                "PRIMARY KEY(book_id,shelf_id), " +
                "FOREIGN KEY(book_id) REFERENCES books(id) ON DELETE CASCADE, " +
                "FOREIGN KEY(shelf_id) REFERENCES shelves(id) ON DELETE CASCADE)"

        const val CREATE_READING_SESSIONS =
            "CREATE TABLE reading_sessions(id TEXT PRIMARY KEY, book_id TEXT NOT NULL, " +
                "started_at INTEGER NOT NULL, ended_at INTEGER NOT NULL, " +
                "active_seconds INTEGER NOT NULL)"

        const val CREATE_INDEX_SESSIONS_BOOK =
            "CREATE INDEX idx_sessions_book ON reading_sessions(book_id)"

        const val CREATE_AUDIO_BOOKS =
            "CREATE TABLE audio_books (id TEXT PRIMARY KEY, title TEXT NOT NULL, " +
                "author TEXT, cover_file_name TEXT, duration_ms INTEGER NOT NULL, " +
                "position_ms INTEGER NOT NULL, current_file_id TEXT, speed REAL NOT NULL, " +
                "finished INTEGER NOT NULL, last_played_at INTEGER, added_at INTEGER NOT NULL)"

        const val CREATE_AUDIO_FILES =
            "CREATE TABLE audio_files (id TEXT PRIMARY KEY, audio_book_id TEXT NOT NULL, " +
                "file_name TEXT NOT NULL, name TEXT NOT NULL, order_index INTEGER NOT NULL, " +
                "duration_ms INTEGER NOT NULL, size_bytes INTEGER NOT NULL, " +
                "FOREIGN KEY(audio_book_id) REFERENCES audio_books(id) ON DELETE CASCADE)"

        const val CREATE_INDEX_AUDIO_FILES_BOOK =
            "CREATE INDEX idx_audio_files_book ON audio_files(audio_book_id)"

        const val CREATE_AUDIO_BOOKMARKS =
            "CREATE TABLE audio_bookmarks (id TEXT PRIMARY KEY, audio_book_id TEXT NOT NULL, " +
                "file_id TEXT NOT NULL, position_ms INTEGER NOT NULL, title TEXT, note TEXT, " +
                "kind TEXT NOT NULL, created_at INTEGER NOT NULL, " +
                "FOREIGN KEY(audio_book_id) REFERENCES audio_books(id) ON DELETE CASCADE)"

        const val CREATE_INDEX_AUDIO_BOOKMARKS_BOOK =
            "CREATE INDEX idx_audio_bookmarks_book ON audio_bookmarks(audio_book_id)"

        const val CREATE_HOME_SHELF_ITEMS =
            "CREATE TABLE home_shelf_items(kind TEXT NOT NULL, item_id TEXT NOT NULL, " +
                "position INTEGER NOT NULL, PRIMARY KEY(kind, item_id))"

        const val COL_ID = "id"
        const val COL_TITLE = "title"
        const val COL_AUTHOR = "author"
        const val COL_FORMAT = "format"
        const val COL_FILE_NAME = "file_name"
        const val COL_COVER_FILE_NAME = "cover_file_name"
        const val COL_ADDED_AT = "added_at"
        const val COL_LAST_READ_AT = "last_read_at"
        const val COL_PROGRESS_CHAPTER = "progress_chapter"
        const val COL_PROGRESS_OFFSET = "progress_offset"
        const val COL_PROGRESS_PERCENT = "progress_percent"

        const val COL_BOOKMARK_BOOK_ID = "book_id"
        const val COL_ANCHOR = "anchor"
        const val COL_EXCERPT = "excerpt"
        const val COL_CHAPTER_TITLE = "chapter_title"
        const val COL_CREATED_AT = "created_at"

        const val COL_HIGHLIGHT_BOOK_ID = "book_id"
        const val COL_ANCHOR_START = "anchor_start"
        const val COL_ANCHOR_END = "anchor_end"
        const val COL_TEXT = "text"
        const val COL_NOTE = "note"
        const val COL_COLOR_INDEX = "color_index"

        const val COL_INFO_BOOK_ID = "book_id"
        const val COL_OL_KEY = "ol_key"
        const val COL_ISBN = "isbn"
        const val COL_PUBLISHER = "publisher"
        const val COL_PUBLISH_DATE = "publish_date"
        const val COL_DESCRIPTION = "description"
        const val COL_SUBJECTS_JSON = "subjects_json"
        const val COL_RATING_AVG = "rating_avg"
        const val COL_RATINGS_COUNT = "ratings_count"
        const val COL_COVER_URL = "cover_url"
        const val COL_EDITION_KEY = "edition_key"
        const val COL_FETCHED_AT = "fetched_at"

        const val COL_SHELF_NAME = "name"
        const val COL_SORT_ORDER = "sort_order"
        const val COL_SHELF_PINNED_TO_HOME = "pinned_to_home"

        const val COL_BOOK_SHELVES_BOOK_ID = "book_id"
        const val COL_BOOK_SHELVES_SHELF_ID = "shelf_id"

        const val COL_SESSION_BOOK_ID = "book_id"
        const val COL_SESSION_STARTED_AT = "started_at"
        const val COL_SESSION_ENDED_AT = "ended_at"
        const val COL_SESSION_ACTIVE_SECONDS = "active_seconds"

        const val COL_AUDIO_BOOK_ID = "audio_book_id"
        const val COL_AUDIO_NAME = "name"
        const val COL_AUDIO_DURATION_MS = "duration_ms"
        const val COL_AUDIO_POSITION_MS = "position_ms"
        const val COL_AUDIO_CURRENT_FILE_ID = "current_file_id"
        const val COL_AUDIO_SPEED = "speed"
        const val COL_AUDIO_FINISHED = "finished"
        const val COL_AUDIO_LAST_PLAYED_AT = "last_played_at"
        const val COL_AUDIO_ORDER_INDEX = "order_index"
        const val COL_AUDIO_SIZE_BYTES = "size_bytes"
        const val COL_AUDIO_FILE_ID = "file_id"
        const val COL_AUDIO_KIND = "kind"

        const val COL_HOME_SHELF_KIND = "kind"
        const val COL_HOME_SHELF_ITEM_ID = "item_id"
        const val COL_HOME_SHELF_POSITION = "position"
    }
}
