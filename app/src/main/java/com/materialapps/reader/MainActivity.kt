package com.materialapps.reader

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.materialapps.reader.ui.AudiobookScreen
import com.materialapps.reader.ui.BookInfoScreen
import com.materialapps.reader.ui.LibraryScreen
import com.materialapps.reader.ui.NotesHubScreen
import com.materialapps.reader.ui.ReaderScreen
import com.materialapps.reader.ui.SettingsScreen

private sealed interface Destination {
    data object Library : Destination
    data object Settings : Destination
    data object Notes : Destination
    data object Audiobooks : Destination
    data class Reading(val bookId: String) : Destination
    data class BookInfo(val bookId: String) : Destination
}

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        setContent {
            val dark = isSystemInDarkTheme()
            SideEffect {
                enableEdgeToEdge(
                    statusBarStyle = SystemBarStyle.auto(
                        android.graphics.Color.TRANSPARENT,
                        android.graphics.Color.TRANSPARENT,
                    ) { dark },
                    navigationBarStyle = SystemBarStyle.auto(
                        android.graphics.Color.TRANSPARENT,
                        android.graphics.Color.TRANSPARENT,
                    ) { dark },
                )
            }
            ReaderTheme(darkTheme = dark) {
                PreloadReaderFont()
                var destination by remember { mutableStateOf<Destination>(Destination.Library) }
                BackHandler(enabled = destination != Destination.Library) {
                    destination = Destination.Library
                }
                Surface(
                    color = readerPageColor(),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    when (val dest = destination) {
                        Destination.Library -> LibraryScreen(onOpenBook = { destination = Destination.Reading(it.id) }, onOpenSettings = { destination = Destination.Settings }, onOpenNotes = { destination = Destination.Notes }, onOpenAudiobooks = { destination = Destination.Audiobooks }, onOpenBookInfo = { destination = Destination.BookInfo(it.id) })
                        Destination.Settings -> SettingsScreen(onBack = { destination = Destination.Library })
                        Destination.Notes -> NotesHubScreen(onOpenBook = { destination = Destination.Reading(it.id) }, onBack = { destination = Destination.Library })
                        Destination.Audiobooks -> AudiobookScreen(onBack = { destination = Destination.Library })
                        is Destination.Reading -> ReaderScreen(bookId = dest.bookId, onBack = { destination = Destination.Library })
                        is Destination.BookInfo -> BookInfoScreen(bookId = dest.bookId, onBack = { destination = Destination.Library })
                    }
                }
            }
        }
    }
}
