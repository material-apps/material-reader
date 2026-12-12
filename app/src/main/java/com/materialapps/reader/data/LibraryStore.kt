package com.materialapps.reader.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import org.json.JSONArray
import java.io.Closeable

/**
 * SQLite-backed library store (framework SQLiteOpenHelper, no ORM).
 * IDs are supplied by the caller (UUID strings). All queries are parameterized.
 */
class LibraryStore(context: Context) : Closeable {

    private inner class Helper(appContext: Context) :
        SQLiteOpenHelper(appContext, DATABASE_NAME, null, DATABASE_VERSION) {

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
            db.execSQL("CREATE INDEX idx_bookmarks_book ON bookmarks (book_id, created_at)")
            db.execSQL("CREATE INDEX idx_highlights_book ON highlights (book_id, created_at)")
        }

        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
            // Non-destructive: v2 only adds book_info_cache. (v1 previously
            // dropped all tables here, losing user data; never do that again.)
            if (oldVersion < 2) {
                db.execSQL(CREATE_BOOK_INFO_CACHE)
            }
        }
    }

    private val helper = Helper(context.applicationContext)

    override fun close() {
        helper.close()
    }

    fun listBooks(query: String = "", sort: BookSort = BookSort.RECENT): List<Book> {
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
        val selection: String?
        val selectionArgs: Array<String>?
        if (trimmed.isEmpty()) {
            selection = null
            selectionArgs = null
        } else {
            val pattern = likePattern(trimmed)
            selection = "(title LIKE ? ESCAPE '\\' OR author LIKE ? ESCAPE '\\')"
            selectionArgs = arrayOf(pattern, pattern)
        }

        val result = mutableListOf<Book>()
        helper.readableDatabase.query(
            TABLE_BOOKS, null, selection, selectionArgs, null, null, orderBy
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
            deleted = db.delete(TABLE_BOOKS, "id = ?", arrayOf(id)) > 0
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return deleted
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
        const val DATABASE_VERSION = 2

        const val TABLE_BOOKS = "books"
        const val TABLE_BOOKMARKS = "bookmarks"
        const val TABLE_HIGHLIGHTS = "highlights"
        const val TABLE_BOOK_INFO_CACHE = "book_info_cache"

        const val CREATE_BOOK_INFO_CACHE =
            "CREATE TABLE book_info_cache (book_id TEXT PRIMARY KEY, ol_key TEXT, " +
                "isbn TEXT, title TEXT, author TEXT, publisher TEXT, publish_date TEXT, " +
                "description TEXT, subjects_json TEXT, rating_avg REAL, " +
                "ratings_count INTEGER, cover_url TEXT, edition_key TEXT, fetched_at INTEGER)"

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
    }
}
