package com.materialapps.reader

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.materialapps.reader.ui.AudiobookScreen
import com.materialapps.reader.ui.AuthorScreen
import com.materialapps.reader.ui.BookInfoOnlineScreen
import com.materialapps.reader.ui.BookInfoScreen
import com.materialapps.reader.ui.HomeScreen
import com.materialapps.reader.ui.LibraryScreen
import com.materialapps.reader.ui.ReaderScreen
import com.materialapps.reader.ui.SettingsScreen

private sealed interface Destination {
    data object Home : Destination
    data class Books(val shelfId: String? = null) : Destination
    data object Settings : Destination
    data class Audiobooks(val openId: String? = null) : Destination
    data class Reading(val bookId: String) : Destination
    data class BookInfo(val bookId: String) : Destination
    data class BookInfoOnline(val workKey: String, val title: String?) : Destination
    data class Author(val name: String) : Destination
}

@Composable
private fun RowScope.NavBarItems(dest: Destination, onNavigate: (Destination) -> Unit) {
    NavigationBarItem(selected = dest == Destination.Home, onClick = { onNavigate(Destination.Home) }, icon = { Icon(painterResource(if (dest == Destination.Home) R.drawable.ic_nav_home_filled else R.drawable.ic_nav_home), contentDescription = null) }, label = { Text(stringResource(R.string.home_title)) })
    NavigationBarItem(selected = dest is Destination.Books, onClick = { onNavigate(Destination.Books(null)) }, icon = { Icon(painterResource(if (dest is Destination.Books) R.drawable.ic_nav_books_filled else R.drawable.ic_nav_books), contentDescription = null) }, label = { Text(stringResource(R.string.library_title)) })
    NavigationBarItem(selected = dest is Destination.Audiobooks, onClick = { onNavigate(Destination.Audiobooks(null)) }, icon = { Icon(painterResource(if (dest is Destination.Audiobooks) R.drawable.ic_nav_audio_filled else R.drawable.ic_nav_audio), contentDescription = null) }, label = { Text(stringResource(R.string.audio_title)) })
    NavigationBarItem(selected = dest == Destination.Settings, onClick = { onNavigate(Destination.Settings) }, icon = { Icon(painterResource(if (dest == Destination.Settings) R.drawable.ic_nav_settings_filled else R.drawable.ic_nav_settings), contentDescription = null) }, label = { Text(stringResource(R.string.settings_title)) })
}

@Composable
private fun NavRailItems(dest: Destination, onNavigate: (Destination) -> Unit) {
    NavigationRailItem(selected = dest == Destination.Home, onClick = { onNavigate(Destination.Home) }, icon = { Icon(painterResource(if (dest == Destination.Home) R.drawable.ic_nav_home_filled else R.drawable.ic_nav_home), contentDescription = null) }, label = { Text(stringResource(R.string.home_title)) })
    NavigationRailItem(selected = dest is Destination.Books, onClick = { onNavigate(Destination.Books(null)) }, icon = { Icon(painterResource(if (dest is Destination.Books) R.drawable.ic_nav_books_filled else R.drawable.ic_nav_books), contentDescription = null) }, label = { Text(stringResource(R.string.library_title)) })
    NavigationRailItem(selected = dest is Destination.Audiobooks, onClick = { onNavigate(Destination.Audiobooks(null)) }, icon = { Icon(painterResource(if (dest is Destination.Audiobooks) R.drawable.ic_nav_audio_filled else R.drawable.ic_nav_audio), contentDescription = null) }, label = { Text(stringResource(R.string.audio_title)) })
    NavigationRailItem(selected = dest == Destination.Settings, onClick = { onNavigate(Destination.Settings) }, icon = { Icon(painterResource(if (dest == Destination.Settings) R.drawable.ic_nav_settings_filled else R.drawable.ic_nav_settings), contentDescription = null) }, label = { Text(stringResource(R.string.settings_title)) })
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
                        is Destination.Reading, is Destination.BookInfo, is Destination.BookInfoOnline, is Destination.Author -> returnDestination
                        else -> Destination.Home
                    }
                }
                Surface(
                    color = readerPageColor(),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    val showNav = dest == Destination.Home || dest is Destination.Books || dest == Destination.Settings || dest is Destination.Audiobooks
                    BoxWithConstraints(Modifier.fillMaxSize()) {
                        val wide = maxWidth >= 600.dp
                        if (wide && showNav) {
                            Row(Modifier.fillMaxSize()) {
                                NavigationRail {
                                    NavRailItems(dest = dest, onNavigate = { destination = it })
                                }
                                Box(Modifier.weight(1f), contentAlignment = Alignment.TopCenter) {
                                    Box(Modifier.widthIn(max = 840.dp).fillMaxHeight()) {
                                        when (dest) {
                                            Destination.Home -> HomeScreen(onOpenBook = { returnDestination = Destination.Home; destination = Destination.Reading(it.id) }, onOpenBookInfo = { returnDestination = Destination.Home; destination = Destination.BookInfo(it.id) }, onOpenAudioBook = { id -> returnDestination = Destination.Home; destination = Destination.Audiobooks(id) }, onOpenAuthor = { name -> returnDestination = Destination.Home; destination = Destination.Author(name) })
                                            is Destination.Books -> LibraryScreen(onOpenBook = { returnDestination = Destination.Books(null); destination = Destination.Reading(it.id) }, onOpenBookInfo = { returnDestination = Destination.Books(null); destination = Destination.BookInfo(it.id) }, initialShelfId = dest.shelfId)
                                            Destination.Settings -> SettingsScreen(onBack = { destination = Destination.Home })
                                            is Destination.Audiobooks -> AudiobookScreen(initialAudioBookId = dest.openId, onBack = { destination = Destination.Home })
                                            is Destination.Reading -> ReaderScreen(bookId = dest.bookId, onBack = { destination = returnDestination })
                                            is Destination.BookInfo -> BookInfoScreen(bookId = dest.bookId, onBack = { destination = returnDestination }, onOpenAuthor = { name -> returnDestination = Destination.BookInfo(dest.bookId); destination = Destination.Author(name) })
                                            is Destination.BookInfoOnline -> BookInfoOnlineScreen(workKey = dest.workKey, titleFallback = dest.title, onBack = { destination = returnDestination }, onOpenAuthor = { name -> returnDestination = Destination.BookInfoOnline(dest.workKey, dest.title); destination = Destination.Author(name) })
                                            is Destination.Author -> AuthorScreen(authorName = dest.name, onBack = { destination = returnDestination }, onOpenLocalBook = { id -> returnDestination = Destination.Author(dest.name); destination = Destination.BookInfo(id) }, onOpenOnlineWork = { wk, t -> returnDestination = Destination.Author(dest.name); destination = Destination.BookInfoOnline(wk, t) })
                                        }
                                    }
                                }
                            }
                        } else {
                            Scaffold(
                                contentWindowInsets = WindowInsets(0),
                                bottomBar = {
                                    if (showNav) {
                                        Box(Modifier.navigationBarsPadding()) {
                                            NavigationBar(
                                                modifier = Modifier.height(72.dp),
                                                windowInsets = WindowInsets(0),
                                            ) {
                                                NavBarItems(dest = dest, onNavigate = { destination = it })
                                            }
                                        }
                                    }
                                },
                            ) { outerPadding ->
                                Box(Modifier.padding(outerPadding)) {
                                    when (dest) {
                                        Destination.Home -> HomeScreen(onOpenBook = { returnDestination = Destination.Home; destination = Destination.Reading(it.id) }, onOpenBookInfo = { returnDestination = Destination.Home; destination = Destination.BookInfo(it.id) }, onOpenAudioBook = { id -> returnDestination = Destination.Home; destination = Destination.Audiobooks(id) }, onOpenAuthor = { name -> returnDestination = Destination.Home; destination = Destination.Author(name) })
                                        is Destination.Books -> LibraryScreen(onOpenBook = { returnDestination = Destination.Books(null); destination = Destination.Reading(it.id) }, onOpenBookInfo = { returnDestination = Destination.Books(null); destination = Destination.BookInfo(it.id) }, initialShelfId = dest.shelfId)
                                        Destination.Settings -> SettingsScreen(onBack = { destination = Destination.Home })
                                        is Destination.Audiobooks -> AudiobookScreen(initialAudioBookId = dest.openId, onBack = { destination = Destination.Home })
                                        is Destination.Reading -> ReaderScreen(bookId = dest.bookId, onBack = { destination = returnDestination })
                                        is Destination.BookInfo -> BookInfoScreen(bookId = dest.bookId, onBack = { destination = returnDestination }, onOpenAuthor = { name -> returnDestination = Destination.BookInfo(dest.bookId); destination = Destination.Author(name) })
                                        is Destination.BookInfoOnline -> BookInfoOnlineScreen(workKey = dest.workKey, titleFallback = dest.title, onBack = { destination = returnDestination }, onOpenAuthor = { name -> returnDestination = Destination.BookInfoOnline(dest.workKey, dest.title); destination = Destination.Author(name) })
                                        is Destination.Author -> AuthorScreen(authorName = dest.name, onBack = { destination = returnDestination }, onOpenLocalBook = { id -> returnDestination = Destination.Author(dest.name); destination = Destination.BookInfo(id) }, onOpenOnlineWork = { wk, t -> returnDestination = Destination.Author(dest.name); destination = Destination.BookInfoOnline(wk, t) })
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
