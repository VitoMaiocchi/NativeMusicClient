package ch.vitomaiocchi.navidromeclient.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import ch.vitomaiocchi.navidromeclient.interfaces.MediaLibrary
import ch.vitomaiocchi.navidromeclient.interfaces.Player
import ch.vitomaiocchi.navidromeclient.ui.screens.HomeScreen
import ch.vitomaiocchi.navidromeclient.ui.theme.NavidromeClientTheme

/**
 * The ui's entry point and the state it is driven by. [PlayerUI] is the one way in: the app
 * hands over the two interfaces it has wired and gets the whole ui back, theme included,
 * while everything below it stays internal. [AppPage] is one screen, the variants that take
 * an id being the ones the user drilled into. [AppNavigationViewModel] holds the stack of
 * pages and how far the player is pulled up, in place of the riverpod notifier the Flutter
 * side uses: a tab opens a stack of its own rather than piling onto whatever was being
 * browsed, and the root page is never popped. [PlayerSheet] is named after the sheet rather
 * than after `PlayerState`, which in `:interfaces` already means playing or paused.
 */
@Composable
fun PlayerUI(library: MediaLibrary, player: Player) {
    val nav = remember { AppNavigationViewModel() }
    NavidromeClientTheme {
        HomeScreen(nav = nav, library = library, player = player)
    }
}

internal sealed interface AppPage {
    data object Playlists : AppPage
    data object Albums : AppPage
    data object Tracks : AppPage
    data object Search : AppPage
    data object Settings : AppPage
    data object StarredTracks : AppPage
    data class Album(val albumId: String) : AppPage
    data class Playlist(val playlistId: String) : AppPage
    data class Artist(val artistId: String) : AppPage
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
