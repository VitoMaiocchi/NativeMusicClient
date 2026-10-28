package ch.vitomaiocchi.navidromeclient.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ch.vitomaiocchi.navidromeclient.interfaces.MediaLibrary
import ch.vitomaiocchi.navidromeclient.interfaces.types.Track
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.AbstractList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.AlbumList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.ArtistList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.PlaylistList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortType
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.TrackList
import ch.vitomaiocchi.navidromeclient.ui.theme.AppColors
import ch.vitomaiocchi.navidromeclient.ui.theme.AppTextStyles

/**
 * The settings tab: a plain readout of the offline cache the library reports. It shows
 * the configured priority lists with their used space, plus whatever is downloading now.
 * The cache behind the interface is still a placeholder, so the values are dummy zeros -
 * the page is here so the ui can be wired up before the downloader exists.
 */
internal const val SettingsPageTag = "settings-page"

@Composable
internal fun SettingsPage(library: MediaLibrary) {
    val cache by rememberFlow(library) { library.getOfflineCacheSize() }
        .collectAsState(initial = emptyList<Triple<AbstractList<*>, Int, Int>>())
    val downloading by rememberFlow(library) { library.currentlyDownloading() }
        .collectAsState(initial = Triple<Track?, Int, Int>(null, 0, 0))

    Surface(Modifier.fillMaxSize().testTag(SettingsPageTag), color = AppColors.background) {
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 8.dp,
                bottom = 24.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                Text(
                    "Settings",
                    modifier = Modifier.padding(bottom = 16.dp),
                    style = AppTextStyles.pageTitleBig,
                )
            }

            item { Text("Offline Cache", style = AppTextStyles.sectionTitle) }
            item {
                Text(
                    "${cache.sumOf { it.second }} items · ${cache.sumOf { it.third }} MB cached",
                    style = AppTextStyles.listSubtitle,
                )
            }
            item {
                Text(
                    "Configured cache priorities and the space they use.",
                    style = AppTextStyles.listSubtitle,
                )
            }
            if (cache.isEmpty()) {
                item { Text("No cache priorities configured.", style = AppTextStyles.listSubtitle) }
            } else {
                items(cache.size) { index ->
                    val (list, itemCount, megabytes) = cache[index]
                    CachePriorityRow(
                        label = list.cacheLabel(),
                        itemCount = itemCount,
                        megabytes = megabytes,
                    )
                }
            }

            item { Spacer(Modifier.height(8.dp)) }

            item { Text("Downloading", style = AppTextStyles.sectionTitle) }
            item {
                val (track, current, total) = downloading
                DownloadingRow(title = track?.title, current = current, total = total)
            }
        }
    }
}

@Composable
private fun CachePriorityRow(label: String, itemCount: Int, megabytes: Int) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            Modifier.weight(1f),
            style = AppTextStyles.listTitle,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            "$itemCount items · $megabytes MB",
            style = AppTextStyles.listSubtitle,
        )
    }
}

@Composable
private fun DownloadingRow(title: String?, current: Int, total: Int) {
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Text(
            title ?: "Nothing downloading",
            style = AppTextStyles.listTitle,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            if (total == 0) "Idle" else "$current / $total tracks",
            style = AppTextStyles.listSubtitle,
        )
    }
}

private fun AbstractList<*>.cacheLabel(): String = when (this) {
    is TrackList.Album -> "Album tracks"
    is TrackList.Playlist -> "Playlist tracks"
    is TrackList.Library -> "Tracks (${sortLabel(sortType)})"
    TrackList.Empty -> "Tracks"
    is AlbumList.Artist -> "Artist albums"
    is AlbumList.Library -> "Albums (${sortLabel(sortType)})"
    is ArtistList.Library -> "Artists (${sortLabel(sortType)})"
    PlaylistList -> "Playlists"
}

private fun sortLabel(type: SortType): String = type.name.replace('_', ' ').lowercase()
