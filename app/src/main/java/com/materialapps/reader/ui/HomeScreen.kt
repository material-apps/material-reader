@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.materialapps.reader.ui

import android.content.Context
import android.graphics.BitmapFactory
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextFieldDefaults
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
import com.materialapps.reader.data.Book
import com.materialapps.reader.data.BookInfoLookup
import com.materialapps.reader.data.BookInfoNetworkException
import com.materialapps.reader.data.BookSort
import com.materialapps.reader.data.OlCandidate
import com.materialapps.reader.data.LibraryPrefs
import com.materialapps.reader.data.LibraryStore
import com.materialapps.reader.data.Shelf
import com.materialapps.reader.full
import com.materialapps.reader.sheetTop
import java.io.File
import java.util.Calendar
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class HomeSearchMode { LOCAL, ONLINE }

@Composable
fun HomeScreen(
    onOpenBook: (Book) -> Unit,
    onOpenBookInfo: (Book) -> Unit,
    onOpenShelf: (String) -> Unit,
    onOpenBooks: () -> Unit,
    onOpenOnlineWork: (String, String?) -> Unit = { _, _ -> },
) {
    val context = LocalContext.current
    val appContext = context.applicationContext
    val scope = rememberCoroutineScope()

    var isLoading by remember { mutableStateOf(true) }
    var allBooks by remember { mutableStateOf<List<Book>>(emptyList()) }
    var heroBook by remember { mutableStateOf<Book?>(null) }
    var recentBooks by remember { mutableStateOf<List<Book>>(emptyList()) }
    var pinnedShelves by remember { mutableStateOf<List<Shelf>>(emptyList()) }
    var shelvesAll by remember { mutableStateOf<List<Shelf>>(emptyList()) }
    var booksByShelf by remember { mutableStateOf<Map<String, List<Book>>>(emptyMap()) }
    var totalSeconds by remember { mutableLongStateOf(0L) }
    var todaySeconds by remember { mutableLongStateOf(0L) }
    var finishedCount by remember { mutableIntStateOf(0) }
    var isLibraryEmpty by remember { mutableStateOf(false) }
    var showRecent by remember { mutableStateOf(true) }
    var showShelves by remember { mutableStateOf(true) }
    var showStats by remember { mutableStateOf(true) }
    var showCustomise by remember { mutableStateOf(false) }
    var refreshKey by remember { mutableIntStateOf(0) }
    var searchQuery by remember { mutableStateOf("") }
    var searchMode by remember { mutableStateOf(HomeSearchMode.LOCAL) }
    var onlineSort by remember { mutableStateOf<String?>(null) }
    var onlineResults by remember { mutableStateOf<List<OlCandidate>>(emptyList()) }
    var isSearchingOnline by remember { mutableStateOf(false) }
    var onlineErrorRes by remember { mutableStateOf<Int?>(null) }

    LaunchedEffect(Unit) {
        val loaded = withContext(Dispatchers.IO) {
            Triple(
                LibraryPrefs.loadHomeShowRecent(appContext),
                LibraryPrefs.loadHomeShowShelves(appContext),
                LibraryPrefs.loadHomeShowStats(appContext),
            )
        }
        showRecent = loaded.first
        showShelves = loaded.second
        showStats = loaded.third
    }

    LaunchedEffect(refreshKey) {
        isLoading = true
        val loaded = withContext(Dispatchers.IO) {
            LibraryStore(appContext).use { store ->
                val allBooks = store.listBooks("", BookSort.RECENT, null)
                val hero = allBooks.firstOrNull { it.progressPercent > 0f }
                val recent = allBooks
                    .filter { it.lastReadAt != null }
                    .sortedByDescending { it.lastReadAt }
                    .filter { it.id != hero?.id }
                    .take(10)
                val allShelves = store.listShelves()
                val pinned = allShelves.filter { it.pinnedToHome }
                val byShelf = pinned.associate { shelf ->
                    shelf.id to store.listBooks("", BookSort.RECENT, shelf.id).take(10)
                }
                val totalSec = store.totalActiveSeconds()
                val dayStart = Calendar.getInstance().apply {
                    set(Calendar.HOUR_OF_DAY, 0)
                    set(Calendar.MINUTE, 0)
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                }.timeInMillis
                val todaySec = store.readingSessions()
                    .filter { it.startedAt >= dayStart }
                    .sumOf { it.activeSeconds }
                val finished = allBooks.count { it.progressPercent >= 0.99f }
                HomeLoadResult(
                    allBooks = allBooks,
                    heroBook = hero,
                    recentBooks = recent,
                    pinnedShelves = pinned,
                    shelvesAll = allShelves,
                    booksByShelf = byShelf,
                    totalSeconds = totalSec,
                    todaySeconds = todaySec,
                    finishedCount = finished,
                    isLibraryEmpty = allBooks.isEmpty(),
                )
            }
        }
        allBooks = loaded.allBooks
        heroBook = loaded.heroBook
        recentBooks = loaded.recentBooks
        pinnedShelves = loaded.pinnedShelves
        shelvesAll = loaded.shelvesAll
        booksByShelf = loaded.booksByShelf
        totalSeconds = loaded.totalSeconds
        todaySeconds = loaded.todaySeconds
        finishedCount = loaded.finishedCount
        isLibraryEmpty = loaded.isLibraryEmpty
        isLoading = false
    }

    LaunchedEffect(searchQuery, searchMode, onlineSort) {
        if (searchMode == HomeSearchMode.ONLINE && searchQuery.trim().length >= 2) {
            delay(600)
            isSearchingOnline = true
            onlineErrorRes = null
            val res = withContext(Dispatchers.IO) {
                runCatching { BookInfoLookup.searchBooks(searchQuery.trim(), onlineSort) }
            }
            res.onSuccess {
                onlineResults = it
                isSearchingOnline = false
            }.onFailure { e ->
                isSearchingOnline = false
                onlineResults = emptyList()
                val ex = e as? BookInfoNetworkException
                onlineErrorRes = when {
                    ex?.httpCode == 429 -> R.string.bookinfo_error_rate_limited
                    ex?.message == "network" -> R.string.bookinfo_error_network
                    else -> R.string.bookinfo_error_generic
                }
            }
        } else if (searchMode == HomeSearchMode.ONLINE) {
            onlineResults = emptyList()
            onlineErrorRes = null
        }
    }

    val trimmedSearchQuery = searchQuery.trim()
    val filteredBooks: List<Book> = if (trimmedSearchQuery.isEmpty()) {
        allBooks
    } else {
        allBooks.filter { book ->
            book.title.contains(trimmedSearchQuery, ignoreCase = true) ||
                book.author?.contains(trimmedSearchQuery, ignoreCase = true) == true
        }
    }
    val filteredHeroBook = filteredBooks.firstOrNull { it.progressPercent > 0f }
    val filteredRecentBooks = filteredBooks
        .filter { it.lastReadAt != null }
        .sortedByDescending { it.lastReadAt }
        .filter { it.id != filteredHeroBook?.id }
        .take(10)
    val filteredBooksByShelf: Map<String, List<Book>> = if (trimmedSearchQuery.isEmpty()) {
        booksByShelf
    } else {
        booksByShelf.mapValues { (_, shelfBooks) ->
            shelfBooks.filter { book ->
                book.title.contains(trimmedSearchQuery, ignoreCase = true) ||
                    book.author?.contains(trimmedSearchQuery, ignoreCase = true) == true
            }
        }
    }
    val filteredPinnedShelves = pinnedShelves.filter { shelf ->
        filteredBooksByShelf[shelf.id]?.isNotEmpty() == true
    }

    fun toggleShelfPinned(shelf: Shelf) {
        val newPinned = !shelf.pinnedToHome
        shelvesAll = shelvesAll.map { existing ->
            if (existing.id == shelf.id) {
                existing.copy(pinnedToHome = newPinned)
            } else {
                existing
            }
        }
        val shelfId = shelf.id
        scope.launch {
            withContext(Dispatchers.IO) {
                LibraryStore(appContext).use { store ->
                    store.setShelfPinned(shelfId, newPinned)
                }
            }
            refreshKey++
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.home_title)) },
                actions = {
                    TextButton(onClick = { showCustomise = true }) {
                        Icon(
                            painter = painterResource(R.drawable.ic_edit),
                            contentDescription = null,
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.home_customise))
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
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text(stringResource(R.string.home_search_hint)) },
                leadingIcon = {
                    Icon(
                        painter = painterResource(R.drawable.ic_search),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(
                                painter = painterResource(R.drawable.ic_close),
                                contentDescription = stringResource(R.string.cancel),
                            )
                        }
                    }
                },
                singleLine = true,
                shape = MaterialTheme.shapes.full,
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                    disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                ),
                modifier = Modifier
                    .height(56.dp)
                    .fillMaxWidth(),
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(
                    selected = searchMode == HomeSearchMode.LOCAL,
                    onClick = { searchMode = HomeSearchMode.LOCAL },
                    label = { Text(stringResource(R.string.home_search_local)) },
                )
                FilterChip(
                    selected = searchMode == HomeSearchMode.ONLINE,
                    onClick = { searchMode = HomeSearchMode.ONLINE },
                    label = { Text(stringResource(R.string.home_search_online)) },
                )
            }
            if (searchMode == HomeSearchMode.ONLINE) {
                LazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    item {
                        FilterChip(
                            selected = onlineSort == null,
                            onClick = { onlineSort = null },
                            label = { Text(stringResource(R.string.home_search_sort_relevance)) },
                        )
                    }
                    item {
                        FilterChip(
                            selected = onlineSort == "new",
                            onClick = { onlineSort = "new" },
                            label = { Text(stringResource(R.string.home_search_sort_newest)) },
                        )
                    }
                    item {
                        FilterChip(
                            selected = onlineSort == "old",
                            onClick = { onlineSort = "old" },
                            label = { Text(stringResource(R.string.home_search_sort_oldest)) },
                        )
                    }
                    item {
                        FilterChip(
                            selected = onlineSort == "rating",
                            onClick = { onlineSort = "rating" },
                            label = { Text(stringResource(R.string.home_search_sort_rating)) },
                        )
                    }
                }
            }
            if (searchMode == HomeSearchMode.ONLINE && trimmedSearchQuery.length >= 2) {
                if (isSearchingOnline) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 48.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        CircularProgressIndicator()
                        Text(stringResource(R.string.bookinfo_searching))
                    }
                } else if (onlineErrorRes != null) {
                    Text(
                        text = stringResource(onlineErrorRes!!),
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.padding(top = 24.dp),
                    )
                } else if (onlineResults.isEmpty()) {
                    Text(
                        text = stringResource(R.string.bookinfo_not_found),
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.padding(top = 24.dp),
                    )
                } else {
                    // Placeholder covers in v1: downloading 20 covers would be
                    // serialized by the lookup throttle (1s apart); covers are
                    // shown on the detail screen in the next slice.
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        onlineResults.forEach { candidate ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        onOpenOnlineWork(candidate.workKey, candidate.title)
                                    },
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(MaterialTheme.shapes.medium)
                                        .background(MaterialTheme.colorScheme.secondaryContainer)
                                        .border(
                                            width = 1.dp,
                                            color = MaterialTheme.colorScheme.outlineVariant,
                                            shape = MaterialTheme.shapes.medium,
                                        ),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_menu_book),
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.size(24.dp),
                                    )
                                }
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = candidate.title,
                                        style = MaterialTheme.typography.titleMedium,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    candidate.author?.takeIf { it.isNotBlank() }?.let { author ->
                                        Text(
                                            text = author,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    val meta = listOfNotNull(
                                        candidate.year?.toString(),
                                        candidate.isbn?.takeIf { it.isNotBlank() },
                                    ).joinToString(" • ")
                                    if (meta.isNotEmpty()) {
                                        Text(
                                            text = meta,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            } else if (isLoading) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(48.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator()
                }
            } else if (isLibraryEmpty && searchQuery.isBlank()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 48.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_menu_book),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(64.dp),
                    )
                    Text(
                        text = stringResource(R.string.home_empty_title),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        text = stringResource(R.string.home_empty_hint),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Button(onClick = onOpenBooks) {
                        Text(stringResource(R.string.home_open_books))
                    }
                }
            } else if (searchQuery.isNotBlank()) {
                if (filteredBooks.isEmpty()) {
                    Text(
                        text = stringResource(R.string.library_no_results),
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.padding(top = 24.dp),
                    )
                } else {
                    filteredHeroBook?.let { book ->
                        ContinueHeroHomeCard(
                            book = book,
                            onOpenBook = onOpenBook,
                            onOpenBookInfo = onOpenBookInfo,
                        )
                    }
                    if (showRecent && filteredRecentBooks.isNotEmpty()) {
                        Text(
                            text = stringResource(R.string.library_recent_title),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        LazyRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            items(filteredRecentBooks, key = { it.id }) { book ->
                                MiniRecentHomeCard(
                                    book = book,
                                    onClick = { onOpenBook(book) },
                                )
                            }
                        }
                    }
                    if (showShelves && filteredPinnedShelves.isNotEmpty()) {
                        Text(
                            text = stringResource(R.string.home_your_shelves),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        filteredPinnedShelves.forEach { shelf ->
                            Column(
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = shelf.name,
                                        style = MaterialTheme.typography.titleMedium,
                                    )
                                    TextButton(onClick = { onOpenShelf(shelf.id) }) {
                                        Text(stringResource(R.string.home_see_all))
                                    }
                                }
                                LazyRow(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    items(
                                        filteredBooksByShelf[shelf.id] ?: emptyList(),
                                        key = { it.id },
                                    ) { book ->
                                        MiniRecentHomeCard(
                                            book = book,
                                            onClick = { onOpenBook(book) },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                heroBook?.let { book ->
                    ContinueHeroHomeCard(
                        book = book,
                        onOpenBook = onOpenBook,
                        onOpenBookInfo = onOpenBookInfo,
                    )
                }
                if (showRecent && recentBooks.isNotEmpty()) {
                    Text(
                        text = stringResource(R.string.library_recent_title),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    LazyRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        items(recentBooks, key = { it.id }) { book ->
                            MiniRecentHomeCard(
                                book = book,
                                onClick = { onOpenBook(book) },
                            )
                        }
                    }
                }
                if (showShelves) {
                    Text(
                        text = stringResource(R.string.home_your_shelves),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    if (pinnedShelves.isEmpty()) {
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
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.home_no_pinned),
                                    style = MaterialTheme.typography.bodyLarge,
                                )
                                Text(
                                    text = stringResource(R.string.home_no_pinned_hint),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                TextButton(onClick = { showCustomise = true }) {
                                    Text(stringResource(R.string.home_customise))
                                }
                            }
                        }
                    } else {
                        pinnedShelves.forEach { shelf ->
                            Column(
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = shelf.name,
                                        style = MaterialTheme.typography.titleMedium,
                                    )
                                    TextButton(onClick = { onOpenShelf(shelf.id) }) {
                                        Text(stringResource(R.string.home_see_all))
                                    }
                                }
                                LazyRow(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    items(
                                        booksByShelf[shelf.id] ?: emptyList(),
                                        key = { it.id },
                                    ) { book ->
                                        MiniRecentHomeCard(
                                            book = book,
                                            onClick = { onOpenBook(book) },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                if (showStats) {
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
                            Text(
                                text = stringResource(R.string.settings_stats_title),
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(stringResource(R.string.settings_stats_today))
                                Text(formatHomeDuration(todaySeconds))
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(stringResource(R.string.settings_stats_total))
                                Text(formatHomeDuration(totalSeconds))
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(stringResource(R.string.settings_stats_finished))
                                Text(finishedCount.toString())
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCustomise) {
        ModalBottomSheet(
            onDismissRequest = { showCustomise = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            shape = MaterialTheme.shapes.sheetTop,
            dragHandle = null,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = stringResource(R.string.home_customise),
                    style = MaterialTheme.typography.titleLarge,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(stringResource(R.string.home_show_recent))
                    Spacer(Modifier.weight(1f))
                    Switch(
                        checked = showRecent,
                        onCheckedChange = { value ->
                            showRecent = value
                            scope.launch(Dispatchers.IO) {
                                LibraryPrefs.saveHomeShowRecent(appContext, value)
                            }
                        },
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(stringResource(R.string.home_show_shelves))
                    Spacer(Modifier.weight(1f))
                    Switch(
                        checked = showShelves,
                        onCheckedChange = { value ->
                            showShelves = value
                            scope.launch(Dispatchers.IO) {
                                LibraryPrefs.saveHomeShowShelves(appContext, value)
                            }
                        },
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(stringResource(R.string.home_show_stats))
                    Spacer(Modifier.weight(1f))
                    Switch(
                        checked = showStats,
                        onCheckedChange = { value ->
                            showStats = value
                            scope.launch(Dispatchers.IO) {
                                LibraryPrefs.saveHomeShowStats(appContext, value)
                            }
                        },
                    )
                }
                HorizontalDivider()
                Text(
                    text = stringResource(R.string.home_pin_shelves),
                    style = MaterialTheme.typography.titleMedium,
                )
                if (shelvesAll.isEmpty()) {
                    Text(stringResource(R.string.home_no_shelves_yet))
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 320.dp),
                    ) {
                        items(shelvesAll, key = { it.id }) { shelf ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { toggleShelfPinned(shelf) },
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Checkbox(
                                    checked = shelf.pinnedToHome,
                                    onCheckedChange = { toggleShelfPinned(shelf) },
                                )
                                Column {
                                    Text(shelf.name)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private data class HomeLoadResult(
    val allBooks: List<Book>,
    val heroBook: Book?,
    val recentBooks: List<Book>,
    val pinnedShelves: List<Shelf>,
    val shelvesAll: List<Shelf>,
    val booksByShelf: Map<String, List<Book>>,
    val totalSeconds: Long,
    val todaySeconds: Long,
    val finishedCount: Int,
    val isLibraryEmpty: Boolean,
)

@Composable
private fun rememberHomeCover(context: Context, book: Book): ImageBitmap? {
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
    return bitmap
}

@Composable
private fun ContinueHeroHomeCard(
    book: Book,
    onOpenBook: (Book) -> Unit,
    onOpenBookInfo: (Book) -> Unit,
) {
    val cover = rememberHomeCover(LocalContext.current, book)
    val percent = book.progressPercent.coerceIn(0f, 1f)
    Card(
        onClick = { onOpenBook(book) },
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.largeIncreased,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (cover != null) {
                Image(
                    bitmap = cover,
                    contentDescription = book.title,
                    modifier = Modifier
                        .size(72.dp)
                        .clip(MaterialTheme.shapes.medium)
                        .border(
                            width = 1.dp,
                            color = MaterialTheme.colorScheme.outlineVariant,
                            shape = MaterialTheme.shapes.medium,
                        ),
                    contentScale = ContentScale.Crop,
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .clip(MaterialTheme.shapes.medium)
                        .background(MaterialTheme.colorScheme.secondaryContainer)
                        .border(
                            width = 1.dp,
                            color = MaterialTheme.colorScheme.outlineVariant,
                            shape = MaterialTheme.shapes.medium,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_menu_book),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.size(36.dp),
                    )
                }
            }
            Spacer(Modifier.width(16.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = book.title,
                    style = MaterialTheme.typography.titleLargeEmphasized,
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
                LinearProgressIndicator(
                    progress = { percent },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                )
                Text(
                    text = stringResource(
                        R.string.library_progress_percent,
                        (percent * 100).roundToInt(),
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            IconButton(onClick = { onOpenBookInfo(book) }) {
                Icon(
                    painter = painterResource(R.drawable.ic_info),
                    contentDescription = stringResource(R.string.bookinfo_title),
                )
            }
        }
    }
}

@Composable
private fun MiniRecentHomeCard(
    book: Book,
    onClick: () -> Unit,
) {
    val cover = rememberHomeCover(LocalContext.current, book)
    Card(
        onClick = onClick,
        modifier = Modifier.width(168.dp),
        shape = MaterialTheme.shapes.largeIncreased,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            if (cover != null) {
                Image(
                    bitmap = cover,
                    contentDescription = book.title,
                    modifier = Modifier
                        .size(56.dp)
                        .clip(MaterialTheme.shapes.medium),
                    contentScale = ContentScale.Crop,
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(MaterialTheme.shapes.medium)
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
            Text(
                text = book.title,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 8.dp),
            )
            if (book.progressPercent > 0f) {
                Text(
                    text = stringResource(
                        R.string.library_progress_percent,
                        (book.progressPercent.coerceIn(0f, 1f) * 100).roundToInt(),
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun formatHomeDuration(totalSeconds: Long): String {
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    return stringResource(R.string.settings_stats_duration_format, hours, minutes)
}
