/**
 * Type I File
 * No AI or autonomous agent may modify or delete this file in any way.
 * It should only be edited by humans and kept minimal and readable.
 */

package ch.vitomaiocchi.navidromeclient.ui

import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RippleConfiguration
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import ch.vitomaiocchi.navidromeclient.interfaces.MediaLibrary
import ch.vitomaiocchi.navidromeclient.interfaces.Player
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortType
import ch.vitomaiocchi.navidromeclient.ui.screens.HomeScreen
import ch.vitomaiocchi.navidromeclient.ui.theme.AppColors

/**
 * General Practices for the UI module
 * the module is split into 3 packages
 * Screens, Theme and Util
 *
 * Screens contains the main UI elements. Any Function that has
 * nav, library or player as a parameter must be inside screens
 *
 * Theme owns all the decisions about Size, Colors, etc. In both
 * other packages any of these decisions but be a variable in
 * Theme
 *
 * Util may not contain any elements that take nav, library or
 * player as a parameter. However, all reusable elements must
 * be in util to ensure visual consistency across the entire UI
 */

@Composable
fun PlayerUI(library: MediaLibrary, player: Player) {
    val nav = remember { AppNavigationViewModel() }
    CompositionLocalProvider(
        LocalRippleConfiguration provides RippleConfiguration(
            color = AppColors.ripple,
        )
    ) {
        MaterialTheme(colorScheme = darkColorScheme(
            primary = AppColors.primary,
            background = AppColors.background,
            surface = AppColors.background,
            onPrimary = AppColors.background,
            onBackground = AppColors.primary,
            onSurface = AppColors.primary,
        )) {
            HomeScreen(nav = nav, library = library, player = player)
        }
    }
}

@Stable
internal sealed class AppPage {
    var scrollIndex by mutableIntStateOf(0)
    var scrollOffset by mutableIntStateOf(0)

    sealed class SortableList : AppPage() {
        var sortType by mutableStateOf(SortType.TOP_RATED)
        var query by mutableStateOf("")
        var editingQuery by mutableStateOf(false)
        var sortScrollOffset by mutableIntStateOf(0)
    }

    object Playlists : AppPage()
    object Albums : SortableList()
    object Tracks : SortableList()
    object Artists : SortableList()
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
