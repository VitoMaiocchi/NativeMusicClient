package ch.vitomaiocchi.navidromeclient.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import ch.vitomaiocchi.navidromeclient.interfaces.MediaLibrary
import ch.vitomaiocchi.navidromeclient.interfaces.Player
import ch.vitomaiocchi.navidromeclient.ui.AppNavigationViewModel
import ch.vitomaiocchi.navidromeclient.ui.AppPage
import ch.vitomaiocchi.navidromeclient.ui.theme.AppTextStyles

internal fun LazyGridScope.content(
    page: AppPage,
    nav: AppNavigationViewModel,
    library: MediaLibrary,
    player: Player,
) {
    if (page is AppPage.SortableList) {
        item(key = "query", span = { GridItemSpan(maxLineSpan) }, contentType = "filter") {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text("Query", style = AppTextStyles.listTitle)
                Text(page.query.ifBlank { "All" }, style = AppTextStyles.listTitle)
            }
        }

        item(key = "sort", span = { GridItemSpan(maxLineSpan) }, contentType = "filter") {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text("Sort by", style = AppTextStyles.listTitle)
                Text(page.sortType.toString(), style = AppTextStyles.listTitle)
            }
        }
    }

    item(key = "albums_title", span = { GridItemSpan(maxLineSpan) }, contentType = "section") {
        Text("Albums", Modifier.padding(16.dp), style = AppTextStyles.listTitle)
    }

    items(6, key = { "album_$it" }, contentType = { "album_card" }) {
        Text("Album $it", Modifier.padding(8.dp), style = AppTextStyles.listTitle)
    }

    item(key = "tracks_title", span = { GridItemSpan(maxLineSpan) }, contentType = "section") {
        Text("Tracks", Modifier.padding(16.dp), style = AppTextStyles.listTitle)
    }

    items(
        count = 20000,
        key = { "track_$it" },
        span = { GridItemSpan(maxLineSpan) },
        contentType = { "track" },
    ) {
        Text("Track $it", Modifier.padding(16.dp), style = AppTextStyles.listTitle)
    }
}