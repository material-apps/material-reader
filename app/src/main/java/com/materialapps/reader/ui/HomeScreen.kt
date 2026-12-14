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
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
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
import com.materialapps.reader.data.HomeShelfKind
import com.materialapps.reader.data.LibraryStore
import com.materialapps.reader.full
import com.materialapps.reader.sheetTop
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
) {
    val context = LocalContext.current
    val appContext = context.applicationContext
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val addedMsg = stringResource(R.string.home_added_to_shelf)
    val failedMsg = stringResource(R.string.home_import_failed)

    // ---- search state ----
    var searchQuery by remember { mutableStateOf("") }

    // ---- shelf state ----
    var slots by remember { mutableStateOf<List<ShelfSlot>>(emptyList()) }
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

    // ---- load shelf slots ----
    LaunchedEffect(refreshKey) {
        isLoading = true
        val loadedSlots = withContext(Dispatchers.IO) {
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
                entries.mapNotNull { entry ->
                    when (entry.kind) {
                        HomeShelfKind.BOOK ->
                            booksById[entry.itemId]?.let { ShelfSlot.BookItem(it) }
                        HomeShelfKind.AUDIO ->
                            audiosById[entry.itemId]?.let { ShelfSlot.AudioItem(it) }
                    }
                }
            }
        }
        slots = loadedSlots
        isLoading = false
    }

    val trimmedQuery = searchQuery.trim()
    val filteredSlots: List<ShelfSlot> = if (trimmedQuery.isEmpty()) {
        slots
    } else {
        slots.filter { it.matchesQuery(trimmedQuery) }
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
            if (isLoading) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(48.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator()
                }
            } else if (trimmedQuery.isNotEmpty() && filteredSlots.isEmpty()) {
                Text(
                    text = stringResource(R.string.library_no_results),
                    style = MaterialTheme.typography.bodyLarge,
                )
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
                    Column(Modifier.padding(12.dp)) {
                        BoxWithConstraints {
                            val cavityHorizontal = 4.dp
                            val slotSpacing = 12.dp
                            // Cavity padding eats into the usable grid width, so
                            // slot math uses the inner width.
                            val gridWidth = maxWidth - cavityHorizontal * 2
                            val cols = (gridWidth / 112.dp).toInt().coerceIn(3, 6)
                            val slotWidth = (gridWidth - slotSpacing * (cols - 1)) / cols
                            val density = LocalDensity.current
                            val slotWidthPx = with(density) { slotWidth.toPx() }
                            val slotSpacingPx = with(density) { slotSpacing.toPx() }
                            // Row pitch: cover (slotWidth * 1.5, aspect 2/3) + label
                            // (~18dp) + plank (10dp) + gap after plank (14dp).
                            val rowHeightPx =
                                with(density) { (slotWidth * 1.5f + 40.dp).toPx() }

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

                            val plankHighlight =
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)

                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(MaterialTheme.shapes.large)
                                    .background(MaterialTheme.colorScheme.surfaceContainer)
                                    .padding(horizontal = 4.dp, vertical = 8.dp),
                            ) {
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
                                            .height(10.dp)
                                            .background(
                                                MaterialTheme.colorScheme
                                                    .surfaceContainerHighest,
                                                RoundedCornerShape(1.dp),
                                            )
                                            .drawBehind {
                                                // Top edge highlight.
                                                drawRect(
                                                    color = plankHighlight,
                                                    size = Size(
                                                        size.width,
                                                        1.5.dp.toPx(),
                                                    ),
                                                )
                                                // Soft shadow cast below the plank.
                                                drawRect(
                                                    brush = Brush.verticalGradient(
                                                        listOf(
                                                            Color.Black.copy(alpha = 0.22f),
                                                            Color.Transparent,
                                                        ),
                                                        startY = size.height,
                                                        endY = size.height + 3.dp.toPx(),
                                                    ),
                                                    topLeft = Offset(0f, size.height),
                                                    size = Size(size.width, 3.dp.toPx()),
                                                )
                                            },
                                    )
                                    Spacer(Modifier.height(14.dp))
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
    val spineWidthPx = with(LocalDensity.current) { 6.dp.toPx() }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                translationX = if (isDragging) dragOffset.x else 0f
                translationY = if (isDragging) dragOffset.y else 0f
                val scale = if (isDragging) 1.06f else 0.98f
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
                    .shadow(2.dp, MaterialTheme.shapes.small)
                    .clip(RoundedCornerShape(2.dp))
                    .background(MaterialTheme.colorScheme.secondaryContainer)
                    .then(
                        if (isSelected) {
                            Modifier.border(
                                2.dp,
                                MaterialTheme.colorScheme.primary,
                                RoundedCornerShape(2.dp),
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
                    // Spine hint: a soft dark strip down the left edge so the
                    // cover reads as a bound volume sitting in the shelf.
                    Box(
                        Modifier
                            .matchParentSize()
                            .background(
                                Brush.horizontalGradient(
                                    listOf(
                                        Color.Black.copy(alpha = 0.22f),
                                        Color.Transparent,
                                    ),
                                    startX = 0f,
                                    endX = spineWidthPx,
                                ),
                            ),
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
                    .padding(top = 4.dp)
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
