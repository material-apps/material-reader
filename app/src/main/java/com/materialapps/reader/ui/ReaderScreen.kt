package com.materialapps.reader.ui

import android.app.Activity
import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.text.style.TextOverflow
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
import com.materialapps.reader.data.Highlight
import com.materialapps.reader.data.LibraryStore
import com.materialapps.reader.data.ReaderSettings
import com.materialapps.reader.data.ReaderSettingsStore
import com.materialapps.reader.data.ReaderThemeMode
import com.materialapps.reader.parser.BookBlock
import com.materialapps.reader.parser.EpubParser
import com.materialapps.reader.parser.ParsedBook
import com.materialapps.reader.parser.TxtParser
import com.materialapps.reader.tts.ReaderTts
import com.materialapps.reader.tts.SentenceSplitter
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderScreen(bookId: String, onBack: () -> Unit) {
    val context = LocalContext.current
    val appContext = context.applicationContext
    val activity = context as? Activity
    val scope = rememberCoroutineScope()

    var book by remember(bookId) { mutableStateOf<Book?>(null) }
    var parsed by remember(bookId) { mutableStateOf<ParsedBook?>(null) }
    var bookLanguage by remember { mutableStateOf<String?>(null) }
    var isLoading by remember(bookId) { mutableStateOf(true) }
    var loadFailed by remember(bookId) { mutableStateOf(false) }
    var settings by remember(bookId) { mutableStateOf(ReaderSettings()) }
    var showToc by remember(bookId) { mutableStateOf(false) }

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
    val ttsRef = remember { mutableStateOf<ReaderTts?>(null) }

    fun persist(newSettings: ReaderSettings) {
        scope.launch(Dispatchers.IO) {
            ReaderSettingsStore(appContext).save(newSettings)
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
                    val loadedSettings = ReaderSettingsStore(appContext).load()
                    loadedHighlights = runCatching { store.highlightsForBook(bookId) }
                        .getOrDefault(emptyList())
                    Triple(loadedBook, parsedBook, loadedSettings)
                }
            }
            val loadedBook = result.first
            val loadedParsed = result.second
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
            settings = result.third
            initialIndex = startIndex
            lastChapter = loadedBook.progressChapter
            lastOffset = loadedBook.progressOffset
            lastPercent = loadedBook.progressPercent.coerceIn(0f, 1f)
            currentChapterTitle = loadedFlat.getOrNull(startIndex)?.chapterTitle ?: ""
            // parsed is published last, after initialIndex, so the list state created for
            // the loaded book already starts at the saved position.
            parsed = loadedParsed
            bookLanguage = loadedParsed.language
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
                CoroutineScope(Dispatchers.IO).launch {
                    runCatching {
                        LibraryStore(appContext).use { store ->
                            store.updateProgress(id, chapter, offset, percent)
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
                    // onDone means sentence origIdx has finished, so highlight the next
                    // sentence; when there is none, playback has ended and speaking stops.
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

    // Block at the tracked reading position, for bookmark/highlight actions.
    val currentFlatBlock = remember(flatBlocks, lastChapter, lastOffset) {
        if (flatBlocks.isEmpty()) {
            null
        } else {
            flatBlocks.getOrNull(initialFlatIndex(flatBlocks, lastChapter, lastOffset))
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
                    )
                }
            },
            bottomBar = {
                if (showChrome) {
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

                        else -> Box(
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
) {
    when (val block = flatBlock.block) {
        is BookBlock.Image -> Box(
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

        is BookBlock.Paragraph -> SelectionContainer {
            Box(
                modifier = if (isHighlighted) {
                    Modifier.background(
                        MaterialTheme.colorScheme.secondaryContainer,
                        MaterialTheme.shapes.small,
                    )
                } else {
                    Modifier
                },
            ) {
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
                val range = speakingRange
                if (isSpeaking && range != null) {
                    val speakingColor = MaterialTheme.colorScheme.secondaryContainer
                    val safeFirst = range.first.coerceIn(0, block.text.length)
                    val safeEndExclusive = (range.last + 1).coerceIn(safeFirst, block.text.length)
                    val annotated = buildAnnotatedString {
                        append(block.text)
                        if (safeEndExclusive > safeFirst) {
                            addStyle(
                                SpanStyle(background = speakingColor),
                                safeFirst,
                                safeEndExclusive,
                            )
                        }
                    }
                    Text(
                        text = annotated,
                        style = paragraphStyle,
                        textAlign = paragraphTextAlign,
                        modifier = paragraphModifier,
                    )
                } else {
                    Text(
                        text = block.text,
                        style = paragraphStyle,
                        textAlign = paragraphTextAlign,
                        modifier = paragraphModifier,
                    )
                }
            }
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
