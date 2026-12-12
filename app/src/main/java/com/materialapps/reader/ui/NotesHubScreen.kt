@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.materialapps.reader.ui

import android.app.Activity
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.materialapps.reader.R
import com.materialapps.reader.data.Book
import com.materialapps.reader.data.Bookmark
import com.materialapps.reader.data.Highlight
import com.materialapps.reader.data.LibraryStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.text.DateFormat
import java.util.Date

private enum class HubFilter { ALL, HIGHLIGHTS, BOOKMARKS }

/**
 * Hub listing every highlight and bookmark across the library.
 *
 * Anchor-jump is deferred to the integration slice: tapping a card
 * currently opens the book (via the caller's destination) at its saved
 * position, while each item's anchor stays stored for later use.
 */
@Composable
fun NotesHubScreen(onOpenBook: (Book) -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    val appContext = context.applicationContext
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var highlights by remember { mutableStateOf<List<Highlight>>(emptyList()) }
    var bookmarks by remember { mutableStateOf<List<Bookmark>>(emptyList()) }
    var booksById by remember { mutableStateOf<Map<String, Book>>(emptyMap()) }
    var isLoading by remember { mutableStateOf(true) }
    var filter by remember { mutableStateOf(HubFilter.ALL) }
    var refreshKey by remember { mutableStateOf(0) }
    var pendingDeleteHighlight by remember { mutableStateOf<Highlight?>(null) }
    var pendingDeleteBookmark by remember { mutableStateOf<Bookmark?>(null) }

    LaunchedEffect(refreshKey) {
        isLoading = true
        val loaded = try {
            withContext(Dispatchers.IO) {
                LibraryStore(appContext).use { store ->
                    Triple(
                        store.listBooks(),
                        store.allHighlights(),
                        store.allBookmarks(),
                    )
                }
            }
        } catch (e: Exception) {
            null
        }
        if (loaded != null) {
            booksById = loaded.first.associateBy { it.id }
            highlights = loaded.second
            bookmarks = loaded.third
        } else {
            booksById = emptyMap()
            highlights = emptyList()
            bookmarks = emptyList()
        }
        isLoading = false
    }

    val showHighlights = filter == HubFilter.ALL || filter == HubFilter.HIGHLIGHTS
    val showBookmarks = filter == HubFilter.ALL || filter == HubFilter.BOOKMARKS
    val isEmptyForFilter =
        (filter == HubFilter.ALL && highlights.isEmpty() && bookmarks.isEmpty()) ||
            (filter == HubFilter.HIGHLIGHTS && highlights.isEmpty()) ||
            (filter == HubFilter.BOOKMARKS && bookmarks.isEmpty())

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        val uri = result.data?.data
        if (result.resultCode == Activity.RESULT_OK && uri != null) {
            scope.launch {
                val booksSnapshot = booksById
                val highlightsSnapshot = highlights
                val bookmarksSnapshot = bookmarks
                val ok = withContext(Dispatchers.IO) {
                    runCatching {
                        val content = buildNotesExportMarkdown(
                            booksSnapshot,
                            highlightsSnapshot,
                            bookmarksSnapshot,
                        )
                        appContext.contentResolver.openOutputStream(uri)?.use { it.write(content.toByteArray(Charsets.UTF_8)) }
                            ?: throw IOException("Failed to open output stream")
                        true
                    }.getOrElse { false }
                }
                if (ok) {
                    snackbarHostState.showSnackbar(context.getString(R.string.annotations_exported))
                } else {
                    snackbarHostState.showSnackbar(context.getString(R.string.annotations_export_failed))
                }
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.annotations_title)) },
                actions = {
                    IconButton(
                        onClick = {
                            exportLauncher.launch(
                                Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                                    addCategory(Intent.CATEGORY_OPENABLE)
                                    type = "text/markdown"
                                    putExtra(Intent.EXTRA_TITLE, "material-reader-notes.md")
                                },
                            )
                        },
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_share),
                            contentDescription = stringResource(R.string.annotations_export),
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            painter = painterResource(R.drawable.ic_arrow_back),
                            contentDescription = stringResource(R.string.annotations_back),
                        )
                    }
                },
            )
        },
        snackbarHost = {
            SnackbarHost(hostState = snackbarHostState)
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .padding(horizontal = 16.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp, bottom = 8.dp)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                HubFilter.entries.forEach { option ->
                    FilterChip(
                        selected = filter == option,
                        onClick = { filter = option },
                        label = {
                            Text(
                                stringResource(
                                    when (option) {
                                        HubFilter.ALL -> R.string.annotations_filter_all
                                        HubFilter.HIGHLIGHTS -> R.string.annotations_filter_highlights
                                        HubFilter.BOOKMARKS -> R.string.annotations_filter_bookmarks
                                    },
                                ),
                            )
                        },
                    )
                }
            }
            when {
                isLoading -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator()
                    }
                }

                isEmptyForFilter -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = stringResource(R.string.annotations_empty),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                }

                else -> {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                    ) {
                        if (showHighlights && highlights.isNotEmpty()) {
                            item(key = "section-highlights") {
                                Text(
                                    text = stringResource(R.string.annotations_highlights_section),
                                    style = MaterialTheme.typography.titleMedium,
                                    modifier = Modifier.padding(top = 16.dp, bottom = 4.dp),
                                )
                            }
                            items(highlights, key = { it.id }) { highlight ->
                                HighlightCard(
                                    h = highlight,
                                    bookTitle = booksById[highlight.bookId]?.title,
                                    onClick = {
                                        booksById[highlight.bookId]?.let(onOpenBook)
                                    },
                                    onDelete = { pendingDeleteHighlight = highlight },
                                )
                            }
                        }
                        if (showBookmarks && bookmarks.isNotEmpty()) {
                            item(key = "section-bookmarks") {
                                Text(
                                    text = stringResource(R.string.annotations_bookmarks_section),
                                    style = MaterialTheme.typography.titleMedium,
                                    modifier = Modifier.padding(top = 16.dp, bottom = 4.dp),
                                )
                            }
                            items(bookmarks, key = { "bm-" + it.id }) { bookmark ->
                                BookmarkCard(
                                    b = bookmark,
                                    bookTitle = booksById[bookmark.bookId]?.title,
                                    onClick = {
                                        booksById[bookmark.bookId]?.let(onOpenBook)
                                    },
                                    onDelete = { pendingDeleteBookmark = bookmark },
                                )
                            }
                        }
                    }
                }
            }
        }

        pendingDeleteHighlight?.let { highlight ->
            AlertDialog(
                onDismissRequest = { pendingDeleteHighlight = null },
                title = { Text(stringResource(R.string.annotations_delete_title)) },
                text = { Text(stringResource(R.string.annotations_delete_message)) },
                confirmButton = {
                    TextButton(
                        onClick = {
                            val toDelete = highlight
                            pendingDeleteHighlight = null
                            scope.launch {
                                withContext(Dispatchers.IO) {
                                    LibraryStore(appContext).use {
                                        it.deleteHighlight(toDelete.id)
                                    }
                                }
                                refreshKey++
                            }
                        },
                    ) {
                        Text(stringResource(R.string.annotations_delete))
                    }
                },
                dismissButton = {
                    TextButton(onClick = { pendingDeleteHighlight = null }) {
                        Text(stringResource(R.string.annotations_cancel))
                    }
                },
            )
        }

        pendingDeleteBookmark?.let { bookmark ->
            AlertDialog(
                onDismissRequest = { pendingDeleteBookmark = null },
                title = { Text(stringResource(R.string.annotations_delete_title)) },
                text = { Text(stringResource(R.string.annotations_delete_message)) },
                confirmButton = {
                    TextButton(
                        onClick = {
                            val toDelete = bookmark
                            pendingDeleteBookmark = null
                            scope.launch {
                                withContext(Dispatchers.IO) {
                                    LibraryStore(appContext).use {
                                        it.deleteBookmark(toDelete.id)
                                    }
                                }
                                refreshKey++
                            }
                        },
                    ) {
                        Text(stringResource(R.string.annotations_delete))
                    }
                },
                dismissButton = {
                    TextButton(onClick = { pendingDeleteBookmark = null }) {
                        Text(stringResource(R.string.annotations_cancel))
                    }
                },
            )
        }
    }
}

private fun buildNotesExportMarkdown(
    booksById: Map<String, Book>,
    highlights: List<Highlight>,
    bookmarks: List<Bookmark>,
): String {
    val dateFormat = DateFormat.getDateInstance(DateFormat.MEDIUM)
    val sb = StringBuilder()
    sb.append("# Material Reader notes\n\n")
    for (book in booksById.values.sortedBy { it.title }) {
        val bookHighlights = highlights
            .filter { it.bookId == book.id }
            .sortedBy { it.createdAt }
        val bookBookmarks = bookmarks
            .filter { it.bookId == book.id }
            .sortedBy { it.createdAt }
        if (bookHighlights.isEmpty() && bookBookmarks.isEmpty()) continue
        sb.append("## ${book.title}\n\n")
        for (highlight in bookHighlights) {
            sb.append("- ${highlight.text}")
            highlight.note?.takeIf { it.isNotBlank() }?.let {
                sb.append("\n  - Note: $it")
            }
            sb.append(
                "\n  - ${highlight.anchorStart} · " +
                    "${dateFormat.format(Date(highlight.createdAt))}\n\n",
            )
        }
        for (bookmark in bookBookmarks) {
            sb.append("- [Bookmark] ${bookmark.excerpt.ifBlank { bookmark.anchor }}")
            bookmark.chapterTitle?.takeIf { it.isNotBlank() }?.let {
                sb.append(" ($it)")
            }
            sb.append(
                " · ${bookmark.anchor} · " +
                    "${dateFormat.format(Date(bookmark.createdAt))}\n\n",
            )
        }
    }
    return sb.toString()
}

@Composable
private fun HighlightCard(
    h: Highlight,
    bookTitle: String?,
    onClick: () -> Unit,
    onDelete: () -> Unit,
) {
    val dateText = remember(h.createdAt) {
        DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(h.createdAt))
    }
    Card(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        shape = MaterialTheme.shapes.largeIncreased,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = h.text,
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 6,
                    overflow = TextOverflow.Ellipsis,
                )
                h.note?.takeIf { it.isNotBlank() }?.let { note ->
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = note,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontStyle = FontStyle.Italic,
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = bookTitle ?: stringResource(R.string.annotations_unknown_book),
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.weight(1f))
                    Text(
                        text = dateText,
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
            }
            IconButton(onClick = onDelete) {
                Icon(
                    painter = painterResource(R.drawable.ic_delete),
                    contentDescription = stringResource(R.string.annotations_delete),
                )
            }
        }
    }
}

@Composable
private fun BookmarkCard(
    b: Bookmark,
    bookTitle: String?,
    onClick: () -> Unit,
    onDelete: () -> Unit,
) {
    val dateText = remember(b.createdAt) {
        DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(b.createdAt))
    }
    Card(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        shape = MaterialTheme.shapes.largeIncreased,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = b.excerpt.ifBlank { b.anchor },
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                )
                b.chapterTitle?.takeIf { it.isNotBlank() }?.let { chapterTitle ->
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = chapterTitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = bookTitle ?: stringResource(R.string.annotations_unknown_book),
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.weight(1f))
                    Text(
                        text = dateText,
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
            }
            IconButton(onClick = onDelete) {
                Icon(
                    painter = painterResource(R.drawable.ic_delete),
                    contentDescription = stringResource(R.string.annotations_delete),
                )
            }
        }
    }
}
