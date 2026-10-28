package ch.vitomaiocchi.navidromeclient.ui.screens

import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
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
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortOrder
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortType
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.TrackList
import ch.vitomaiocchi.navidromeclient.ui.theme.AppColors
import ch.vitomaiocchi.navidromeclient.ui.theme.AppIcons
import ch.vitomaiocchi.navidromeclient.ui.theme.AppTextStyles

/**
 * The settings tab: the offline cache the library reports, plus the editor that decides
 * which lists it fills. Every entry is a priority, so the order shown is the order the
 * cache would fill them, and each row names the list it caches, how much of it is
 * downloaded and what is downloading right now.
 *
 * Adding a list is a two step pick: what to cache (tracks, albums, playlists), then - for
 * the two kinds that are sorted - which slice of it, so "starred tracks" and "top rated
 * albums" are one entry each. The whole priority list is handed to
 * [MediaLibrary.setOfflineCacheSize] on every edit, because that is the only shape the
 * interface offers. The cache behind it is still a placeholder, so every count comes back
 * as a dummy zero - the page exists so the ui is wired up before the downloader does.
 */
internal const val SettingsPageTag = "settings-page"

internal const val AddCacheListButtonTag = "settings-add-cache-list"

internal const val AddCacheListDialogTag = "settings-add-cache-list-dialog"

/** How many items each priority asks the cache for. Not editable yet. */
private const val DefaultListLimit = 50

/** The space the cache may use overall, in MB. Not editable yet. */
private const val DefaultGlobalMaxMb = 4096

/** Newest first, which is what a cache wants to fill first. */
private val CacheSortOrder = SortOrder.DESCENDING

@Composable
internal fun SettingsPage(library: MediaLibrary) {
    val cache by rememberFlow(library) { library.getOfflineCacheSize() }
        .collectAsState(initial = emptyList<Triple<AbstractList<*>, Int, Int>>())
    val downloading by rememberFlow(library) { library.currentlyDownloading() }
        .collectAsState(initial = Triple<Track?, Int, Int>(null, 0, 0))

    var addingList by rememberSaveable { mutableStateOf(false) }

    // The reported cache is the only read the interface offers, so it is what the editor
    // starts from: an add appends one priority to the lists already configured, a remove
    // sends the same lists without that one.
    val priorities = cache.map { (list, _, _) -> list to DefaultListLimit }

    fun configure(lists: List<Pair<AbstractList<*>, Int>>) =
        library.setOfflineCacheSize(lists, DefaultGlobalMaxMb)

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
                    "Cache priorities are filled from the top down.",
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
                        limit = DefaultListLimit,
                        megabytes = megabytes,
                        onRemove = { configure(priorities.filterNot { it.first == list }) },
                    )
                }
            }

            item {
                TextButton(
                    onClick = { addingList = true },
                    modifier = Modifier.testTag(AddCacheListButtonTag),
                ) {
                    Icon(
                        AppIcons.Add,
                        contentDescription = null,
                        tint = AppColors.textPrimary,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("Add list", style = AppTextStyles.listTitle)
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

    if (addingList) {
        AddCacheListDialog(
            configured = cache.mapTo(mutableSetOf()) { it.first },
            onDismiss = { addingList = false },
            onAdd = { list ->
                addingList = false
                if (priorities.none { it.first == list }) configure(priorities + (list to DefaultListLimit))
            },
        )
    }
}

/**
 * The add flow: a kind of list first, then - for tracks and albums - the sort that names
 * the slice to cache. A playlist list is one answer, so picking it adds it straight away.
 * Entries already on the page are drawn as taken, so nothing is queued twice.
 */
@Composable
private fun AddCacheListDialog(
    configured: Set<AbstractList<*>>,
    onDismiss: () -> Unit,
    onAdd: (AbstractList<*>) -> Unit,
) {
    var kind by remember { mutableStateOf<CacheListKind?>(null) }
    val chosen = kind

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag(AddCacheListDialogTag),
        containerColor = AppColors.surface,
        title = {
            Text(
                if (chosen == null) "Add cache list" else "Sort ${chosen.label.lowercase()} by",
                style = AppTextStyles.pageTitle,
            )
        },
        text = {
            Column {
                if (chosen == null) {
                    CacheListKind.entries.forEach { choice ->
                        ChoiceRow(
                            label = choice.label,
                            enabled = choice != CacheListKind.Playlists || PlaylistList !in configured,
                            onClick = {
                                if (choice == CacheListKind.Playlists) onAdd(PlaylistList) else kind = choice
                            },
                        )
                    }
                } else {
                    SortType.entries.forEach { sort ->
                        val list = cacheList(chosen, sort)
                        ChoiceRow(
                            label = sort.choiceLabel(),
                            enabled = list !in configured,
                            onClick = { onAdd(list) },
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { if (chosen == null) onDismiss() else kind = null }) {
                Text(if (chosen == null) "Cancel" else "Back", color = AppColors.textPrimary)
            }
        },
    )
}

@Composable
private fun ChoiceRow(label: String, enabled: Boolean, onClick: () -> Unit) {
    Text(
        label,
        Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 12.dp),
        style = if (enabled) AppTextStyles.listTitle else AppTextStyles.listSubtitle,
    )
}

@Composable
private fun CachePriorityRow(
    label: String,
    itemCount: Int,
    limit: Int,
    megabytes: Int,
    onRemove: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                label,
                style = AppTextStyles.listTitle,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text("$itemCount / $limit items · $megabytes MB", style = AppTextStyles.listSubtitle)
        }
        IconButton(onClick = onRemove) {
            Icon(
                AppIcons.Close,
                contentDescription = "Remove $label",
                tint = AppColors.textSecondary,
                modifier = Modifier.size(18.dp),
            )
        }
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

/** The kinds of list the editor offers: the ones that hold audio. */
private enum class CacheListKind(val label: String) {
    Tracks("Tracks"),
    Albums("Albums"),
    Playlists("Playlists"),
}

private fun cacheList(kind: CacheListKind, sortType: SortType): AbstractList<*> = when (kind) {
    CacheListKind.Tracks -> TrackList.Library(sortType, CacheSortOrder, "")
    CacheListKind.Albums -> AlbumList.Library(sortType, CacheSortOrder, "")
    CacheListKind.Playlists -> PlaylistList
}

private fun SortType.choiceLabel(): String = when (this) {
    SortType.RECENTLY_ADDED -> "Recently added"
    SortType.RECENTLY_LISTENED -> "Recently listened"
    SortType.TOP_RATED -> "Top rated"
    SortType.STARRED_DATE -> "Starred"
    SortType.MOST_PLAYED -> "Most played"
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

private fun sortLabel(type: SortType): String = type.choiceLabel().lowercase()
