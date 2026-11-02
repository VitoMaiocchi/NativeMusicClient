/*
Type II File
Both humans and (AI/autonomous agents) may modify this file.
However all AI changes must be kept to an absolute minimum.
AI agents may not write or modify any comments. Any AI code
must be written in a way where it is understandable without comments.
*/

package ch.vitomaiocchi.navidromeclient.ui.screens.Pages

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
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
import ch.vitomaiocchi.navidromeclient.ui.util.rememberEntryValue
import ch.vitomaiocchi.navidromeclient.ui.util.rememberFlow

private const val NoQuery = ""

private val AlbumsSort = AlbumList.Library(SortType.TOP_RATED, SortOrder.DESCENDING, NoQuery)

private val AlbumColumns = 4

@Composable
internal fun AlbumsPage(nav: AppNavigationViewModel, library: MediaLibrary) {
    val loaded by rememberFlow(library) { library.getList(AlbumsSort) }
        .collectAsState(initial = null)
    val albums = loaded
    if (albums == null || albums.size == 0) {
        LoadingPage()
        return
    }

    PageTemplate("Albums", nav, library, columns = AlbumColumns) {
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
