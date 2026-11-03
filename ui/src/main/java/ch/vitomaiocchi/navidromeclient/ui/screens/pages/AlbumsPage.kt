/*
Type II File
Both humans and (AI/autonomous agents) may modify this file.
However all AI changes must be kept to an absolute minimum.
AI agents may not write or modify any comments. Any AI code
must be written in a way where it is understandable without comments.
*/

package ch.vitomaiocchi.navidromeclient.ui.screens.pages

import androidx.compose.foundation.layout.Column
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
import ch.vitomaiocchi.navidromeclient.ui.AppNavigationViewModel
import ch.vitomaiocchi.navidromeclient.ui.AppPage
import ch.vitomaiocchi.navidromeclient.ui.util.AlbumListItem
import ch.vitomaiocchi.navidromeclient.ui.util.LoadingPage
import ch.vitomaiocchi.navidromeclient.ui.util.PageTemplate
import ch.vitomaiocchi.navidromeclient.ui.util.QueryField
import ch.vitomaiocchi.navidromeclient.ui.util.SortSelector
import ch.vitomaiocchi.navidromeclient.ui.util.rememberEntryValue
import ch.vitomaiocchi.navidromeclient.ui.util.rememberFlow
import ch.vitomaiocchi.navidromeclient.ui.util.rememberSettledQuery

private val AlbumColumns = 4

@Composable
internal fun AlbumsPage(page: AppPage.Albums, nav: AppNavigationViewModel, library: MediaLibrary) {
    val sortType = page.sortType
    val query = rememberSettledQuery(page.query.trim())
    val sort = remember(sortType, query) { AlbumList.Library(sortType, SortOrder.DESCENDING, query) }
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
        subheader = {
            Column {
                QueryField(page.query, onValueChange = { page.query = it })
                SortSelector(sortType, onSelect = { page.sortType = it })
            }
        },
    ) {
        items(albums.size) { i ->
            AlbumListItem(
                album = rememberEntryValue(albums[i]),
                library = library,
                showTitle = false,
                modifier = Modifier.aspectRatio(1f).padding(4.dp),
                onClick = { nav.pushPage(AppPage.Album(it.id)) },
            )
        }
    }
}
