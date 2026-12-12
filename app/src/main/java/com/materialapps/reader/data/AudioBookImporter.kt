package com.materialapps.reader.data

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.util.Locale
import java.util.UUID

/**
 * Imports audiobooks by copying audio files into app-private storage under
 * `filesDir/audiobooks/<bookId>/`.
 *
 * Copies are local: because the bytes are copied, no persistable URI
 * permission is needed after import (unlike a streaming design that would
 * keep references to the original files).
 *
 * Storage cost warning: every import duplicates the full size of the
 * original audio files inside the app's private storage, on top of the
 * originals the user keeps elsewhere. Large audiobooks can be hundreds of
 * megabytes, so the UI should warn about the copy size before importing.
 *
 * Sorting (v1): sources are ordered by bare file name lowercased, so
 * `01.mp3`, `02.mp3` play in order, but numeric chunks are not natural
 * sorted (`2.mp3` sorts after `10.mp3`).
 *
 * Folder import (v1): only the top level of the picked tree plus one level
 * of subfolders are considered; all those files are flattened and sorted
 * together. Deeper nesting is ignored.
 */
object AudioBookImporter {

    val AUDIO_EXTENSIONS =
        setOf("mp3", "m4a", "m4b", "ogg", "oga", "opus", "aac", "wav", "flac")

    private data class Src(
        val name: String,
        val ext: String,
        val open: () -> InputStream?,
        val size: Long = -1L
    )

    fun importFiles(context: Context, uris: List<Uri>): AudioBook {
        val sources = uris.map { uri ->
            val (displayName, size) = resolveNameAndSize(context, uri)
            val bare = bareName(
                displayName?.takeIf { it.isNotBlank() }
                    ?: uri.lastPathSegment
                    ?: "audio"
            )
            Src(
                name = bare,
                ext = extensionOf(bare),
                open = { context.contentResolver.openInputStream(uri) },
                size = size
            )
        }
        return importFromSources(context, sources, titleHint = null)
    }

    fun importFolder(context: Context, treeUri: Uri): AudioBook {
        // Framework DocumentsContract only: androidx.documentfile is not
        // relied on, so this adds no new dependency risk.
        val sources = mutableListOf<Src>()
        val seen = mutableSetOf<String>()

        fun addIfAudio(entry: DocEntry) {
            val ext = extensionOf(entry.name)
            val audioMime = entry.mime.startsWith("audio/")
            if (ext !in AUDIO_EXTENSIONS && !audioMime) return
            if (!seen.add(entry.id)) return
            val effectiveName: String
            val effectiveExt: String
            if (ext in AUDIO_EXTENSIONS) {
                effectiveName = entry.name
                effectiveExt = ext
            } else {
                val derived = extensionFromMime(entry.mime)
                if (derived.isEmpty()) return
                effectiveName = if (ext.isEmpty()) "${entry.name}.$derived" else entry.name
                effectiveExt = derived
            }
            sources.add(
                Src(
                    name = effectiveName,
                    ext = effectiveExt,
                    open = {
                        val docUri = DocumentsContract.buildDocumentUriUsingTree(
                            treeUri, entry.id
                        )
                        context.contentResolver.openInputStream(docUri)
                    },
                    size = entry.size
                )
            )
        }

        val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
        for (entry in listChildren(context, treeUri, rootDocId)) {
            if (entry.isDir) {
                // One level down, flattened into the same source list.
                for (child in listChildren(context, treeUri, entry.id)) {
                    if (!child.isDir) addIfAudio(child)
                }
            } else {
                addIfAudio(entry)
            }
        }
        return importFromSources(context, sources, titleHint = folderDisplayName(context, treeUri))
    }

    fun audioBookFile(context: Context, book: AudioBook, file: AudioFileRow): File =
        File(File(context.filesDir, "audiobooks/${book.id}"), File(file.fileName).name)

    fun deleteAudioBookFiles(context: Context, book: AudioBook) {
        runCatching {
            File(context.filesDir, "audiobooks/${book.id}").deleteRecursively()
        }
    }

    private fun importFromSources(
        context: Context,
        sources: List<Src>,
        titleHint: String?
    ): AudioBook {
        val sorted = sources
            .filter { it.ext.lowercase(Locale.ROOT) in AUDIO_EXTENSIONS }
            .sortedBy { it.name.lowercase(Locale.ROOT) }
        if (sorted.isEmpty()) {
            throw IllegalArgumentException("No audio files found")
        }

        val bookId = UUID.randomUUID().toString()
        val dir = File(context.filesDir, "audiobooks/$bookId")
        dir.mkdirs()

        var firstTitle: String? = null
        var firstAuthor: String? = null
        var coverFileName: String? = null
        val rows = mutableListOf<AudioFileRow>()

        try {
            for ((idx, src) in sorted.withIndex()) {
                val storedName = String.format(
                    Locale.ROOT, "%02d_%s", idx, sanitizedBareName(src.name)
                )
                val destination = File(dir, storedName)
                val copied = try {
                    val input = src.open() ?: throw IOException("Unable to open audio file")
                    input.use { stream ->
                        FileOutputStream(destination).use { output ->
                            stream.copyTo(output)
                        }
                    }
                } catch (t: Throwable) {
                    destination.delete()
                    throw t
                }
                val sizeBytes = if (copied > 0L) copied else src.size.coerceAtLeast(0L)

                var durationMs = 0L
                runCatching {
                    val retriever = MediaMetadataRetriever()
                    try {
                        retriever.setDataSource(destination.absolutePath)
                        durationMs = retriever.extractMetadata(
                            MediaMetadataRetriever.METADATA_KEY_DURATION
                        )?.toLongOrNull() ?: 0L
                        if (idx == 0) {
                            firstTitle = retriever.extractMetadata(
                                MediaMetadataRetriever.METADATA_KEY_TITLE
                            )?.trim()?.takeIf { it.isNotEmpty() }
                            firstAuthor = (
                                retriever.extractMetadata(
                                    MediaMetadataRetriever.METADATA_KEY_AUTHOR
                                ) ?: retriever.extractMetadata(
                                    MediaMetadataRetriever.METADATA_KEY_ARTIST
                                )
                                )?.trim()?.takeIf { it.isNotEmpty() }
                        }
                        if (coverFileName == null) {
                            val picture = retriever.embeddedPicture
                            if (picture != null && picture.size <= 2_000_000) {
                                File(dir, "cover").writeBytes(picture)
                                coverFileName = "cover"
                            }
                        }
                    } finally {
                        retriever.release()
                    }
                }

                rows.add(
                    AudioFileRow(
                        id = UUID.randomUUID().toString(),
                        audioBookId = bookId,
                        fileName = storedName,
                        name = bareName(src.name),
                        orderIndex = idx,
                        durationMs = durationMs.coerceAtLeast(0L),
                        sizeBytes = sizeBytes
                    )
                )
            }

            val title = firstTitle?.takeIf { it.isNotBlank() }
                ?: cleanTitle(titleHint)
                ?: cleanTitle(sorted.first().name)
                ?: "Untitled audiobook"
            val book = AudioBook(
                id = bookId,
                title = title,
                author = firstAuthor,
                coverFileName = coverFileName,
                durationMs = rows.sumOf { it.durationMs },
                positionMs = 0L,
                currentFileId = rows.firstOrNull()?.id,
                speed = 1f,
                finished = false,
                lastPlayedAt = null,
                addedAt = System.currentTimeMillis()
            )

            LibraryStore(context).use { store ->
                store.insertAudioBook(book, rows)
            }
            return book
        } catch (t: Throwable) {
            runCatching { dir.deleteRecursively() }
            throw t
        }
    }

    private data class DocEntry(
        val id: String,
        val name: String,
        val mime: String,
        val size: Long,
        val isDir: Boolean
    )

    private fun listChildren(context: Context, treeUri: Uri, parentDocId: String): List<DocEntry> {
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(
            treeUri, parentDocId
        )
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE
        )
        val result = mutableListOf<DocEntry>()
        val cursor = context.contentResolver.query(childrenUri, projection, null, null, null)
            ?: return result
        cursor.use {
            val idIndex = it.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
            val nameIndex = it.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            val mimeIndex = it.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
            val sizeIndex = it.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
            while (it.moveToNext()) {
                if (idIndex < 0 || nameIndex < 0) continue
                val id = it.getString(idIndex) ?: continue
                val name = it.getString(nameIndex) ?: continue
                val mime = if (mimeIndex >= 0) it.getString(mimeIndex) ?: "" else ""
                val size = if (sizeIndex >= 0 && !it.isNull(sizeIndex)) {
                    it.getLong(sizeIndex)
                } else {
                    -1L
                }
                result.add(
                    DocEntry(
                        id = id,
                        name = name,
                        mime = mime,
                        size = size,
                        isDir = mime == DocumentsContract.Document.MIME_TYPE_DIR
                    )
                )
            }
        }
        return result
    }

    private fun folderDisplayName(context: Context, treeUri: Uri): String? {
        return try {
            val docId = DocumentsContract.getTreeDocumentId(treeUri)
            val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
            context.contentResolver.query(
                docUri,
                arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),
                null, null, null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val index = cursor.getColumnIndex(
                        DocumentsContract.Document.COLUMN_DISPLAY_NAME
                    )
                    if (index >= 0) cursor.getString(index) else null
                } else {
                    null
                }
            }
        } catch (e: Exception) {
            null
        }
    }

    private fun extensionFromMime(mime: String): String {
        val subtype = mime.substringAfter('/', "")
            .substringBefore(';')
            .trim()
            .lowercase(Locale.ROOT)
        val mapped = when (subtype) {
            "mpeg" -> "mp3"
            "mp4", "x-m4a" -> "m4a"
            "x-wav", "wave" -> "wav"
            else -> subtype.removePrefix("x-")
        }
        return mapped.takeIf { it in AUDIO_EXTENSIONS } ?: ""
    }

    private fun resolveNameAndSize(context: Context, uri: Uri): Pair<String?, Long> {
        return try {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                null, null, null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                    val name = if (nameIndex >= 0) cursor.getString(nameIndex) else null
                    val size = if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) {
                        cursor.getLong(sizeIndex)
                    } else {
                        -1L
                    }
                    Pair(name, size)
                } else {
                    Pair(null, -1L)
                }
            } ?: Pair(null, -1L)
        } catch (e: Exception) {
            Pair(null, -1L)
        }
    }

    private fun bareName(name: String): String =
        name.replace('\\', '/').substringAfterLast('/')

    private fun extensionOf(name: String): String {
        val bare = bareName(name)
        val dot = bare.lastIndexOf('.')
        if (dot <= 0 || dot == bare.length - 1) return ""
        return bare.substring(dot + 1).lowercase(Locale.ROOT)
    }

    private fun sanitizedBareName(name: String): String {
        val cleaned = bareName(name)
            .replace(Regex("[^A-Za-z0-9._-]"), "_")
            .trim('.', '_')
        return cleaned.takeIf { it.isNotEmpty() } ?: "audio"
    }

    private fun cleanTitle(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val base = bareName(raw)
        val withoutExt = if (base.contains('.')) base.substringBeforeLast('.') else base
        val cleaned = withoutExt
            .replace('_', ' ')
            .replace('-', ' ')
            .replace(Regex("\\s+"), " ")
            .trim()
        return cleaned.takeIf { it.isNotEmpty() }
    }
}
