@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.materialapps.reader.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.materialapps.reader.R
import com.materialapps.reader.data.Book
import com.materialapps.reader.data.BookInfoLookup
import com.materialapps.reader.data.BookInfoNetworkException
import com.materialapps.reader.data.BookSort
import com.materialapps.reader.data.LibraryStore
import com.materialapps.reader.data.OlAuthor
import com.materialapps.reader.data.OlCandidate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

@Composable
fun AuthorScreen(
    authorName: String,
    onBack: () -> Unit,
    onOpenLocalBook: (String) -> Unit,
    onOpenOnlineWork: (String, String?) -> Unit,
) {
    val context = LocalContext.current
    val appContext = context.applicationContext

    var author by remember(authorName) { mutableStateOf<OlAuthor?>(null) }
    var localBooks by remember(authorName) { mutableStateOf<List<Book>>(emptyList()) }
    var onlineWorks by remember(authorName) { mutableStateOf<List<OlCandidate>>(emptyList()) }
    var isLoading by remember(authorName) { mutableStateOf(true) }
    var errorRes by remember(authorName) { mutableStateOf<Int?>(null) }
    var photoBitmap by remember(authorName) { mutableStateOf<ImageBitmap?>(null) }
    var refreshKey by remember(authorName) { mutableIntStateOf(0) }

    fun errorResFor(error: Throwable): Int =
        when (val networkError = error as? BookInfoNetworkException) {
            null -> R.string.bookinfo_error_generic
            else -> when {
                networkError.httpCode == 429 -> R.string.bookinfo_error_rate_limited
                networkError.message == "network" -> R.string.bookinfo_error_network
                else -> R.string.bookinfo_error_generic
            }
        }

    LaunchedEffect(authorName, refreshKey) {
        isLoading = true
        errorRes = null
        val result = withContext(Dispatchers.IO) {
            runCatching {
                val candidates = BookInfoLookup.searchAuthors(authorName)
                val match = candidates.firstOrNull {
                    it.name.equals(authorName, ignoreCase = true)
                } ?: candidates.firstOrNull()
                val detail = match?.let { BookInfoLookup.fetchAuthor(it.key) } ?: match
                val localRaw = LibraryStore(appContext).use { store ->
                    store.listBooks(authorName, BookSort.RECENT, null)
                }
                val local = localRaw.filter { book ->
                    book.author?.contains(authorName, ignoreCase = true) == true
                }
                val works = runCatching {
                    BookInfoLookup.searchWorksByAuthor(authorName)
                }.getOrDefault(emptyList()).ifEmpty {
                    runCatching {
                        BookInfoLookup.searchBooks(authorName)
                    }.getOrDefault(emptyList())
                }
                val photoBytes = detail?.photoUrl?.let {
                    BookInfoLookup.downloadCover(it, 500_000)
                }
                val bitmap = photoBytes?.let { decodeSampledBytes(it, 256) }
                AuthorLoadResult(
                    author = detail,
                    localBooks = local,
                    onlineWorks = works,
                    photoBitmap = bitmap,
                )
            }
        }
        result.onSuccess { loaded ->
            author = loaded.author
            localBooks = loaded.localBooks
            onlineWorks = loaded.onlineWorks
            photoBitmap = loaded.photoBitmap
            isLoading = false
        }.onFailure { error ->
            author = null
            localBooks = emptyList()
            onlineWorks = emptyList()
            photoBitmap = null
            isLoading = false
            errorRes = errorResFor(error)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.bookinfo_author_title)) },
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
                    val bitmap = photoBitmap
                    if (bitmap != null) {
                        Image(
                            bitmap = bitmap,
                            contentDescription = author?.name ?: authorName,
                            modifier = Modifier
                                .size(96.dp)
                                .clip(CircleShape),
                            contentScale = ContentScale.Crop,
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .size(96.dp)
                                .clip(CircleShape)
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
                            text = author?.name?.takeIf { it.isNotBlank() } ?: authorName,
                            style = MaterialTheme.typography.titleLargeEmphasized,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val datesLine = listOfNotNull(author?.birthDate, author?.deathDate)
                            .filter { it.isNotBlank() }
                            .joinToString(" – ")
                        if (datesLine.isNotBlank()) {
                            Text(
                                text = datesLine,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 4.dp),
                            )
                        }
                    }
                }
            }

            if (isLoading) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 16.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator()
                }
            }

            errorRes?.let { errorId ->
                Text(
                    text = stringResource(errorId),
                    style = MaterialTheme.typography.bodyMedium,
                )
                TextButton(onClick = { refreshKey++ }) {
                    Text(stringResource(R.string.bookinfo_retry))
                }
            }

            author?.bio?.takeIf { it.isNotBlank() }?.let { bio ->
                Text(
                    text = stringResource(R.string.bookinfo_about),
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    text = bio,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }

            Text(
                text = stringResource(R.string.bookinfo_author_local_title),
                style = MaterialTheme.typography.titleMedium,
            )
            if (localBooks.isEmpty()) {
                Text(
                    text = stringResource(R.string.bookinfo_author_no_local),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    localBooks.forEach { book ->
                        Card(
                            onClick = { onOpenLocalBook(book.id) },
                            modifier = Modifier.fillMaxWidth(),
                            shape = MaterialTheme.shapes.largeIncreased,
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                            ),
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Text(
                                    text = book.title,
                                    style = MaterialTheme.typography.bodyLarge,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (book.progressPercent > 0f) {
                                    Text(
                                        text = stringResource(
                                            R.string.library_progress_percent,
                                            (book.progressPercent.coerceIn(0f, 1f) * 100).roundToInt(),
                                        ),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(top = 4.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Text(
                text = stringResource(R.string.bookinfo_author_more_online),
                style = MaterialTheme.typography.titleMedium,
            )
            if (onlineWorks.isEmpty() && !isLoading) {
                Text(
                    text = stringResource(R.string.bookinfo_not_found),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    onlineWorks.forEach { work ->
                        Card(
                            onClick = { onOpenOnlineWork(work.workKey, work.title) },
                            modifier = Modifier.fillMaxWidth(),
                            shape = MaterialTheme.shapes.largeIncreased,
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                            ),
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Text(
                                    text = work.title,
                                    style = MaterialTheme.typography.bodyLarge,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                val subtitle = listOfNotNull(
                                    work.author,
                                    work.year?.toString(),
                                ).filter { it.isNotBlank() }.joinToString(" · ")
                                if (subtitle.isNotBlank()) {
                                    Text(
                                        text = subtitle,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(top = 4.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Text(
                text = stringResource(R.string.bookinfo_source_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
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

private data class AuthorLoadResult(
    val author: OlAuthor?,
    val localBooks: List<Book>,
    val onlineWorks: List<OlCandidate>,
    val photoBitmap: ImageBitmap?,
)
