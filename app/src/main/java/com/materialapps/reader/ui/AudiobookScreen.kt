@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.materialapps.reader.ui

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.materialapps.reader.R
import com.materialapps.reader.audio.AudioPlayerState
import com.materialapps.reader.audio.AudiobookPlayer
import java.util.Locale

@Composable
fun AudiobookScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val appContext = context.applicationContext

    val playerRef = remember { mutableStateOf<AudiobookPlayer?>(null) }
    var playerState by remember { mutableStateOf(AudioPlayerState.IDLE) }
    var positionMs by remember { mutableStateOf(0) }
    var durationMs by remember { mutableStateOf(0) }
    var title by remember { mutableStateOf<String?>(null) }
    var speed by remember { mutableStateOf(1f) }

    DisposableEffect(Unit) {
        val player = AudiobookPlayer(appContext) { state, position, duration ->
            playerState = state
            positionMs = position
            durationMs = duration
        }
        playerRef.value = player
        onDispose {
            player.release()
            playerRef.value = null
        }
    }

    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            title = queryDisplayName(appContext, uri) ?: uri.lastPathSegment
            playerRef.value?.load(uri, autoplay = true)
            playerRef.value?.setSpeed(speed)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.audio_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            painter = painterResource(R.drawable.ic_arrow_back),
                            contentDescription = stringResource(R.string.audio_back),
                        )
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            val currentTitle = title
            if (currentTitle == null) {
                Icon(
                    painter = painterResource(R.drawable.ic_headphones),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(64.dp),
                )
                Text(
                    text = stringResource(R.string.audio_empty_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = stringResource(R.string.audio_empty_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            } else {
                Text(
                    text = currentTitle,
                    style = MaterialTheme.typography.titleMedium,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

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

            Text(
                text = stringResource(
                    R.string.audio_position_format,
                    formatTime(positionMs),
                    formatTime(durationMs),
                ),
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
            )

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

            Row(
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Button(
                    onClick = {
                        if (playerState == AudioPlayerState.PLAYING) {
                            playerRef.value?.pause()
                        } else {
                            playerRef.value?.play()
                        }
                    },
                    enabled = durationMs > 0 && playerState != AudioPlayerState.PREPARING,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            painter = painterResource(
                                if (playerState == AudioPlayerState.PLAYING) {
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
                                if (playerState == AudioPlayerState.PLAYING) {
                                    R.string.audio_pause
                                } else {
                                    R.string.audio_play
                                },
                            ),
                        )
                    }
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
                        },
                        label = {
                            Text(stringResource(R.string.audio_speed_format, option.toString()))
                        },
                    )
                }
            }

            OutlinedButton(
                onClick = { picker.launch(arrayOf("audio/*")) },
            ) {
                Text(stringResource(R.string.audio_choose_file))
            }
        }
    }
}

private fun queryDisplayName(context: Context, uri: Uri): String? {
    return try {
        context.contentResolver.query(
            uri,
            arrayOf(OpenableColumns.DISPLAY_NAME),
            null,
            null,
            null,
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                cursor.getString(0)
            } else {
                null
            }
        }
    } catch (e: Exception) {
        null
    }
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
