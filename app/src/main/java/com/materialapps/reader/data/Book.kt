package com.materialapps.reader.data

enum class BookFormat { TXT, EPUB }

/**
 * A book in the library. [fileName] is a bare file name inside
 * `filesDir/books/` (never a path).
 */
data class Book(
    val id: String,
    val title: String,
    val author: String?,
    val format: BookFormat,
    val fileName: String,
    val coverFileName: String?,
    val addedAt: Long,
    val lastReadAt: Long?,
    val progressChapter: Int,
    val progressOffset: Int,
    val progressPercent: Float
) {
    val progressAnchor: String get() = "$progressChapter:$progressOffset"
}

data class Bookmark(
    val id: String,
    val bookId: String,
    val anchor: String,
    val excerpt: String,
    val chapterTitle: String?,
    val createdAt: Long
)

data class Highlight(
    val id: String,
    val bookId: String,
    val anchorStart: String,
    val anchorEnd: String,
    val text: String,
    val note: String?,
    val colorIndex: Int,
    val createdAt: Long
)

data class Shelf(
    val id: String,
    val name: String,
    val sortOrder: Int,
    val createdAt: Long,
    val pinnedToHome: Boolean = false
)

data class BookInfoCache(
    val bookId: String,
    val olKey: String?,
    val isbn: String?,
    val title: String?,
    val author: String?,
    val publisher: String?,
    val publishDate: String?,
    val description: String?,
    val subjects: List<String>,
    val ratingAvg: Float?,
    val ratingsCount: Int?,
    val coverUrl: String?,
    val editionKey: String?,
    val fetchedAt: Long
)

data class ReadingSession(
    val id: String,
    val bookId: String,
    val startedAt: Long,
    val endedAt: Long,
    val activeSeconds: Long
)

data class AudioBook(
    val id: String,
    val title: String,
    val author: String?,
    val coverFileName: String?,
    val durationMs: Long,
    val positionMs: Long,
    val currentFileId: String?,
    val speed: Float,
    val finished: Boolean,
    val lastPlayedAt: Long?,
    val addedAt: Long
)

data class AudioFileRow(
    val id: String,
    val audioBookId: String,
    val fileName: String,
    val name: String,
    val orderIndex: Int,
    val durationMs: Long,
    val sizeBytes: Long
)

data class AudioBookmark(
    val id: String,
    val audioBookId: String,
    val fileId: String,
    val positionMs: Long,
    val title: String?,
    val note: String?,
    val kind: String,
    val createdAt: Long
)

enum class HomeShelfKind { BOOK, AUDIO }

data class HomeShelfEntry(
    val kind: HomeShelfKind,
    val itemId: String,
    val position: Int
)

enum class BookSort { RECENT, TITLE, AUTHOR, PROGRESS }

/** Reading-position anchors in `chapter:offset` form. */
object BookAnchor {
    fun format(chapter: Int, offset: Int): String = "$chapter:$offset"

    /** Returns null on any malformed anchor. */
    fun parse(anchor: String): Pair<Int, Int>? {
        val parts = anchor.trim().split(":")
        if (parts.size != 2) return null
        val chapter = parts[0].toIntOrNull() ?: return null
        val offset = parts[1].toIntOrNull() ?: return null
        if (chapter < 0 || offset < 0) return null
        return Pair(chapter, offset)
    }
}
