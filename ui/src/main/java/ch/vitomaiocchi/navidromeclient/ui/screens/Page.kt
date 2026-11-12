package ch.vitomaiocchi.navidromeclient.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import ch.vitomaiocchi.navidromeclient.interfaces.MediaLibrary
import ch.vitomaiocchi.navidromeclient.interfaces.Player
import ch.vitomaiocchi.navidromeclient.ui.AppNavigationViewModel
import ch.vitomaiocchi.navidromeclient.ui.AppPage

@Composable
internal fun Background(
    nav: AppNavigationViewModel,
    library: MediaLibrary,
    player: Player,
) {
    val title = when (nav.pageStack.lastOrNull()) {
        AppPage.Playlists -> "Playlists"
        AppPage.Tracks -> "Tracks"
        AppPage.Albums -> "Albums"
        AppPage.Artists -> "Artists"
        AppPage.Settings -> "Settings"
        is AppPage.Album -> "Album"
        is AppPage.Playlist -> "Playlist"
        is AppPage.Artist -> "Artist"
        null -> ""
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color(0xFFE3F2FD)),
        contentAlignment = Alignment.Center,
    ) {
        Text(title)
    }
}