@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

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
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.materialapps.reader.R
import com.materialapps.reader.data.AudioBook
import com.materialapps.reader.data.AudioBookImporter
import com.materialapps.reader.data.Book
import com.materialapps.reader.data.BookImporter
import com.materialapps.reader.data.BookInfoLookup
import com.materialapps.reader.data.BookInfoNetworkException
import com.materialapps.reader.data.BookSort
import com.materialapps.reader.data.HomeShelfKind
import com.materialapps.reader.data.LibraryStore
import com.materialapps.reader.data.OlCandidate
import com.materialapps.reader.full
import com.materialapps.reader.sheetTop
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class HomeSearchMode { LOCAL, ONLINE }

private sealed interface ShelfSlot {
    val kind: HomeShelfKind
    val itemId: String

    data class BookItem(val book: Book) : ShelfSlot {
        override val kind: HomeShelfKind get() = HomeShelfKind.BOOK
        override val itemId: String get() = book.id
    }

    data class AudioItem(val audio: AudioBook) : ShelfSlot {
        override val kind: HomeShelfKind get() = HomeShelfKind.AUDIO
        override val itemId: String get() = audio.id
    }
}

private val ShelfSlot.selectionKey: String get() = "${kind.name}:$itemId"

private val ShelfSlot.slotTitle: String
    get() = when (this) {
        is ShelfSlot.BookItem -> book.title
        is ShelfSlot.AudioItem -> audio.title
    }

private fun ShelfSlot.matchesQuery(query: String): Boolean = when (this) {
    is ShelfSlot.BookItem ->
        book.title.contains(query, ignoreCase = true) ||
            book.author?.contains(query, ignoreCase = true) == true
    is ShelfSlot.AudioItem ->
        audio.title.contains(query, ignoreCase = true) ||
            audio.author?.contains(query, ignoreCase = true) == true
}

@Composable
fun HomeScreen(
    onOpenBook: (Book) -> Unit,
    onOpenBookInfo: (Book) -> Unit,
    onOpenAudioBook: (String) -> Unit,
    onOpenAuthor: (String) -> Unit,
    onOpenOnlineWork: (String, String?) -> Unit = { _, _ -> },
) {
    val context = LocalContext.current
    val appContext = context.applicationContext
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val addedMsg = stringResource(R.string.home_added_to_shelf)
    val failedMsg = stringResource(R.string.home_import_failed)

    // ---- search state (ported from the previous home screen) ----
    var searchQuery by remember { mutableStateOf("") }
    var searchMode by remember { mutableStateOf(HomeSearchMode.LOCAL) }
    var onlineSort by remember { mutableStateOf<String?>(null) }
    var onlineResults by remember { mutableStateOf<List<OlCandidate>>(emptyList()) }
    var isSearchingOnline by remember { mutableStateOf(false) }
    var onlineErrorRes by remember { mutableStateOf<Int?>(null) }

    // ---- shelf state ----
    var slots by remember { mutableStateOf<List<ShelfSlot>>(emptyList()) }
    var allLocalBooks by remember { mutableStateOf<List<Book>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }
    var refreshKey by remember { mutableIntStateOf(0) }
    var selectedKeys by remember { mutableStateOf<Set<String>>(emptySet()) }
    var draggingKey by remember { mutableStateOf<String?>(null) }
    var dragOffset by remember { mutableStateOf(Offset.Zero) }
    var preDragSlots by remember { mutableStateOf<List<ShelfSlot>?>(null) }
    var showAddSheet by remember { mutableStateOf(false) }
    var isImporting by remember { mutableStateOf(false) }

    // ---- import launchers ----
    val booksLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris ->
        if (!uris.isNullOrEmpty()) {
            isImporting = true
            scope.launch {
                val added = withContext(Dispatchers.IO) {
                    var n = 0
                    uris.forEach { uri ->
                        runCatching {
                            val book = BookImporter.importBook(appContext, uri)
                            LibraryStore(appContext).use {
                                it.addToHomeShelf(HomeShelfKind.BOOK, book.id)
                            }
                            n++
                        }
                    }
                    n
                }
                isImporting = false
                refreshKey++
                snackbarHostState.showSnackbar(if (added > 0) addedMsg else failedMsg)
            }
        }
    }

    val audioFilesLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris ->
        if (!uris.isNullOrEmpty()) {
            isImporting = true
            scope.launch {
                val added = withContext(Dispatchers.IO) {
                    var n = 0
                    runCatching {
                        val audio = AudioBookImporter.importFiles(appContext, uris)
                        LibraryStore(appContext).use {
                            it.addToHomeShelf(HomeShelfKind.AUDIO, audio.id)
                        }
                        n++
                    }
                    n
                }
                isImporting = false
                refreshKey++
                snackbarHostState.showSnackbar(if (added > 0) addedMsg else failedMsg)
            }
        }
    }

    val audioFolderLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        if (uri != null) {
            isImporting = true
            scope.launch {
                val added = withContext(Dispatchers.IO) {
                    var n = 0
                    runCatching {
                        val audio = AudioBookImporter.importFolder(appContext, uri)
                        LibraryStore(appContext).use {
                            it.addToHomeShelf(HomeShelfKind.AUDIO, audio.id)
                        }
                        n++
                    }
                    n
                }
                isImporting = false
                refreshKey++
                snackbarHostState.showSnackbar(if (added > 0) addedMsg else failedMsg)
            }
        }
    }

    // ---- load shelf slots + every local book (for local search results) ----
    LaunchedEffect(refreshKey) {
        isLoading = true
        val loaded = withContext(Dispatchers.IO) {
            LibraryStore(appContext).use { store ->
                val entries = store.homeShelfEntries()
                val bookIds = entries
                    .filter { it.kind == HomeShelfKind.BOOK }
                    .map { it.itemId }
                val booksById = bookIds
                    .mapNotNull { id -> store.bookById(id)?.let { id to it } }
                    .toMap()
                val audioIds = entries
                    .filter { it.kind == HomeShelfKind.AUDIO }
                    .map { it.itemId }
                    .toSet()
                val audiosById = store.listAudioBooks("")
                    .filter { it.id in audioIds }
                    .associateBy { it.id }
                val loadedSlots = entries.mapNotNull { entry ->
                    when (entry.kind) {
                        HomeShelfKind.BOOK ->
                            booksById[entry.itemId]?.let { ShelfSlot.BookItem(it) }
                        HomeShelfKind.AUDIO ->
                            audiosById[entry.itemId]?.let { ShelfSlot.AudioItem(it) }
                    }
                }
                val allBooks = store.listBooks("", BookSort.RECENT, null)
                loadedSlots to allBooks
            }
        }
        slots = loaded.first
        allLocalBooks = loaded.second
        isLoading = false
    }

    // ---- online search effect (ported verbatim) ----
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

    val trimmedQuery = searchQuery.trim()
    val isLocalSearch = searchMode == HomeSearchMode.LOCAL && trimmedQuery.isNotEmpty()
    val filteredSlots: List<ShelfSlot> = if (isLocalSearch) {
        slots.filter { it.matchesQuery(trimmedQuery) }
    } else {
        slots
    }
    val localResults: List<Book> = if (isLocalSearch) {
        allLocalBooks.filter { book ->
            book.title.contains(trimmedQuery, ignoreCase = true) ||
                book.author?.contains(trimmedQuery, ignoreCase = true) == true
        }
    } else {
        emptyList()
    }

    fun openSlot(slot: ShelfSlot) {
        when (slot) {
            is ShelfSlot.BookItem -> onOpenBook(slot.book)
            is ShelfSlot.AudioItem -> onOpenAudioBook(slot.audio.id)
        }
    }

    fun toggleSelect(key: String) {
        selectedKeys = if (key in selectedKeys) selectedKeys - key else selectedKeys + key
    }

    fun unshelfSelected() {
        val toRemove = slots.filter { it.selectionKey in selectedKeys }
        if (toRemove.isEmpty()) {
            selectedKeys = emptySet()
            return
        }
        scope.launch {
            withContext(Dispatchers.IO) {
                LibraryStore(appContext).use { store ->
                    toRemove.forEach { store.removeFromHomeShelf(it.kind, it.itemId) }
                }
            }
            selectedKeys = emptySet()
            refreshKey++
        }
    }

    Scaffold(snackbarHost = { SnackbarHost(snackbarHostState) }) { _ ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.statusBars)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // ---- search pill (first element, no app bar above it) ----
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

            val showOnlineContent =
                searchMode == HomeSearchMode.ONLINE && trimmedQuery.length >= 2

            if (showOnlineContent) {
                // ---- online results replace everything below the pill ----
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
            } else {
                // ---- shelf card ----
                Card(
                    shape = MaterialTheme.shapes.extraLarge,
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                    ),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(20.dp)) {
                        BoxWithConstraints {
                            val slotSpacing = 12.dp
                            val cols = (maxWidth / 112.dp).toInt().coerceIn(3, 6)
                            val slotWidth = (maxWidth - slotSpacing * (cols - 1)) / cols
                            val density = LocalDensity.current
                            val slotWidthPx = with(density) { slotWidth.toPx() }
                            val slotSpacingPx = with(density) { slotSpacing.toPx() }
                            // Row pitch: cover (slotWidth * 1.5, aspect 2/3) + label
                            // space (~22dp) + plank (10dp) + gap after plank (16dp).
                            val rowHeightPx =
                                with(density) { (slotWidth * 1.5f + 48.dp).toPx() }

                            // Drag reorder is disabled while a local search query
                            // is active (the displayed list is then a filtered
                            // view); a long-press still selects the slot, and
                            // subsequent drag movement is ignored.
                            fun startDrag(slot: ShelfSlot) {
                                if (searchQuery.isNotBlank()) {
                                    selectedKeys = setOf(slot.selectionKey)
                                    return
                                }
                                preDragSlots = slots
                                selectedKeys = setOf(slot.selectionKey)
                                draggingKey = slot.selectionKey
                                dragOffset = Offset.Zero
                            }

                            fun updateDrag(slot: ShelfSlot, position: Offset, amount: Offset) {
                                if (searchQuery.isNotBlank()) return
                                if (draggingKey != slot.selectionKey) return
                                dragOffset += amount
                                val curIndex = slots.indexOf(slot)
                                if (curIndex < 0) return
                                val pitchX = slotWidthPx + slotSpacingPx
                                val centerX = (curIndex % cols) * pitchX +
                                    slotWidthPx / 2f + dragOffset.x
                                val centerY = (curIndex / cols) * rowHeightPx +
                                    rowHeightPx / 2f + dragOffset.y
                                val lastRowIndex = slots.lastIndex / cols
                                val targetCol = (centerX / pitchX).toInt()
                                    .coerceIn(0, cols - 1)
                                val targetRow = (centerY / rowHeightPx).toInt()
                                    .coerceIn(0, lastRowIndex)
                                val target =
                                    (targetRow * cols + targetCol).coerceIn(0, slots.lastIndex)
                                if (target != curIndex) {
                                    slots = slots.toMutableList().apply {
                                        val item = removeAt(curIndex)
                                        add(target, item)
                                    }
                                }
                            }

                            fun endDrag() {
                                if (draggingKey == null) return
                                val order = slots.map { it.kind to it.itemId }
                                scope.launch {
                                    withContext(Dispatchers.IO) {
                                        LibraryStore(appContext).use {
                                            it.reorderHomeShelf(order)
                                        }
                                    }
                                }
                                draggingKey = null
                                dragOffset = Offset.Zero
                                preDragSlots = null
                            }

                            fun cancelDrag() {
                                preDragSlots?.let { slots = it }
                                draggingKey = null
                                dragOffset = Offset.Zero
                                preDragSlots = null
                            }

                            // Trailing null element renders the Add slot.
                            val displayedSlots: List<ShelfSlot?> = buildList {
                                addAll(filteredSlots)
                                add(null)
                            }

                            Column(Modifier.fillMaxWidth()) {
                                displayedSlots.chunked(cols).forEach { rowItems ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(slotSpacing),
                                    ) {
                                        rowItems.forEach { slotOrNull ->
                                            Box(Modifier.weight(1f)) {
                                                if (slotOrNull == null) {
                                                    AddSlot(
                                                        onClick = {
                                                            if (selectedKeys.isEmpty()) {
                                                                showAddSheet = true
                                                            }
                                                        },
                                                    )
                                                } else {
                                                    val slotKey = slotOrNull.selectionKey
                                                    ShelfSlotView(
                                                        slot = slotOrNull,
                                                        isSelected = slotKey in selectedKeys,
                                                        isDragging = draggingKey == slotKey,
                                                        dragOffset =
                                                            if (draggingKey == slotKey) {
                                                                dragOffset
                                                            } else {
                                                                Offset.Zero
                                                            },
                                                        cols = cols,
                                                        slotWidthPx = slotWidthPx,
                                                        slotSpacingPx = slotSpacingPx,
                                                        rowHeightPx = rowHeightPx,
                                                        onTap = {
                                                            if (selectedKeys.isNotEmpty()) {
                                                                toggleSelect(slotKey)
                                                            } else {
                                                                openSlot(slotOrNull)
                                                            }
                                                        },
                                                        onLongPressDragStart = {
                                                            startDrag(slotOrNull)
                                                        },
                                                        onDrag = { pos, amt ->
                                                            updateDrag(slotOrNull, pos, amt)
                                                        },
                                                        onDragEnd = { endDrag() },
                                                        onDragCancel = { cancelDrag() },
                                                    )
                                                }
                                            }
                                        }
                                        repeat(cols - rowItems.size) {
                                            Spacer(Modifier.weight(1f))
                                        }
                                    }
                                    Box(
                                        Modifier
                                            .fillMaxWidth()
                                            .padding(top = 2.dp)
                                            .height(8.dp)
                                            .background(
                                                MaterialTheme.colorScheme.secondaryContainer,
                                                RoundedCornerShape(2.dp),
                                            ),
                                    )
                                    Spacer(Modifier.height(16.dp))
                                }
                                if (slots.isEmpty() && searchQuery.isBlank()) {
                                    Text(
                                        text = stringResource(R.string.home_shelf_empty),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(top = 4.dp),
                                    )
                                }
                            }
                        }
                    }
                }

                // ---- selection bar ----
                if (selectedKeys.isNotEmpty()) {
                    Surface(
                        shape = MaterialTheme.shapes.full,
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = stringResource(
                                    R.string.library_selected_count,
                                    selectedKeys.size,
                                ),
                                modifier = Modifier.padding(start = 12.dp),
                            )
                            Spacer(Modifier.weight(1f))
                            if (selectedKeys.size == 1) {
                                val selectedSlot = slots.firstOrNull {
                                    it.selectionKey in selectedKeys
                                }
                                if (selectedSlot != null) {
                                    TextButton(onClick = { openSlot(selectedSlot) }) {
                                        Text(stringResource(R.string.home_action_open))
                                    }
                                    if (selectedSlot is ShelfSlot.BookItem) {
                                        TextButton(
                                            onClick = { onOpenBookInfo(selectedSlot.book) },
                                        ) {
                                            Text(stringResource(R.string.bookinfo_title))
                                        }
                                        selectedSlot.book.author
                                            ?.takeIf { it.isNotBlank() }
                                            ?.let { author ->
                                                TextButton(onClick = { onOpenAuthor(author) }) {
                                                    Text(author, maxLines = 1)
                                                }
                                            }
                                    }
                                }
                            }
                            TextButton(onClick = { unshelfSelected() }) {
                                Text(stringResource(R.string.home_unshelf))
                            }
                            IconButton(onClick = { selectedKeys = emptySet() }) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_close),
                                    contentDescription =
                                        stringResource(R.string.library_clear_selection),
                                )
                            }
                        }
                    }
                }

                // ---- local search results (below the shelf) ----
                if (searchMode == HomeSearchMode.LOCAL && trimmedQuery.isNotEmpty()) {
                    if (localResults.isNotEmpty()) {
                        Text(
                            text = stringResource(R.string.home_search_local),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        localResults.forEach { book ->
                            LocalBookRow(
                                book = book,
                                onClick = { onOpenBook(book) },
                                onInfo = { onOpenBookInfo(book) },
                            )
                        }
                    } else if (filteredSlots.isEmpty()) {
                        Text(
                            text = stringResource(R.string.library_no_results),
                            style = MaterialTheme.typography.bodyLarge,
                        )
                    }
                }
            }

            Spacer(Modifier.height(24.dp))
        }
    }

    // ---- add-to-shelf import sheet ----
    if (showAddSheet) {
        ModalBottomSheet(
            onDismissRequest = { showAddSheet = false },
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
                    text = stringResource(R.string.home_add_title),
                    style = MaterialTheme.typography.titleLarge,
                )
                Button(
                    onClick = {
                        showAddSheet = false
                        booksLauncher.launch(
                            arrayOf("application/epub+zip", "text/plain"),
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(R.string.home_add_ebooks))
                }
                Button(
                    onClick = {
                        showAddSheet = false
                        audioFilesLauncher.launch(arrayOf("audio/*", "application/ogg"))
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(R.string.home_add_audio_files))
                }
                OutlinedButton(
                    onClick = {
                        showAddSheet = false
                        audioFolderLauncher.launch(null)
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(R.string.home_add_audio_folder))
                }
                if (isImporting) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    Text(stringResource(R.string.audio_importing))
                }
            }
        }
    }
}

@Composable
private fun ShelfSlotView(
    slot: ShelfSlot,
    isSelected: Boolean,
    isDragging: Boolean,
    dragOffset: Offset,
    cols: Int,
    slotWidthPx: Float,
    slotSpacingPx: Float,
    rowHeightPx: Float,
    onTap: () -> Unit,
    onLongPressDragStart: (Offset) -> Unit,
    onDrag: (Offset, Offset) -> Unit,
    onDragEnd: () -> Unit,
    onDragCancel: () -> Unit,
) {
    // Latest callbacks without restarting the gesture detectors when the
    // parent recomposes (which happens on every live reorder step).
    val currentOnTap by rememberUpdatedState(onTap)
    val currentOnLongPressDragStart by rememberUpdatedState(onLongPressDragStart)
    val currentOnDrag by rememberUpdatedState(onDrag)
    val currentOnDragEnd by rememberUpdatedState(onDragEnd)
    val currentOnDragCancel by rememberUpdatedState(onDragCancel)

    val slotKey = slot.selectionKey
    val context = LocalContext.current
    val coverFile = when (slot) {
        is ShelfSlot.BookItem -> bookCoverFile(context, slot.book)
        is ShelfSlot.AudioItem -> audioCoverFile(context, slot.audio)
    }
    val cover = rememberShelfCover(coverFile)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                translationX = if (isDragging) dragOffset.x else 0f
                translationY = if (isDragging) dragOffset.y else 0f
                val scale = if (isDragging) 1.06f else 1f
                scaleX = scale
                scaleY = scale
                shadowElevation = if (isDragging) 12.dp.toPx() else 0f
            }
            .zIndex(if (isDragging) 1f else 0f)
            .pointerInput(slotKey, cols, slotWidthPx, slotSpacingPx, rowHeightPx) {
                detectDragGesturesAfterLongPress(
                    onDragStart = { offset -> currentOnLongPressDragStart(offset) },
                    onDrag = { change, amount ->
                        currentOnDrag(change.position, amount)
                    },
                    onDragEnd = { currentOnDragEnd() },
                    onDragCancel = { currentOnDragCancel() },
                )
            }
            .pointerInput(slotKey) {
                detectTapGestures(onTap = { currentOnTap() })
            },
    ) {
        Column(Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(2f / 3f)
                    .clip(MaterialTheme.shapes.medium)
                    .background(MaterialTheme.colorScheme.secondaryContainer)
                    .then(
                        if (isSelected) {
                            Modifier.border(
                                2.dp,
                                MaterialTheme.colorScheme.primary,
                                MaterialTheme.shapes.medium,
                            )
                        } else {
                            Modifier
                        },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                if (cover != null) {
                    Image(
                        bitmap = cover,
                        contentDescription = slot.slotTitle,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop,
                    )
                } else {
                    Icon(
                        painter = painterResource(
                            when (slot) {
                                is ShelfSlot.BookItem -> R.drawable.ic_menu_book
                                is ShelfSlot.AudioItem -> R.drawable.ic_headphones
                            },
                        ),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.size(28.dp),
                    )
                }
            }
            Text(
                text = slot.slotTitle,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .padding(top = 6.dp)
                    .fillMaxWidth(),
            )
        }
        if (isSelected) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(4.dp)
                    .size(20.dp)
                    .background(MaterialTheme.colorScheme.primary, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_check),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(14.dp),
                )
            }
        }
    }
}

@Composable
private fun AddSlot(onClick: () -> Unit) {
    val primary = MaterialTheme.colorScheme.primary
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(2f / 3f)
            .drawBehind {
                drawRoundRect(
                    color = primary.copy(alpha = 0.6f),
                    cornerRadius = CornerRadius(12.dp.toPx()),
                    style = Stroke(
                        width = 2.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f)),
                    ),
                )
            }
            .clickable { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                painter = painterResource(R.drawable.ic_add),
                contentDescription = null,
                tint = primary,
            )
            Text(
                text = stringResource(R.string.home_add_slot),
                style = MaterialTheme.typography.labelMedium,
                color = primary,
            )
        }
    }
}

@Composable
private fun LocalBookRow(
    book: Book,
    onClick: () -> Unit,
    onInfo: () -> Unit,
) {
    val context = LocalContext.current
    val cover = rememberShelfCover(bookCoverFile(context, book))
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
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
                        .size(40.dp)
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
                        .size(40.dp)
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
                        modifier = Modifier.size(20.dp),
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
            }
            IconButton(onClick = onInfo) {
                Icon(
                    painter = painterResource(R.drawable.ic_info),
                    contentDescription = stringResource(R.string.bookinfo_title),
                )
            }
        }
    }
}

private fun bookCoverFile(context: Context, book: Book): File? {
    val primary = File(context.filesDir, "covers/${book.id}.cover")
    if (primary.exists()) return primary
    val fallbackName = book.coverFileName ?: return null
    return File(context.filesDir, "books/${File(fallbackName).name}").takeIf { it.exists() }
}

private fun audioCoverFile(context: Context, audio: AudioBook): File? =
    audio.coverFileName?.let {
        File(context.filesDir, "audiobooks/${audio.id}/${File(it).name}")
    }

@Composable
private fun rememberShelfCover(file: File?): ImageBitmap? {
    var bitmap by remember(file?.absolutePath) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(file?.absolutePath) {
        bitmap = if (file == null) {
            null
        } else {
            withContext(Dispatchers.IO) {
                try {
                    if (!file.exists()) {
                        null
                    } else {
                        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                        BitmapFactory.decodeFile(file.absolutePath, bounds)
                        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                            null
                        } else {
                            var sampleSize = 1
                            while (
                                bounds.outWidth / sampleSize > 512 ||
                                bounds.outHeight / sampleSize > 512
                            ) {
                                sampleSize *= 2
                            }
                            val decodeOptions =
                                BitmapFactory.Options().apply { inSampleSize = sampleSize }
                            BitmapFactory.decodeFile(file.absolutePath, decodeOptions)
                                ?.asImageBitmap()
                        }
                    }
                } catch (e: Exception) {
                    null
                }
            }
        }
    }
    return bitmap
}
