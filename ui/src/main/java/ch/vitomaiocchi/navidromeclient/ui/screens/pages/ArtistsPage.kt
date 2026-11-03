/*
Type II File
Both humans and (AI/autonomous agents) may modify this file.
However all AI changes must be kept to an absolute minimum.
AI agents may not write or modify any comments. Any AI code
must be written in a way where it is understandable without comments.
*/

package ch.vitomaiocchi.navidromeclient.ui.screens.pages

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import ch.vitomaiocchi.navidromeclient.interfaces.MediaLibrary
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.ArtistList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortOrder
import ch.vitomaiocchi.navidromeclient.ui.AppNavigationViewModel
import ch.vitomaiocchi.navidromeclient.ui.AppPage
import ch.vitomaiocchi.navidromeclient.ui.util.ArtistListItem
import ch.vitomaiocchi.navidromeclient.ui.util.LoadingPage
import ch.vitomaiocchi.navidromeclient.ui.util.PageTemplate
import ch.vitomaiocchi.navidromeclient.ui.util.QueryField
import ch.vitomaiocchi.navidromeclient.ui.util.SortSelector
import ch.vitomaiocchi.navidromeclient.ui.util.rememberEntryValue
import ch.vitomaiocchi.navidromeclient.ui.util.rememberFlow
import ch.vitomaiocchi.navidromeclient.ui.util.rememberSettledQuery
import ch.vitomaiocchi.navidromeclient.ui.util.rows

@Composable
internal fun ArtistsPage(page: AppPage.Artists, nav: AppNavigationViewModel, library: MediaLibrary) {
    val sortType = page.sortType
    val query = rememberSettledQuery(page.query.trim())
    val sort = remember(sortType, query) { ArtistList.Library(sortType, SortOrder.DESCENDING, query) }
    val loaded by rememberFlow(library, sort) { library.getList(sort) }
        .collectAsState(initial = null)
    val artists = loaded
    if (artists == null) {
        LoadingPage()
        return
    }

    PageTemplate(
        "Artists",
        nav,
        library,
        subheader = {
            Column {
                QueryField(page.query, onValueChange = { page.query = it })
                SortSelector(sortType, onSelect = { page.sortType = it })
            }
        },
    ) {
        rows(artists.size) { i ->
            ArtistListItem(
                artist = rememberEntryValue(artists[i]),
                library = library,
                onClick = { nav.pushPage(AppPage.Artist(it.id)) },
            )
        }
    }
}
