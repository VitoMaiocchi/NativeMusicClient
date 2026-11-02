/*
Type II File
Both humans and (AI/autonomous agents) may modify this file.
However all AI changes must be kept to an absolute minimum.
AI agents may not write or modify any comments. Any AI code
must be written in a way where it is understandable without comments.
*/

package ch.vitomaiocchi.navidromeclient.ui.screens.Pages

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ch.vitomaiocchi.navidromeclient.interfaces.MediaLibrary
import ch.vitomaiocchi.navidromeclient.interfaces.types.Artist
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.AlbumList
import ch.vitomaiocchi.navidromeclient.ui.AppNavigationViewModel
import ch.vitomaiocchi.navidromeclient.ui.AppPage
import ch.vitomaiocchi.navidromeclient.ui.theme.AppSizes
import ch.vitomaiocchi.navidromeclient.ui.theme.AppTextStyles
import ch.vitomaiocchi.navidromeclient.ui.util.AlbumArt
import ch.vitomaiocchi.navidromeclient.ui.util.cover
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
        cover = artist.cover,
        columns = ArtistColumns,
        rowSpacing = ArtistRowSpacing,
        columnSpacing = ArtistColumnSpacing,
    ) {
        items(albums.size) { i ->
            val album = rememberEntryValue(albums[i])
            if (album != null) {
                Column(Modifier.clickable { nav.pushPage(AppPage.Album(album.id)) }) {
                    AlbumArt(
                        album.cover,
                        library,
                        Modifier.fillMaxWidth().aspectRatio(1f),
                        corner = AppSizes.albumArtCorner,
                        contentDescription = album.name,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        album.name,
                        style = AppTextStyles.listTitle,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
