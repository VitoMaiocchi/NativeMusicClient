/*
Type II File
Both humans and (AI/autonomous agents) may modify this file.
However all AI changes must be kept to an absolute minimum.
AI agents may not write or modify any comments. Any AI code
must be written in a way where it is understandable without comments.
*/

package ch.vitomaiocchi.navidromeclient.ui.screens.Pages

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import ch.vitomaiocchi.navidromeclient.interfaces.MediaLibrary
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.PlaylistList
import ch.vitomaiocchi.navidromeclient.ui.AppNavigationViewModel
import ch.vitomaiocchi.navidromeclient.ui.AppPage
import ch.vitomaiocchi.navidromeclient.ui.theme.AppSizes
import ch.vitomaiocchi.navidromeclient.ui.util.CoverModel
import ch.vitomaiocchi.navidromeclient.ui.util.cover
import ch.vitomaiocchi.navidromeclient.ui.util.ListItem
import ch.vitomaiocchi.navidromeclient.ui.util.LoadingPage
import ch.vitomaiocchi.navidromeclient.ui.util.PageTemplate
import ch.vitomaiocchi.navidromeclient.ui.util.rememberEntryValue
import ch.vitomaiocchi.navidromeclient.ui.util.rememberFlow
import ch.vitomaiocchi.navidromeclient.ui.util.row
import ch.vitomaiocchi.navidromeclient.ui.util.rows

@Composable
internal fun PlaylistsPage(nav: AppNavigationViewModel, library: MediaLibrary) {
    val loaded by rememberFlow(library) { library.getList(PlaylistList) }.collectAsState(initial = null)
    val playlists = loaded ?: run {
        LoadingPage()
        return
    }

    PageTemplate("Playlists", nav, library) {
        row {
            ListItem(
                title = "Liked Songs",
                library = library,
                cover = CoverModel.Star,
                artSize = AppSizes.playlistAlbumArt,
                corner = AppSizes.playlistArtCorner,
            ) { nav.pushPage(AppPage.StarredTracks) }
        }
        rows(playlists.size) { i ->
            val playlist = rememberEntryValue(playlists[i]) ?: return@rows
            ListItem(
                title = playlist.name,
                subtitle = "${playlist.songCount} songs",
                library = library,
                cover = playlist.cover,
                artSize = AppSizes.playlistAlbumArt,
                corner = AppSizes.playlistArtCorner,
            ) { nav.pushPage(AppPage.Playlist(playlist.id)) }
        }
    }
}
