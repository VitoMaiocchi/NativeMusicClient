package ch.vitomaiocchi.navidromeclient.ui.screens

import android.content.Context
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import ch.vitomaiocchi.navidromeclient.interfaces.MediaLibrary
import ch.vitomaiocchi.navidromeclient.interfaces.types.Playlist
import ch.vitomaiocchi.navidromeclient.interfaces.types.Track
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.AbstractList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.AlbumList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.ArtistList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.Connection
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.PlaylistList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortOrder
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortType
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.TrackList
import ch.vitomaiocchi.navidromeclient.ui.theme.AppColors
import ch.vitomaiocchi.navidromeclient.ui.theme.AppIcons
import ch.vitomaiocchi.navidromeclient.ui.theme.AppSizes
import ch.vitomaiocchi.navidromeclient.ui.theme.AppTextStyles
import ch.vitomaiocchi.navidromeclient.ui.util.Chip
import ch.vitomaiocchi.navidromeclient.ui.util.Cover
import ch.vitomaiocchi.navidromeclient.ui.util.OfflineBadge
import ch.vitomaiocchi.navidromeclient.ui.util.SkeletonLine
import java.util.Locale

private const val SettingsCoverPixels = 128
private const val WholePlaylist = 10_000
private const val PreferencesName = "offline_downloads"
private const val PlaylistsKey = "playlists"
private const val StorageKey = "storage_megabytes"
private const val MegabytesPerGigabyte = 1024
private val StorageSteps = listOf(512, 1024, 2048, 4096, 8192, 16384, 32768, 65536, 131072)
private val TrackSteps = listOf(0, 10, 25, 50, 100, 150, 200, 300, 500, 750, 1000, 1500, 2000, 3000, 5000, 10000)
private val AlbumSteps = listOf(0, 5, 10, 15, 20, 30, 50, 75, 100, 150, 200, 300, 500, 1000)
private val ArtistSteps = listOf(0, 1, 2, 3, 5, 10, 15, 20, 30, 50, 100, 200)
private val SourceSorts = listOf(
    SortType.STARRED_DATE,
    SortType.TOP_RATED,
    SortType.MOST_PLAYED,
    SortType.RECENTLY_LISTENED,
    SortType.RECENTLY_ADDED,
)

private enum class SourceKind(val title: String, val unit: String, val steps: List<Int>) {
    Tracks("Tracks", "tracks", TrackSteps),
    Albums("Albums", "albums", AlbumSteps),
    Artists("Artists", "artists", ArtistSteps),
}

private data class OfflineSource(val kind: SourceKind, val sort: SortType) {
    val key: String get() = "${kind.name}_${sort.name}"

    val list: AbstractList<*>
        get() = when (kind) {
            SourceKind.Tracks -> TrackList.Library(sort, SortOrder.DESCENDING, "")
            SourceKind.Albums -> AlbumList.Library(sort, SortOrder.DESCENDING, "")
            SourceKind.Artists -> ArtistList.Library(sort, SortOrder.DESCENDING, "")
        }

    val label: String
        get() = when (sort) {
            SortType.STARRED_DATE -> "Liked"
            SortType.TOP_RATED -> "Top rated"
            SortType.MOST_PLAYED -> "Most played"
            SortType.RECENTLY_LISTENED -> "Last played"
            SortType.RECENTLY_ADDED -> "Newest"
        }
}

private val OfflineSources = SourceKind.entries.flatMap { kind -> SourceSorts.map { OfflineSource(kind, it) } }
private val LikedTracks = OfflineSource(SourceKind.Tracks, SortType.STARRED_DATE)

private class OfflinePreferences(context: Context) {
    private val prefs = context.getSharedPreferences(PreferencesName, Context.MODE_PRIVATE)

    var counts by mutableStateOf(OfflineSources.associateWith { prefs.getInt(it.key, 0) })
        private set
    var playlists by mutableStateOf(prefs.getStringSet(PlaylistsKey, null)?.toSet() ?: emptySet())
        private set
    var storage by mutableIntStateOf(prefs.getInt(StorageKey, StorageSteps[3]))
        private set

    fun setCount(source: OfflineSource, count: Int, library: MediaLibrary) {
        counts = counts + (source to count)
        save(library)
    }

    fun setPlaylist(id: String, enabled: Boolean, library: MediaLibrary) {
        playlists = if (enabled) playlists + id else playlists - id
        save(library)
    }

    fun setStorage(megabytes: Int, library: MediaLibrary) {
        storage = megabytes
        save(library)
    }

    private fun save(library: MediaLibrary) {
        prefs.edit().apply {
            counts.forEach { (source, count) -> putInt(source.key, count) }
            putStringSet(PlaylistsKey, playlists)
            putInt(StorageKey, storage)
        }.apply()
        library.setOfflineCacheSize(sizes(), storage)
    }

    private fun sizes(): List<Pair<AbstractList<*>, Int>> = buildList {
        add(LikedTracks.list to counts.getValue(LikedTracks))
        playlists.sorted().forEach { add(TrackList.Playlist(it) to WholePlaylist) }
        OfflineSources.filter { it != LikedTracks }.forEach { add(it.list to counts.getValue(it)) }
    }
}

private data class Usage(val items: Int, val megabytes: Int)

internal fun LazyGridScope.settings(library: MediaLibrary) {
    item(key = "status", span = { GridItemSpan(maxLineSpan) }, contentType = "status") {
        DownloadStatus(library)
    }
    item(key = "offline", span = { GridItemSpan(maxLineSpan) }, contentType = "offline") {
        OfflineSettings(library)
    }
}

@Composable
private fun OfflineSettings(library: MediaLibrary) {
    val context = LocalContext.current.applicationContext
    val prefs = remember(context) { OfflinePreferences(context) }
    val sizes = remember(library) { library.getOfflineCacheSize() }.collectAsState(emptyList())
    val usage = remember(sizes) {
        derivedStateOf { sizes.value.associate { (list, items, megabytes) -> list to Usage(items, megabytes) } }
    }

    Column(Modifier.fillMaxWidth()) {
        SectionHeading("Storage")
        Storage(prefs, usage, library)
        SourceKind.entries.forEach { kind ->
            SectionHeading(kind.title)
            OfflineSources.filter { it.kind == kind }.forEach { source ->
                SourceRow(source, prefs, usage, library)
            }
        }
        SectionHeading("Playlists")
        PlaylistRows(prefs, usage, library)
        Spacer(Modifier.height(AppSizes.xl))
    }
}

@Composable
private fun SectionHeading(title: String) {
    Text(
        title.uppercase(),
        style = AppTextStyles.overline,
        modifier = Modifier.padding(start = AppSizes.m, end = AppSizes.m, top = AppSizes.xl, bottom = AppSizes.xs),
    )
}

@Composable
private fun DownloadStatus(library: MediaLibrary) {
    val connection by library.connection.collectAsState()
    val offlineTracks = library.offlineTracks.collectAsState()
    val offlineCount by remember(offlineTracks) { derivedStateOf { offlineTracks.value.size } }
    val download by remember(library) { library.currentlyDownloading() }.collectAsState(Triple(null, 0, 0))
    val (track, done, total) = download
    val fraction = if (total > 0) done.toFloat() / total else 0f
    val progress by animateFloatAsState(fraction, tween(AppSizes.ANIMATION_MILLIS))

    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = AppSizes.m, vertical = AppSizes.s)
            .clip(RoundedCornerShape(AppSizes.m))
            .drawBehind {
                drawRect(AppColors.surface)
                if (track != null) drawRect(AppColors.surfaceBright, size = size.copy(width = size.width * progress))
            }
            .padding(AppSizes.m),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(AppSizes.s)
                    .clip(CircleShape)
                    .background(connection.color()),
            )
            Spacer(Modifier.width(AppSizes.s))
            Text(connection.label(), style = AppTextStyles.detail, modifier = Modifier.weight(1f))
            OfflineBadge(AppSizes.m)
            Spacer(Modifier.width(AppSizes.xs))
            Text("$offlineCount offline", style = AppTextStyles.detail)
        }
        Spacer(Modifier.height(AppSizes.m))
        when {
            track != null -> DownloadingTrack(track, done, total, library)
            total > 0 && done >= total -> StatusLine("All downloads complete") { OfflineBadge(AppSizes.xl) }
            connection != Connection.ONLINE -> StatusLine("Downloads paused") { PendingIcon() }
            else -> StatusLine("Nothing downloading") { PendingIcon() }
        }
    }
}

@Composable
private fun DownloadingTrack(track: Track, done: Int, total: Int, library: MediaLibrary) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Cover(rememberCover(track, library, SettingsCoverPixels), AppIcons.MusicNote, Modifier.size(AppSizes.item))
        Spacer(Modifier.width(AppSizes.m))
        Column(Modifier.weight(1f)) {
            Text(track.title, style = AppTextStyles.body, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(track.artist, style = AppTextStyles.detail, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(AppSizes.s))
        Column(horizontalAlignment = Alignment.End) {
            Text("${(done + 1).coerceAtMost(total)} of $total", style = AppTextStyles.detail.copy(color = AppColors.primary))
            Text("Downloading", style = AppTextStyles.detail)
        }
    }
}

@Composable
private fun PendingIcon() {
    Icon(AppIcons.DownloadArrow, contentDescription = null, tint = AppColors.muted, modifier = Modifier.size(AppSizes.xl))
}

@Composable
private fun StatusLine(text: String, icon: @Composable () -> Unit) {
    Row(Modifier.height(AppSizes.item), verticalAlignment = Alignment.CenterVertically) {
        icon()
        Spacer(Modifier.width(AppSizes.m))
        Text(text, style = AppTextStyles.body)
    }
}

@Composable
private fun Storage(prefs: OfflinePreferences, usage: State<Map<AbstractList<*>, Usage>>, library: MediaLibrary) {
    val used by remember(usage) { derivedStateOf { usage.value.values.sumOf { it.megabytes } } }
    val fraction = (used.toFloat() / prefs.storage).coerceIn(0f, 1f)

    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(horizontal = AppSizes.m), verticalAlignment = Alignment.Bottom) {
            Text(megabytes(used), style = AppTextStyles.title)
            Spacer(Modifier.width(AppSizes.xs))
            Text("of ${megabytes(prefs.storage)} used", style = AppTextStyles.detail)
        }
        Spacer(Modifier.height(AppSizes.s))
        Box(
            Modifier
                .padding(horizontal = AppSizes.m)
                .fillMaxWidth()
                .height(AppSizes.xs)
                .clip(CircleShape)
                .drawBehind {
                    drawRect(AppColors.surface)
                    drawRect(AppColors.offlineAvailable, size = size.copy(width = size.width * fraction))
                },
        )
        Spacer(Modifier.height(AppSizes.m))
        Row(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = AppSizes.m),
            horizontalArrangement = Arrangement.spacedBy(AppSizes.s),
        ) {
            StorageSteps.forEach { step ->
                Chip(megabytes(step), selected = step == prefs.storage) { prefs.setStorage(step, library) }
            }
        }
    }
}

@Composable
private fun SourceRow(
    source: OfflineSource,
    prefs: OfflinePreferences,
    usages: State<Map<AbstractList<*>, Usage>>,
    library: MediaLibrary,
) {
    val usageState = remember(source, usages) { derivedStateOf { usages.value[source.list] } }
    val usage = usageState.value
    val count = prefs.counts.getValue(source)
    val steps = source.kind.steps
    val index = steps.indexOfLast { it <= count }.coerceAtLeast(0)

    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = AppSizes.m, end = AppSizes.xs, top = AppSizes.xs, bottom = AppSizes.xs)
            .height(AppSizes.item),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(source.label, style = AppTextStyles.body, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                when {
                    count == 0 -> "Off"
                    usage == null -> "Up to $count ${source.kind.unit}"
                    else -> "${usage.items} of $count ${source.kind.unit} · ${megabytes(usage.megabytes)}"
                },
                style = AppTextStyles.detail,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        StepButton(AppIcons.Remove, "Fewer", enabled = index > 0) {
            prefs.setCount(source, steps[index - 1], library)
        }
        Text(
            if (count == 0) "Off" else count.toString(),
            style = AppTextStyles.body,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(min = AppSizes.control),
        )
        StepButton(AppIcons.Add, "More", enabled = index < steps.lastIndex) {
            prefs.setCount(source, steps[index + 1], library)
        }
    }
}

@Composable
private fun StepButton(icon: ImageVector, description: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .size(AppSizes.item)
            .clip(CircleShape)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(AppSizes.xl + AppSizes.s)
                .clip(CircleShape)
                .background(AppColors.surface),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                icon,
                contentDescription = description,
                tint = if (enabled) AppColors.primary else AppColors.muted,
                modifier = Modifier.size(AppSizes.l),
            )
        }
    }
}

@Composable
private fun PlaylistRows(prefs: OfflinePreferences, usage: State<Map<AbstractList<*>, Usage>>, library: MediaLibrary) {
    val playlists by remember(library) { library.getList(PlaylistList) }.collectAsState(null)
    val list = playlists
    Column(Modifier.fillMaxWidth()) {
        when {
            list == null -> repeat(3) { PlaylistToggle(null, prefs, usage, library) }
            list.size == 0 -> Text(
                "No playlists",
                style = AppTextStyles.detail,
                modifier = Modifier.padding(horizontal = AppSizes.m, vertical = AppSizes.s),
            )
            else -> for (index in 0 until list.size) {
                val entry = remember(list, index) { list[index] }
                PlaylistToggle(rememberEntry(entry), prefs, usage, library)
            }
        }
    }
}

@Composable
private fun PlaylistToggle(
    playlist: Playlist?,
    prefs: OfflinePreferences,
    usages: State<Map<AbstractList<*>, Usage>>,
    library: MediaLibrary,
) {
    val enabled = playlist != null && playlist.id in prefs.playlists
    val downloadedState = remember(playlist?.id, usages) {
        derivedStateOf { playlist?.let { usages.value[TrackList.Playlist(it.id)] } }
    }
    val downloaded = downloadedState.value

    Row(
        Modifier
            .fillMaxWidth()
            .clickable(enabled = playlist != null) { prefs.setPlaylist(playlist!!.id, !enabled, library) }
            .padding(horizontal = AppSizes.m, vertical = AppSizes.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Cover(rememberCover(playlist, library, SettingsCoverPixels), AppIcons.QueueMusic, Modifier.size(AppSizes.item))
        Spacer(Modifier.width(AppSizes.m))
        Column(Modifier.weight(1f)) {
            if (playlist == null) {
                SkeletonLine(AppTextStyles.body, Modifier.fillMaxWidth(AppSizes.PROMINENT))
                SkeletonLine(AppTextStyles.detail, Modifier.fillMaxWidth(AppSizes.FADED))
            } else {
                Text(playlist.name, style = AppTextStyles.body, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    if (enabled && downloaded != null) {
                        "${downloaded.items} of ${playlist.songCount} songs · ${megabytes(downloaded.megabytes)}"
                    } else {
                        "${playlist.songCount} songs"
                    },
                    style = AppTextStyles.detail,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.width(AppSizes.s))
        Switch(
            checked = enabled,
            onCheckedChange = { checked -> playlist?.let { prefs.setPlaylist(it.id, checked, library) } },
            enabled = playlist != null,
            colors = SwitchDefaults.colors(
                checkedThumbColor = AppColors.background,
                checkedTrackColor = AppColors.offlineAvailable,
                checkedBorderColor = AppColors.offlineAvailable,
                uncheckedThumbColor = AppColors.secondary,
                uncheckedTrackColor = AppColors.surface,
                uncheckedBorderColor = AppColors.muted,
            ),
        )
    }
}

private fun Connection.label(): String = when (this) {
    Connection.ONLINE -> "Online"
    Connection.OFFLINE -> "No network"
    Connection.SERVER_UNREACHABLE -> "Server unreachable"
}

private fun Connection.color() = when (this) {
    Connection.ONLINE -> AppColors.offlineAvailable
    Connection.OFFLINE -> AppColors.muted
    Connection.SERVER_UNREACHABLE -> AppColors.destructive
}

private fun megabytes(value: Int): String =
    if (value < MegabytesPerGigabyte) {
        "$value MB"
    } else {
        val gigabytes = value.toFloat() / MegabytesPerGigabyte
        if (gigabytes % 1f == 0f) "${gigabytes.toInt()} GB" else String.format(Locale.US, "%.1f GB", gigabytes)
    }
