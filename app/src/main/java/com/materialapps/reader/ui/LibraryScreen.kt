@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.materialapps.reader.ui

import android.content.Context
import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.materialapps.reader.R
import com.materialapps.reader.data.Book
import com.materialapps.reader.data.BookFormat
import com.materialapps.reader.data.BookImporter
import com.materialapps.reader.data.BookSort
import com.materialapps.reader.data.LibraryStore
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun LibraryScreen(onOpenBook: (Book) -> Unit, onOpenSettings: () -> Unit, onOpenNotes: () -> Unit, onOpenAudiobooks: () -> Unit) {
    val context = LocalContext.current
    val appContext = context.applicationContext
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val importFailedMessage = stringResource(R.string.import_failed)

    var books by remember { mutableStateOf<List<Book>>(emptyList()) }
    var query by remember { mutableStateOf("") }
    var sort by remember { mutableStateOf(BookSort.RECENT) }
    var isLoading by remember { mutableStateOf(true) }
    var refreshKey by remember { mutableStateOf(0) }
    var pendingDelete by remember { mutableStateOf<Book?>(null) }

    LaunchedEffect(refreshKey, query, sort) {
        isLoading = true
        val q = query
        val s = sort
        books = withContext(Dispatchers.IO) {
            LibraryStore(appContext).use { it.listBooks(q, s) }
        }
        isLoading = false
    }

    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                try {
                    withContext(Dispatchers.IO) {
                        BookImporter.importBook(appContext, uri)
                    }
                    refreshKey++
                } catch (e: Exception) {
                    snackbarHostState.showSnackbar(importFailedMessage)
                }
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.library_title)) },
                actions = {
                    TextButton(onClick = onOpenSettings) {
                        Text(stringResource(R.string.library_open_settings))
                    }
                    TextButton(onClick = onOpenNotes) {
                        Text(stringResource(R.string.library_open_notes))
                    }
                    TextButton(onClick = onOpenAudiobooks) {
                        Text(stringResource(R.string.audio_title))
                    }
                },
            )
        },
        snackbarHost = {
            SnackbarHost(hostState = snackbarHostState)
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = {
                    launcher.launch(arrayOf("text/plain", "application/epub+zip"))
                },
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_menu_book),
                    contentDescription = stringResource(R.string.add_book),
                )
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.add_book))
            }
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .padding(horizontal = 16.dp),
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text(stringResource(R.string.search_hint)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp, bottom = 8.dp)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                BookSort.entries.forEach { option ->
                    FilterChip(
                        selected = sort == option,
                        onClick = { sort = option },
                        label = {
                            Text(
                                stringResource(
                                    when (option) {
                                        BookSort.RECENT -> R.string.sort_recent
                                        BookSort.TITLE -> R.string.sort_title
                                        BookSort.AUTHOR -> R.string.sort_author
                                        BookSort.PROGRESS -> R.string.sort_progress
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

                books.isEmpty() && query.isBlank() -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_menu_book),
                                contentDescription = stringResource(R.string.library_title),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(64.dp),
                            )
                            Spacer(Modifier.height(16.dp))
                            Text(
                                text = stringResource(R.string.library_empty_title),
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                                textAlign = TextAlign.Center,
                            )
                            Text(
                                text = stringResource(R.string.library_empty_hint),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(top = 8.dp),
                            )
                        }
                    }
                }

                books.isEmpty() -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = stringResource(R.string.library_no_results),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                }

                else -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                    ) {
                        // Continue reading card duplicates the same book in the list below
                        // by design; both cards are clickable and open the same destination.
                        if (query.isBlank() && sort == BookSort.RECENT) {
                            books.firstOrNull { it.progressPercent > 0f }?.let { continueBook ->
                                Text(
                                    text = stringResource(R.string.library_continue_title),
                                    style = MaterialTheme.typography.titleMedium,
                                    modifier = Modifier.padding(top = 12.dp),
                                )
                                BookCard(
                                    book = continueBook,
                                    onClick = { onOpenBook(continueBook) },
                                    onRemove = { pendingDelete = continueBook },
                                    showDelete = false,
                                )
                            }
                        }
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                        ) {
                            items(books, key = { it.id }) { book ->
                                BookCard(
                                    book = book,
                                    onClick = { onOpenBook(book) },
                                    onRemove = { pendingDelete = book },
                                )
                            }
                        }
                    }
                }
            }
        }

        pendingDelete?.let { book ->
            AlertDialog(
                onDismissRequest = { pendingDelete = null },
                title = { Text(stringResource(R.string.remove_book_title)) },
                text = { Text(stringResource(R.string.remove_book_message)) },
                confirmButton = {
                    TextButton(
                        onClick = {
                            val toDelete = book
                            pendingDelete = null
                            scope.launch {
                                withContext(Dispatchers.IO) {
                                    LibraryStore(appContext).use {
                                        it.deleteBook(toDelete.id)
                                    }
                                    BookImporter.deleteBookFile(appContext, toDelete)
                                }
                                refreshKey++
                            }
                        },
                    ) {
                        Text(stringResource(R.string.delete_book))
                    }
                },
                dismissButton = {
                    TextButton(onClick = { pendingDelete = null }) {
                        Text(stringResource(R.string.cancel))
                    }
                },
            )
        }
    }
}

@Composable
private fun rememberBookCover(context: Context, book: Book): ImageBitmap? {
    var bitmap by remember(book.id) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(book.id) {
        bitmap = withContext(Dispatchers.IO) {
            try {
                val primary = File(context.filesDir, "covers/${book.id}.cover")
                val fallbackName = book.coverFileName
                val file = when {
                    primary.exists() -> primary
                    fallbackName != null -> File(
                        context.filesDir,
                        "books/${File(fallbackName).name}",
                    ).takeIf { it.exists() }

                    else -> null
                } ?: return@withContext null
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(file.absolutePath, bounds)
                var sampleSize = 1
                while (bounds.outWidth / sampleSize > 256 || bounds.outHeight / sampleSize > 256) {
                    sampleSize *= 2
                }
                val decodeOptions = BitmapFactory.Options().apply { inSampleSize = sampleSize }
                BitmapFactory.decodeFile(file.absolutePath, decodeOptions)?.asImageBitmap()
            } catch (e: Exception) {
                null
            }
        }
    }
    return bitmap
}

@Composable
private fun BookCard(
    book: Book,
    onClick: () -> Unit,
    onRemove: () -> Unit,
    showDelete: Boolean = true,
) {
    val cover = rememberBookCover(LocalContext.current, book)
    Card(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        shape = MaterialTheme.shapes.extraLarge,
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (cover != null) {
                    Image(
                        bitmap = cover,
                        contentDescription = book.title,
                        modifier = Modifier
                            .size(56.dp)
                            .clip(RoundedCornerShape(12.dp)),
                        contentScale = ContentScale.Crop,
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(56.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.secondaryContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_menu_book),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(28.dp),
                        )
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = book.title,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    book.author?.takeIf { it.isNotBlank() }?.let { author ->
                        Text(
                            text = author,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Text(
                        text = stringResource(
                            if (book.format == BookFormat.TXT) {
                                R.string.book_format_txt
                            } else {
                                R.string.book_format_epub
                            },
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (showDelete) {
                    TextButton(onClick = onRemove) {
                        Text(stringResource(R.string.remove_book))
                    }
                }
            }
            if (book.progressPercent > 0f) {
                Spacer(Modifier.height(8.dp))
                LinearProgressIndicator(
                    progress = { book.progressPercent.coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}
