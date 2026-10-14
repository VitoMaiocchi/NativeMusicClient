package ch.vitomaiocchi.navidromeclient.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import ch.vitomaiocchi.navidromeclient.interfaces.MediaLibrary
import ch.vitomaiocchi.navidromeclient.interfaces.Player
import ch.vitomaiocchi.navidromeclient.ui.screens.HomeScreen
import ch.vitomaiocchi.navidromeclient.ui.theme.NavidromeClientTheme

/**
 * The one way in. The app hands over the two interfaces it has wired and gets the
 * whole ui back, theme included; everything under it is internal.
 */
@Composable
fun PlayerUI(library: MediaLibrary, player: Player) {
    val nav: AppNavigationViewModel = viewModel()
    NavidromeClientTheme {
        HomeScreen(nav = nav, library = library, player = player)
    }
}

/** One screen. Pages that take an id are the ones the user drilled into. */
internal sealed interface AppPage {
    data object Playlists : AppPage
    data object Albums : AppPage
    data object Tracks : AppPage
    data object Search : AppPage
    data object StarredTracks : AppPage
    data class Album(val albumId: String) : AppPage
    data class Playlist(val playlistId: String) : AppPage
    data class Artist(val artistId: String) : AppPage
}

/**
 * How far the player has been pulled up. Named after the sheet rather than after
 * `PlayerState`, which in `:interfaces` already means playing or paused.
 */
internal enum class PlayerSheet { Collapsed, Expanded, Queue }

/**
 * Where the ui is: the stack of pages and how far the player is up. The Flutter
 * side keeps the same thing in a riverpod notifier; a ViewModel is that here,
 * and it also outlives the activity restart.
 */
internal class AppNavigationViewModel : ViewModel() {
    var pageStack by mutableStateOf<List<AppPage>>(listOf(AppPage.Playlists))
        private set

    var playerState by mutableStateOf(PlayerSheet.Collapsed)
        private set

    /**
     * Shows [page] on top. The bottom bar passes [newStack] so a tab opens a
     * stack of its own instead of piling onto whatever was being browsed, and
     * pushing the page that is already on top does nothing.
     */
    fun pushPage(page: AppPage, newStack: Boolean = false) {
        val stack = if (newStack) emptyList() else pageStack
        if (stack.lastOrNull() == page) return
        pageStack = stack + page
    }

    /** Back. The root page is never popped. */
    fun popPage() {
        if (pageStack.size > 1) pageStack = pageStack.dropLast(1)
    }

    fun changePlayerState(state: PlayerSheet) {
        playerState = state
    }
}
