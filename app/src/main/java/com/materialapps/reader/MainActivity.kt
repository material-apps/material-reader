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
import com.materialapps.reader.ui.HomeScreen
import com.materialapps.reader.ui.LibraryScreen
import com.materialapps.reader.ui.ReaderScreen
import com.materialapps.reader.ui.SettingsScreen

private sealed interface Destination {
    data object Home : Destination
    data class Books(val shelfId: String? = null) : Destination
    data object Settings : Destination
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
                var destination by remember { mutableStateOf<Destination>(Destination.Home) }
                var returnDestination by remember { mutableStateOf<Destination>(Destination.Home) }
                val dest = destination
                BackHandler(enabled = dest != Destination.Home) {
                    destination = when (dest) {
                        is Destination.Reading, is Destination.BookInfo -> returnDestination
                        else -> Destination.Home
                    }
                }
                Surface(
                    color = readerPageColor(),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    val showNav = dest == Destination.Home || dest is Destination.Books || dest == Destination.Settings || dest == Destination.Audiobooks
                    Scaffold(
                        bottomBar = {
                            if (showNav) {
                                NavigationBar {
                                    NavigationBarItem(selected = dest == Destination.Home, onClick = { destination = Destination.Home }, icon = { Icon(painterResource(R.drawable.ic_home), contentDescription = null) }, label = { Text(stringResource(R.string.home_title)) })
                                    NavigationBarItem(selected = dest is Destination.Books, onClick = { destination = Destination.Books(null) }, icon = { Icon(painterResource(R.drawable.ic_menu_book), contentDescription = null) }, label = { Text(stringResource(R.string.library_title)) })
                                    NavigationBarItem(selected = dest == Destination.Audiobooks, onClick = { destination = Destination.Audiobooks }, icon = { Icon(painterResource(R.drawable.ic_headphones), contentDescription = null) }, label = { Text(stringResource(R.string.audio_title)) })
                                    NavigationBarItem(selected = dest == Destination.Settings, onClick = { destination = Destination.Settings }, icon = { Icon(painterResource(R.drawable.ic_settings), contentDescription = null) }, label = { Text(stringResource(R.string.settings_title)) })
                                }
                            }
                        },
                    ) { outerPadding ->
                        Box(Modifier.padding(outerPadding)) {
                            when (dest) {
                                Destination.Home -> HomeScreen(onOpenBook = { returnDestination = Destination.Home; destination = Destination.Reading(it.id) }, onOpenBookInfo = { returnDestination = Destination.Home; destination = Destination.BookInfo(it.id) }, onOpenShelf = { destination = Destination.Books(it) }, onOpenBooks = { destination = Destination.Books(null) })
                                is Destination.Books -> LibraryScreen(onOpenBook = { returnDestination = Destination.Books(null); destination = Destination.Reading(it.id) }, onOpenBookInfo = { returnDestination = Destination.Books(null); destination = Destination.BookInfo(it.id) }, initialShelfId = dest.shelfId)
                                Destination.Settings -> SettingsScreen(onBack = { destination = Destination.Home })
                                Destination.Audiobooks -> AudiobookScreen(onBack = { destination = Destination.Home })
                                is Destination.Reading -> ReaderScreen(bookId = dest.bookId, onBack = { destination = returnDestination })
                                is Destination.BookInfo -> BookInfoScreen(bookId = dest.bookId, onBack = { destination = returnDestination })
                            }
                        }
                    }
                }
            }
        }
    }
}
