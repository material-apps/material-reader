@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.materialapps.reader.ui

import android.graphics.BitmapFactory
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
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
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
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
import com.materialapps.reader.full
import com.materialapps.reader.audio.AudioPlayerState
import com.materialapps.reader.audio.AudiobookPlayer
import com.materialapps.reader.data.AudioBook
import com.materialapps.reader.data.AudioBookImporter
import com.materialapps.reader.data.AudioBookmark
import com.materialapps.reader.data.AudioFileRow
import com.materialapps.reader.data.LibraryStore
import java.io.File
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun AudiobookScreen(onBack: () -> Unit, initialAudioBookId: String? = null) {
    val context = LocalContext.current
    val appContext = context.applicationContext
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val importDoneMsg = stringResource(R.string.audio_import_done)
    val importFailedMsg = stringResource(R.string.audio_import_failed)
    val deletedMsg = stringResource(R.string.audio_deleted)
    val sleepFinishedMsg = stringResource(R.string.audio_sleep_finished)

    // ---- list state ----
    var openBookId: String? by remember(initialAudioBookId) { mutableStateOf(initialAudioBookId) }
    var searchQuery: String by remember { mutableStateOf("") }
    var books: List<AudioBook> by remember { mutableStateOf(emptyList()) }
    var isLoading: Boolean by remember { mutableStateOf(true) }
    var isImporting: Boolean by remember { mutableStateOf(false) }
    var refreshKey: Int by remember { mutableStateOf(0) }
    var pendingDeleteBook: AudioBook? by remember { mutableStateOf(null) }

    // ---- player state (hoisted; player mode is driven by openBookId) ----
    val playerRef = remember { mutableStateOf<AudiobookPlayer?>(null) }
    var book: AudioBook? by remember { mutableStateOf(null) }
    var files: List<AudioFileRow> by remember { mutableStateOf(emptyList()) }
    var bookmarks: List<AudioBookmark> by remember { mutableStateOf(emptyList()) }
    var playerState: AudioPlayerState by remember { mutableStateOf(AudioPlayerState.IDLE) }
    var positionMs: Int by remember { mutableStateOf(0) }
    var durationMs: Int by remember { mutableStateOf(0) }
    var currentIndex: Int by remember { mutableStateOf(0) }
    var speed: Float by remember { mutableStateOf(1f) }
    var sleepDeadlineElapsed: Long? by remember { mutableStateOf(null) }
    var sleepEndOfChapter: Boolean by remember { mutableStateOf(false) }
    var sleepMinutes: Long? by remember { mutableStateOf(null) }
    var showSleepSheet: Boolean by remember { mutableStateOf(false) }
    var showChapters: Boolean by remember { mutableStateOf(false) }
    var showBookmarkDialog: Boolean by remember { mutableStateOf(false) }
    var bookmarkTitle: String by remember { mutableStateOf("") }
    var bookmarkNote: String by remember { mutableStateOf("") }
    var pendingSeekMs: Long? by remember { mutableStateOf(null) }
    var lastSavedPos: Int by remember { mutableStateOf(0) }

    // Mirrors so the (long-lived) player callback always reads current values.
    val latestBook by rememberUpdatedState(book)
    val latestFiles by rememberUpdatedState(files)
    val latestIndex by rememberUpdatedState(currentIndex)
    val latestSpeed by rememberUpdatedState(speed)
    val latestSleepDeadline by rememberUpdatedState(sleepDeadlineElapsed)
    val latestSleepEndOfChapter by rememberUpdatedState(sleepEndOfChapter)
    val latestPendingSeek by rememberUpdatedState(pendingSeekMs)

    val playerCover = rememberAudioCover(
        book?.coverFileName?.let {
            File(appContext.filesDir, "audiobooks/${book?.id}/$it")
        },
        512,
    )

    fun persistPosition(posMs: Long, speedOverride: Float? = null) {
        val b = latestBook ?: return
        val f = latestFiles.getOrNull(latestIndex) ?: return
        val spd = speedOverride ?: latestSpeed
        scope.launch(Dispatchers.IO) {
            runCatching {
                LibraryStore(appContext).use { store ->
                    store.updateAudioPosition(b.id, f.id, posMs, spd)
                }
            }
        }
    }

    fun loadFileAt(
        idx: Int,
        autoplay: Boolean,
        seekMs: Long,
        bookSnapshot: AudioBook? = null,
        filesSnapshot: List<AudioFileRow>? = null,
        speedSnapshot: Float? = null,
    ) {
        val b = bookSnapshot ?: latestBook ?: return
        val fs = filesSnapshot ?: latestFiles
        val f = fs.getOrNull(idx) ?: return
        currentIndex = idx
        pendingSeekMs = seekMs.takeIf { it > 0 }
        positionMs = seekMs.toInt().coerceAtLeast(0)
        durationMs = if (f.durationMs > 0) f.durationMs.toInt() else 0
        lastSavedPos = positionMs
        val path = AudioBookImporter.audioBookFile(appContext, b, f).absolutePath
        playerRef.value?.loadFile(path, autoplay = autoplay)
        playerRef.value?.setSpeed(speedSnapshot ?: latestSpeed)
    }

    fun handleCompletion(completedPos: Int, completedDur: Int) {
        val b = latestBook ?: return
        val idx = latestIndex
        val fs = latestFiles
        if (latestSleepEndOfChapter) {
            sleepEndOfChapter = false
            sleepDeadlineElapsed = null
            sleepMinutes = null
            // Stay at the end of this chapter; do not mark the book finished.
            persistPosition(completedPos.toLong())
            return
        }
        if (idx < fs.lastIndex) {
            loadFileAt(idx + 1, autoplay = true, seekMs = 0L)
        } else {
            val f = fs.getOrNull(idx) ?: return
            val total =
                if (b.durationMs > 0) {
                    b.durationMs
                } else {
                    completedPos.toLong().coerceAtLeast(completedDur.toLong())
                }
            val spd = latestSpeed
            scope.launch(Dispatchers.IO) {
                runCatching {
                    LibraryStore(appContext).use { store ->
                        store.markAudioFinished(b.id, true)
                        store.updateAudioPosition(b.id, f.id, total, spd)
                    }
                }
            }
            book = b.copy(finished = true, positionMs = total, currentFileId = f.id)
        }
    }

    val onPlayerCallback: (AudioPlayerState, Int, Int) -> Unit = { st, pos, dur ->
        val p = playerRef.value
        playerState = st
        positionMs = pos
        if (dur > 0) durationMs = dur

        // Sleep timer: fade over the last 30 s, then pause at the deadline.
        if (st == AudioPlayerState.PLAYING && p != null) {
            latestSleepDeadline?.let { deadline ->
                val remaining = deadline - SystemClock.elapsedRealtime()
                if (remaining <= 0L) {
                    sleepDeadlineElapsed = null
                    sleepMinutes = null
                    p.pause()
                    p.setVolume(1f)
                    scope.launch {
                        runCatching { snackbarHostState.showSnackbar(sleepFinishedMsg) }
                    }
                } else if (remaining <= 30_000L) {
                    p.setVolume((remaining / 30_000f).coerceIn(0f, 1f))
                }
            }
        }

        // COMPLETED is persisted by handleCompletion below (sleep-end branch
        // saves the position; final chapter marks finished + saves total), so
        // the generic throttle only handles PAUSED / periodic saves here.
        if (
            st == AudioPlayerState.PAUSED ||
            pos - lastSavedPos >= 5000
        ) {
            lastSavedPos = pos
            persistPosition(pos.toLong())
        }

        if (
            (st == AudioPlayerState.READY || st == AudioPlayerState.PLAYING) &&
            latestPendingSeek != null && p != null
        ) {
            val seek = latestPendingSeek!!
            // Clear first: seekTo re-enters this callback synchronously.
            pendingSeekMs = null
            positionMs = seek.toInt()
            p.seekTo(seek.toInt())
        }

        if (st == AudioPlayerState.COMPLETED) {
            handleCompletion(pos, dur)
        }
    }

    fun reloadBookmarks() {
        val b = latestBook ?: return
        scope.launch {
            val updated = withContext(Dispatchers.IO) {
                runCatching {
                    LibraryStore(appContext).use { it.audioBookmarksForBook(b.id) }
                }.getOrDefault(emptyList())
            }
            bookmarks = updated
        }
    }

    fun backToList() {
        persistPosition(positionMs.toLong())
        playerRef.value?.release()
        playerRef.value = null
        openBookId = null
        refreshKey++
    }

    // Releases the player when leaving player mode / leaving the screen.
    DisposableEffect(openBookId) {
        onDispose {
            val p = playerRef.value
            if (p != null) {
                val b = latestBook
                val f = latestFiles.getOrNull(latestIndex)
                if (b != null && f != null) {
                    val pos = positionMs.toLong()
                    val spd = latestSpeed
                    CoroutineScope(Dispatchers.IO).launch {
                        runCatching {
                            LibraryStore(appContext).use { store ->
                                store.updateAudioPosition(b.id, f.id, pos, spd)
                            }
                        }
                    }
                }
                p.release()
                playerRef.value = null
            }
        }
    }

    // Loads the opened book, then creates the player if needed and loads the
    // current file paused at the saved position.
    LaunchedEffect(openBookId) {
        val id = openBookId ?: return@LaunchedEffect
        val loaded = withContext(Dispatchers.IO) {
            LibraryStore(appContext).use { store ->
                Triple(
                    store.audioBookById(id),
                    store.audioFilesForBook(id),
                    store.audioBookmarksForBook(id),
                )
            }
        }
        val loadedBook = loaded.first
        val loadedFiles = loaded.second
        val loadedBookmarks = loaded.third
        val b = loadedBook
        if (b == null || loadedFiles.isEmpty()) {
            openBookId = null
            return@LaunchedEffect
        }
        book = b
        files = loadedFiles
        bookmarks = loadedBookmarks
        speed = b.speed
        val startIndex =
            loadedFiles.indexOfFirst { it.id == b.currentFileId }.coerceAtLeast(0)
        currentIndex = startIndex
        positionMs = b.positionMs.toInt().coerceAtLeast(0)
        durationMs =
            loadedFiles.getOrNull(startIndex)?.durationMs?.toInt()?.coerceAtLeast(0) ?: 0
        lastSavedPos = positionMs
        sleepDeadlineElapsed = null
        sleepEndOfChapter = false
        sleepMinutes = null
        showSleepSheet = false
        showChapters = false
        showBookmarkDialog = false
        pendingSeekMs = null
        if (playerRef.value == null) {
            playerRef.value = AudiobookPlayer(appContext, onPlayerCallback)
        }
        playerRef.value?.setSpeed(b.speed)
        loadFileAt(
            idx = startIndex,
            autoplay = false,
            seekMs = b.positionMs,
            bookSnapshot = b,
            filesSnapshot = loadedFiles,
            speedSnapshot = b.speed,
        )
    }

    LaunchedEffect(refreshKey, searchQuery) {
        isLoading = true
        val result = withContext(Dispatchers.IO) {
            runCatching {
                LibraryStore(appContext).use { it.listAudioBooks(searchQuery.trim()) }
            }.getOrDefault(emptyList())
        }
        books = result
        isLoading = false
    }

    val filesLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris ->
        if (!uris.isNullOrEmpty()) {
            isImporting = true
            scope.launch {
                val ok = withContext(Dispatchers.IO) {
                    runCatching { AudioBookImporter.importFiles(appContext, uris) }.isSuccess
                }
                isImporting = false
                refreshKey++
                snackbarHostState.showSnackbar(if (ok) importDoneMsg else importFailedMsg)
            }
        }
    }

    val folderLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        if (uri != null) {
            isImporting = true
            scope.launch {
                val ok = withContext(Dispatchers.IO) {
                    runCatching { AudioBookImporter.importFolder(appContext, uri) }.isSuccess
                }
                isImporting = false
                refreshKey++
                snackbarHostState.showSnackbar(if (ok) importDoneMsg else importFailedMsg)
            }
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            if (openBookId == null) {
                TopAppBar(title = { Text(stringResource(R.string.audio_title)) })
            } else {
                TopAppBar(
                    title = {
                        Text(
                            text = book?.title ?: stringResource(R.string.audio_title),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    navigationIcon = {
                        IconButton(onClick = { backToList() }) {
                            Icon(
                                painter = painterResource(R.drawable.ic_arrow_back),
                                contentDescription = stringResource(R.string.audio_back),
                            )
                        }
                    },
                )
            }
        },
    ) { padding ->
        if (openBookId == null) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
            ) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    shape = MaterialTheme.shapes.full,
                    singleLine = true,
                    placeholder = { Text(stringResource(R.string.audio_search_hint)) },
                    leadingIcon = {
                        Icon(
                            painter = painterResource(R.drawable.ic_search),
                            contentDescription = null,
                        )
                    },
                )

                Row(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Button(
                        onClick = {
                            filesLauncher.launch(
                                arrayOf("audio/*", "application/ogg"),
                            )
                        },
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_add),
                            contentDescription = null,
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.audio_import_files))
                    }
                    OutlinedButton(onClick = { folderLauncher.launch(null) }) {
                        Text(stringResource(R.string.audio_import_folder))
                    }
                }

                if (isImporting) {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                    Text(
                        text = stringResource(R.string.audio_importing),
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                }

                when {
                    isLoading -> {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center,
                        ) {
                            CircularProgressIndicator()
                        }
                    }
                    books.isEmpty() -> {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(24.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_headphones),
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(64.dp),
                                )
                                Text(
                                    text = stringResource(R.string.audio_no_audiobooks_title),
                                    style = MaterialTheme.typography.titleLarge,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    textAlign = TextAlign.Center,
                                )
                                Text(
                                    text = stringResource(R.string.audio_no_audiobooks_hint),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }
                    }
                    else -> {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            items(books, key = { it.id }) { audioBook ->
                                AudioBookCard(
                                    book = audioBook,
                                    onClick = { openBookId = audioBook.id },
                                    onDeleteRequest = { pendingDeleteBook = audioBook },
                                )
                            }
                        }
                    }
                }
            }
        } else {
            val currentBook = book
            val currentFile = files.getOrNull(currentIndex)
            val isPlaying = playerState == AudioPlayerState.PLAYING
            if (currentBook == null || currentFile == null) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator()
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding)
                        .verticalScroll(rememberScrollState())
                        .padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(220.dp)
                            .clip(MaterialTheme.shapes.medium)
                            .background(MaterialTheme.colorScheme.secondaryContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (playerCover != null) {
                            Image(
                                bitmap = playerCover,
                                contentDescription = currentBook.title,
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Crop,
                            )
                        } else {
                            Icon(
                                painter = painterResource(R.drawable.ic_headphones),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.size(64.dp),
                            )
                        }
                    }

                    Text(
                        text = currentBook.title,
                        style = MaterialTheme.typography.titleLarge,
                        textAlign = TextAlign.Center,
                    )
                    currentBook.author?.takeIf { it.isNotBlank() }?.let { author ->
                        Text(
                            text = author,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                    Text(
                        text = currentFile.name,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )

                    if (playerState == AudioPlayerState.ERROR) {
                        Text(
                            text = stringResource(R.string.audio_load_failed),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error,
                            textAlign = TextAlign.Center,
                        )
                    }
                    if (playerState == AudioPlayerState.PREPARING) {
                        CircularProgressIndicator()
                    }

                    Slider(
                        value = positionMs.toFloat().coerceIn(
                            0f,
                            durationMs.toFloat().coerceAtLeast(1f),
                        ),
                        onValueChange = { value ->
                            val ms = value.toInt()
                            positionMs = ms
                            playerRef.value?.seekTo(ms)
                        },
                        valueRange = 0f..durationMs.toFloat().coerceAtLeast(1f),
                        enabled = durationMs > 0,
                        modifier = Modifier.fillMaxWidth(),
                    )

                    Row(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = formatTime(positionMs),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Spacer(Modifier.weight(1f))
                        Text(
                            text = formatTime(durationMs),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(
                            onClick = {
                                if (currentIndex > 0) {
                                    loadFileAt(
                                        currentIndex - 1,
                                        autoplay = isPlaying,
                                        seekMs = 0L,
                                    )
                                }
                            },
                            enabled = currentIndex > 0,
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_skip_previous),
                                contentDescription = null,
                            )
                        }
                        TextButton(
                            onClick = {
                                val target = (positionMs - 30_000).coerceAtLeast(0)
                                positionMs = target
                                playerRef.value?.seekTo(target)
                            },
                        ) {
                            Text("-30s")
                        }
                        Button(
                            onClick = {
                                if (isPlaying) {
                                    playerRef.value?.pause()
                                } else {
                                    playerRef.value?.play()
                                }
                            },
                            enabled = durationMs > 0 &&
                                playerState != AudioPlayerState.PREPARING,
                        ) {
                            Icon(
                                painter = painterResource(
                                    if (isPlaying) {
                                        R.drawable.ic_pause
                                    } else {
                                        R.drawable.ic_play
                                    },
                                ),
                                contentDescription = null,
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                stringResource(
                                    if (isPlaying) {
                                        R.string.audio_pause
                                    } else {
                                        R.string.audio_play
                                    },
                                ),
                            )
                        }
                        TextButton(
                            onClick = {
                                val target = (positionMs + 30_000)
                                    .coerceAtMost(durationMs.coerceAtLeast(0))
                                    .coerceAtLeast(0)
                                positionMs = target
                                playerRef.value?.seekTo(target)
                            },
                        ) {
                            Text("+30s")
                        }
                        IconButton(
                            onClick = {
                                if (currentIndex < files.lastIndex) {
                                    loadFileAt(
                                        currentIndex + 1,
                                        autoplay = isPlaying,
                                        seekMs = 0L,
                                    )
                                }
                            },
                            enabled = currentIndex < files.lastIndex,
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_skip_next),
                                contentDescription = null,
                            )
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        listOf(0.75f, 1f, 1.25f, 1.5f, 2f).forEach { option ->
                            FilterChip(
                                selected = speed == option,
                                onClick = {
                                    speed = option
                                    playerRef.value?.setSpeed(option)
                                    persistPosition(
                                        positionMs.toLong(),
                                        speedOverride = option,
                                    )
                                },
                                label = {
                                    Text(
                                        stringResource(
                                            R.string.audio_speed_format,
                                            option.toString(),
                                        ),
                                    )
                                },
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedButton(onClick = { showSleepSheet = true }) {
                            Text(stringResource(R.string.audio_sleep))
                        }
                        sleepDeadlineElapsed?.let { deadline ->
                            val remaining =
                                (deadline - SystemClock.elapsedRealtime()).coerceAtLeast(0L)
                            Text(
                                text = formatTimeMs(remaining),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (sleepEndOfChapter) {
                            Text(
                                text = stringResource(R.string.audio_sleep_end_chapter),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedButton(onClick = { showBookmarkDialog = true }) {
                            Icon(
                                painter = painterResource(R.drawable.ic_bookmark),
                                contentDescription = null,
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.audio_bookmark_add))
                        }
                        TextButton(onClick = { showChapters = true }) {
                            Text(stringResource(R.string.audio_chapters))
                        }
                    }

                    if (bookmarks.isNotEmpty()) {
                        Text(
                            text = stringResource(R.string.audio_bookmarks),
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 240.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            items(bookmarks, key = { it.id }) { bookmark ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(MaterialTheme.shapes.medium)
                                        .clickable {
                                            val targetIndex = files.indexOfFirst {
                                                it.id == bookmark.fileId
                                            }
                                            if (targetIndex >= 0) {
                                                if (targetIndex == currentIndex) {
                                                    val target =
                                                        bookmark.positionMs.toInt()
                                                    positionMs = target
                                                    playerRef.value?.seekTo(target)
                                                } else {
                                                    loadFileAt(
                                                        targetIndex,
                                                        autoplay = isPlaying,
                                                        seekMs = bookmark.positionMs,
                                                    )
                                                }
                                            }
                                        }
                                        .padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = bookmark.title?.takeIf {
                                                it.isNotBlank()
                                            } ?: formatTimeMs(bookmark.positionMs),
                                            style = MaterialTheme.typography.bodyLarge,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        bookmark.note?.takeIf { it.isNotBlank() }?.let {
                                            Text(
                                                text = it,
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                        val bookmarkFile = files.firstOrNull {
                                            it.id == bookmark.fileId
                                        }
                                        Text(
                                            text = bookmarkFile?.name ?: "",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    IconButton(
                                        onClick = {
                                            scope.launch {
                                                withContext(Dispatchers.IO) {
                                                    runCatching {
                                                        LibraryStore(appContext).use {
                                                            it.deleteAudioBookmark(
                                                                bookmark.id,
                                                            )
                                                        }
                                                    }
                                                }
                                                reloadBookmarks()
                                            }
                                        },
                                    ) {
                                        Icon(
                                            painter = painterResource(R.drawable.ic_delete),
                                            contentDescription = stringResource(
                                                R.string.delete_book,
                                            ),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (showSleepSheet) {
                    ModalBottomSheet(
                        onDismissRequest = { showSleepSheet = false },
                        sheetState = rememberModalBottomSheetState(
                            skipPartiallyExpanded = true,
                        ),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.audio_sleep),
                                style = MaterialTheme.typography.titleLarge,
                            )
                            SleepOptionRow(
                                label = "Off",
                                selected = sleepDeadlineElapsed == null &&
                                    !sleepEndOfChapter,
                                onClick = {
                                    sleepDeadlineElapsed = null
                                    sleepEndOfChapter = false
                                    sleepMinutes = null
                                    showSleepSheet = false
                                },
                            )
                            listOf(5L, 10L, 15L, 30L, 45L, 60L).forEach { minutes ->
                                SleepOptionRow(
                                    label = "$minutes min",
                                    selected = sleepMinutes == minutes &&
                                        sleepDeadlineElapsed != null,
                                    onClick = {
                                        sleepDeadlineElapsed =
                                            SystemClock.elapsedRealtime() + minutes * 60_000L
                                        sleepEndOfChapter = false
                                        sleepMinutes = minutes
                                        showSleepSheet = false
                                    },
                                )
                            }
                            SleepOptionRow(
                                label = stringResource(R.string.audio_sleep_end_chapter),
                                selected = sleepEndOfChapter,
                                onClick = {
                                    sleepDeadlineElapsed = null
                                    sleepEndOfChapter = true
                                    sleepMinutes = null
                                    showSleepSheet = false
                                },
                            )
                            Spacer(Modifier.height(8.dp))
                        }
                    }
                }

                if (showChapters) {
                    ModalBottomSheet(
                        onDismissRequest = { showChapters = false },
                        sheetState = rememberModalBottomSheetState(
                            skipPartiallyExpanded = true,
                        ),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.audio_chapters),
                                style = MaterialTheme.typography.titleLarge,
                            )
                            LazyColumn(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 480.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                itemsIndexed(files, key = { _, file -> file.id }) {
                                    index, file ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(MaterialTheme.shapes.medium)
                                            .background(
                                                if (index == currentIndex) {
                                                    MaterialTheme.colorScheme.secondaryContainer
                                                } else {
                                                    MaterialTheme.colorScheme.surface
                                                },
                                            )
                                            .clickable {
                                                loadFileAt(
                                                    index,
                                                    autoplay = isPlaying,
                                                    seekMs = 0L,
                                                )
                                                showChapters = false
                                            }
                                            .padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = file.name,
                                            style = MaterialTheme.typography.bodyLarge,
                                            modifier = Modifier.weight(1f),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = formatTimeMs(file.durationMs),
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (showBookmarkDialog) {
                    AlertDialog(
                        onDismissRequest = { showBookmarkDialog = false },
                        title = { Text(stringResource(R.string.audio_bookmark_add)) },
                        text = {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                OutlinedTextField(
                                    value = bookmarkTitle,
                                    onValueChange = { bookmarkTitle = it },
                                    modifier = Modifier.fillMaxWidth(),
                                    singleLine = true,
                                    placeholder = {
                                        Text(
                                            stringResource(
                                                R.string.audio_bookmark_title_hint,
                                            ),
                                        )
                                    },
                                )
                                OutlinedTextField(
                                    value = bookmarkNote,
                                    onValueChange = { bookmarkNote = it },
                                    modifier = Modifier.fillMaxWidth(),
                                    placeholder = {
                                        Text(
                                            stringResource(
                                                R.string.audio_bookmark_note_hint,
                                            ),
                                        )
                                    },
                                )
                            }
                        },
                        confirmButton = {
                            TextButton(
                                onClick = {
                                    val b = book
                                    val f = files.getOrNull(currentIndex)
                                    if (b != null && f != null) {
                                        val newBookmark = AudioBookmark(
                                            id = UUID.randomUUID().toString(),
                                            audioBookId = b.id,
                                            fileId = f.id,
                                            positionMs = positionMs.toLong(),
                                            title = bookmarkTitle.trim().takeIf {
                                                it.isNotEmpty()
                                            },
                                            note = bookmarkNote.trim().takeIf {
                                                it.isNotEmpty()
                                            },
                                            kind = "bookmark",
                                            createdAt = System.currentTimeMillis(),
                                        )
                                        scope.launch {
                                            withContext(Dispatchers.IO) {
                                                runCatching {
                                                    LibraryStore(appContext).use {
                                                        it.addAudioBookmark(newBookmark)
                                                    }
                                                }
                                            }
                                            reloadBookmarks()
                                        }
                                    }
                                    bookmarkTitle = ""
                                    bookmarkNote = ""
                                    showBookmarkDialog = false
                                },
                            ) {
                                Text(stringResource(R.string.audio_bookmark_add))
                            }
                        },
                        dismissButton = {
                            TextButton(
                                onClick = { showBookmarkDialog = false },
                            ) {
                                Text(stringResource(R.string.cancel))
                            }
                        },
                    )
                }
            }
        }
    }

    pendingDeleteBook?.let { toDelete ->
        AlertDialog(
            onDismissRequest = { pendingDeleteBook = null },
            title = { Text(stringResource(R.string.audio_delete_title)) },
            text = { Text(stringResource(R.string.audio_delete_message)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingDeleteBook = null
                        scope.launch {
                            withContext(Dispatchers.IO) {
                                runCatching {
                                    LibraryStore(appContext).use { store ->
                                        store.deleteAudioBook(toDelete.id)
                                    }
                                    AudioBookImporter.deleteAudioBookFiles(
                                        appContext,
                                        toDelete,
                                    )
                                }
                            }
                            refreshKey++
                            snackbarHostState.showSnackbar(deletedMsg)
                        }
                    },
                ) {
                    Text(stringResource(R.string.delete_book))
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteBook = null }) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }
}

@Composable
private fun AudioBookCard(
    book: AudioBook,
    onClick: () -> Unit,
    onDeleteRequest: () -> Unit,
) {
    val context = LocalContext.current
    var menuExpanded: Boolean by remember(book.id) { mutableStateOf(false) }
    val coverFile = book.coverFileName?.let {
        File(context.applicationContext.filesDir, "audiobooks/${book.id}/$it")
    }
    val cover = rememberAudioCover(coverFile, 256)

    Card(
        onClick = onClick,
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
                        painter = painterResource(R.drawable.ic_headphones),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.size(28.dp),
                    )
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 12.dp),
            ) {
                Text(
                    text = book.title,
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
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
                Text(
                    text = formatTimeMs(book.durationMs),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (book.positionMs > 0 && book.durationMs > 0) {
                    val fraction = (book.positionMs.toFloat() / book.durationMs.toFloat())
                        .coerceIn(0f, 1f)
                    LinearProgressIndicator(
                        progress = { fraction },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp),
                    )
                    Spacer(Modifier.height(4.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = stringResource(
                                R.string.library_progress_percent,
                                (fraction * 100).toInt(),
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (book.finished) {
                            Spacer(Modifier.width(8.dp))
                            Icon(
                                painter = painterResource(R.drawable.ic_check),
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = stringResource(R.string.audio_finished),
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }
                    }
                }
            }

            Box {
                IconButton(onClick = { menuExpanded = true }) {
                    Icon(
                        painter = painterResource(R.drawable.ic_more_vert),
                        contentDescription = stringResource(R.string.audio_book_actions),
                    )
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                ) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.delete_book)) },
                        onClick = {
                            menuExpanded = false
                            onDeleteRequest()
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun SleepOptionRow(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .background(
                if (selected) {
                    MaterialTheme.colorScheme.secondaryContainer
                } else {
                    MaterialTheme.colorScheme.surface
                },
            )
            .clickable(onClick = onClick)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
        )
    }
}

/** Decodes [file] down-sampled so neither dimension exceeds [maxDim]; null on any failure. */
private fun decodeSampledAudioCover(file: File, maxDim: Int): ImageBitmap? {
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
private fun rememberAudioCover(file: File?, maxDim: Int = 256): ImageBitmap? {
    var bmp by remember(file?.absolutePath, maxDim) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(file?.absolutePath, maxDim) {
        bmp = if (file == null) {
            null
        } else {
            withContext(Dispatchers.IO) { decodeSampledAudioCover(file, maxDim) }
        }
    }
    return bmp
}

private fun formatTime(ms: Int): String {
    val totalSeconds = ms.coerceAtLeast(0) / 1000
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return if (hours > 0) {
        String.format(Locale.ROOT, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.ROOT, "%d:%02d", minutes, seconds)
    }
}

private fun formatTimeMs(ms: Long): String {
    return formatTime(ms.coerceIn(0L, Int.MAX_VALUE.toLong()).toInt())
}
