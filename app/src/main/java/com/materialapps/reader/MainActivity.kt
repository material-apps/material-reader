package com.materialapps.reader

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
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
                    val dest = destination
                    val showNav = dest == Destination.Library || dest == Destination.Settings || dest == Destination.Notes || dest == Destination.Audiobooks
                    Scaffold(
                        bottomBar = {
                            if (showNav) {
                                NavigationBar {
                                    NavigationBarItem(selected = dest == Destination.Library, onClick = { destination = Destination.Library }, icon = { Icon(painterResource(R.drawable.ic_menu_book), contentDescription = null) }, label = { Text(stringResource(R.string.library_title)) })
                                    NavigationBarItem(selected = dest == Destination.Notes, onClick = { destination = Destination.Notes }, icon = { Icon(painterResource(R.drawable.ic_sticky_note_2), contentDescription = null) }, label = { Text(stringResource(R.string.annotations_title)) })
                                    NavigationBarItem(selected = dest == Destination.Audiobooks, onClick = { destination = Destination.Audiobooks }, icon = { Icon(painterResource(R.drawable.ic_headphones), contentDescription = null) }, label = { Text(stringResource(R.string.audio_title)) })
                                    NavigationBarItem(selected = dest == Destination.Settings, onClick = { destination = Destination.Settings }, icon = { Icon(painterResource(R.drawable.ic_settings), contentDescription = null) }, label = { Text(stringResource(R.string.settings_title)) })
                                }
                            }
                        },
                    ) { outerPadding ->
                        Box(Modifier.padding(outerPadding)) {
                            when (dest) {
                                Destination.Library -> LibraryScreen(onOpenBook = { destination = Destination.Reading(it.id) }, onOpenBookInfo = { destination = Destination.BookInfo(it.id) })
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
    }
}
