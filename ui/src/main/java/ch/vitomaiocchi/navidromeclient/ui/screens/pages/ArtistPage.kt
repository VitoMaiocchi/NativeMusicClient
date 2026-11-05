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
import androidx.compose.ui.unit.dp
import ch.vitomaiocchi.navidromeclient.interfaces.MediaLibrary
import ch.vitomaiocchi.navidromeclient.interfaces.types.Artist
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.AlbumList
import ch.vitomaiocchi.navidromeclient.ui.AppNavigationViewModel
import ch.vitomaiocchi.navidromeclient.ui.AppPage
import ch.vitomaiocchi.navidromeclient.ui.util.AlbumListItem
import ch.vitomaiocchi.navidromeclient.ui.util.GridRowContentType
import ch.vitomaiocchi.navidromeclient.ui.util.LoadingPage
import ch.vitomaiocchi.navidromeclient.ui.util.PageTemplate
import ch.vitomaiocchi.navidromeclient.ui.util.rememberEntryValue
import ch.vitomaiocchi.navidromeclient.ui.util.rememberFlow

private val ArtistColumns = 3

private val ArtistRowSpacing = 20.dp
private val ArtistColumnSpacing = 12.dp

@Composable
internal fun ArtistPage(artistId: String, nav: AppNavigationViewModel, library: MediaLibrary) {
    val loadedArtist by rememberFlow(library, artistId) { library.getItem<Artist>(artistId) }
        .collectAsState(initial = null)
    val loadedAlbums by rememberFlow(library, artistId) { library.getList(AlbumList.Artist(artistId)) }
        .collectAsState(initial = null)
    val artist = loadedArtist ?: run {
        LoadingPage()
        return
    }
    val albums = loadedAlbums ?: run {
        LoadingPage()
        return
    }

    PageTemplate(
        title = artist.name,
        nav = nav,
        library = library,
        cover = artist,
        columns = ArtistColumns,
        rowSpacing = ArtistRowSpacing,
        columnSpacing = ArtistColumnSpacing,
    ) {
        items(albums.size, contentType = { GridRowContentType }) { i ->
            AlbumListItem(
                album = rememberEntryValue(remember(albums, i) { albums[i] }),
                library = library,
                showTitle = true,
                onClick = { nav.pushPage(AppPage.Album(it.id)) },
            )
        }
    }
}
