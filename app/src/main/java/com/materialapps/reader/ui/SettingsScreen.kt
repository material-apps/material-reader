@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.materialapps.reader.ui

import android.app.Activity
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.materialapps.reader.R
import com.materialapps.reader.data.BookBackup
import com.materialapps.reader.data.BookSort
import com.materialapps.reader.data.LibraryStore
import com.materialapps.reader.data.ReaderSettings
import com.materialapps.reader.data.ReaderSettingsStore
import com.materialapps.reader.data.ReaderThemeMode
import java.util.Calendar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun SettingsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val appContext = context.applicationContext
    val scope = rememberCoroutineScope()
    val scrollState = rememberScrollState()

    var settings by remember { mutableStateOf<ReaderSettings?>(null) }
    var statsTotalSeconds by remember { mutableLongStateOf(0L) }
    var statsTodaySeconds by remember { mutableLongStateOf(0L) }
    var finishedBooks by remember { mutableIntStateOf(0) }
    var showLicenses by remember { mutableStateOf(false) }
    var pendingRestoreUri by remember { mutableStateOf<Uri?>(null) }
    val snackbarHostState = remember { SnackbarHostState() }

    val versionName = remember {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: ""
    }

    LaunchedEffect(Unit) {
        val loaded = withContext(Dispatchers.IO) {
            val loadedSettings = ReaderSettingsStore(appContext).load()
            val stats = runCatching {
                LibraryStore(appContext).use { store ->
                    val total = store.totalActiveSeconds()
                    val dayStart = Calendar.getInstance().apply {
                        set(Calendar.HOUR_OF_DAY, 0)
                        set(Calendar.MINUTE, 0)
                        set(Calendar.SECOND, 0)
                        set(Calendar.MILLISECOND, 0)
                    }.timeInMillis
                    val today = store.readingSessions()
                        .filter { it.startedAt >= dayStart }
                        .sumOf { it.activeSeconds }
                    val finished = store.listBooks("", BookSort.RECENT, null)
                        .count { it.progressPercent >= 0.99f }
                    Triple(total, today, finished)
                }
            }.getOrDefault(Triple(0L, 0L, 0))
            Pair(loadedSettings, stats)
        }
        settings = loaded.first
        statsTotalSeconds = loaded.second.first
        statsTodaySeconds = loaded.second.second
        finishedBooks = loaded.second.third
    }

    fun persist(newSettings: ReaderSettings) {
        settings = newSettings
        scope.launch(Dispatchers.IO) {
            ReaderSettingsStore(appContext).save(newSettings)
        }
    }

    fun showMsg(@StringRes id: Int) {
        scope.launch { snackbarHostState.showSnackbar(appContext.getString(id)) }
    }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val uri = result.data?.data
        if (result.resultCode == Activity.RESULT_OK && uri != null) {
            scope.launch {
                val ok = withContext(Dispatchers.IO) {
                    runCatching {
                        val os = appContext.contentResolver.openOutputStream(uri)
                            ?: return@runCatching false
                        os.use { BookBackup.exportBackup(appContext, it) }
                        true
                    }.getOrDefault(false)
                }
                showMsg(if (ok) R.string.settings_backup_exported else R.string.settings_backup_failed)
            }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) pendingRestoreUri = uri
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_title)) },
            )
        }
    ) { innerPadding ->
        val current = settings
        if (current == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator()
            }
        } else {
            val fontScale = current.fontScale.coerceIn(0.7f, 2.0f)
            val lineHeight = current.lineHeight.coerceIn(1.2f, 2.2f)
            val ttsRate = if (current.ttsRate.isFinite()) {
                current.ttsRate.coerceIn(0.5f, 2.0f)
            } else {
                1.0f
            }
            val ttsPitch = if (current.ttsPitch.isFinite()) {
                current.ttsPitch.coerceIn(0.5f, 1.5f)
            } else {
                1.0f
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .verticalScroll(scrollState)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                    ),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.settings_reader_section),
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(stringResource(R.string.settings_theme_label))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            ReaderThemeMode.entries.forEach { mode ->
                                FilterChip(
                                    selected = current.themeMode == mode,
                                    onClick = { persist(current.copy(themeMode = mode)) },
                                    label = {
                                        Text(
                                            stringResource(
                                                when (mode) {
                                                    ReaderThemeMode.SYSTEM -> R.string.settings_theme_system
                                                    ReaderThemeMode.LIGHT -> R.string.settings_theme_light
                                                    ReaderThemeMode.DARK -> R.string.settings_theme_dark
                                                    ReaderThemeMode.SEPIA -> R.string.settings_theme_sepia
                                                    ReaderThemeMode.BLACK -> R.string.settings_theme_black
                                                }
                                            )
                                        )
                                    }
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(stringResource(R.string.settings_font_scale_label))
                            Text("%.1f".format(fontScale))
                        }
                        Slider(
                            value = fontScale,
                            onValueChange = { persist(current.copy(fontScale = it)) },
                            valueRange = 0.7f..2.0f,
                            steps = 12
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(stringResource(R.string.settings_line_height_label))
                            Text("%.1f".format(lineHeight))
                        }
                        Slider(
                            value = lineHeight,
                            onValueChange = { persist(current.copy(lineHeight = it)) },
                            valueRange = 1.2f..2.2f
                        )
                    }
                }

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                    ),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.settings_tts_section),
                            style = MaterialTheme.typography.titleMedium
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(stringResource(R.string.settings_tts_rate_label))
                            Text("%.1f".format(ttsRate))
                        }
                        Slider(
                            value = ttsRate,
                            onValueChange = { persist(current.copy(ttsRate = it)) },
                            valueRange = 0.5f..2.0f
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(stringResource(R.string.settings_tts_pitch_label))
                            Text("%.1f".format(ttsPitch))
                        }
                        Slider(
                            value = ttsPitch,
                            onValueChange = { persist(current.copy(ttsPitch = it)) },
                            valueRange = 0.5f..1.5f
                        )
                    }
                }

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                    ),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.settings_stats_title),
                            style = MaterialTheme.typography.titleMedium
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(stringResource(R.string.settings_stats_total))
                            Text(formatDuration(statsTotalSeconds))
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(stringResource(R.string.settings_stats_today))
                            Text(formatDuration(statsTodaySeconds))
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(stringResource(R.string.settings_stats_finished))
                            Text(finishedBooks.toString())
                        }
                    }
                }

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                    ),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.settings_backup_section),
                            style = MaterialTheme.typography.titleMedium
                        )
                        Button(
                            onClick = {
                                val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                                    type = "application/zip"
                                    addCategory(Intent.CATEGORY_OPENABLE)
                                    putExtra(Intent.EXTRA_TITLE, "material-reader-backup.zip")
                                }
                                exportLauncher.launch(intent)
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(stringResource(R.string.settings_export_backup))
                        }
                        OutlinedButton(
                            onClick = { importLauncher.launch(arrayOf("*/*")) },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(stringResource(R.string.settings_import_backup))
                        }
                    }
                }

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                    ),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.settings_about_section),
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(stringResource(R.string.settings_version_format, versionName))
                        TextButton(onClick = { showLicenses = true }) {
                            Text(stringResource(R.string.settings_licenses))
                        }
                        Text(stringResource(R.string.settings_about_text))
                    }
                }
            }
        }
    }

    if (showLicenses) {
        AlertDialog(
            onDismissRequest = { showLicenses = false },
            title = { Text(stringResource(R.string.settings_licenses_title)) },
            text = { Text(stringResource(R.string.settings_licenses_body)) },
            confirmButton = {
                TextButton(onClick = { showLicenses = false }) {
                    Text(stringResource(R.string.settings_done))
                }
            }
        )
    }

    pendingRestoreUri?.let { uri ->
        AlertDialog(
            onDismissRequest = { pendingRestoreUri = null },
            title = { Text(stringResource(R.string.settings_restore_confirm_title)) },
            text = { Text(stringResource(R.string.settings_restore_confirm_message)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        scope.launch {
                            val ok = withContext(Dispatchers.IO) {
                                runCatching {
                                    val ins = appContext.contentResolver.openInputStream(uri)
                                        ?: return@runCatching false
                                    ins.use { BookBackup.importBackup(appContext, it) }
                                    true
                                }.getOrDefault(false)
                            }
                            pendingRestoreUri = null
                            if (ok) {
                                settings = withContext(Dispatchers.IO) {
                                    ReaderSettingsStore(appContext).load()
                                }
                                showMsg(R.string.settings_restored)
                            } else {
                                showMsg(R.string.settings_backup_failed)
                            }
                        }
                    }
                ) {
                    Text(stringResource(R.string.settings_restore))
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingRestoreUri = null }) {
                    Text(stringResource(R.string.settings_cancel))
                }
            }
        )
    }
}

@Composable
private fun formatDuration(totalSeconds: Long): String {
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    return stringResource(R.string.settings_stats_duration_format, hours, minutes)
}
