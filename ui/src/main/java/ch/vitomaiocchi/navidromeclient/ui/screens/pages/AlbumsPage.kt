/*
Type II File
Both humans and (AI/autonomous agents) may modify this file.
However all AI changes must be kept to an absolute minimum.
AI agents may not write or modify any comments. Any AI code
must be written in a way where it is understandable without comments.
*/

package ch.vitomaiocchi.navidromeclient.ui.screens.pages

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import ch.vitomaiocchi.navidromeclient.interfaces.MediaLibrary
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.AlbumList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortOrder
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortType
import ch.vitomaiocchi.navidromeclient.ui.AppNavigationViewModel
import ch.vitomaiocchi.navidromeclient.ui.AppPage
import ch.vitomaiocchi.navidromeclient.ui.theme.AppSizes
import ch.vitomaiocchi.navidromeclient.ui.util.AlbumArt
import ch.vitomaiocchi.navidromeclient.ui.util.cover
import ch.vitomaiocchi.navidromeclient.ui.util.LoadingPage
import ch.vitomaiocchi.navidromeclient.ui.util.PageTemplate
import ch.vitomaiocchi.navidromeclient.ui.util.PlaceholderArt
import ch.vitomaiocchi.navidromeclient.ui.util.SortSelector
import ch.vitomaiocchi.navidromeclient.ui.util.rememberEntryValue
import ch.vitomaiocchi.navidromeclient.ui.util.rememberFlow

private const val NoQuery = ""

private val AlbumColumns = 4

@Composable
internal fun AlbumsPage(
    nav: AppNavigationViewModel,
    library: MediaLibrary,
    sortType: SortType,
    onSortTypeChange: (SortType) -> Unit,
) {
    val sort = remember(sortType) { AlbumList.Library(sortType, SortOrder.DESCENDING, NoQuery) }
    val loaded by rememberFlow(library, sort) { library.getList(sort) }
        .collectAsState(initial = null)
    val albums = loaded
    if (albums == null) {
        LoadingPage()
        return
    }

    PageTemplate(
        "Albums",
        nav,
        library,
        columns = AlbumColumns,
        subheader = { SortSelector(sortType, onSortTypeChange) },
    ) {
        items(albums.size) { i ->
            val album = rememberEntryValue(albums[i])
            if (album == null) {
                PlaceholderArt(
                    Modifier.aspectRatio(1f).padding(4.dp),
                    corner = AppSizes.albumArtCorner,
                )
            } else {
                AlbumArt(
                    album.cover,
                    library,
                    Modifier
                        .aspectRatio(1f)
                        .padding(4.dp)
                        .clickable { nav.pushPage(AppPage.Album(album.id)) },
                    corner = AppSizes.albumArtCorner,
                    contentDescription = album.name,
                )
            }
        }
    }
}
