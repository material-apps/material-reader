package com.materialapps.reader.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.Locale
import java.util.UUID

/**
 * Imports documents picked through the system file picker by copying their bytes.
 *
 * UI usage: launch `ActivityResultContracts.OpenDocument` with mime types such as
 * `arrayOf("text/plain", "application/epub+zip")`, then pass the returned [Uri]
 * to [importBook]. A persistable URI permission is NOT needed, because
 * [importBook] copies the bytes into app-private storage.
 */
object BookImporter {

    fun importBook(context: Context, uri: Uri, displayName: String? = null): Book {
        val resolvedName = displayName?.takeIf { it.isNotBlank() }
            ?: resolveDisplayName(context, uri)
            ?: uri.lastPathSegment
            ?: "Untitled"
        val fileBaseName = resolvedName.replace('\\', '/').substringAfterLast('/')
        val extension = fileBaseName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        val format = when (extension) {
            "txt" -> BookFormat.TXT
            "epub" -> BookFormat.EPUB
            else -> throw IllegalArgumentException("Unsupported file type")
        }

        val id = UUID.randomUUID().toString()
        val fileName = "$id.$extension"
        val booksDir = File(context.filesDir, "books")
        if (!booksDir.exists()) {
            booksDir.mkdirs()
        }
        val destination = File(booksDir, fileName)

        try {
            val input = context.contentResolver.openInputStream(uri)
                ?: throw IOException("Unable to open selected file")
            input.use { stream ->
                FileOutputStream(destination).use { output ->
                    stream.copyTo(output)
                }
            }
        } catch (t: Throwable) {
            destination.delete()
            throw t
        }

        val title = fileBaseName.substringBeforeLast('.', "").trim()
        val book = Book(
            id = id,
            title = if (title.isEmpty()) "Untitled" else title,
            author = null,
            format = format,
            fileName = fileName,
            coverFileName = null,
            addedAt = System.currentTimeMillis(),
            lastReadAt = null,
            progressChapter = 0,
            progressOffset = 0,
            progressPercent = 0f
        )

        try {
            LibraryStore(context).use { store ->
                store.insertBook(book)
            }
        } catch (t: Throwable) {
            destination.delete()
            throw t
        }
        return book
    }

    /**
     * Deletes the book file and any cover files for [book], returning true
     * if any file was deleted. Cover bytes live at the deterministic
     * `filesDir/covers/<bookId>.cover` path (`covers/${book.id}.cover`);
     * the legacy `Book.coverFileName` path under `books/` is also removed
     * when present and distinct from the files above.
     */
    fun deleteBookFile(context: Context, book: Book): Boolean {
        var anyDeleted = false
        val mainFile = bookFile(context, book)
        if (mainFile.delete()) anyDeleted = true
        val deterministicCover = File(context.filesDir, "covers/${book.id}.cover")
        if (deterministicCover.absolutePath != mainFile.absolutePath &&
            deterministicCover.delete()
        ) {
            anyDeleted = true
        }
        book.coverFileName?.let { cover ->
            val bareName = File(cover).name
            if (bareName.isNotEmpty()) {
                val legacyCover = File(context.filesDir, "books/$bareName")
                if (legacyCover.absolutePath != mainFile.absolutePath &&
                    legacyCover.absolutePath != deterministicCover.absolutePath &&
                    legacyCover.delete()
                ) {
                    anyDeleted = true
                }
            }
        }
        return anyDeleted
    }

    fun bookFile(context: Context, book: Book): File =
        File(booksDir(context), File(book.fileName).name)

    private fun booksDir(context: Context): File = File(context.filesDir, "books")

    private fun resolveDisplayName(context: Context, uri: Uri): String? {
        return try {
            context.contentResolver.query(
                uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (index >= 0) cursor.getString(index) else null
                } else {
                    null
                }
            }
        } catch (e: Exception) {
            null
        }
    }
}
