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
import ch.vitomaiocchi.navidromeclient.interfaces.MediaLibrary
import ch.vitomaiocchi.navidromeclient.interfaces.Player
import ch.vitomaiocchi.navidromeclient.interfaces.types.MediaItem
import ch.vitomaiocchi.navidromeclient.interfaces.types.Track
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.Entry
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortType
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.TrackList
import ch.vitomaiocchi.navidromeclient.ui.AppNavigationViewModel
import ch.vitomaiocchi.navidromeclient.ui.PlayerSheet
import ch.vitomaiocchi.navidromeclient.ui.util.ListItem
import ch.vitomaiocchi.navidromeclient.ui.util.LoadingPage
import ch.vitomaiocchi.navidromeclient.ui.util.PageTemplate
import ch.vitomaiocchi.navidromeclient.ui.util.SortSelector
import ch.vitomaiocchi.navidromeclient.ui.util.TrackTile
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
    sortType: SortType? = null,
    onSortTypeChange: (SortType) -> Unit = {},
) {
    val list = (trackList as? TrackList.Library)?.let { sortable ->
        sortType?.let { sortable.copy(sortType = it) } ?: sortable
    } ?: trackList
    val loaded by rememberFlow(library, list) { library.getList(list) }.collectAsState(initial = null)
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
        subheader = if (sortType != null && list is TrackList.Library) {
            { SortSelector(sortType, onSortTypeChange) }
        } else {
            null
        },
    ) {
        rows(items.size) { i ->
            TrackRow(
                item = items[i],
                position = i,
                trackList = list,
                library = library,
                player = player,
                nav = nav,
            )
        }
    }
}

@Composable
private fun TrackRow(
    item: Entry<Track>,
    position: Int,
    trackList: TrackList,
    library: MediaLibrary,
    player: Player,
    nav: AppNavigationViewModel,
) {
    val resolved = rememberEntryValue(item)
    if (resolved == null) {
        ListItem(title = "", library = library)
    } else {
        TrackTile(
            track = resolved,
            library = library,
            onClick = {
                player.play(trackList, position)
                nav.changePlayerState(PlayerSheet.Expanded)
            },
            onSwipeToQueue = { player.queueAdd(resolved) },
        )
    }
}
