/*
Type II File
Both humans and (AI/autonomous agents) may modify this file.
However all AI changes must be kept to an absolute minimum.
AI agents may not write or modify any comments. Any AI code
must be written in a way where it is understandable without comments.
*/

package ch.vitomaiocchi.navidromeclient.ui.screens.pages

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import ch.vitomaiocchi.navidromeclient.interfaces.MediaLibrary
import ch.vitomaiocchi.navidromeclient.interfaces.Player
import ch.vitomaiocchi.navidromeclient.interfaces.types.MediaItem
import ch.vitomaiocchi.navidromeclient.interfaces.types.Track
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.LazyList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.TrackList
import ch.vitomaiocchi.navidromeclient.ui.AppNavigationViewModel
import ch.vitomaiocchi.navidromeclient.ui.PlayerSheet
import ch.vitomaiocchi.navidromeclient.ui.util.LoadingPage
import ch.vitomaiocchi.navidromeclient.ui.util.PageTemplate
import ch.vitomaiocchi.navidromeclient.ui.util.TrackListItem
import ch.vitomaiocchi.navidromeclient.ui.util.rememberEntryValue
import ch.vitomaiocchi.navidromeclient.ui.util.rememberFlow
import ch.vitomaiocchi.navidromeclient.ui.util.rows

@Composable
internal fun TrackListPage(
    title: String,
    trackList: TrackList,
    nav: AppNavigationViewModel,
    library: MediaLibrary,
    player: Player,
    cover: MediaItem? = null,
    placeholder: Boolean = false,
    searchQuery: String? = null,
    onSearchQueryChange: ((String) -> Unit)? = null,
    subheader: (@Composable () -> Unit)? = null,
) {
    val loaded by rememberFlow(library, trackList) { library.getList(trackList) }.collectAsState(initial = null)
    val items = loaded
    if (placeholder || items == null) {
        LoadingPage()
        return
    }

    PageTemplate(
        title,
        nav,
        library,
        cover = cover,
        searchQuery = searchQuery,
        onSearchQueryChange = onSearchQueryChange,
        subheader = subheader,
    ) {
        rows(items.size) { i ->
            TrackRow(
                tracks = items,
                position = i,
                trackList = trackList,
                library = library,
                player = player,
                nav = nav,
            )
        }
    }
}

@Composable
private fun TrackRow(
    tracks: LazyList<Track>,
    position: Int,
    trackList: TrackList,
    library: MediaLibrary,
    player: Player,
    nav: AppNavigationViewModel,
) {
    TrackListItem(
        track = rememberEntryValue(remember(tracks, position) { tracks[position] }),
        library = library,
        onClick = {
            player.play(trackList, position)
            nav.changePlayerState(PlayerSheet.Expanded)
        },
        onSwipeToQueue = player::queueAdd,
    )
}
