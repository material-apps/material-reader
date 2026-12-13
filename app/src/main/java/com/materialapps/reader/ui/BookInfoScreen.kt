@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.materialapps.reader.ui

import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.materialapps.reader.R
import com.materialapps.reader.full
import com.materialapps.reader.sheetTop
import com.materialapps.reader.data.Book
import com.materialapps.reader.data.BookFormat
import com.materialapps.reader.data.BookInfoCache
import com.materialapps.reader.data.BookInfoConsent
import com.materialapps.reader.data.BookInfoLookup
import com.materialapps.reader.data.BookInfoNetworkException
import com.materialapps.reader.data.BookImporter
import com.materialapps.reader.data.LibraryStore
import com.materialapps.reader.data.OlCandidate
import com.materialapps.reader.data.OlDetails
import com.materialapps.reader.data.OlEdition
import com.materialapps.reader.parser.EpubParser
import com.materialapps.reader.parser.TxtParser
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

@Composable
fun BookInfoScreen(bookId: String, onBack: () -> Unit, onOpenAuthor: (String) -> Unit = {}) {
    val context = LocalContext.current
    val appContext = context.applicationContext
    val scope = rememberCoroutineScope()

    var book by remember { mutableStateOf<Book?>(null) }
    var cache by remember { mutableStateOf<BookInfoCache?>(null) }
    var embeddedTitle by remember { mutableStateOf("") }
    var embeddedAuthor by remember { mutableStateOf<String?>(null) }
    var embeddedIsbn by remember { mutableStateOf<String?>(null) }
    var highlightCount by remember { mutableIntStateOf(0) }
    var bookmarkCount by remember { mutableIntStateOf(0) }
    var readingSeconds by remember { mutableLongStateOf(0L) }
    var isLoading by remember { mutableStateOf(true) }

    var queryTitle by remember { mutableStateOf("") }
    var queryAuthor by remember { mutableStateOf("") }

    var isSearching by remember { mutableStateOf(false) }
    var candidates by remember { mutableStateOf<List<OlCandidate>?>(null) }
    var showConsent by remember { mutableStateOf(false) }
    var errorRes by remember { mutableStateOf<Int?>(null) }

    var coverVersion by remember { mutableIntStateOf(0) }
    var coverBitmap by remember { mutableStateOf<ImageBitmap?>(null) }

    LaunchedEffect(bookId) {
        val loaded = withContext(Dispatchers.IO) {
            var loadedBook: Book? = null
            var loadedCache: BookInfoCache? = null
            var loadedHighlights = 0
            var loadedBookmarks = 0
            var loadedReadingSeconds = 0L
            var loadedTitle = ""
            var loadedAuthor: String? = null
            var loadedIsbn: String? = null
            var loadedQueryTitle = ""
            var loadedQueryAuthor = ""
            runCatching {
                LibraryStore(appContext).use { store ->
                    val storedBook = store.bookById(bookId)
                    if (storedBook != null) {
                        loadedBook = storedBook
                        loadedCache = store.getBookInfoCache(bookId)
                        loadedHighlights = store.highlightsForBook(bookId).size
                        loadedBookmarks = store.bookmarksForBook(bookId).size
                        loadedReadingSeconds = store.totalActiveSeconds(bookId)
                        val parsed = try {
                            val file = BookImporter.bookFile(appContext, storedBook)
                            file.inputStream().use { input ->
                                when (storedBook.format) {
                                    BookFormat.EPUB -> EpubParser.parse(input, storedBook.title)
                                    BookFormat.TXT -> TxtParser.parse(input, storedBook.title)
                                }
                            }
                        } catch (e: Exception) {
                            null
                        }
                        val parsedCoverBytes = parsed?.coverBytes
                        if (parsedCoverBytes != null) {
                            runCatching {
                                val coversDir = File(appContext.filesDir, "covers")
                                if (!coversDir.exists()) coversDir.mkdirs()
                                val coverFile = File(coversDir, "${storedBook.id}.cover")
                                if (!coverFile.exists()) {
                                    coverFile.writeBytes(parsedCoverBytes)
                                }
                            }
                        }
                        loadedTitle = parsed?.title?.takeIf { it.isNotBlank() } ?: storedBook.title
                        loadedAuthor = storedBook.author ?: parsed?.author
                        loadedIsbn = parsed?.isbn
                        loadedQueryTitle = loadedTitle
                        loadedQueryAuthor = loadedAuthor ?: ""
                    }
                }
            }
            LoadedBookInfo(
                book = loadedBook,
                cache = loadedCache,
                highlightCount = loadedHighlights,
                bookmarkCount = loadedBookmarks,
                readingSeconds = loadedReadingSeconds,
                embeddedTitle = loadedTitle,
                embeddedAuthor = loadedAuthor,
                embeddedIsbn = loadedIsbn,
                queryTitle = loadedQueryTitle,
                queryAuthor = loadedQueryAuthor,
            )
        }
        book = loaded.book
        cache = loaded.cache
        highlightCount = loaded.highlightCount
        bookmarkCount = loaded.bookmarkCount
        readingSeconds = loaded.readingSeconds
        embeddedTitle = loaded.embeddedTitle
        embeddedAuthor = loaded.embeddedAuthor
        embeddedIsbn = loaded.embeddedIsbn
        queryTitle = loaded.queryTitle
        queryAuthor = loaded.queryAuthor
        isLoading = false
    }

    LaunchedEffect(bookId, cache?.fetchedAt, coverVersion) {
        coverBitmap = withContext(Dispatchers.IO) {
            try {
                val file = File(appContext.filesDir, "covers/$bookId.cover")
                if (!file.exists()) return@withContext null
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(file.absolutePath, bounds)
                var sampleSize = 1
                while (bounds.outWidth / sampleSize > 512 || bounds.outHeight / sampleSize > 512) {
                    sampleSize *= 2
                }
                val decodeOptions = BitmapFactory.Options().apply { inSampleSize = sampleSize }
                BitmapFactory.decodeFile(file.absolutePath, decodeOptions)?.asImageBitmap()
            } catch (e: Exception) {
                null
            }
        }
    }

    fun errorResFor(error: Throwable): Int =
        when (val networkError = error as? BookInfoNetworkException) {
            null -> R.string.bookinfo_error_generic
            else -> when {
                networkError.httpCode == 429 -> R.string.bookinfo_error_rate_limited
                networkError.message == "network" -> R.string.bookinfo_error_network
                else -> R.string.bookinfo_error_generic
            }
        }

    fun saveDetails(details: OlDetails) {
        scope.launch {
            val info = persistOlDetails(appContext, bookId, embeddedIsbn, details)
            cache = info
            coverVersion++
            isSearching = false
            errorRes = null
        }
    }

    fun startSearch(forceTitleAuthor: Boolean = false) {
        if (isSearching) return
        isSearching = true
        errorRes = null
        candidates = null
        val isbnQuery = embeddedIsbn
        val titleQuery = queryTitle.trim()
        val authorQuery = queryAuthor.trim().ifBlank { null }
        scope.launch {
            val result: SearchResult = withContext(Dispatchers.IO) {
                try {
                    var details: OlDetails? =
                        if (!forceTitleAuthor && isbnQuery != null) {
                            BookInfoLookup.searchByIsbn(isbnQuery)
                        } else {
                            null
                        }
                    if (details == null) {
                        val foundCandidates =
                            BookInfoLookup.searchByTitleAuthor(titleQuery, authorQuery)
                        when {
                            foundCandidates.isEmpty() -> return@withContext SearchResult.NotFound
                            foundCandidates.size == 1 -> {
                                details = BookInfoLookup.fetchWorkDetails(foundCandidates[0].workKey)
                            }
                            else -> return@withContext SearchResult.CandidatesResult(foundCandidates)
                        }
                    }
                    val foundDetails = details
                    if (foundDetails != null) {
                        SearchResult.Found(foundDetails)
                    } else {
                        SearchResult.NotFound
                    }
                } catch (e: BookInfoNetworkException) {
                    SearchResult.Failed(e)
                } catch (e: Exception) {
                    SearchResult.Failed(e)
                }
            }
            when (result) {
                is SearchResult.Found -> saveDetails(result.details)
                is SearchResult.CandidatesResult -> {
                    isSearching = false
                    candidates = result.candidates
                }
                SearchResult.NotFound -> {
                    isSearching = false
                    errorRes = R.string.bookinfo_not_found
                }
                is SearchResult.Failed -> {
                    isSearching = false
                    errorRes = errorResFor(result.error)
                }
            }
        }
    }

    fun onLookupClicked() {
        if (!BookInfoConsent.hasConsented(appContext)) {
            showConsent = true
        } else {
            startSearch()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.bookinfo_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            painter = painterResource(R.drawable.ic_arrow_back),
                            contentDescription = stringResource(R.string.reader_back),
                        )
                    }
                },
                actions = {
                    if (cache != null) {
                        TextButton(onClick = { startSearch(forceTitleAuthor = false) }) {
                            Text(stringResource(R.string.bookinfo_refresh))
                        }
                    }
                },
            )
        },
    ) { padding ->
        if (isLoading) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator()
            }
        } else if (book == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(R.string.bookinfo_error_generic),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        } else {
            val currentBook = book!!
            val currentCache = cache
            Column(
                modifier = Modifier
                    .padding(padding)
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.largeIncreased,
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                    ),
                    border = null,
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val bitmap = coverBitmap
                        if (bitmap != null) {
                            Image(
                                bitmap = bitmap,
                                contentDescription = currentCache?.title
                                    ?.takeIf { it.isNotBlank() } ?: embeddedTitle,
                                modifier = Modifier
                                    .size(96.dp)
                                    .clip(MaterialTheme.shapes.medium),
                                contentScale = ContentScale.Crop,
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(96.dp)
                                    .clip(MaterialTheme.shapes.medium)
                                    .background(MaterialTheme.colorScheme.secondaryContainer),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_menu_book),
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.size(48.dp),
                                )
                            }
                        }
                        Spacer(Modifier.width(16.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = currentCache?.title?.takeIf { it.isNotBlank() }
                                    ?: embeddedTitle,
                                style = MaterialTheme.typography.titleLargeEmphasized,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val displayAuthor = currentCache?.author?.takeIf { it.isNotBlank() }
                                ?: embeddedAuthor?.takeIf { it.isNotBlank() }
                            if (displayAuthor != null) {
                                TextButton(
                                    onClick = { onOpenAuthor(displayAuthor) },
                                    modifier = Modifier.padding(top = 4.dp),
                                ) {
                                    Text(
                                        text = displayAuthor,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            val metaLine = listOfNotNull(
                                currentCache?.publishDate,
                                currentCache?.publisher,
                            ).filter { it.isNotBlank() }.joinToString(" · ")
                            if (metaLine.isNotBlank()) {
                                Text(
                                    text = metaLine,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(top = 4.dp),
                                )
                            }
                        }
                    }
                }

                if (isSearching && currentCache != null) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.largeIncreased,
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                    ),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        InfoRow(
                            labelRes = R.string.bookinfo_progress_label,
                            valueText = stringResource(
                                R.string.library_progress_percent,
                                (currentBook.progressPercent.coerceIn(0f, 1f) * 100).roundToInt(),
                            ),
                        )
                        InfoRow(
                            labelRes = R.string.bookinfo_highlights_label,
                            valueText = highlightCount.toString(),
                        )
                        InfoRow(
                            labelRes = R.string.bookinfo_bookmarks_label,
                            valueText = bookmarkCount.toString(),
                        )
                        InfoRow(
                            labelRes = R.string.bookinfo_reading_time,
                            valueText = stringResource(
                                R.string.bookinfo_duration_format,
                                readingSeconds / 3600,
                                (readingSeconds % 3600) / 60,
                            ),
                        )
                    }
                }

                if (currentCache != null) {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.largeIncreased,
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                        ),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            InfoRow(
                                labelRes = R.string.bookinfo_publisher,
                                valueText = currentCache.publisher ?: "—",
                            )
                            InfoRow(
                                labelRes = R.string.bookinfo_published,
                                valueText = currentCache.publishDate ?: "—",
                            )
                            currentCache.isbn?.takeIf { it.isNotBlank() }?.let { isbn ->
                                InfoRow(
                                    labelRes = R.string.bookinfo_isbn,
                                    valueText = isbn,
                                )
                            }
                        }
                    }

                    currentCache.description?.takeIf { it.isNotBlank() }?.let { description ->
                        Text(
                            text = stringResource(R.string.bookinfo_about),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            text = description,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }

                    if (currentCache.subjects.isNotEmpty()) {
                        Text(
                            text = stringResource(R.string.bookinfo_subjects),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(currentCache.subjects) { subject ->
                                Surface(
                                    shape = MaterialTheme.shapes.full,
                                    color = MaterialTheme.colorScheme.secondaryContainer,
                                ) {
                                    Text(
                                        text = subject,
                                        style = MaterialTheme.typography.labelMedium,
                                        modifier = Modifier.padding(
                                            horizontal = 12.dp,
                                            vertical = 6.dp,
                                        ),
                                    )
                                }
                            }
                        }
                    }

                    currentCache.ratingAvg?.let { ratingAvg ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                painter = painterResource(R.drawable.ic_star),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = stringResource(
                                    R.string.bookinfo_ratings_format,
                                    "%.1f".format(ratingAvg),
                                    currentCache.ratingsCount ?: 0,
                                ),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                    }

                    Text(
                        text = stringResource(R.string.bookinfo_source_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    currentCache.olKey?.takeIf { it.isNotBlank() }?.let { olKey ->
                        OutlinedButton(
                            onClick = {
                                try {
                                    context.startActivity(
                                        Intent(
                                            Intent.ACTION_VIEW,
                                            Uri.parse("https://openlibrary.org$olKey"),
                                        ),
                                    )
                                } catch (_: Exception) {
                                    // No handler for the link; ignore the tap.
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_open_in_new),
                                contentDescription = null,
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.bookinfo_open_library))
                        }
                    }
                } else {
                    HorizontalDivider()
                    Text(
                        text = stringResource(R.string.bookinfo_edit_hint),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    OutlinedTextField(
                        value = queryTitle,
                        onValueChange = { queryTitle = it },
                        label = { Text(stringResource(R.string.bookinfo_query_title_label)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = queryAuthor,
                        onValueChange = { queryAuthor = it },
                        label = { Text(stringResource(R.string.bookinfo_query_author_label)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    errorRes?.let { errorId ->
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = MaterialTheme.shapes.largeIncreased,
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.errorContainer,
                            ),
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Text(
                                    text = stringResource(errorId),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                )
                                TextButton(onClick = { startSearch() }) {
                                    Text(stringResource(R.string.bookinfo_retry))
                                }
                            }
                        }
                    }
                    Button(
                        onClick = { onLookupClicked() },
                        enabled = !isSearching,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        if (isSearching) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.bookinfo_searching))
                        } else {
                            Text(stringResource(R.string.bookinfo_lookup))
                        }
                    }
                }
            }
        }
    }

    if (showConsent) {
        AlertDialog(
            onDismissRequest = { showConsent = false },
            title = { Text(stringResource(R.string.bookinfo_consent_title)) },
            text = { Text(stringResource(R.string.bookinfo_consent_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        BookInfoConsent.setConsented(appContext)
                        showConsent = false
                        startSearch()
                    },
                ) {
                    Text(stringResource(R.string.bookinfo_consent_accept))
                }
            },
            dismissButton = {
                TextButton(onClick = { showConsent = false }) {
                    Text(stringResource(R.string.bookinfo_consent_decline))
                }
            },
        )
    }

    candidates?.let { candidateList ->
        ModalBottomSheet(
            onDismissRequest = { candidates = null },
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
                    text = stringResource(R.string.bookinfo_candidate_hint),
                    style = MaterialTheme.typography.titleLarge,
                )
                Spacer(Modifier.height(12.dp))
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp),
                ) {
                    items(candidateList) { candidate ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    candidates = null
                                    isSearching = true
                                    errorRes = null
                                    scope.launch {
                                        val outcome = withContext(Dispatchers.IO) {
                                            runCatching {
                                                BookInfoLookup.fetchWorkDetails(candidate.workKey)
                                            }
                                        }
                                        outcome
                                            .onSuccess { details ->
                                                if (details != null) {
                                                    saveDetails(details)
                                                } else {
                                                    isSearching = false
                                                    errorRes = R.string.bookinfo_not_found
                                                }
                                            }
                                            .onFailure { error ->
                                                isSearching = false
                                                errorRes = errorResFor(error)
                                            }
                                    }
                                }
                                .padding(vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column {
                                Text(
                                    text = candidate.title,
                                    style = MaterialTheme.typography.bodyLarge,
                                )
                                val subtitle = listOfNotNull(
                                    candidate.author,
                                    candidate.year?.toString(),
                                ).joinToString(" · ")
                                if (subtitle.isNotBlank()) {
                                    Text(
                                        text = subtitle,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                candidate.isbn?.let { isbn ->
                                    Text(
                                        text = isbn,
                                        style = MaterialTheme.typography.labelSmall,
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

@Composable
fun BookInfoOnlineScreen(
    workKey: String,
    titleFallback: String?,
    onBack: () -> Unit,
    onOpenAuthor: (String) -> Unit,
) {
    val context = LocalContext.current
    var details by remember(workKey) { mutableStateOf<OlDetails?>(null) }
    var editions by remember(workKey) { mutableStateOf<List<OlEdition>>(emptyList()) }
    var selectedEdition by remember(workKey) { mutableStateOf<OlEdition?>(null) }
    var coverBitmap by remember(workKey) { mutableStateOf<ImageBitmap?>(null) }
    var isLoading by remember(workKey) { mutableStateOf(true) }
    var errorRes by remember(workKey) { mutableStateOf<Int?>(null) }
    var refreshKey by remember(workKey) { mutableIntStateOf(0) }

    fun errorResFor(error: Throwable): Int =
        when (val networkError = error as? BookInfoNetworkException) {
            null -> R.string.bookinfo_error_generic
            else -> when {
                networkError.httpCode == 429 -> R.string.bookinfo_error_rate_limited
                networkError.message == "network" -> R.string.bookinfo_error_network
                else -> R.string.bookinfo_error_generic
            }
        }

    LaunchedEffect(workKey, refreshKey) {
        isLoading = true
        errorRes = null
        val result = withContext(Dispatchers.IO) {
            runCatching {
                val fetchedDetails = BookInfoLookup.fetchWorkDetails(workKey)
                val fetchedEditions = runCatching {
                    BookInfoLookup.fetchEditions(workKey)
                }.getOrDefault(emptyList())
                val coverBytes = fetchedDetails?.coverUrl?.let {
                    BookInfoLookup.downloadCover(it, 750_000)
                }
                val bitmap = coverBytes?.let { decodeSampledBytes(it, 512) }
                Triple(fetchedDetails, fetchedEditions, bitmap)
            }
        }
        result.onSuccess { (fetchedDetails, fetchedEditions, bitmap) ->
            details = fetchedDetails
            editions = fetchedEditions
            selectedEdition = fetchedEditions.firstOrNull()
            coverBitmap = bitmap
            isLoading = false
            if (fetchedDetails == null) {
                errorRes = R.string.bookinfo_not_found
            }
        }.onFailure { error ->
            details = null
            editions = emptyList()
            selectedEdition = null
            coverBitmap = null
            isLoading = false
            errorRes = errorResFor(error)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.bookinfo_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            painter = painterResource(R.drawable.ic_arrow_back),
                            contentDescription = stringResource(R.string.reader_back),
                        )
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (isLoading) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 32.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator()
                }
            } else if (errorRes != null) {
                Text(
                    text = stringResource(errorRes!!),
                    style = MaterialTheme.typography.bodyMedium,
                )
                TextButton(onClick = { refreshKey++ }) {
                    Text(stringResource(R.string.bookinfo_retry))
                }
            } else {
                details?.let { currentDetails ->
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.largeIncreased,
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                        ),
                        border = null,
                    ) {
                        Row(
                            modifier = Modifier.padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            val bitmap = coverBitmap
                            if (bitmap != null) {
                                Image(
                                    bitmap = bitmap,
                                    contentDescription = currentDetails.title
                                        ?.takeIf { it.isNotBlank() } ?: titleFallback,
                                    modifier = Modifier
                                        .size(96.dp)
                                        .clip(MaterialTheme.shapes.medium),
                                    contentScale = ContentScale.Crop,
                                )
                            } else {
                                Box(
                                    modifier = Modifier
                                        .size(96.dp)
                                        .clip(MaterialTheme.shapes.medium)
                                        .background(MaterialTheme.colorScheme.secondaryContainer),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_menu_book),
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.size(48.dp),
                                    )
                                }
                            }
                            Spacer(Modifier.width(16.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = currentDetails.title?.takeIf { it.isNotBlank() }
                                        ?: titleFallback ?: "",
                                    style = MaterialTheme.typography.titleLargeEmphasized,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                currentDetails.author?.takeIf { it.isNotBlank() }?.let { authorName ->
                                    TextButton(
                                        onClick = { onOpenAuthor(authorName) },
                                        modifier = Modifier.padding(top = 4.dp),
                                    ) {
                                        Text(
                                            text = authorName,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                                currentDetails.firstPublishYear?.let { year ->
                                    Text(
                                        text = year.toString(),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(top = 4.dp),
                                    )
                                }
                            }
                        }
                    }

                    val publisher = selectedEdition?.publisher?.takeIf { it.isNotBlank() }
                    val published = selectedEdition?.publishDate?.takeIf { it.isNotBlank() }
                        ?: currentDetails.firstPublishYear?.toString()
                    val pages = selectedEdition?.pages
                    val isbn = selectedEdition?.isbn13?.takeIf { it.isNotBlank() }
                        ?: selectedEdition?.isbn10?.takeIf { it.isNotBlank() }
                    if (publisher != null || published != null || pages != null || isbn != null) {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = MaterialTheme.shapes.largeIncreased,
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                            ),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                publisher?.let {
                                    InfoRow(R.string.bookinfo_publisher, it)
                                }
                                published?.let {
                                    InfoRow(R.string.bookinfo_published, it)
                                }
                                pages?.let {
                                    InfoRowText(stringResource(R.string.bookinfo_pages), it.toString())
                                }
                                isbn?.let {
                                    InfoRow(R.string.bookinfo_isbn, it)
                                }
                            }
                        }
                    }

                    if (editions.size > 1) {
                        Text(
                            text = stringResource(R.string.bookinfo_editions),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 240.dp),
                        ) {
                            items(editions) { edition ->
                                val isSelected = edition == selectedEdition
                                val editionLine = listOfNotNull(
                                    edition.publisher,
                                    edition.publishDate,
                                    edition.pages?.toString(),
                                    edition.isbn13,
                                ).filter { it.isNotBlank() }.joinToString(" · ")
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(MaterialTheme.shapes.medium)
                                        .background(
                                            if (isSelected) {
                                                MaterialTheme.colorScheme.secondaryContainer
                                            } else {
                                                Color.Transparent
                                            }
                                        )
                                        .clickable { selectedEdition = edition }
                                        .padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column {
                                        val rowTitle = edition.title?.takeIf { it.isNotBlank() }
                                            ?: editionLine.takeIf { it.isNotBlank() }
                                            ?: (edition.key ?: "")
                                        if (rowTitle.isNotBlank()) {
                                            Text(
                                                text = rowTitle,
                                                style = MaterialTheme.typography.bodyLarge,
                                            )
                                        }
                                        if (edition.title != null && editionLine.isNotBlank()) {
                                            Text(
                                                text = editionLine,
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    currentDetails.description?.takeIf { it.isNotBlank() }?.let { description ->
                        Text(
                            text = stringResource(R.string.bookinfo_about),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            text = description,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }

                    if (currentDetails.subjects.isNotEmpty()) {
                        Text(
                            text = stringResource(R.string.bookinfo_subjects),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(currentDetails.subjects) { subject ->
                                Surface(
                                    shape = MaterialTheme.shapes.full,
                                    color = MaterialTheme.colorScheme.secondaryContainer,
                                ) {
                                    Text(
                                        text = subject,
                                        style = MaterialTheme.typography.labelMedium,
                                        modifier = Modifier.padding(
                                            horizontal = 12.dp,
                                            vertical = 6.dp,
                                        ),
                                    )
                                }
                            }
                        }
                    }

                    currentDetails.ratingAvg?.let { ratingAvg ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                painter = painterResource(R.drawable.ic_star),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = stringResource(
                                    R.string.bookinfo_ratings_format,
                                    "%.1f".format(ratingAvg),
                                    currentDetails.ratingsCount ?: 0,
                                ),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                    }

                    Text(
                        text = stringResource(R.string.bookinfo_source_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    val normalizedWorkKey = currentDetails.workKey?.takeIf { it.isNotBlank() }
                        ?: if (workKey.startsWith("/")) workKey else "/works/$workKey"
                    val openKey = if (normalizedWorkKey.startsWith("/")) {
                        normalizedWorkKey
                    } else {
                        "/works/$normalizedWorkKey"
                    }
                    OutlinedButton(
                        onClick = {
                            try {
                                context.startActivity(
                                    Intent(
                                        Intent.ACTION_VIEW,
                                        Uri.parse("https://openlibrary.org$openKey"),
                                    ),
                                )
                            } catch (_: Exception) {
                                // No handler for the link; ignore the tap.
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_open_in_new),
                            contentDescription = null,
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.bookinfo_open_library))
                    }
                }
            }
        }
    }
}

private fun decodeSampledBytes(bytes: ByteArray, maxDim: Int): ImageBitmap? {
    return try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sampleSize = 1
        while (bounds.outWidth / sampleSize > maxDim || bounds.outHeight / sampleSize > maxDim) {
            sampleSize *= 2
        }
        val decodeOptions = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOptions)?.asImageBitmap()
    } catch (e: Exception) {
        null
    }
}

@Composable
private fun InfoRow(labelRes: Int, valueText: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(labelRes),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = valueText,
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

@Composable
private fun InfoRowText(labelText: String, valueText: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = labelText,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = valueText,
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

private data class LoadedBookInfo(
    val book: Book?,
    val cache: BookInfoCache?,
    val highlightCount: Int,
    val bookmarkCount: Int,
    val readingSeconds: Long,
    val embeddedTitle: String,
    val embeddedAuthor: String?,
    val embeddedIsbn: String?,
    val queryTitle: String,
    val queryAuthor: String,
)

private sealed interface SearchResult {
    data class Found(val details: OlDetails) : SearchResult
    data class CandidatesResult(val candidates: List<OlCandidate>) : SearchResult
    data object NotFound : SearchResult
    data class Failed(val error: Throwable) : SearchResult
}

private fun OlDetails.toCache(bookId: String, fallbackIsbn: String?): BookInfoCache =
    BookInfoCache(
        bookId = bookId,
        olKey = workKey,
        isbn = edition?.isbn13 ?: edition?.isbn10 ?: fallbackIsbn,
        title = title,
        author = author,
        publisher = edition?.publisher,
        publishDate = edition?.publishDate ?: firstPublishYear?.toString(),
        description = description,
        subjects = subjects,
        ratingAvg = ratingAvg,
        ratingsCount = ratingsCount,
        coverUrl = coverUrl,
        editionKey = edition?.key,
        fetchedAt = System.currentTimeMillis(),
    )

private suspend fun persistOlDetails(
    context: Context,
    bookId: String,
    fallbackIsbn: String?,
    details: OlDetails,
): BookInfoCache = withContext(Dispatchers.IO) {
    val info = details.toCache(bookId, fallbackIsbn)
    runCatching {
        LibraryStore(context).use { store ->
            store.upsertBookInfoCache(info)
        }
    }
    details.coverUrl?.let { url ->
        runCatching {
            BookInfoLookup.downloadCover(url)?.let { bytes ->
                val coversDir = File(context.filesDir, "covers")
                if (!coversDir.exists()) coversDir.mkdirs()
                File(coversDir, "$bookId.cover").writeBytes(bytes)
            }
        }
    }
    info
}
