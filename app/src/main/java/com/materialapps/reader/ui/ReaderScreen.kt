package com.materialapps.reader.ui

import android.app.Activity
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.view.WindowManager
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.Typography
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.materialapps.reader.R
import com.materialapps.reader.full
import com.materialapps.reader.sheetTop
import com.materialapps.reader.data.Book
import com.materialapps.reader.data.BookAnchor
import com.materialapps.reader.data.BookFormat
import com.materialapps.reader.data.BookImporter
import com.materialapps.reader.data.Bookmark
import com.materialapps.reader.data.BookSettingsStore
import com.materialapps.reader.data.Highlight
import com.materialapps.reader.data.LibraryStore
import com.materialapps.reader.data.ReaderSettings
import com.materialapps.reader.data.ReaderSettingsStore
import com.materialapps.reader.data.ReaderThemeMode
import com.materialapps.reader.data.ReadingSession
import com.materialapps.reader.data.applyOverrides
import com.materialapps.reader.data.coerced
import com.materialapps.reader.data.diffOverrides
import com.materialapps.reader.parser.BookBlock
import com.materialapps.reader.parser.EpubParser
import com.materialapps.reader.parser.Footnote
import com.materialapps.reader.parser.InlineSpan
import com.materialapps.reader.parser.MeasuredBlock
import com.materialapps.reader.parser.MeasuredLine
import com.materialapps.reader.parser.PageSlice
import com.materialapps.reader.parser.Paginator
import com.materialapps.reader.parser.ParsedBook
import com.materialapps.reader.parser.TxtParser
import com.materialapps.reader.tts.ReaderTts
import com.materialapps.reader.tts.SentenceSplitter
import androidx.activity.ComponentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import java.io.File
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Image tapped in reading surface, shown enlarged in the zoom dialog. */
private data class ZoomTarget(val file: File, val alt: String)

/** Result of the off-main load: book, parsed content, settings pair, extracted images. */
private data class LoadedBookResult(
    val book: Book,
    val parsed: ParsedBook,
    val settings: Pair<ReaderSettings, ReaderSettings>,
    val imageFiles: Map<String, File>,
)

/** One block of a parsed book, flattened into the single reading list. */
private data class FlatBlock(
    val chapterIndex: Int,
    val blockIndex: Int,
    val chapterTitle: String,
    val block: BookBlock,
    val startOffset: Int,
)

/**
 * One sentence queued for read-aloud: [flatIndex] is the index into the flattened
 * block list, and [rangeInBlock] is the sentence's char range within that block's
 * text (null when the sentence could not be located in the original text).
 */
private data class SpeakItem(
    val flatIndex: Int,
    val rangeInBlock: IntRange?,
)

/**
 * A paragraph selection made by long-press drag: [rangeInSegment] is in
 * segment-relative coordinates ([segmentStartInBlock] is the segment's start
 * in the full block), while [absoluteStartInBlock]..[absoluteEndInBlock]
 * (end exclusive) are full-block coordinates used for read-aloud ranges.
 */
private data class SelectionInfo(
    val flatIndex: Int,
    val chapterIndex: Int,
    val blockIndex: Int,
    val segmentStartInBlock: Int,
    val rangeInSegment: IntRange,
    val absoluteStartInBlock: Int,
    val absoluteEndInBlock: Int,
    val text: String,
)

/** One in-book search match: chapter char offset plus a highlighted snippet. */
private data class SearchHit(
    val chapterIndex: Int,
    val charOffset: Int,
    val blockIndex: Int,
    val offsetInBlock: Int,
    val snippet: String,
    val matchStartInSnippet: Int,
)

/** Text contributed by [block] to its chapter's plain text (alt for images). */
private fun blockTextLength(block: BookBlock): Int = when (block) {
    is BookBlock.Paragraph -> block.text.length
    is BookBlock.Heading -> block.text.length
    is BookBlock.Image -> block.alt.length
    is BookBlock.Separator -> 1
}

/**
 * Flattens [parsed] chapters into reading order. [FlatBlock.startOffset] comes from
 * [com.materialapps.reader.parser.BookChapter.blockStartOffsets], so anchors match the
 * saved `chapter:offset` progress format.
 */
private fun buildFlatBlocks(parsed: ParsedBook): List<FlatBlock> {
    val result = mutableListOf<FlatBlock>()
    for (chapter in parsed.chapters) {
        val offsets = chapter.blockStartOffsets()
        chapter.blocks.forEachIndexed { blockIndex, block ->
            result.add(
                FlatBlock(
                    chapterIndex = chapter.index,
                    blockIndex = blockIndex,
                    chapterTitle = chapter.title,
                    block = block,
                    startOffset = offsets.getOrElse(blockIndex) { 0 },
                ),
            )
        }
    }
    return result
}

/**
 * Index of the last flat block at or before (`chapter`, `offset`): the block whose chapter
 * precedes [chapter], or is [chapter] with `startOffset <= offset`. Falls back to the last
 * block when the saved chapter is past the end, and to 0 for an empty book.
 */
private fun initialFlatIndex(flatBlocks: List<FlatBlock>, chapter: Int, offset: Int): Int {
    var best = 0
    flatBlocks.forEachIndexed { index, flat ->
        if (flat.chapterIndex < chapter ||
            (flat.chapterIndex == chapter && flat.startOffset <= offset)
        ) {
            best = index
        }
    }
    return best
}

/** Decodes [file] down-sampled so neither dimension exceeds [maxDim]; null on any failure. */
private fun decodeSampledImage(file: File, maxDim: Int): ImageBitmap? {
    return try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            return null
        }
        var sample = 1
        while (bounds.outWidth / sample > maxDim || bounds.outHeight / sample > maxDim) {
            sample *= 2
        }
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        val bitmap = BitmapFactory.decodeFile(file.absolutePath, options) ?: return null
        bitmap.asImageBitmap()
    } catch (e: Exception) {
        null
    }
}

@Composable
private fun rememberBookImage(file: File?, maxDim: Int = 1024): ImageBitmap? {
    var bmp by remember(file?.absolutePath, maxDim) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(file?.absolutePath, maxDim) {
        bmp = if (file == null) {
            null
        } else {
            withContext(Dispatchers.IO) { decodeSampledImage(file, maxDim) }
        }
    }
    return bmp
}

/**
 * Applies the parser inline spans ([InlineSpan.Kind]) over [text] as annotated styles.
 * Link spans are only styled here; tap handling lives in [SelectableParagraphText].
 */
private fun styledTextWithSpans(
    text: String,
    spans: List<InlineSpan>,
    linkColor: Color,
): AnnotatedString = buildAnnotatedString {
    append(text)
    spans.forEach { span ->
        val start = span.start.coerceIn(0, text.length)
        val end = span.end.coerceIn(start, text.length)
        if (start < end) {
            addStyle(
                when (span.kind) {
                    InlineSpan.Kind.BOLD -> SpanStyle(fontWeight = FontWeight.Bold)
                    InlineSpan.Kind.ITALIC -> SpanStyle(fontStyle = FontStyle.Italic)
                    InlineSpan.Kind.LINK_EXTERNAL -> SpanStyle(
                        color = linkColor,
                        textDecoration = TextDecoration.Underline,
                    )
                    InlineSpan.Kind.LINK_FOOTNOTE -> SpanStyle(
                        color = linkColor,
                        baselineShift = BaselineShift.Superscript,
                    )
                },
                start,
                end,
            )
        }
    }
}

@Composable
private fun styledFootnoteText(footnote: Footnote): AnnotatedString =
    styledTextWithSpans(
        footnote.text,
        footnote.spans,
        MaterialTheme.colorScheme.primary,
    )

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderScreen(bookId: String, onBack: () -> Unit) {
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    val appContext = context.applicationContext
    val activity = context as? Activity
    val componentActivity = context as? ComponentActivity
    val scope = rememberCoroutineScope()

    val sessionStartedAt = remember(bookId) { System.currentTimeMillis() }
    var sessionActiveSeconds by remember(bookId) { mutableIntStateOf(0) }
    var isResumed by remember { mutableStateOf(true) }

    var book by remember(bookId) { mutableStateOf<Book?>(null) }
    var parsed by remember(bookId) { mutableStateOf<ParsedBook?>(null) }
    var imageFiles by remember(bookId) { mutableStateOf<Map<String, File>>(emptyMap()) }
    var footnoteToShow by remember { mutableStateOf<Footnote?>(null) }
    var zoomTarget by remember { mutableStateOf<ZoomTarget?>(null) }
    var bookLanguage by remember { mutableStateOf<String?>(null) }
    var isLoading by remember(bookId) { mutableStateOf(true) }
    var loadFailed by remember(bookId) { mutableStateOf(false) }
    var settings by remember(bookId) { mutableStateOf(ReaderSettings()) }
    var globalBaseline by remember(bookId) { mutableStateOf<ReaderSettings?>(null) }
    var showToc by remember(bookId) { mutableStateOf(false) }
    var showSearch by remember(bookId) { mutableStateOf(false) }
    var searchQuery by remember(bookId) { mutableStateOf("") }
    var searchHits by remember(bookId) { mutableStateOf<List<SearchHit>>(emptyList()) }
    var isSearching by remember(bookId) { mutableStateOf(false) }
    var wholeWord by remember(bookId) { mutableStateOf(true) }

    /**
     * Reading chrome (top and slim bottom bars). A tap on the reading content toggles
     * it; text selection via long-press is unaffected (v1) because selection is handled
     * by the [androidx.compose.foundation.text.selection.SelectionContainer] inside
     * each block, not by tap gestures.
     */
    var showChrome by remember { mutableStateOf(true) }
    var showDisplaySheet by remember { mutableStateOf(false) }
    var initialIndex by remember(bookId) { mutableIntStateOf(0) }
    var lastChapter by remember(bookId) { mutableIntStateOf(0) }
    var lastOffset by remember(bookId) { mutableIntStateOf(0) }
    var lastPercent by remember(bookId) { mutableFloatStateOf(0f) }
    var currentChapterTitle by remember(bookId) { mutableStateOf("") }
    // Paged-mode state: readChapter stays null until the book loads (then it is set
    // from the saved progress in the load completion below). pendingAnchorOffset is
    // the chapter char offset the next slicing pass should land on (saved position
    // after load, 0 for TOC jumps); pendingLastPage lands on the final page and is
    // used when paging backwards across a chapter boundary.
    var readChapter by remember(bookId) { mutableStateOf<Int?>(null) }
    var readPage by remember(bookId) { mutableIntStateOf(0) }
    var pendingAnchorOffset by remember(bookId) { mutableStateOf<Int?>(null) }
    var pendingLastPage by remember(bookId) { mutableStateOf(false) }
    // Include in the paged slicing effect keys so a search jump within the same
    // chapter/layout (no chapter change to re-trigger the effect) still lands.
    var pendingJumpTick by remember(bookId) { mutableIntStateOf(0) }
    var pages by remember(bookId) { mutableStateOf<List<PageSlice>>(emptyList()) }
    var dragTotal by remember(bookId) { mutableFloatStateOf(0f) }
    val pageFade = remember(bookId) { Animatable(1f) }
    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current
    var highlights by remember(bookId) { mutableStateOf<List<Highlight>>(emptyList()) }
    val snackbarHostState = remember { SnackbarHostState() }
    val bookmarkedMessage = stringResource(R.string.reader_bookmarked)
    val highlightedMessage = stringResource(R.string.reader_highlighted)
    val ttsUnavailableMessage = stringResource(R.string.reader_tts_unavailable)
    val latestSettings by rememberUpdatedState(settings)

    // Read-aloud (v1): sentence timing comes from the TTS engine's onDone queue
    // (ReaderTts reports the original sentence index of each finished utterance),
    // which works on every engine; there is no auto-scroll while speaking.
    var ttsReady by remember { mutableStateOf(false) }
    var isSpeaking by remember { mutableStateOf(false) }
    var speakingBlockIndex by remember { mutableIntStateOf(-1) }
    var speakingSentenceRange by remember { mutableStateOf<IntRange?>(null) }
    var speakQueue by remember { mutableStateOf<List<SpeakItem>>(emptyList()) }
    val latestSpeakQueue by rememberUpdatedState(speakQueue)
    val latestBookLanguage by rememberUpdatedState(bookLanguage)
    // Paragraph-selection state: selectionSpeakRange and selectionSentenceRanges
    // hold absolute full-block coordinates (inclusive ranges); paragraph callers
    // convert them to segment-relative ranges for SelectableParagraphText.
    var selectionState by remember(bookId) { mutableStateOf<SelectionInfo?>(null) }
    var selectionClearSignal by remember(bookId) { mutableIntStateOf(0) }
    var selectionSpeaking by remember { mutableStateOf(false) }
    var selectionSentenceRanges by remember { mutableStateOf<List<IntRange>>(emptyList()) }
    var selectionSpeakRange by remember { mutableStateOf<IntRange?>(null) }
    var toolbarColorsMode by remember(bookId) { mutableStateOf(false) }
    var highlightColorChoice by remember { mutableIntStateOf(0) }
    var showNoteDialog by remember { mutableStateOf(false) }
    var noteText by remember { mutableStateOf("") }
    var editingHighlight by remember { mutableStateOf<Highlight?>(null) }
    var editNoteText by remember { mutableStateOf("") }
    var editColorChoice by remember { mutableIntStateOf(0) }
    LaunchedEffect(selectionState) {
        toolbarColorsMode = false
    }
    val latestSelectionSpeaking by rememberUpdatedState(selectionSpeaking)
    val latestSelectionSentenceRanges by rememberUpdatedState(selectionSentenceRanges)
    val ttsRef = remember { mutableStateOf<ReaderTts?>(null) }

    fun persist(updated: ReaderSettings) {
        settings = updated
        val base = globalBaseline ?: return
        scope.launch(Dispatchers.IO) {
            val diff = updated.diffOverrides(base)
            BookSettingsStore.saveOverrides(appContext, bookId, diff)
        }
    }

    // Load the book and settings off the main thread. Any failure (missing book, damaged
    // or DRM-protected file, parser error) collapses to the generic load-failed state;
    // no raw exception messages ever reach the UI.
    LaunchedEffect(bookId) {
        isLoading = true
        loadFailed = false
        try {
            var loadedHighlights: List<Highlight> = emptyList()
            val result = withContext(Dispatchers.IO) {
                LibraryStore(appContext).use { store ->
                    val loadedBook = store.bookById(bookId)
                        ?: throw IllegalArgumentException("Book not found")
                    val file = BookImporter.bookFile(appContext, loadedBook)
                    val parsedBook = file.inputStream().use { input ->
                        when (loadedBook.format) {
                            BookFormat.TXT -> TxtParser.parse(input, loadedBook.title)
                            BookFormat.EPUB -> EpubParser.parse(input, loadedBook.title)
                        }
                    }
                    val coverBytes = parsedBook.coverBytes
                    if (coverBytes != null) {
                        try {
                            val coversDir = File(appContext.filesDir, "covers")
                            coversDir.mkdirs()
                            File(coversDir, "$bookId.cover").writeBytes(coverBytes)
                        } catch (e: Exception) {
                            // A cover write failure must not fail the whole book.
                        }
                    }
                    val extractedImageFiles: Map<String, File> =
                        if (parsedBook.images.isNotEmpty()) {
                            runCatching {
                                val dir = File(appContext.filesDir, "book_images/$bookId")
                                    .apply { mkdirs() }
                                parsedBook.images.entries.mapIndexedNotNull { idx, (entryName, bytes) ->
                                    val bare = File(entryName).name
                                        .replace(Regex("[^A-Za-z0-9._-]"), "_")
                                        .ifBlank { "image$idx" }
                                    val f = File(dir, "${idx}_$bare")
                                    runCatching {
                                        f.writeBytes(bytes)
                                        entryName to f
                                    }.getOrNull()
                                }.toMap()
                            }.getOrDefault(emptyMap())
                        } else {
                            emptyMap()
                        }
                    val global = ReaderSettingsStore(appContext).load()
                    val effective = global.applyOverrides(
                        BookSettingsStore.loadOverrides(appContext, bookId),
                    ).coerced()
                    loadedHighlights = runCatching { store.highlightsForBook(bookId) }
                        .getOrDefault(emptyList())
                    LoadedBookResult(
                        book = loadedBook,
                        parsed = parsedBook,
                        settings = global to effective,
                        imageFiles = extractedImageFiles,
                    )
                }
            }
            val loadedBook = result.book
            val loadedParsed = result.parsed
            // Flatten once here to resolve the saved position before the list is composed.
            // The read below recomputes the same list with remember(parsed); the extra pass
            // is linear and keeps initialIndex correct at first composition.
            val loadedFlat = buildFlatBlocks(loadedParsed)
            val startIndex = initialFlatIndex(
                loadedFlat,
                loadedBook.progressChapter,
                loadedBook.progressOffset,
            )
            book = loadedBook
            highlights = loadedHighlights
            globalBaseline = result.settings.first
            settings = result.settings.second
            imageFiles = result.imageFiles
            initialIndex = startIndex
            lastChapter = loadedBook.progressChapter
            lastOffset = loadedBook.progressOffset
            lastPercent = loadedBook.progressPercent.coerceIn(0f, 1f)
            currentChapterTitle = loadedFlat.getOrNull(startIndex)?.chapterTitle ?: ""
            // parsed is published last, after initialIndex, so the list state created for
            // the loaded book already starts at the saved position.
            parsed = loadedParsed
            bookLanguage = loadedParsed.language
            // Paged mode starts at the saved chapter/offset (see the slicing effect).
            readChapter = loadedBook.progressChapter
            pendingAnchorOffset = loadedBook.progressOffset
            readPage = 0
            isLoading = false
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            loadFailed = true
            isLoading = false
        }
    }

    val flatBlocks = remember(parsed) {
        parsed?.let { buildFlatBlocks(it) } ?: emptyList()
    }
    // Prefix sums of per-block text lengths (plus the 2-char "\n\n" separator between
    // blocks of a chapter, matching BookChapter.plainText) so a flat index maps to a
    // reading percent against totalChars.
    val charsBefore = remember(flatBlocks) {
        val prefix = IntArray(flatBlocks.size)
        var accumulated = 0
        flatBlocks.forEachIndexed { index, flat ->
            prefix[index] = accumulated
            accumulated += blockTextLength(flat.block)
            val next = flatBlocks.getOrNull(index + 1)
            if (next != null && next.chapterIndex == flat.chapterIndex) {
                accumulated += 2
            }
        }
        prefix
    }
    val totalChars = remember(flatBlocks) {
        var total = 0
        flatBlocks.forEachIndexed { index, flat ->
            total += blockTextLength(flat.block)
            val next = flatBlocks.getOrNull(index + 1)
            if (next != null && next.chapterIndex == flat.chapterIndex) {
                total += 2
            }
        }
        total
    }

    // Recreated when the book finishes loading: rememberLazyListState only honors its
    // initial index on first creation, so the pre-load state (index 0) must be replaced
    // by one created with the saved position.
    val listState = key(parsed != null) {
        rememberLazyListState(initialFirstVisibleItemIndex = initialIndex)
    }

    // Track the visible position in memory only; nothing is written to the store while
    // scrolling. The position is persisted on dispose below.
    LaunchedEffect(listState, flatBlocks) {
        snapshotFlow { listState.firstVisibleItemIndex }.collect { index ->
            flatBlocks.getOrNull(index)?.let { flat ->
                lastChapter = flat.chapterIndex
                lastOffset = flat.startOffset
                lastPercent = if (totalChars > 0) {
                    (charsBefore[index].toFloat() / totalChars.toFloat()).coerceIn(0f, 1f)
                } else {
                    0f
                }
                currentChapterTitle = flat.chapterTitle
            }
        }
    }

    // Reading-session tracking: count active seconds only while resumed.
    DisposableEffect(Unit) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> isResumed = true
                Lifecycle.Event.ON_PAUSE -> isResumed = false
                else -> {}
            }
        }
        componentActivity?.lifecycle?.addObserver(observer)
        onDispose { componentActivity?.lifecycle?.removeObserver(observer) }
    }

    LaunchedEffect(bookId) {
        while (true) {
            delay(1000)
            if (isResumed) sessionActiveSeconds++
        }
    }

    // Save once, when leaving the reader. DisposableEffect cannot suspend, so this is a
    // fire-and-forget IO launch with a fresh scope (the composition scope may already be
    // cancelled by dispose time) — acceptable for v1 progress saving.
    DisposableEffect(bookId) {
        onDispose {
            val bookToSave = book
            if (bookToSave != null) {
                val chapter = lastChapter
                val offset = lastOffset
                val percent = lastPercent
                val id = bookToSave.id
                val sessionSeconds = sessionActiveSeconds
                val sessionStart = sessionStartedAt
                CoroutineScope(Dispatchers.IO).launch {
                    runCatching {
                        LibraryStore(appContext).use { store ->
                            store.updateProgress(id, chapter, offset, percent)
                            if (sessionSeconds >= 5 && bookId.isNotBlank()) {
                                store.insertReadingSession(
                                    ReadingSession(
                                        UUID.randomUUID().toString(),
                                        bookId,
                                        sessionStart,
                                        System.currentTimeMillis(),
                                        sessionSeconds.toLong(),
                                    )
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // Reading themes only override the body surface; the top and bottom bars keep the
    // Material color scheme in every mode (v1 limitation — in SEPIA/BLACK under a light
    // system scheme the bars can differ in tone from the page).
    val scheme = MaterialTheme.colorScheme
    val highlightContainerColors = listOf(
        scheme.tertiaryContainer,
        scheme.secondaryContainer,
        scheme.primaryContainer,
        scheme.errorContainer,
    )
    val pageBackground = when (settings.themeMode) {
        ReaderThemeMode.SYSTEM -> scheme.background
        ReaderThemeMode.LIGHT -> Color.White
        ReaderThemeMode.DARK -> Color(0xFF141218)
        ReaderThemeMode.SEPIA -> Color(0xFFF3E9D2)
        ReaderThemeMode.BLACK -> Color.Black
    }
    val pageForeground = when (settings.themeMode) {
        ReaderThemeMode.SYSTEM -> scheme.onBackground
        ReaderThemeMode.LIGHT -> Color(0xFF1B1B1F)
        ReaderThemeMode.DARK -> Color(0xFFE6E0E9)
        ReaderThemeMode.SEPIA -> Color(0xFF3E2723)
        ReaderThemeMode.BLACK -> Color.White
    }

    // Window brightness lives on the window attributes, not on Window itself.
    fun applyBrightness(value: Float) {
        val window = activity?.window ?: return
        val params = window.attributes
        params.screenBrightness = value
        window.attributes = params
    }

    LaunchedEffect(settings.brightness) {
        applyBrightness(
            settings.brightness ?: WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE,
        )
    }
    DisposableEffect(Unit) {
        onDispose {
            applyBrightness(WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE)
        }
    }

    DisposableEffect(Unit) {
        val tts = ReaderTts(
            appContext,
            onSentenceDone = { origIdx ->
                scope.launch(Dispatchers.Main) {
                    // Selection read-aloud shares the engine queue; branch on the
                    // mirrored mode flag. onDone means sentence origIdx has
                    // finished, so highlight the next sentence; when there is
                    // none, playback has ended and speaking stops.
                    if (latestSelectionSpeaking) {
                        val nextRange = latestSelectionSentenceRanges.getOrNull(origIdx + 1)
                        if (nextRange != null) {
                            selectionSpeakRange = nextRange
                        } else {
                            selectionSpeaking = false
                            // Keep the last sentence range (and the selection
                            // toolbar) until the user clears or stops.
                        }
                    } else {
                        val nextMeta = latestSpeakQueue.getOrNull(origIdx + 1)
                        if (nextMeta != null) {
                            speakingBlockIndex = nextMeta.flatIndex
                            speakingSentenceRange = nextMeta.rangeInBlock
                        } else {
                            isSpeaking = false
                            speakingBlockIndex = -1
                            speakingSentenceRange = null
                        }
                    }
                }
            },
            onReady = { ok ->
                scope.launch(Dispatchers.Main) {
                    ttsReady = ok
                    if (ok) {
                        ttsRef.value?.let { engine ->
                            val current = latestSettings
                            engine.setRate(current.ttsRate)
                            engine.setPitch(current.ttsPitch)
                            latestBookLanguage?.let { engine.setBookLanguage(it) }
                        }
                    }
                }
            },
        )
        ttsRef.value = tts
        onDispose {
            tts.shutdown()
            ttsRef.value = null
        }
    }

    fun stopSpeaking() {
        ttsRef.value?.stop()
        isSpeaking = false
        speakingBlockIndex = -1
        speakingSentenceRange = null
    }

    fun startSpeaking() {
        val engine = ttsRef.value
        if (engine == null || !ttsReady) {
            scope.launch(Dispatchers.Main) {
                snackbarHostState.showSnackbar(ttsUnavailableMessage)
            }
            return
        }
        if (flatBlocks.isEmpty()) {
            return
        }
        val startIdx = listState.firstVisibleItemIndex.coerceIn(flatBlocks.indices)
        val items = mutableListOf<SpeakItem>()
        val sentences = mutableListOf<String>()
        for (flatIndex in startIdx until flatBlocks.size) {
            val flat = flatBlocks[flatIndex]
            val blockText = when (val block = flat.block) {
                is BookBlock.Paragraph -> block.text
                is BookBlock.Heading -> block.text
                is BookBlock.Image -> null
                is BookBlock.Separator -> null
            } ?: continue
            var cursor = 0
            for (sentence in SentenceSplitter.split(blockText)) {
                val found = blockText.indexOf(sentence, cursor)
                val range = if (found >= 0) {
                    cursor = found + sentence.length
                    found..(found + sentence.length - 1)
                } else {
                    null
                }
                items.add(SpeakItem(flatIndex = flatIndex, rangeInBlock = range))
                sentences.add(sentence)
            }
        }
        if (sentences.isEmpty()) {
            return
        }
        speakQueue = items
        ttsRef.value?.setBookLanguage(bookLanguage)
        engine.speakSentences(sentences)
        isSpeaking = true
        speakingBlockIndex = items.first().flatIndex
        speakingSentenceRange = items.first().rangeInBlock
    }

    fun stopSelectionSpeech() {
        ttsRef.value?.stop()
        selectionSpeaking = false
        selectionSpeakRange = null
    }

    fun clearSelection() {
        if (selectionSpeaking) {
            ttsRef.value?.stop()
            selectionSpeaking = false
        }
        selectionState = null
        selectionSpeakRange = null
        selectionSentenceRanges = emptyList()
        selectionClearSignal++
        toolbarColorsMode = false
    }

    fun reloadHighlights() {
        val currentBookId = book?.id ?: return
        scope.launch(Dispatchers.Main) {
            highlights = withContext(Dispatchers.IO) {
                LibraryStore(appContext).use { store ->
                    store.highlightsForBook(currentBookId)
                }
            }
        }
    }

    fun saveSelectionHighlight(colorIndex: Int, note: String?) {
        val sel = selectionState ?: return
        val currentBook = book ?: return
        val blockStartInChapter =
            flatBlocks.getOrNull(sel.flatIndex)?.startOffset ?: 0
        val highlight = Highlight(
            id = UUID.randomUUID().toString(),
            bookId = currentBook.id,
            anchorStart = BookAnchor.format(
                sel.chapterIndex,
                blockStartInChapter + sel.absoluteStartInBlock,
            ),
            anchorEnd = BookAnchor.format(
                sel.chapterIndex,
                blockStartInChapter + sel.absoluteEndInBlock,
            ),
            text = sel.text,
            note = note?.takeIf { it.isNotBlank() },
            colorIndex = colorIndex,
            createdAt = System.currentTimeMillis(),
        )
        scope.launch(Dispatchers.Main) {
            withContext(Dispatchers.IO) {
                LibraryStore(appContext).use { store ->
                    store.addHighlight(highlight)
                }
            }
            reloadHighlights()
            clearSelection()
        }
    }

    fun startSelectionSpeech() {
        val sel = selectionState ?: return
        val engine = ttsRef.value
        if (engine == null || !ttsReady) {
            scope.launch(Dispatchers.Main) {
                snackbarHostState.showSnackbar(ttsUnavailableMessage)
            }
            return
        }
        if (sel.text.isBlank()) {
            return
        }
        if (isSpeaking) {
            stopSpeaking()
        }
        val sentences = SentenceSplitter.split(sel.text)
        if (sentences.isEmpty()) {
            return
        }
        var cursor = 0
        val ranges = sentences.map { sentence ->
            val found = sel.text.indexOf(sentence, cursor)
            if (found >= 0) {
                cursor = found + sentence.length
                (sel.absoluteStartInBlock + found)..
                    (sel.absoluteStartInBlock + found + sentence.length - 1)
            } else {
                val safe = cursor.coerceIn(0, (sel.text.length - 1).coerceAtLeast(0))
                (sel.absoluteStartInBlock + safe)..(sel.absoluteStartInBlock + safe)
            }
        }
        selectionSentenceRanges = ranges
        selectionSpeaking = true
        selectionSpeakRange = ranges.firstOrNull()
        ttsRef.value?.setBookLanguage(bookLanguage)
        engine.speakSentences(sentences)
    }

    /**
     * Saved-highlight ranges for [flat] in full-block coordinates. A highlight
     * belongs to the block when its anchorStart is in the same chapter and its
     * chapter offset lies in [blockStart, blockStart + text.length).
     */
    fun highlightsForFlat(flat: FlatBlock): List<Pair<IntRange, Int>> {
        val currentBookId = book?.id ?: return emptyList()
        val blockText = (flat.block as? BookBlock.Paragraph)?.text ?: return emptyList()
        if (blockText.isEmpty()) {
            return emptyList()
        }
        val blockStart = flat.startOffset
        val blockEndExclusive = blockStart + blockText.length
        return highlights.mapNotNull { highlight ->
            if (highlight.bookId != currentBookId) {
                return@mapNotNull null
            }
            val startAnchor = BookAnchor.parse(highlight.anchorStart) ?: return@mapNotNull null
            if (startAnchor.first != flat.chapterIndex) {
                return@mapNotNull null
            }
            val startOffset = startAnchor.second
            if (startOffset < blockStart || startOffset >= blockEndExclusive) {
                return@mapNotNull null
            }
            val endOffset = BookAnchor.parse(highlight.anchorEnd)?.let { endAnchor ->
                if (endAnchor.first == flat.chapterIndex) {
                    endAnchor.second
                } else {
                    startOffset + highlight.text.length
                }
            } ?: (startOffset + highlight.text.length)
            if (endOffset <= startOffset) {
                return@mapNotNull null
            }
            val rangeStart = (startOffset - blockStart).coerceIn(0, blockText.length)
            val rangeEndInclusive = (endOffset - blockStart - 1)
                .coerceIn(rangeStart, blockText.length - 1)
            (rangeStart..rangeEndInclusive) to highlight.colorIndex
        }
    }

    fun handleLinkTap(span: InlineSpan, chapterIndex: Int) {
        when (span.kind) {
            InlineSpan.Kind.LINK_EXTERNAL -> {
                val target = span.target
                if (target.isNullOrBlank()) {
                    scope.launch {
                        snackbarHostState.showSnackbar(
                            appContext.getString(R.string.reader_link_failed),
                        )
                    }
                } else {
                    try {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(target)))
                    } catch (e: Exception) {
                        scope.launch {
                            snackbarHostState.showSnackbar(
                                appContext.getString(R.string.reader_link_failed),
                            )
                        }
                    }
                }
            }
            InlineSpan.Kind.LINK_FOOTNOTE -> {
                val fn = parsed?.chapters?.getOrNull(chapterIndex)?.footnotes
                    ?.firstOrNull { it.id == span.target }
                if (fn != null) {
                    footnoteToShow = fn
                } else {
                    scope.launch {
                        snackbarHostState.showSnackbar(
                            appContext.getString(R.string.reader_footnote_not_found),
                        )
                    }
                }
            }
            else -> {}
        }
    }

    fun onParagraphSelectionComplete(
        flatIndex: Int,
        chapterIndex: Int,
        blockIndex: Int,
        segmentStartInBlock: Int,
        segmentText: String,
        rangeInSegment: IntRange,
    ) {
        if (segmentText.isEmpty()) {
            return
        }
        if (selectionSpeaking) {
            ttsRef.value?.stop()
            selectionSpeaking = false
            selectionSentenceRanges = emptyList()
        }
        val safeFirst = rangeInSegment.first.coerceIn(0, segmentText.length - 1)
        val safeLast = rangeInSegment.last.coerceIn(safeFirst, segmentText.length - 1)
        val safeRange = safeFirst..safeLast
        selectionState = SelectionInfo(
            flatIndex = flatIndex,
            chapterIndex = chapterIndex,
            blockIndex = blockIndex,
            segmentStartInBlock = segmentStartInBlock,
            rangeInSegment = safeRange,
            absoluteStartInBlock = segmentStartInBlock + safeRange.first,
            absoluteEndInBlock = segmentStartInBlock + safeRange.last + 1,
            text = segmentText.substring(safeRange.first, safeRange.last + 1),
        )
        selectionSpeakRange = null
    }

    // Block at the tracked reading position, for bookmark/highlight actions.
    val currentFlatBlock = remember(flatBlocks, lastChapter, lastOffset) {
        if (flatBlocks.isEmpty()) {
            null
        } else {
            flatBlocks.getOrNull(initialFlatIndex(flatBlocks, lastChapter, lastOffset))
        }
    }

    fun runSearch() {
        val querySnapshot = searchQuery
        val wholeWordSnapshot = wholeWord
        val chaptersSnapshot = parsed?.chapters ?: emptyList()
        scope.launch {
            isSearching = true
            val hits = withContext(Dispatchers.IO) {
                val q = querySnapshot.trim().lowercase(Locale.ROOT)
                if (q.length < 2) {
                    emptyList<SearchHit>()
                } else {
                    val result = mutableListOf<SearchHit>()
                    for (chapter in chaptersSnapshot) {
                        if (result.size >= 200) break
                        val plain = chapter.plainText()
                        val lower = plain.lowercase(Locale.ROOT)
                        val offsets = chapter.blockStartOffsets()
                        var fromIndex = 0
                        while (result.size < 200) {
                            val idx = lower.indexOf(q, fromIndex)
                            if (idx < 0) break
                            val beforeOk = idx <= 0 || idx - 1 >= plain.length ||
                                !plain[idx - 1].isLetterOrDigit()
                            val afterIndex = idx + q.length
                            val afterOk = afterIndex >= plain.length ||
                                !plain[afterIndex].isLetterOrDigit()
                            if (!wholeWordSnapshot || (beforeOk && afterOk)) {
                                val start = maxOf(0, idx - 40).coerceAtMost(plain.length)
                                val end = minOf(plain.length, idx + q.length + 40)
                                val snippet = plain.substring(start, end).replace('\n', ' ')
                                var blockIndex = offsets.indexOfLast { it <= idx }
                                if (blockIndex < 0) blockIndex = 0
                                val offsetInBlock = if (offsets.isNotEmpty()) {
                                    idx - offsets.getOrElse(blockIndex) { 0 }
                                } else {
                                    idx
                                }
                                result.add(
                                    SearchHit(
                                        chapterIndex = chapter.index,
                                        charOffset = idx,
                                        blockIndex = blockIndex,
                                        offsetInBlock = offsetInBlock,
                                        snippet = snippet,
                                        matchStartInSnippet = idx - start,
                                    ),
                                )
                                if (result.size >= 200) break
                            }
                            fromIndex = idx + q.length
                        }
                    }
                    result
                }
            }
            searchHits = hits
            isSearching = false
        }
    }

    LaunchedEffect(searchQuery, wholeWord) {
        if (showSearch && searchQuery.trim().length >= 2) {
            delay(400)
            runSearch()
        } else if (searchQuery.isBlank()) {
            searchHits = emptyList()
        }
    }

    fun jumpToHit(hit: SearchHit) {
        showSearch = false
        if (!settings.isScrollMode) {
            pendingAnchorOffset = hit.charOffset
            pendingLastPage = false
            pendingJumpTick++
            readChapter = hit.chapterIndex
            readPage = 0
        } else {
            val target = flatBlocks.indexOfFirst { flat ->
                flat.chapterIndex == hit.chapterIndex && flat.blockIndex == hit.blockIndex
            }
            lastChapter = hit.chapterIndex
            lastOffset = hit.charOffset
            if (target >= 0) {
                scope.launch {
                    listState.scrollToItem(target)
                }
            }
        }
    }

    Surface(
        color = pageBackground,
        contentColor = pageForeground,
        modifier = Modifier.fillMaxSize(),
    ) {
        Scaffold(
            containerColor = pageBackground,
            contentColor = pageForeground,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                if (showChrome) {
                    TopAppBar(
                        title = {
                            Text(
                                text = book?.title ?: stringResource(R.string.reader_title_fallback),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        navigationIcon = {
                            IconButton(onClick = onBack) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_arrow_back),
                                    contentDescription = stringResource(R.string.reader_back),
                                )
                            }
                        },
                        actions = {
                            IconButton(onClick = { showSearch = true }) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_search),
                                    contentDescription = stringResource(R.string.reader_search_title),
                                )
                            }
                        },
                    )
                }
            },
            bottomBar = {
                if (selectionSpeaking) {
                    Surface(color = MaterialTheme.colorScheme.surface) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = stringResource(R.string.reader_now_speaking_selection),
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(start = 8.dp),
                            )
                            TextButton(onClick = { stopSelectionSpeech() }) {
                                Text(stringResource(R.string.reader_tts_stop))
                            }
                        }
                    }
                } else {
                    val selState = selectionState
                    if (selState != null && !isSpeaking) {
                        Surface(color = MaterialTheme.colorScheme.surface) {
                        if (toolbarColorsMode) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState())
                                    .padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.reader_highlight),
                                    style = MaterialTheme.typography.labelSmall,
                                )
                                highlightContainerColors.forEachIndexed { i, color ->
                                    Box(
                                        Modifier
                                            .size(40.dp)
                                            .clip(CircleShape)
                                            .background(color)
                                            .border(
                                                width = if (i == highlightColorChoice) {
                                                    2.dp
                                                } else {
                                                    0.dp
                                                },
                                                color = MaterialTheme.colorScheme.primary,
                                                shape = CircleShape,
                                            )
                                            .clickable {
                                                highlightColorChoice = i
                                                saveSelectionHighlight(
                                                    colorIndex = i,
                                                    note = null,
                                                )
                                            },
                                    )
                                }
                                TextButton(
                                    onClick = {
                                        noteText = ""
                                        showNoteDialog = true
                                    },
                                ) {
                                    Text(stringResource(R.string.reader_note))
                                }
                                IconButton(onClick = { clearSelection() }) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_close),
                                        contentDescription = stringResource(
                                            R.string.reader_clear_selection,
                                        ),
                                    )
                                }
                            }
                        } else {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState())
                                    .padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                TextButton(
                                    onClick = { toolbarColorsMode = true },
                                ) {
                                    Text(stringResource(R.string.reader_highlight))
                                }
                                TextButton(
                                    onClick = {
                                        clipboardManager.setText(AnnotatedString(selState.text))
                                        clearSelection()
                                    },
                                ) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_copy),
                                        contentDescription = null,
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(stringResource(R.string.reader_copy))
                                }
                                TextButton(
                                    onClick = {
                                        try {
                                            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                                type = "text/plain"
                                                putExtra(Intent.EXTRA_TEXT, selState.text)
                                            }
                                            context.startActivity(
                                                Intent.createChooser(sendIntent, null),
                                            )
                                        } catch (e: Exception) {
                                            // No share target available; selection stays.
                                        }
                                    },
                                ) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_share),
                                        contentDescription = null,
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(stringResource(R.string.reader_share))
                                }
                                TextButton(onClick = { startSelectionSpeech() }) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_volume_up),
                                        contentDescription = null,
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(stringResource(R.string.reader_read_selection))
                                }
                                IconButton(onClick = { clearSelection() }) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_close),
                                        contentDescription = stringResource(
                                            R.string.reader_clear_selection,
                                        ),
                                    )
                                }
                            }
                        }
                        }
                    } else if (showChrome) {
                        Surface(color = MaterialTheme.colorScheme.surface) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(start = 8.dp),
                            ) {
                                Text(
                                    text = currentChapterTitle,
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                LinearProgressIndicator(
                                    progress = { lastPercent },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(end = 12.dp),
                                )
                            }
                            IconButton(onClick = { showToc = true }) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_list),
                                    contentDescription = stringResource(R.string.reader_contents),
                                )
                            }
                            IconButton(
                                enabled = flatBlocks.isNotEmpty(),
                                onClick = {
                                    if (isSpeaking) {
                                        stopSpeaking()
                                    } else {
                                        startSpeaking()
                                    }
                                },
                            ) {
                                Icon(
                                    painter = painterResource(
                                        if (isSpeaking) R.drawable.ic_pause else R.drawable.ic_play,
                                    ),
                                    contentDescription = stringResource(
                                        if (isSpeaking) R.string.reader_tts_stop else R.string.reader_tts_start,
                                    ),
                                )
                            }
                            IconButton(
                                enabled = book != null && currentFlatBlock != null,
                                onClick = {
                                    val currentBook = book
                                    val flat = currentFlatBlock
                                    if (currentBook != null && flat != null) {
                                        val chapter = lastChapter
                                        val offset = lastOffset
                                        val blockText = when (val block = flat.block) {
                                            is BookBlock.Paragraph -> block.text
                                            is BookBlock.Heading -> block.text
                                            is BookBlock.Image -> block.alt
                                            is BookBlock.Separator -> "⁂"
                                        }
                                        val inBlock = (offset - flat.startOffset)
                                            .coerceIn(0, blockText.length)
                                        val excerpt = blockText.substring(inBlock).take(200)
                                        val bookmark = Bookmark(
                                            id = UUID.randomUUID().toString(),
                                            bookId = currentBook.id,
                                            anchor = BookAnchor.format(chapter, offset),
                                            excerpt = excerpt,
                                            chapterTitle = flat.chapterTitle,
                                            createdAt = System.currentTimeMillis(),
                                        )
                                        scope.launch(Dispatchers.Main) {
                                            withContext(Dispatchers.IO) {
                                                LibraryStore(appContext).use { store ->
                                                    store.addBookmark(bookmark)
                                                }
                                            }
                                            snackbarHostState.showSnackbar(bookmarkedMessage)
                                        }
                                    }
                                },
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_bookmark),
                                    contentDescription = stringResource(R.string.reader_bookmark),
                                )
                            }
                            IconButton(onClick = { showDisplaySheet = true }) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_more_vert),
                                    contentDescription = stringResource(R.string.reader_display_settings),
                                )
                            }
                        }
                    }
                    }
                }
            },
        ) { padding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
            ) {
                Surface(
                    color = pageBackground,
                    contentColor = pageForeground,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    when {
                        isLoading -> Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center,
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                CircularProgressIndicator()
                                Spacer(Modifier.height(16.dp))
                                Text(
                                    text = stringResource(R.string.reader_loading),
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                            }
                        }

                        loadFailed || parsed == null -> Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = stringResource(R.string.reader_load_failed),
                                style = MaterialTheme.typography.bodyLarge,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(horizontal = 32.dp),
                            )
                        }

                        flatBlocks.isEmpty() -> Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = stringResource(R.string.reader_empty),
                                style = MaterialTheme.typography.bodyLarge,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(horizontal = 32.dp),
                            )
                        }

                        else -> {
                            val currentParsed = parsed
                            if (!settings.isScrollMode && currentParsed != null && flatBlocks.isNotEmpty()) {
                                val chapterList = currentParsed.chapters
                                val chapterIdx = (readChapter ?: book?.progressChapter ?: 0)
                                    .coerceIn(0, (chapterList.size - 1).coerceAtLeast(0))
                                val flatIndexByChapterBlock = remember(flatBlocks) {
                                    flatBlocks.mapIndexed { idx, flat ->
                                        "${flat.chapterIndex}:${flat.blockIndex}" to idx
                                    }.toMap()
                                }
                                // Start char offset of each chapter in the whole book,
                                // for the paged progress percent (mirrors totalChars).
                                val chapterStartChars = remember(currentParsed) {
                                    val starts = mutableListOf<Int>()
                                    var accumulated = 0
                                    for (chapter in chapterList) {
                                        starts.add(accumulated)
                                        accumulated += chapter.blocks.sumOf { blockTextLength(it) }
                                        if (chapter.blocks.isNotEmpty()) {
                                            accumulated += 2 * (chapter.blocks.size - 1)
                                        }
                                    }
                                    starts
                                }
                                Box(
                                    modifier = Modifier.fillMaxSize(),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .widthIn(max = 640.dp)
                                            .fillMaxHeight(),
                                    ) {
                                        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                                            val contentWidthPx = with(density) {
                                                (maxWidth - (settings.horizontalMarginDp * 2).dp).toPx()
                                            }.coerceAtLeast(1f)
                                            // 16dp of vertical breathing; per-block render
                                            // paddings are folded into measured line heights.
                                            val pageHeightPx = (with(density) { maxHeight.toPx() } -
                                                with(density) { 16.dp.toPx() }).coerceAtLeast(1f)
                                            val layoutKey = listOf(
                                                settings.fontScale,
                                                settings.lineHeight,
                                                settings.horizontalMarginDp,
                                                settings.justifyText,
                                                contentWidthPx.toInt(),
                                                pageHeightPx.toInt(),
                                            )
                                            val currentTypography = MaterialTheme.typography
                                            LaunchedEffect(
                                                chapterIdx,
                                                layoutKey,
                                                currentParsed,
                                                pendingJumpTick,
                                            ) {
                                                val ch = chapterList.getOrNull(chapterIdx)
                                                    ?: return@LaunchedEffect
                                                val currentSettings = latestSettings
                                                val paragraphVerticalPaddingPx =
                                                    with(density) { 16.dp.toPx() }
                                                val measured = ch.blocks.mapIndexed { bi, block ->
                                                    when (block) {
                                                        is BookBlock.Paragraph -> {
                                                            val isFirstPara = bi == 0 ||
                                                                ch.blocks.getOrNull(bi - 1) is BookBlock.Heading
                                                            val style = bodyStyleFor(
                                                                currentTypography,
                                                                currentSettings,
                                                                isFirstPara,
                                                            )
                                                            val layout = textMeasurer.measure(
                                                                AnnotatedString(block.text),
                                                                style,
                                                                constraints = Constraints(
                                                                    maxWidth = contentWidthPx.toInt(),
                                                                ),
                                                            )
                                                            val lines = (0 until layout.lineCount).map { li ->
                                                                MeasuredLine(
                                                                    layout.getLineStart(li),
                                                                    layout.getLineEnd(li),
                                                                    (layout.getLineBottom(li) - layout.getLineTop(li)) +
                                                                        if (li == 0) paragraphVerticalPaddingPx else 0f,
                                                                )
                                                            }
                                                            MeasuredBlock(bi, block, lines)
                                                        }
                                                        is BookBlock.Heading -> {
                                                            val isFirstInChapter = bi == 0
                                                            val style = headStyleFor(
                                                                currentTypography,
                                                                block,
                                                                isFirstInChapter,
                                                            )
                                                            val layout = textMeasurer.measure(
                                                                AnnotatedString(block.text),
                                                                style,
                                                                constraints = Constraints(
                                                                    maxWidth = contentWidthPx.toInt(),
                                                                ),
                                                            )
                                                            // Fold BlockView heading paddings into the
                                                            // first line: first-in-chapter level<=2 is
                                                            // top48+bottom8+Spacer12+ornament2 = 70dp;
                                                            // other headings are top24+bottom8 = 32dp.
                                                            val firstLineExtraPx = with(density) {
                                                                if (isFirstInChapter && block.level <= 2) {
                                                                    70.dp.toPx()
                                                                } else {
                                                                    32.dp.toPx()
                                                                }
                                                            }
                                                            val lines = (0 until layout.lineCount).map { li ->
                                                                MeasuredLine(
                                                                    layout.getLineStart(li),
                                                                    layout.getLineEnd(li),
                                                                    (layout.getLineBottom(li) - layout.getLineTop(li)) +
                                                                        if (li == 0) firstLineExtraPx else 0f,
                                                                )
                                                            }
                                                            MeasuredBlock(bi, block, lines)
                                                        }
                                                        is BookBlock.Image -> MeasuredBlock(
                                                            bi,
                                                            block,
                                                            emptyList(),
                                                            fixedHeightPx = with(density) { 96.dp.toPx() },
                                                        )
                                                        is BookBlock.Separator -> MeasuredBlock(
                                                            bi,
                                                            block,
                                                            emptyList(),
                                                            fixedHeightPx = with(density) { 48.dp.toPx() },
                                                        )
                                                    }
                                                }
                                                val newPages = Paginator.sliceChapter(
                                                    ch,
                                                    measured,
                                                    pageHeightPx,
                                                )
                                                pages = newPages
                                                val pending = pendingAnchorOffset
                                                readPage = when {
                                                    pendingLastPage && newPages.isNotEmpty() ->
                                                        newPages.lastIndex.also { pendingLastPage = false }
                                                    pending != null -> Paginator.findPageForOffset(
                                                        newPages,
                                                        ch,
                                                        pending,
                                                    ).also { pendingAnchorOffset = null }
                                                    else -> readPage.coerceIn(
                                                        0,
                                                        (newPages.size - 1).coerceAtLeast(0),
                                                    )
                                                }
                                            }
                                            // Keep lastChapter/lastOffset/lastPercent (bookmark,
                                            // highlight, save-on-dispose, slim bar) in sync with
                                            // the current page.
                                            LaunchedEffect(chapterIdx, readPage, pages) {
                                                val slice = pages.getOrNull(readPage)
                                                val ch = chapterList.getOrNull(chapterIdx)
                                                if (slice != null && ch != null &&
                                                    slice.chapterIndex == ch.index
                                                ) {
                                                    val charOff = Paginator.anchorCharOffset(
                                                        ch,
                                                        slice.startBlockIndex,
                                                        slice.startOffsetInBlock,
                                                    )
                                                    lastChapter = chapterIdx
                                                    lastOffset = charOff
                                                    val beforeChapter =
                                                        chapterStartChars.getOrElse(chapterIdx) { 0 }
                                                    lastPercent = if (totalChars > 0) {
                                                        ((beforeChapter + charOff).toFloat() /
                                                            totalChars.toFloat()).coerceIn(0f, 1f)
                                                    } else {
                                                        0f
                                                    }
                                                    currentChapterTitle = ch.title
                                                }
                                            }
                                            LaunchedEffect(chapterIdx, readPage) {
                                                pageFade.snapTo(0f)
                                                pageFade.animateTo(1f, tween(180))
                                            }
                                            fun nextPage() {
                                                if (readPage < pages.lastIndex) {
                                                    readPage++
                                                } else if (chapterIdx < chapterList.lastIndex) {
                                                    pendingAnchorOffset = null
                                                    pendingLastPage = false
                                                    readChapter = chapterIdx + 1
                                                    readPage = 0
                                                }
                                            }
                                            fun prevPage() {
                                                if (readPage > 0) {
                                                    readPage--
                                                } else if (chapterIdx > 0) {
                                                    pendingLastPage = true
                                                    pendingAnchorOffset = null
                                                    readChapter = chapterIdx - 1
                                                }
                                            }
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .pointerInput(chapterIdx, readPage) {
                                                        detectTapGestures(
                                                            onTap = { off ->
                                                                when {
                                                                    off.x < size.width * 0.33f -> prevPage()
                                                                    off.x > size.width * 0.66f -> nextPage()
                                                                    else -> showChrome = !showChrome
                                                                }
                                                            },
                                                        )
                                                    }
                                                    .pointerInput(chapterIdx, readPage) {
                                                        detectHorizontalDragGestures(
                                                            onDragEnd = {
                                                                if (dragTotal < -48.dp.toPx()) {
                                                                    nextPage()
                                                                } else if (dragTotal > 48.dp.toPx()) {
                                                                    prevPage()
                                                                }
                                                                dragTotal = 0f
                                                            },
                                                            onDragCancel = { dragTotal = 0f },
                                                            onHorizontalDrag = { change, amount ->
                                                                dragTotal += amount
                                                                change.consume()
                                                            },
                                                        )
                                                    },
                                            ) {
                                                val slice = pages.getOrNull(readPage)
                                                val ch = chapterList.getOrNull(chapterIdx)
                                                if (slice == null || ch == null) {
                                                    Box(
                                                        modifier = Modifier.fillMaxSize(),
                                                        contentAlignment = Alignment.Center,
                                                    ) {
                                                        CircularProgressIndicator()
                                                    }
                                                } else {
                                                    key(chapterIdx, readPage) {
                                                        Column(
                                                            modifier = Modifier
                                                                .fillMaxSize()
                                                                .verticalScroll(rememberScrollState())
                                                                .padding(vertical = 8.dp)
                                                                .graphicsLayer(alpha = pageFade.value),
                                                        ) {
                                                            for (bi in slice.startBlockIndex..slice.endBlockIndex) {
                                                                val block = ch.blocks.getOrNull(bi) ?: continue
                                                                val fullText = when (block) {
                                                                    is BookBlock.Paragraph -> block.text
                                                                    is BookBlock.Heading -> block.text
                                                                    is BookBlock.Image -> block.alt
                                                                    is BookBlock.Separator -> "⁂"
                                                                }
                                                                val segStart = if (bi == slice.startBlockIndex) {
                                                                    slice.startOffsetInBlock
                                                                } else {
                                                                    0
                                                                }
                                                                val segEnd = if (bi == slice.endBlockIndex) {
                                                                    slice.endOffsetInBlock
                                                                } else {
                                                                    fullText.length
                                                                }
                                                                val safeStart = segStart.coerceIn(0, fullText.length)
                                                                val safeEnd = segEnd.coerceIn(safeStart, fullText.length)
                                                                val flatIdx = flatIndexByChapterBlock["${ch.index}:$bi"]
                                                                val flat = flatIdx?.let {
                                                                    flatBlocks.getOrNull(it)
                                                                } ?: continue
                                                                if ((block is BookBlock.Paragraph ||
                                                                        block is BookBlock.Heading) &&
                                                                    safeEnd <= safeStart
                                                                ) {
                                                                    continue
                                                                }
                                                                if ((block is BookBlock.Image ||
                                                                        block is BookBlock.Separator) &&
                                                                    bi == slice.endBlockIndex &&
                                                                    bi != slice.startBlockIndex &&
                                                                    slice.endOffsetInBlock == 0
                                                                ) {
                                                                    continue
                                                                }
                                                                PagedSegment(
                                                                    flatBlock = flat,
                                                                    segmentText = fullText.substring(safeStart, safeEnd),
                                                                    segmentStart = safeStart,
                                                                    isFirstInChapter = bi == 0,
                                                                    isFirstParaInChapter = bi == 0 ||
                                                                        ch.blocks.getOrNull(bi - 1) is BookBlock.Heading,
                                                                    isHighlighted = highlights.any { highlight ->
                                                                        highlight.anchorStart == BookAnchor.format(
                                                                            flat.chapterIndex,
                                                                            flat.startOffset,
                                                                        )
                                                                    },
                                                                    isSpeaking = isSpeaking &&
                                                                        flatIdx == speakingBlockIndex,
                                                                    speakingRange = if (isSpeaking &&
                                                                        flatIdx == speakingBlockIndex
                                                                    ) {
                                                                        speakingSentenceRange
                                                                    } else {
                                                                        null
                                                                    },
                                                                    highlightRanges = highlightsForFlat(flat),
                                                                    selectionSpeakRange = if (
                                                                        selectionState?.flatIndex == flatIdx
                                                                    ) {
                                                                        selectionSpeakRange
                                                                    } else {
                                                                        null
                                                                    },
                                                                    clearSignal = selectionClearSignal,
                                                                    onSelectionComplete = { range ->
                                                                        onParagraphSelectionComplete(
                                                                            flatIndex = flatIdx,
                                                                            chapterIndex = flat.chapterIndex,
                                                                            blockIndex = flat.blockIndex,
                                                                            segmentStartInBlock = safeStart,
                                                                            segmentText = fullText.substring(
                                                                                safeStart,
                                                                                safeEnd,
                                                                            ),
                                                                            rangeInSegment = range,
                                                                        )
                                                                    },
                                                                    onClearSelection = { clearSelection() },
                                                                    onHighlightTap = { segmentRange ->
                                                                        val absStart =
                                                                            safeStart + segmentRange.first
                                                                        val startAnchor =
                                                                            BookAnchor.format(
                                                                                flat.chapterIndex,
                                                                                flat.startOffset + absStart,
                                                                            )
                                                                        val hl = highlights.firstOrNull {
                                                                            it.anchorStart == startAnchor &&
                                                                                it.bookId == book?.id
                                                                        }
                                                                        if (hl != null) {
                                                                            editingHighlight = hl
                                                                            editNoteText = hl.note ?: ""
                                                                            editColorChoice = hl.colorIndex
                                                                        }
                                                                    },
                                                                    imageFiles = imageFiles,
                                                                    onImageClick = { file, alt ->
                                                                        zoomTarget = ZoomTarget(file, alt)
                                                                    },
                                                                    onLinkTap = { span, fb ->
                                                                        handleLinkTap(span, fb.chapterIndex)
                                                                    },
                                                                    settings = settings,
                                                                )
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            } else {
                                Box(
                                    modifier = Modifier.fillMaxSize(),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .widthIn(max = 640.dp)
                                            .fillMaxHeight(),
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .pointerInput(Unit) {
                                                    detectTapGestures(
                                                        onTap = { showChrome = !showChrome },
                                                    )
                                                },
                                        ) {
                                            LazyColumn(
                                                state = listState,
                                                modifier = Modifier.fillMaxSize(),
                                            ) {
                                                itemsIndexed(
                                                    items = flatBlocks,
                                                    key = { _, flat -> "${flat.chapterIndex}:${flat.blockIndex}" },
                                                ) { index, flat ->
                                                    val isSpeakingBlock = isSpeaking && index == speakingBlockIndex
                                                    val isFirstInChapter = index == 0 ||
                                                        flatBlocks[index - 1].chapterIndex != flat.chapterIndex
                                                    val previousBlock = flatBlocks.getOrNull(index - 1)
                                                    val isFirstParagraphInChapter = isFirstInChapter ||
                                                        (previousBlock != null &&
                                                            previousBlock.chapterIndex == flat.chapterIndex &&
                                                            previousBlock.block is BookBlock.Heading)
                                                    BlockView(
                                                        flatBlock = flat,
                                                        settings = settings,
                                                        isFirstInChapter = isFirstInChapter,
                                                        isFirstParagraphInChapter = isFirstParagraphInChapter,
                                                        justify = settings.justifyText,
                                                        marginDp = settings.horizontalMarginDp,
                                                        isHighlighted = highlights.any { highlight ->
                                                            highlight.anchorStart == BookAnchor.format(
                                                                flat.chapterIndex,
                                                                flat.startOffset,
                                                            )
                                                        },
                                                        isSpeaking = isSpeakingBlock,
                                                        speakingRange = if (isSpeakingBlock) {
                                                            speakingSentenceRange
                                                        } else {
                                                            null
                                                        },
                                                        highlightRanges = highlightsForFlat(flat),
                                                        selectionSpeakRange = if (
                                                            selectionState?.flatIndex == index
                                                        ) {
                                                            selectionSpeakRange
                                                        } else {
                                                            null
                                                        },
                                                        clearSignal = selectionClearSignal,
                                                        onSelectionComplete = { range ->
                                                            onParagraphSelectionComplete(
                                                                flatIndex = index,
                                                                chapterIndex = flat.chapterIndex,
                                                                blockIndex = flat.blockIndex,
                                                                segmentStartInBlock = 0,
                                                                segmentText = (
                                                                    flat.block as? BookBlock.Paragraph
                                                                    )?.text.orEmpty(),
                                                                rangeInSegment = range,
                                                            )
                                                        },
                                                        onClearSelection = { clearSelection() },
                                                        onHighlightTap = { segmentRange ->
                                                            val absStart = segmentRange.first
                                                            val startAnchor = BookAnchor.format(
                                                                flat.chapterIndex,
                                                                flat.startOffset + absStart,
                                                            )
                                                            val hl = highlights.firstOrNull {
                                                                it.anchorStart == startAnchor &&
                                                                    it.bookId == book?.id
                                                            }
                                                            if (hl != null) {
                                                                editingHighlight = hl
                                                                editNoteText = hl.note ?: ""
                                                                editColorChoice = hl.colorIndex
                                                            }
                                                        },
                                                        imageFiles = imageFiles,
                                                        onImageClick = { file, alt ->
                                                            zoomTarget = ZoomTarget(file, alt)
                                                        },
                                                        onLinkTap = { span, fb ->
                                                            handleLinkTap(span, fb.chapterIndex)
                                                        },
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showNoteDialog) {
        AlertDialog(
            onDismissRequest = { showNoteDialog = false },
            title = { Text(stringResource(R.string.reader_note)) },
            text = {
                OutlinedTextField(
                    value = noteText,
                    onValueChange = { noteText = it },
                    label = { Text(stringResource(R.string.reader_note_label)) },
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        saveSelectionHighlight(highlightColorChoice, noteText)
                        showNoteDialog = false
                    },
                ) {
                    Text(stringResource(R.string.reader_save))
                }
            },
            dismissButton = {
                TextButton(onClick = { showNoteDialog = false }) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }

    val editing = editingHighlight
    if (editing != null) {
        AlertDialog(
            onDismissRequest = { editingHighlight = null },
            title = { Text(stringResource(R.string.reader_edit_highlight)) },
            text = {
                Column {
                    Text(
                        text = editing.text,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 4,
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = editNoteText,
                        onValueChange = { editNoteText = it },
                        label = { Text(stringResource(R.string.reader_note_label)) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        highlightContainerColors.forEachIndexed { i, color ->
                            Box(
                                Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(color)
                                    .border(
                                        width = if (i == editColorChoice) 2.dp else 0.dp,
                                        color = MaterialTheme.colorScheme.primary,
                                        shape = CircleShape,
                                    )
                                    .clickable { editColorChoice = i },
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        scope.launch(Dispatchers.Main) {
                            withContext(Dispatchers.IO) {
                                LibraryStore(appContext).use { store ->
                                    store.updateHighlight(
                                        editing.copy(
                                            note = editNoteText.takeIf { it.isNotBlank() },
                                            colorIndex = editColorChoice,
                                        ),
                                    )
                                }
                            }
                            reloadHighlights()
                            editingHighlight = null
                        }
                    },
                ) {
                    Text(stringResource(R.string.reader_save))
                }
            },
            dismissButton = {
                Row {
                    TextButton(
                        onClick = {
                            scope.launch(Dispatchers.Main) {
                                withContext(Dispatchers.IO) {
                                    LibraryStore(appContext).use { store ->
                                        store.deleteHighlight(editing.id)
                                    }
                                }
                                reloadHighlights()
                                editingHighlight = null
                            }
                        },
                    ) {
                        Text(stringResource(R.string.delete_book))
                    }
                    TextButton(onClick = { editingHighlight = null }) {
                        Text(stringResource(R.string.cancel))
                    }
                }
            },
        )
    }

    val currentZoom = zoomTarget
    if (currentZoom != null) {
        val big = rememberBookImage(currentZoom.file, 2048)
        AlertDialog(
            onDismissRequest = { zoomTarget = null },
            title = {
                if (currentZoom.alt.isNotBlank()) {
                    Text(currentZoom.alt)
                } else {
                    Text(stringResource(R.string.reader_image_title))
                }
            },
            text = {
                if (big != null) {
                    Image(
                        bitmap = big,
                        contentDescription = currentZoom.alt,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 600.dp),
                        contentScale = ContentScale.Fit,
                    )
                } else {
                    CircularProgressIndicator()
                }
            },
            confirmButton = {
                TextButton(onClick = { zoomTarget = null }) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }

    val footnoteShown = footnoteToShow
    if (footnoteShown != null) {
        ModalBottomSheet(
            onDismissRequest = { footnoteToShow = null },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            shape = MaterialTheme.shapes.sheetTop,
            dragHandle = null,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
            ) {
                Text(
                    text = stringResource(R.string.reader_footnote_title),
                    style = MaterialTheme.typography.titleLarge,
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    text = styledFootnoteText(footnoteShown),
                    style = MaterialTheme.typography.bodyLarge,
                )
                Spacer(Modifier.height(16.dp))
                TextButton(onClick = { footnoteToShow = null }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        }
    }

    if (showDisplaySheet) {
        ModalBottomSheet(
            onDismissRequest = { showDisplaySheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            shape = MaterialTheme.shapes.sheetTop,
            dragHandle = null,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
            ) {
                Text(
                    text = stringResource(R.string.reader_display_settings),
                    style = MaterialTheme.typography.titleLarge,
                )
                Spacer(Modifier.height(16.dp))
                Text(
                    text = stringResource(R.string.reader_mode_label),
                    style = MaterialTheme.typography.titleMedium,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = !settings.isScrollMode,
                        onClick = {
                            val updated = settings.copy(isScrollMode = false)
                            settings = updated
                            persist(updated)
                        },
                        label = { Text(stringResource(R.string.reader_mode_paged)) },
                    )
                    FilterChip(
                        selected = settings.isScrollMode,
                        onClick = {
                            val updated = settings.copy(isScrollMode = true)
                            settings = updated
                            persist(updated)
                        },
                        label = { Text(stringResource(R.string.reader_mode_scroll)) },
                    )
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    text = stringResource(R.string.reader_theme),
                    style = MaterialTheme.typography.titleMedium,
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ReaderThemeMode.entries.forEach { mode ->
                        FilterChip(
                            selected = settings.themeMode == mode,
                            onClick = {
                                val updated = settings.copy(themeMode = mode)
                                settings = updated
                                persist(updated)
                            },
                            label = {
                                Text(
                                    stringResource(
                                        when (mode) {
                                            ReaderThemeMode.SYSTEM -> R.string.reader_theme_system
                                            ReaderThemeMode.LIGHT -> R.string.reader_theme_light
                                            ReaderThemeMode.DARK -> R.string.reader_theme_dark
                                            ReaderThemeMode.SEPIA -> R.string.reader_theme_sepia
                                            ReaderThemeMode.BLACK -> R.string.reader_theme_black
                                        },
                                    ),
                                )
                            },
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    text = stringResource(R.string.reader_font_size_label),
                    style = MaterialTheme.typography.titleMedium,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = {
                            val updated = settings.copy(
                                fontScale = (settings.fontScale - 0.1f)
                                    .coerceIn(0.7f, 2.0f),
                            )
                            settings = updated
                            persist(updated)
                        },
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_remove),
                            contentDescription = stringResource(R.string.reader_font_decrease),
                        )
                    }
                    Text("%.1f".format(settings.fontScale))
                    IconButton(
                        onClick = {
                            val updated = settings.copy(
                                fontScale = (settings.fontScale + 0.1f)
                                    .coerceIn(0.7f, 2.0f),
                            )
                            settings = updated
                            persist(updated)
                        },
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_add),
                            contentDescription = stringResource(R.string.reader_font_increase),
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    text = stringResource(R.string.reader_line_spacing),
                    style = MaterialTheme.typography.titleMedium,
                )
                Slider(
                    value = settings.lineHeight,
                    onValueChange = { value ->
                        val updated = settings.copy(lineHeight = value)
                        settings = updated
                        persist(updated)
                    },
                    valueRange = 1.2f..2.2f,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.reader_justify_text),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f),
                    )
                    Switch(
                        checked = settings.justifyText,
                        onCheckedChange = { checked ->
                            val updated = settings.copy(justifyText = checked)
                            settings = updated
                            persist(updated)
                        },
                    )
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    text = stringResource(R.string.reader_margins),
                    style = MaterialTheme.typography.titleMedium,
                )
                Slider(
                    value = settings.horizontalMarginDp,
                    onValueChange = { value ->
                        val updated = settings.copy(horizontalMarginDp = value)
                        settings = updated
                        persist(updated)
                    },
                    valueRange = 16f..48f,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text("${settings.horizontalMarginDp.toInt()}dp")
                Spacer(Modifier.height(12.dp))
                Text(
                    text = stringResource(R.string.reader_brightness),
                    style = MaterialTheme.typography.titleMedium,
                )
                Slider(
                    value = settings.brightness ?: 1.0f,
                    onValueChange = { value ->
                        val updated = settings.copy(brightness = value)
                        settings = updated
                        persist(updated)
                    },
                    valueRange = 0.2f..1f,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(16.dp))
                HorizontalDivider()
                Spacer(Modifier.height(16.dp))
                OutlinedButton(
                    enabled = book != null &&
                        (currentFlatBlock?.block is BookBlock.Paragraph),
                    onClick = {
                        val currentBook = book
                        val flat = currentFlatBlock
                        val paragraph = flat?.block as? BookBlock.Paragraph
                        if (currentBook != null && flat != null && paragraph != null) {
                            val highlight = Highlight(
                                id = UUID.randomUUID().toString(),
                                bookId = currentBook.id,
                                anchorStart = BookAnchor.format(
                                    flat.chapterIndex,
                                    flat.startOffset,
                                ),
                                anchorEnd = BookAnchor.format(
                                    flat.chapterIndex,
                                    flat.startOffset + paragraph.text.length,
                                ),
                                text = paragraph.text,
                                note = null,
                                colorIndex = 0,
                                createdAt = System.currentTimeMillis(),
                            )
                            scope.launch(Dispatchers.Main) {
                                highlights = withContext(Dispatchers.IO) {
                                    LibraryStore(appContext).use { store ->
                                        store.addHighlight(highlight)
                                        store.highlightsForBook(currentBook.id)
                                    }
                                }
                                snackbarHostState.showSnackbar(highlightedMessage)
                            }
                        }
                        showDisplaySheet = false
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(R.string.reader_highlight_paragraph))
                }
                Spacer(Modifier.height(12.dp))
                OutlinedButton(
                    onClick = {
                        scope.launch(Dispatchers.IO) {
                            BookSettingsStore.clearOverrides(appContext, bookId)
                        }
                        globalBaseline?.let { settings = it }
                    },
                    Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(R.string.reader_reset_book_settings))
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }

    if (showToc) {
        val chapters = parsed?.chapters ?: emptyList()
        ModalBottomSheet(
            onDismissRequest = { showToc = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            shape = MaterialTheme.shapes.sheetTop,
            dragHandle = null,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
            ) {
                Text(
                    text = stringResource(R.string.reader_contents),
                    style = MaterialTheme.typography.titleLarge,
                )
                Spacer(Modifier.height(12.dp))
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp),
                ) {
                    itemsIndexed(chapters) { index, chapter ->
                        val selected = index == lastChapter
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(MaterialTheme.shapes.full)
                                .background(
                                    if (selected) {
                                        MaterialTheme.colorScheme.secondaryContainer
                                    } else {
                                        Color.Transparent
                                    },
                                    MaterialTheme.shapes.full,
                                )
                                .clickable {
                                    if (!settings.isScrollMode) {
                                        pendingAnchorOffset = 0
                                        pendingLastPage = false
                                        readChapter = index
                                        readPage = 0
                                        showToc = false
                                    } else {
                                        val target = flatBlocks.indexOfFirst { flat ->
                                            flat.chapterIndex == chapter.index
                                        }
                                        if (target >= 0) {
                                            scope.launch {
                                                listState.scrollToItem(target)
                                            }
                                        }
                                        showToc = false
                                    }
                                }
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = chapter.title,
                                style = if (selected) {
                                    MaterialTheme.typography.bodyLargeEmphasized
                                } else {
                                    MaterialTheme.typography.bodyLarge
                                },
                                modifier = Modifier.weight(1f),
                            )
                            if (selected) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_check),
                                    contentDescription = null,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showSearch) {
        ModalBottomSheet(
            onDismissRequest = { showSearch = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            shape = MaterialTheme.shapes.sheetTop,
            dragHandle = null,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
            ) {
                Text(
                    text = stringResource(R.string.reader_search_title),
                    style = MaterialTheme.typography.titleLarge,
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    label = { Text(stringResource(R.string.reader_search_hint)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { runSearch() }),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(12.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    FilterChip(
                        selected = wholeWord,
                        onClick = { wholeWord = !wholeWord },
                        label = { Text(stringResource(R.string.reader_whole_word)) },
                    )
                    if (!isSearching && searchQuery.trim().length >= 2) {
                        Text(
                            text = stringResource(R.string.reader_search_matches, searchHits.size),
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                if (isSearching) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp))
                        Text(
                            text = stringResource(R.string.reader_search_in_book),
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                } else if (searchQuery.trim().length >= 2 && searchHits.isEmpty()) {
                    Text(
                        text = stringResource(R.string.reader_search_no_results),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 420.dp),
                    ) {
                        items(
                            items = searchHits,
                            // String key avoids collisions if a chapter exceeds 100k chars.
                            key = { "${it.chapterIndex}:${it.charOffset}" },
                        ) { hit ->
                            val chTitle = parsed?.chapters?.getOrNull(hit.chapterIndex)?.title ?: ""
                            val highlightColor = MaterialTheme.colorScheme.primary
                            val matchLength = searchQuery.trim().length
                            val highlightStart = hit.matchStartInSnippet
                                .coerceIn(0, hit.snippet.length)
                            val highlightEnd = (hit.matchStartInSnippet + matchLength)
                                .coerceAtMost(hit.snippet.length)
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { jumpToHit(hit) }
                                    .padding(vertical = 10.dp),
                            ) {
                                Text(
                                    text = chTitle,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    text = buildAnnotatedString {
                                        append(hit.snippet)
                                        if (highlightEnd > highlightStart) {
                                            addStyle(
                                                SpanStyle(
                                                    color = highlightColor,
                                                    fontWeight = FontWeight.Bold,
                                                ),
                                                highlightStart,
                                                highlightEnd,
                                            )
                                        }
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            HorizontalDivider()
                        }
                    }
                }
            }
        }
    }
}

/**
 * Paragraph rendered with saved-highlight, speaking (whole-book and
 * selection read-aloud), and locally dragged selection spans. All ranges are
 * segment-relative to [text]: [highlightRanges] pairs a range with a color
 * index, [speakingRange] is the current whole-book sentence, and
 * [selectionSpeakRange] is the current selection sentence. A long-press drag
 * builds [selRange] locally and reports it via [onSelectionComplete] on drag
 * end; incrementing [clearSignal] clears the local selection.
 */
@Composable
private fun SelectableParagraphText(
    text: String,
    style: TextStyle,
    modifier: Modifier = Modifier,
    highlightRanges: List<Pair<IntRange, Int>>,
    speakingRange: IntRange?,
    selectionSpeakRange: IntRange?,
    onSelectionComplete: (IntRange) -> Unit,
    onClearSelection: () -> Unit,
    onHighlightTap: (IntRange) -> Unit = {},
    clearSignal: Int = 0,
    baseSpans: List<InlineSpan> = emptyList(),
    onLinkTap: (InlineSpan) -> Unit = {},
) {
    var layoutResult by remember(text, style) { mutableStateOf<TextLayoutResult?>(null) }
    var selRange by remember(text) { mutableStateOf<IntRange?>(null) }
    LaunchedEffect(clearSignal) {
        selRange = null
    }
    val scheme = MaterialTheme.colorScheme
    val highlightColors = listOf(
        scheme.tertiaryContainer,
        scheme.secondaryContainer,
        scheme.primaryContainer,
        scheme.errorContainer,
    )
    val annotated = buildAnnotatedString {
        append(text)
        baseSpans.forEach { span ->
            val start = span.start.coerceIn(0, text.length)
            val end = span.end.coerceIn(start, text.length)
            if (start < end) {
                addStyle(
                    when (span.kind) {
                        InlineSpan.Kind.BOLD -> SpanStyle(fontWeight = FontWeight.Bold)
                        InlineSpan.Kind.ITALIC -> SpanStyle(fontStyle = FontStyle.Italic)
                        InlineSpan.Kind.LINK_EXTERNAL -> SpanStyle(
                            color = scheme.primary,
                            textDecoration = TextDecoration.Underline,
                        )
                        InlineSpan.Kind.LINK_FOOTNOTE -> SpanStyle(
                            color = scheme.primary,
                            baselineShift = BaselineShift.Superscript,
                        )
                    },
                    start,
                    end,
                )
            }
        }
        highlightRanges.forEach { (range, colorIndex) ->
            val start = range.first.coerceIn(0, text.length)
            val endExclusive = (range.last + 1).coerceIn(0, text.length)
            if (start < endExclusive) {
                addStyle(
                    SpanStyle(background = highlightColors[colorIndex.mod(4)]),
                    start,
                    endExclusive,
                )
            }
        }
        speakingRange?.let { range ->
            val start = range.first.coerceIn(0, text.length)
            val endExclusive = (range.last + 1).coerceIn(0, text.length)
            if (start < endExclusive) {
                addStyle(
                    SpanStyle(background = scheme.secondaryContainer),
                    start,
                    endExclusive,
                )
            }
        }
        selectionSpeakRange?.let { range ->
            val start = range.first.coerceIn(0, text.length)
            val endExclusive = (range.last + 1).coerceIn(0, text.length)
            if (start < endExclusive) {
                addStyle(
                    SpanStyle(background = scheme.tertiaryContainer),
                    start,
                    endExclusive,
                )
            }
        }
        selRange?.let { range ->
            val start = range.first.coerceIn(0, text.length)
            val endExclusive = (range.last + 1).coerceIn(0, text.length)
            if (start < endExclusive) {
                addStyle(
                    SpanStyle(background = scheme.primaryContainer),
                    start,
                    endExclusive,
                )
            }
        }
    }
    Text(
        text = annotated,
        style = style,
        onTextLayout = { layoutResult = it },
        modifier = modifier
            .pointerInput(text, layoutResult, highlightRanges, baseSpans) {
                detectTapGestures(
                    onTap = { off ->
                        val lr = layoutResult ?: return@detectTapGestures
                        val o = lr.getOffsetForPosition(off)
                        val linkSpan = baseSpans.firstOrNull { span ->
                            (span.kind == InlineSpan.Kind.LINK_EXTERNAL ||
                                span.kind == InlineSpan.Kind.LINK_FOOTNOTE) &&
                                o in span.start until span.end
                        }
                        if (linkSpan != null) {
                            onLinkTap(linkSpan)
                        } else {
                            highlightRanges.firstOrNull { o in it.first }?.let { (range, _) ->
                                onHighlightTap(range)
                            }
                        }
                    },
                )
            }
            .pointerInput(text, layoutResult) {
            detectDragGesturesAfterLongPress(
                onDragStart = { offset ->
                    val lr = layoutResult
                    if (lr != null) {
                        val o = lr.getOffsetForPosition(offset)
                        selRange = o..o
                    }
                },
                onDrag = { change, _ ->
                    val lr = layoutResult
                    if (lr != null) {
                        val current = selRange
                        if (current != null) {
                            val o = lr.getOffsetForPosition(change.position)
                            selRange = minOf(current.first, o)..maxOf(current.first, o)
                            change.consume()
                        }
                    }
                },
                onDragEnd = {
                    val r = selRange
                    if (r != null && !r.isEmpty()) {
                        onSelectionComplete(r)
                    }
                },
                onDragCancel = {},
            )
        },
    )
}

@Composable
private fun BlockView(
    flatBlock: FlatBlock,
    settings: ReaderSettings,
    isFirstInChapter: Boolean = false,
    isFirstParagraphInChapter: Boolean = false,
    justify: Boolean = false,
    marginDp: Float = 24f,
    isHighlighted: Boolean = false,
    isSpeaking: Boolean = false,
    speakingRange: IntRange? = null,
    highlightRanges: List<Pair<IntRange, Int>> = emptyList(),
    selectionSpeakRange: IntRange? = null,
    clearSignal: Int = 0,
    onSelectionComplete: (IntRange) -> Unit = {},
    onClearSelection: () -> Unit = {},
    onHighlightTap: (IntRange) -> Unit = {},
    imageFiles: Map<String, File> = emptyMap(),
    onImageClick: (File, String) -> Unit = { _, _ -> },
    onLinkTap: (InlineSpan, FlatBlock) -> Unit = { _, _ -> },
) {
    when (val block = flatBlock.block) {
        is BookBlock.Image -> {
            val file = imageFiles[block.src]
            val bmp = rememberBookImage(file, 1024)
            if (bmp != null && file != null) {
                Image(
                    bitmap = bmp,
                    contentDescription = block.alt,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 12.dp, horizontal = 20.dp)
                        .clip(MaterialTheme.shapes.medium)
                        .clickable { onImageClick(file, block.alt) },
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .padding(vertical = 12.dp, horizontal = 20.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = block.alt.ifBlank { stringResource(R.string.reader_image_placeholder) },
                        style = MaterialTheme.typography.bodyMedium,
                        fontStyle = FontStyle.Italic,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }

        is BookBlock.Heading -> Box(
            modifier = if (isSpeaking) {
                Modifier.background(
                    MaterialTheme.colorScheme.secondaryContainer,
                    MaterialTheme.shapes.small,
                )
            } else {
                Modifier
            },
        ) {
            if (isFirstInChapter && block.level <= 2) {
                SelectionContainer {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 48.dp, bottom = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            text = block.text,
                            style = if (block.level == 1) {
                                MaterialTheme.typography.headlineLargeEmphasized
                            } else {
                                MaterialTheme.typography.headlineMediumEmphasized
                            },
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(12.dp))
                        Box(
                            Modifier
                                .size(width = 48.dp, height = 2.dp)
                                .background(
                                    MaterialTheme.colorScheme.primary,
                                    RoundedCornerShape(1.dp),
                                ),
                        )
                    }
                }
            } else {
                SelectionContainer {
                    Text(
                        text = block.text,
                        style = when (block.level) {
                            1 -> MaterialTheme.typography.headlineLarge
                            2 -> MaterialTheme.typography.headlineMedium
                            else -> MaterialTheme.typography.titleLarge
                        },
                        modifier = Modifier.padding(top = 24.dp, bottom = 8.dp, start = 20.dp, end = 20.dp),
                    )
                }
            }
        }

        is BookBlock.Paragraph -> {
            val baseParagraphStyle = MaterialTheme.typography.bodyLarge.copy(
                fontSize = 18.sp * settings.fontScale,
                lineHeight = 18.sp * settings.lineHeight * settings.fontScale,
            )
            val paragraphStyle = if (isFirstParagraphInChapter) {
                baseParagraphStyle
            } else {
                baseParagraphStyle.copy(textIndent = TextIndent(firstLine = 18.sp))
            }
            val paragraphTextAlign = if (justify) TextAlign.Justify else TextAlign.Start
            val paragraphModifier = Modifier.padding(horizontal = marginDp.dp, vertical = 8.dp)
            SelectableParagraphText(
                text = block.text,
                style = paragraphStyle.copy(textAlign = paragraphTextAlign),
                modifier = paragraphModifier,
                highlightRanges = highlightRanges,
                speakingRange = if (isSpeaking) speakingRange else null,
                selectionSpeakRange = selectionSpeakRange,
                onSelectionComplete = onSelectionComplete,
                onClearSelection = onClearSelection,
                onHighlightTap = onHighlightTap,
                clearSignal = clearSignal,
                baseSpans = block.spans,
                onLinkTap = { span -> onLinkTap(span, flatBlock) },
            )
        }

        is BookBlock.Separator -> Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 24.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                "⁂",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * Paragraph style shared by the paged measurer and the paged segment renderer.
 * Mirrors the [BlockView] paragraph construction exactly (scaled bodyLarge, no
 * indent for the first paragraph in a chapter, otherwise a first-line indent),
 * with text alignment folded into the style instead of passed as a separate
 * `Text` parameter so measurement breaks lines exactly as rendered.
 */
private fun bodyStyleFor(
    typography: Typography,
    settings: ReaderSettings,
    isFirstParaInChapter: Boolean,
): TextStyle {
    val base = typography.bodyLarge.copy(
        fontSize = 18.sp * settings.fontScale,
        lineHeight = 18.sp * settings.lineHeight * settings.fontScale,
        textAlign = if (settings.justifyText) TextAlign.Justify else TextAlign.Start,
    )
    return if (isFirstParaInChapter) {
        base
    } else {
        base.copy(textIndent = TextIndent(firstLine = 18.sp))
    }
}

/**
 * Heading style shared by the paged measurer and the paged segment renderer.
 * Mirrors [BlockView]: a first-in-chapter level 1-2 heading uses the emphasized
 * style centered (alignment folded into the style for measurement parity);
 * every other heading uses the plain level mapping.
 */
private fun headStyleFor(
    typography: Typography,
    block: BookBlock.Heading,
    isFirstInChapter: Boolean,
): TextStyle {
    return if (isFirstInChapter && block.level <= 2) {
        (if (block.level == 1) {
            typography.headlineLargeEmphasized
        } else {
            typography.headlineMediumEmphasized
        }).copy(textAlign = TextAlign.Center)
    } else {
        when (block.level) {
            1 -> typography.headlineLarge
            2 -> typography.headlineMedium
            else -> typography.titleLarge
        }
    }
}

/**
 * One slice segment of a block in paged mode: [segmentText] is the substring of
 * the block's full text starting at [segmentStart] (offsets in full-block
 * coordinates). Selection is limited to the segment (v1). Paragraph vertical
 * padding is 8dp top and bottom per segment; a paragraph split across pages
 * therefore renders slightly taller than measured (the page column scrolls).
 */
@Composable
private fun PagedSegment(
    flatBlock: FlatBlock,
    segmentText: String,
    segmentStart: Int,
    isFirstInChapter: Boolean = false,
    isFirstParaInChapter: Boolean = false,
    isHighlighted: Boolean = false,
    isSpeaking: Boolean = false,
    speakingRange: IntRange? = null,
    highlightRanges: List<Pair<IntRange, Int>> = emptyList(),
    selectionSpeakRange: IntRange? = null,
    clearSignal: Int = 0,
    onSelectionComplete: (IntRange) -> Unit = {},
    onClearSelection: () -> Unit = {},
    onHighlightTap: (IntRange) -> Unit = {},
    settings: ReaderSettings,
    imageFiles: Map<String, File> = emptyMap(),
    onImageClick: (File, String) -> Unit = { _, _ -> },
    onLinkTap: (InlineSpan, FlatBlock) -> Unit = { _, _ -> },
) {
    val marginDp = settings.horizontalMarginDp
    when (val block = flatBlock.block) {
        is BookBlock.Image -> {
            val file = imageFiles[block.src]
            val bmp = rememberBookImage(file, 1024)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(96.dp)
                    .padding(horizontal = marginDp.dp),
                contentAlignment = Alignment.Center,
            ) {
                if (bmp != null && file != null) {
                    Image(
                        bitmap = bmp,
                        contentDescription = block.alt,
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(MaterialTheme.shapes.medium)
                            .clickable { onImageClick(file, block.alt) },
                    )
                } else {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            painter = painterResource(R.drawable.ic_menu_book),
                            contentDescription = null,
                        )
                        if (segmentText.isNotBlank()) {
                            Text(
                                text = segmentText,
                                style = MaterialTheme.typography.bodyMedium,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                }
            }
        }

        is BookBlock.Heading -> Box(
            modifier = if (isSpeaking) {
                Modifier.background(
                    MaterialTheme.colorScheme.secondaryContainer,
                    MaterialTheme.shapes.small,
                )
            } else {
                Modifier
            },
        ) {
            if (segmentStart == 0 && isFirstInChapter && block.level <= 2) {
                SelectionContainer {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(
                                start = marginDp.dp,
                                end = marginDp.dp,
                                top = 48.dp,
                                bottom = 8.dp,
                            ),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            text = segmentText,
                            style = headStyleFor(MaterialTheme.typography, block, true),
                        )
                        Spacer(Modifier.height(12.dp))
                        Box(
                            Modifier
                                .size(width = 48.dp, height = 2.dp)
                                .background(
                                    MaterialTheme.colorScheme.primary,
                                    RoundedCornerShape(1.dp),
                                ),
                        )
                    }
                }
            } else {
                SelectionContainer {
                    Text(
                        text = segmentText,
                        style = headStyleFor(MaterialTheme.typography, block, false),
                        modifier = Modifier.padding(
                            start = marginDp.dp,
                            end = marginDp.dp,
                            top = 24.dp,
                            bottom = 8.dp,
                        ),
                    )
                }
            }
        }

        is BookBlock.Paragraph -> {
            val style = bodyStyleFor(MaterialTheme.typography, settings, isFirstParaInChapter)
            val modifier = Modifier.padding(horizontal = marginDp.dp, vertical = 8.dp)
            val segmentEndExclusive = segmentStart + segmentText.length
            fun clippedShifted(range: IntRange?): IntRange? {
                if (range == null) {
                    return null
                }
                val intersectStart = maxOf(range.first, segmentStart)
                val intersectEndExclusive = minOf(range.last + 1, segmentEndExclusive)
                return if (intersectStart < intersectEndExclusive) {
                    (intersectStart - segmentStart)..(intersectEndExclusive - segmentStart - 1)
                } else {
                    null
                }
            }
            val segmentHighlightRanges = highlightRanges.mapNotNull { (range, colorIndex) ->
                val intersectStart = maxOf(range.first, segmentStart)
                val intersectEndExclusive = minOf(range.last + 1, segmentEndExclusive)
                if (intersectStart < intersectEndExclusive) {
                    ((intersectStart - segmentStart)..
                        (intersectEndExclusive - segmentStart - 1)) to colorIndex
                } else {
                    null
                }
            }
            val segmentBaseSpans = block.spans.mapNotNull { span ->
                val s = maxOf(span.start, segmentStart)
                val e = minOf(span.end, segmentEndExclusive)
                if (s < e) {
                    span.copy(start = s - segmentStart, end = e - segmentStart)
                } else {
                    null
                }
            }
            SelectableParagraphText(
                text = segmentText,
                style = style,
                modifier = modifier,
                highlightRanges = segmentHighlightRanges,
                speakingRange = clippedShifted(if (isSpeaking) speakingRange else null),
                selectionSpeakRange = clippedShifted(selectionSpeakRange),
                onSelectionComplete = onSelectionComplete,
                onClearSelection = onClearSelection,
                onHighlightTap = onHighlightTap,
                clearSignal = clearSignal,
                baseSpans = segmentBaseSpans,
                onLinkTap = { segmentSpan ->
                    onLinkTap(
                        segmentSpan.copy(
                            start = segmentSpan.start + segmentStart,
                            end = segmentSpan.end + segmentStart,
                        ),
                        flatBlock,
                    )
                },
            )
        }

        is BookBlock.Separator -> Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 16.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                "⁂",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
