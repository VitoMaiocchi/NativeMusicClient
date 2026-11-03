/*
Type II File
Both humans and (AI/autonomous agents) may modify this file.
However all AI changes must be kept to an absolute minimum.
AI agents may not write or modify any comments. Any AI code
must be written in a way where it is understandable without comments.
*/

package ch.vitomaiocchi.navidromeclient.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import ch.vitomaiocchi.navidromeclient.interfaces.MediaLibrary
import ch.vitomaiocchi.navidromeclient.interfaces.Player
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortType
import ch.vitomaiocchi.navidromeclient.ui.screens.HomeScreen
import ch.vitomaiocchi.navidromeclient.ui.theme.NavidromeClientTheme

@Composable
fun PlayerUI(library: MediaLibrary, player: Player) {
    val nav = remember { AppNavigationViewModel() }
    NavidromeClientTheme {
        HomeScreen(nav = nav, library = library, player = player)
    }
}

internal sealed class AppPage {
    var scrollFactor by mutableFloatStateOf(0f)

    object Playlists : AppPage()
    object Albums : AppPage() {
        var sortType by mutableStateOf(SortType.TOP_RATED)
        var query by mutableStateOf("")
    }

    object Tracks : AppPage() {
        var sortType by mutableStateOf(SortType.TOP_RATED)
        var query by mutableStateOf("")
    }

    object Artists : AppPage() {
        var sortType by mutableStateOf(SortType.TOP_RATED)
        var query by mutableStateOf("")
    }

    object Settings : AppPage()
    data class Album(val albumId: String) : AppPage()
    data class Playlist(val playlistId: String) : AppPage()
    data class Artist(val artistId: String) : AppPage()
}

internal enum class PlayerSheet { Collapsed, Expanded, Queue }

internal class AppNavigationViewModel {
    var pageStack by mutableStateOf<List<AppPage>>(listOf(AppPage.Playlists))
        private set

    var playerState by mutableStateOf(PlayerSheet.Collapsed)
        private set

    fun pushPage(page: AppPage, newStack: Boolean = false) {
        val stack = if (newStack) emptyList() else pageStack
        if (stack.lastOrNull() == page) return
        pageStack = stack + page
    }

    fun popPage() {
        if (pageStack.size > 1) pageStack = pageStack.dropLast(1)
    }

    fun changePlayerState(state: PlayerSheet) {
        playerState = state
    }
}
