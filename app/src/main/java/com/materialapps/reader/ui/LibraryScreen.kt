@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.materialapps.reader.ui

import android.content.Context
import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.graphics.Color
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
import com.materialapps.reader.full
import com.materialapps.reader.sheetTop
import com.materialapps.reader.data.Book
import com.materialapps.reader.data.BookFormat
import com.materialapps.reader.data.BookImporter
import com.materialapps.reader.data.BookSort
import com.materialapps.reader.data.LibraryPrefs
import com.materialapps.reader.data.LibraryStore
import com.materialapps.reader.data.LibraryViewMode
import com.materialapps.reader.data.Shelf
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

@Composable
fun LibraryScreen(onOpenBook: (Book) -> Unit, onOpenBookInfo: (Book) -> Unit) {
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
    var viewMode by remember { mutableStateOf(LibraryViewMode.GRID) }
    var shelves by remember { mutableStateOf<List<Shelf>>(emptyList()) }
    var shelfCounts by remember { mutableStateOf<Map<String, Int>>(emptyMap()) }
    var totalCount by remember { mutableStateOf(0) }
    var selectedShelfId by remember { mutableStateOf<String?>(null) }
    var statusFilter by remember { mutableStateOf(StatusFilter.ALL) }
    var selectedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var showCreateShelf by remember { mutableStateOf(false) }
    var shelfNameInput by remember { mutableStateOf("") }
    var showShelfOptions by remember { mutableStateOf(false) }
    var showRenameShelf by remember { mutableStateOf(false) }
    var shelfEditName by remember { mutableStateOf("") }
    var showDeleteShelf by remember { mutableStateOf(false) }
    var showShelfSheet by remember { mutableStateOf(false) }
    var assignments by remember { mutableStateOf<Map<String, Set<String>>>(emptyMap()) }
    var showBulkDelete by remember { mutableStateOf(false) }

    LaunchedEffect(selectedShelfId) {
        selectedIds = emptySet()
    }

    fun toggleSelect(id: String) {
        selectedIds = if (id in selectedIds) selectedIds - id else selectedIds + id
    }

    // Call only from Dispatchers.IO.
    fun deleteBooksIO(ids: Collection<String>) {
        LibraryStore(appContext).use { store ->
            for (id in ids) {
                val book = store.bookById(id) ?: continue
                store.deleteBook(id)
                BookImporter.deleteBookFile(appContext, book)
            }
        }
    }

    fun toggleShelf(shelfId: String, currentlyInAll: Boolean) {
        val ids = selectedIds
        val currentAssignments = assignments
        scope.launch {
            withContext(Dispatchers.IO) {
                LibraryStore(appContext).use { store ->
                    for (bookId in ids) {
                        val current = currentAssignments[bookId]
                            ?: store.shelfIdsForBook(bookId).toSet()
                        val newSet = if (currentlyInAll) {
                            current - shelfId
                        } else {
                            current + shelfId
                        }
                        store.setBookShelves(bookId, newSet.toList())
                    }
                }
            }
            assignments = currentAssignments.mapValues { (_, value) ->
                if (currentlyInAll) value - shelfId else value + shelfId
            }
            refreshKey++
        }
    }

    LaunchedEffect(showShelfSheet, selectedIds, refreshKey) {
        if (showShelfSheet) {
            assignments = withContext(Dispatchers.IO) {
                LibraryStore(appContext).use { store ->
                    selectedIds.associateWith { store.shelfIdsForBook(it).toSet() }
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        viewMode = withContext(Dispatchers.IO) {
            LibraryPrefs.loadViewMode(appContext)
        }
    }

    LaunchedEffect(refreshKey, query, sort, selectedShelfId) {
        isLoading = true
        val loaded = withContext(Dispatchers.IO) {
            LibraryStore(appContext).use { store ->
                LibraryLoadResult(
                    books = store.listBooks(query, sort, selectedShelfId),
                    shelves = store.listShelves(),
                    shelfCounts = store.shelfCounts(),
                    totalCount = store.listBooks("", BookSort.RECENT, null).size,
                )
            }
        }
        books = loaded.books
        shelves = loaded.shelves
        shelfCounts = loaded.shelfCounts
        totalCount = loaded.totalCount
        isLoading = false
    }

    val displayedBooks = remember(books, statusFilter) {
        when (statusFilter) {
            StatusFilter.ALL -> books
            StatusFilter.UNREAD -> books.filter { it.progressPercent <= 0f }
            StatusFilter.READING ->
                books.filter { it.progressPercent > 0f && it.progressPercent < 0.99f }
            StatusFilter.FINISHED -> books.filter { it.progressPercent >= 0.99f }
        }
    }

    val heroBook = if (
        query.isBlank() && sort == BookSort.RECENT &&
        selectedShelfId == null && statusFilter == StatusFilter.ALL
    ) {
        books.firstOrNull { it.progressPercent > 0f }
    } else {
        null
    }

    val recentBooks = remember(books, heroBook?.id, selectedShelfId, query, statusFilter) {
        if (selectedShelfId == null && query.isBlank() && statusFilter == StatusFilter.ALL) {
            books.filter { it.lastReadAt != null }
                .sortedByDescending { it.lastReadAt }
                .filter { it.id != heroBook?.id }
                .take(10)
        } else {
            emptyList()
        }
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
            if (selectedIds.isNotEmpty()) {
                TopAppBar(
                    title = {
                        Text(stringResource(R.string.library_selected_count, selectedIds.size))
                    },
                    navigationIcon = {
                        IconButton(onClick = { selectedIds = emptySet() }) {
                            Icon(
                                painter = painterResource(R.drawable.ic_close),
                                contentDescription = stringResource(R.string.library_clear_selection),
                            )
                        }
                    },
                    actions = {
                        TextButton(onClick = { showShelfSheet = true }) {
                            Text(stringResource(R.string.library_add_to_shelf))
                        }
                        IconButton(onClick = { showBulkDelete = true }) {
                            Icon(
                                painter = painterResource(R.drawable.ic_delete),
                                contentDescription = stringResource(R.string.delete_book),
                            )
                        }
                    },
                )
            } else {
                TopAppBar(
                    title = { Text(stringResource(R.string.library_title)) },
                )
            }
        },
        snackbarHost = {
            SnackbarHost(hostState = snackbarHostState)
        },
        floatingActionButton = {
            if (selectedIds.isEmpty()) {
                ExtendedFloatingActionButton(
                    onClick = {
                        launcher.launch(arrayOf("text/plain", "application/epub+zip"))
                    },
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_add),
                        contentDescription = stringResource(R.string.add_book),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.add_book))
                }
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
                leadingIcon = {
                    Icon(
                        painter = painterResource(R.drawable.ic_search),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { query = "" }) {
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
            // Continue reading card duplicates the same book in the list below
            // by design; both cards are clickable and open the same destination.
            // recentBooks excludes heroBook (see derivation above) to reduce dup.
            heroBook?.let { continueBook ->
                Text(
                    text = stringResource(R.string.library_continue_title),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(top = 12.dp),
                )
                ContinueHeroCard(
                    book = continueBook,
                    onClick = { onOpenBook(continueBook) },
                    onInfoBook = { onOpenBookInfo(continueBook) },
                )
            }
            if (
                selectedShelfId == null && query.isBlank() &&
                statusFilter == StatusFilter.ALL && recentBooks.isNotEmpty()
            ) {
                Text(
                    text = stringResource(R.string.library_recent_title),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(top = 16.dp),
                )
                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(recentBooks, key = { it.id }) { book ->
                        MiniRecentCard(
                            book = book,
                            onClick = { onOpenBook(book) },
                        )
                    }
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                LazyRow(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    item {
                        FilterChip(
                            selected = selectedShelfId == null,
                            onClick = { selectedShelfId = null },
                            label = {
                                Text(
                                    if (totalCount > 0) {
                                        stringResource(
                                            R.string.library_shelf_chip_count,
                                            stringResource(R.string.library_all_books),
                                            totalCount,
                                        )
                                    } else {
                                        stringResource(R.string.library_all_books)
                                    },
                                )
                            },
                        )
                    }
                    items(shelves, key = { it.id }) { shelf ->
                        val count = shelfCounts[shelf.id] ?: 0
                        FilterChip(
                            selected = selectedShelfId == shelf.id,
                            onClick = { selectedShelfId = shelf.id },
                            label = {
                                Text(
                                    if (count > 0) {
                                        stringResource(
                                            R.string.library_shelf_chip_count,
                                            shelf.name,
                                            count,
                                        )
                                    } else {
                                        shelf.name
                                    },
                                )
                            },
                        )
                    }
                    item {
                        AssistChip(
                            onClick = { showCreateShelf = true },
                            label = {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_add),
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text(stringResource(R.string.library_shelf_create))
                                }
                            },
                        )
                    }
                }
                if (selectedShelfId != null) {
                    IconButton(onClick = { showShelfOptions = true }) {
                        Icon(
                            painter = painterResource(R.drawable.ic_more_vert),
                            contentDescription = stringResource(R.string.library_shelf_actions),
                        )
                    }
                }
            }
            LazyRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(StatusFilter.entries, key = { it.name }) { option ->
                    FilterChip(
                        selected = statusFilter == option,
                        onClick = { statusFilter = option },
                        label = {
                            Text(
                                stringResource(
                                    when (option) {
                                        StatusFilter.ALL -> R.string.library_status_all
                                        StatusFilter.UNREAD -> R.string.library_status_unread
                                        StatusFilter.READING -> R.string.library_status_reading
                                        StatusFilter.FINISHED -> R.string.library_status_finished
                                    },
                                ),
                            )
                        },
                    )
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp, bottom = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                LazyRow(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(BookSort.entries, key = { it.name }) { option ->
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
                IconButton(
                    onClick = {
                        val newMode = if (viewMode == LibraryViewMode.GRID) {
                            LibraryViewMode.LIST
                        } else {
                            LibraryViewMode.GRID
                        }
                        viewMode = newMode
                        scope.launch {
                            withContext(Dispatchers.IO) {
                                LibraryPrefs.saveViewMode(appContext, newMode)
                            }
                        }
                    },
                ) {
                    Icon(
                        painter = painterResource(
                            if (viewMode == LibraryViewMode.GRID) {
                                R.drawable.ic_list
                            } else {
                                R.drawable.ic_grid_view
                            },
                        ),
                        contentDescription = stringResource(
                            if (viewMode == LibraryViewMode.GRID) {
                                R.string.library_view_list
                            } else {
                                R.string.library_view_grid
                            },
                        ),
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

                displayedBooks.isEmpty() && query.isNotBlank() -> {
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
                                painter = painterResource(R.drawable.ic_search),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(64.dp),
                            )
                            Spacer(Modifier.height(16.dp))
                            Text(
                                text = stringResource(R.string.library_no_results),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                }

                displayedBooks.isEmpty() && selectedShelfId != null -> {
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
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(64.dp),
                            )
                            Spacer(Modifier.height(16.dp))
                            Text(
                                text = stringResource(R.string.library_shelf_empty),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                }

                displayedBooks.isEmpty() && statusFilter != StatusFilter.ALL -> {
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
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(64.dp),
                            )
                            Spacer(Modifier.height(16.dp))
                            Text(
                                text = stringResource(R.string.library_status_empty),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                }

                displayedBooks.isEmpty() -> {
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

                else -> {
                    if (viewMode == LibraryViewMode.LIST) {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                        ) {
                            items(displayedBooks, key = { it.id }) { book ->
                                BookCard(
                                    book = book,
                                    onClick = { onOpenBook(book) },
                                    onRemove = { pendingDelete = book },
                                    onInfoBook = { onOpenBookInfo(book) },
                                    isSelected = book.id in selectedIds,
                                    selectionActive = selectedIds.isNotEmpty(),
                                    onToggleSelect = { toggleSelect(book.id) },
                                )
                            }
                        }
                    } else {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(3),
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            contentPadding = PaddingValues(bottom = 88.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            items(displayedBooks, key = { it.id }) { book ->
                                BookGridCard(
                                    book = book,
                                    onOpen = { onOpenBook(book) },
                                    onInfo = { onOpenBookInfo(book) },
                                    isSelected = book.id in selectedIds,
                                    selectionActive = selectedIds.isNotEmpty(),
                                    onToggleSelect = { toggleSelect(book.id) },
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
                                    deleteBooksIO(listOf(toDelete.id))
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

        val selectedShelf = shelves.firstOrNull { it.id == selectedShelfId }

        if (showCreateShelf) {
            AlertDialog(
                onDismissRequest = {
                    showCreateShelf = false
                    shelfNameInput = ""
                },
                title = { Text(stringResource(R.string.library_shelf_create)) },
                text = {
                    OutlinedTextField(
                        value = shelfNameInput,
                        onValueChange = { shelfNameInput = it },
                        label = { Text(stringResource(R.string.library_shelf_name_hint)) },
                        singleLine = true,
                    )
                },
                confirmButton = {
                    TextButton(
                        enabled = shelfNameInput.isNotBlank(),
                        onClick = {
                            val name = shelfNameInput.trim()
                            scope.launch {
                                withContext(Dispatchers.IO) {
                                    LibraryStore(appContext).use { it.createShelf(name) }
                                }
                                shelfNameInput = ""
                                showCreateShelf = false
                                refreshKey++
                            }
                        },
                    ) {
                        Text(stringResource(R.string.library_create))
                    }
                },
                dismissButton = {
                    TextButton(
                        onClick = {
                            showCreateShelf = false
                            shelfNameInput = ""
                        },
                    ) {
                        Text(stringResource(R.string.cancel))
                    }
                },
            )
        }

        if (showShelfOptions) {
            selectedShelf?.let { shelf ->
                ModalBottomSheet(
                    onDismissRequest = { showShelfOptions = false },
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
                            text = shelf.name,
                            style = MaterialTheme.typography.titleLarge,
                        )
                        Spacer(Modifier.height(16.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    shelfEditName = shelf.name
                                    showShelfOptions = false
                                    showRenameShelf = true
                                }
                                .padding(vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = stringResource(R.string.library_rename_shelf),
                                style = MaterialTheme.typography.bodyLarge,
                            )
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    showShelfOptions = false
                                    showDeleteShelf = true
                                }
                                .padding(vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = stringResource(R.string.library_shelf_delete_title),
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                }
            }
        }

        if (showRenameShelf) {
            selectedShelf?.let { shelf ->
                AlertDialog(
                    onDismissRequest = { showRenameShelf = false },
                    title = { Text(stringResource(R.string.library_rename_shelf)) },
                    text = {
                        OutlinedTextField(
                            value = shelfEditName,
                            onValueChange = { shelfEditName = it },
                            label = { Text(stringResource(R.string.library_shelf_name_hint)) },
                            singleLine = true,
                        )
                    },
                    confirmButton = {
                        TextButton(
                            enabled = shelfEditName.isNotBlank(),
                            onClick = {
                                val name = shelfEditName.trim()
                                val shelfId = shelf.id
                                scope.launch {
                                    withContext(Dispatchers.IO) {
                                        LibraryStore(appContext).use {
                                            it.renameShelf(shelfId, name)
                                        }
                                    }
                                    shelfEditName = ""
                                    showRenameShelf = false
                                    refreshKey++
                                }
                            },
                        ) {
                            Text(stringResource(R.string.library_rename_shelf))
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { showRenameShelf = false }) {
                            Text(stringResource(R.string.cancel))
                        }
                    },
                )
            }
        }

        if (showDeleteShelf) {
            selectedShelf?.let { shelf ->
                AlertDialog(
                    onDismissRequest = { showDeleteShelf = false },
                    title = { Text(stringResource(R.string.library_shelf_delete_title)) },
                    text = { Text(stringResource(R.string.library_shelf_delete_message)) },
                    confirmButton = {
                        TextButton(
                            onClick = {
                                val deletedId = shelf.id
                                showDeleteShelf = false
                                if (selectedShelfId == deletedId) {
                                    selectedShelfId = null
                                }
                                scope.launch {
                                    withContext(Dispatchers.IO) {
                                        LibraryStore(appContext).use {
                                            it.deleteShelf(deletedId)
                                        }
                                    }
                                    refreshKey++
                                }
                            },
                        ) {
                            Text(stringResource(R.string.delete_book))
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { showDeleteShelf = false }) {
                            Text(stringResource(R.string.cancel))
                        }
                    },
                )
            }
        }

        if (showShelfSheet) {
            ModalBottomSheet(
                onDismissRequest = { showShelfSheet = false },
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
                        text = stringResource(R.string.library_add_to_shelf),
                        style = MaterialTheme.typography.titleLarge,
                    )
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 420.dp),
                    ) {
                        items(shelves, key = { it.id }) { shelf ->
                            val inAll = assignments.values.isNotEmpty() &&
                                assignments.values.all { shelf.id in it }
                            val inSome = assignments.values.any { shelf.id in it }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { toggleShelf(shelf.id, inAll) }
                                    .padding(vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Checkbox(
                                    checked = inAll,
                                    onCheckedChange = { toggleShelf(shelf.id, inAll) },
                                )
                                Text(
                                    text = shelf.name,
                                    style = MaterialTheme.typography.bodyLarge,
                                )
                                if (inSome && !inAll) {
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = "·",
                                        style = MaterialTheme.typography.labelMedium,
                                    )
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    OutlinedButton(
                        onClick = {
                            showShelfSheet = false
                            showCreateShelf = true
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_add),
                            contentDescription = null,
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.library_shelf_create))
                    }
                }
            }
        }

        if (showBulkDelete) {
            AlertDialog(
                onDismissRequest = { showBulkDelete = false },
                title = { Text(stringResource(R.string.remove_book_title)) },
                text = {
                    Text(
                        stringResource(
                            R.string.library_delete_selected_message,
                            selectedIds.size,
                        ),
                    )
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            val ids = selectedIds
                            showBulkDelete = false
                            scope.launch {
                                withContext(Dispatchers.IO) {
                                    deleteBooksIO(ids)
                                }
                                selectedIds = emptySet()
                                refreshKey++
                            }
                        },
                    ) {
                        Text(stringResource(R.string.delete_book))
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showBulkDelete = false }) {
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
    onInfoBook: () -> Unit,
    showDelete: Boolean = true,
    isSelected: Boolean = false,
    selectionActive: Boolean = false,
    onToggleSelect: () -> Unit = {},
) {
    val cover = rememberBookCover(LocalContext.current, book)
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
            .combinedClickable(
                onClick = { if (selectionActive) onToggleSelect() else onClick() },
                // Toggling an unselected book starts selection with that book;
                // toggling while active adds/removes it.
                onLongClick = { onToggleSelect() },
            ),
        shape = MaterialTheme.shapes.largeIncreased,
        colors = CardDefaults.cardColors(
            containerColor = if (isSelected) {
                MaterialTheme.colorScheme.secondaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceContainerLowest
            },
        ),
        border = if (isSelected) {
            BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
        } else {
            BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        },
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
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
                IconButton(onClick = onInfoBook) {
                    Icon(
                        painter = painterResource(R.drawable.ic_info),
                        contentDescription = stringResource(R.string.bookinfo_title),
                    )
                }
                if (showDelete) {
                    IconButton(onClick = onRemove) {
                        Icon(
                            painter = painterResource(R.drawable.ic_delete),
                            contentDescription = stringResource(R.string.remove_book),
                        )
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

@Composable
private fun ContinueHeroCard(
    book: Book,
    onClick: () -> Unit,
    onInfoBook: () -> Unit,
) {
    val cover = rememberBookCover(LocalContext.current, book)
    val percent = book.progressPercent.coerceIn(0f, 1f)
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
            IconButton(onClick = onInfoBook) {
                Icon(
                    painter = painterResource(R.drawable.ic_info),
                    contentDescription = stringResource(R.string.bookinfo_title),
                )
            }
        }
    }
}

private enum class StatusFilter { ALL, UNREAD, READING, FINISHED }

private data class LibraryLoadResult(
    val books: List<Book>,
    val shelves: List<Shelf>,
    val shelfCounts: Map<String, Int>,
    val totalCount: Int,
)

@Composable
private fun MiniRecentCard(
    book: Book,
    onClick: () -> Unit,
) {
    val cover = rememberBookCover(LocalContext.current, book)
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
private fun BookGridCard(
    book: Book,
    onOpen: () -> Unit,
    onInfo: () -> Unit,
    isSelected: Boolean = false,
    selectionActive: Boolean = false,
    onToggleSelect: () -> Unit = {},
) {
    val cover = rememberBookCover(LocalContext.current, book)
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = { if (selectionActive) onToggleSelect() else onOpen() },
                // Toggling an unselected book starts selection with that book;
                // toggling while active adds/removes it.
                onLongClick = { onToggleSelect() },
            ),
        shape = MaterialTheme.shapes.largeIncreased,
        colors = CardDefaults.cardColors(
            containerColor = if (isSelected) {
                MaterialTheme.colorScheme.secondaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceContainerLowest
            },
        ),
        border = if (isSelected) {
            BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
        } else {
            BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        },
    ) {
        Column(modifier = Modifier.padding(8.dp)) {
            Box {
                if (cover != null) {
                    Image(
                        bitmap = cover,
                        contentDescription = book.title,
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(2f / 3f)
                            .clip(MaterialTheme.shapes.medium),
                        contentScale = ContentScale.Crop,
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(2f / 3f)
                            .clip(MaterialTheme.shapes.medium)
                            .background(MaterialTheme.colorScheme.secondaryContainer),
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
            }
            Text(
                text = book.title,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 8.dp),
            )
            book.author?.takeIf { it.isNotBlank() }?.let { author ->
                Text(
                    text = author,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (book.progressPercent > 0f) {
                LinearProgressIndicator(
                    progress = { book.progressPercent.coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                )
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
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                IconButton(onClick = onInfo) {
                    Icon(
                        painter = painterResource(R.drawable.ic_info),
                        contentDescription = stringResource(R.string.bookinfo_title),
                    )
                }
            }
        }
    }
}
