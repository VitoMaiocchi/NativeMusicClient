package ch.vitomaiocchi.navidromeclient.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ch.vitomaiocchi.navidromeclient.interfaces.MediaLibrary
import ch.vitomaiocchi.navidromeclient.interfaces.Player
import ch.vitomaiocchi.navidromeclient.interfaces.types.Album
import ch.vitomaiocchi.navidromeclient.interfaces.types.Artist
import ch.vitomaiocchi.navidromeclient.interfaces.types.MediaItem
import ch.vitomaiocchi.navidromeclient.interfaces.types.Playlist
import ch.vitomaiocchi.navidromeclient.interfaces.types.Track
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.CoverArt
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.Entry
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.LazyList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.AbstractList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.AlbumList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.ArtistList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.PlaylistList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortOrder
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.TrackList
import ch.vitomaiocchi.navidromeclient.ui.AppNavigationViewModel
import ch.vitomaiocchi.navidromeclient.ui.AppPage
import ch.vitomaiocchi.navidromeclient.ui.PlayerSheet
import ch.vitomaiocchi.navidromeclient.ui.theme.AppColors
import ch.vitomaiocchi.navidromeclient.ui.theme.AppIcons
import ch.vitomaiocchi.navidromeclient.ui.theme.AppSizes
import ch.vitomaiocchi.navidromeclient.ui.theme.AppTextStyles
import kotlin.math.abs
import kotlin.time.Duration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val RowCoverPixels = 128

private const val CellCoverPixels = 300

private val SlowCoverScroll = 1000.dp

private const val CoverSettleFrames = 2

private const val QueryDelayMillis = 250L

private val loaderScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

private class PageLoad {
    var source: AbstractList<*>? = null
    var job: Job? = null
    var result by mutableStateOf<Pair<AbstractList<*>, LazyList<*>>?>(null)
}

private val pageLoads = mutableMapOf<String, PageLoad>()

internal fun LazyGridScope.content(
    page: AppPage,
    nav: AppNavigationViewModel,
    library: MediaLibrary,
    player: Player,
) {
    when (page) {
        AppPage.Playlists -> {
            val playlists = loaded("playlists", PlaylistList, library) ?: return loading()
            rows(playlists, "playlist") { playlist, _ ->
                PlaylistRow(playlist, library) { nav.pushPage(AppPage.Playlist(it.id)) }
            }
        }

        is AppPage.Albums -> {
            val albums = loaded("albums", page.libraryList(), library) ?: return loading()
            albumGrid(albums, nav, library)
        }

        is AppPage.Artists -> {
            val artists = loaded("artists", page.artistList(), library) ?: return loading()
            rows(artists, "artist") { artist, _ ->
                ArtistRow(artist, library) { nav.pushPage(AppPage.Artist(it.id)) }
            }
        }

        is AppPage.Tracks -> {
            val list = page.trackList()
            val tracks = loaded("tracks", list, library) ?: return loading()
            trackRows(tracks, list, library, player, nav)
        }

        AppPage.Settings -> {
            retain("settings")
            item(span = { GridItemSpan(maxLineSpan) }, contentType = "settings") {
                Text(
                    "placeholder settings page",
                    Modifier.padding(16.dp),
                    style = AppTextStyles.listSubtitle,
                )
            }
        }

        is AppPage.Album -> {
            val list = TrackList.Album(page.albumId)
            val tracks = loaded("album_${page.albumId}", list, library) ?: return loading()
            trackRows(tracks, list, library, player, nav)
        }

        is AppPage.Playlist -> {
            val list = TrackList.Playlist(page.playlistId)
            val tracks = loaded("playlist_${page.playlistId}", list, library) ?: return loading()
            trackRows(tracks, list, library, player, nav)
        }

        is AppPage.Artist -> {
            val albums = loaded("artist_${page.artistId}", AlbumList.Artist(page.artistId), library)
                ?: return loading()
            albumGrid(albums, nav, library)
        }
    }
}

private fun AppPage.SortableList.libraryList(): AlbumList.Library =
    AlbumList.Library(sortType, SortOrder.DESCENDING, query.trim())

private fun AppPage.SortableList.artistList(): ArtistList.Library =
    ArtistList.Library(sortType, SortOrder.DESCENDING, query.trim())

private fun AppPage.SortableList.trackList(): TrackList.Library =
    TrackList.Library(sortType, SortOrder.DESCENDING, query.trim())

@Suppress("UNCHECKED_CAST")
private fun <T : MediaItem> loaded(
    scope: String,
    source: AbstractList<T>,
    library: MediaLibrary,
): LazyList<T>? {
    retain(scope)
    val load = pageLoads.getOrPut(scope) { PageLoad() }
    val result = load.result
    if (result != null && result.first == source) return result.second as LazyList<T>
    if (load.source != source) {
        val settling = load.source != null
        load.source = source
        load.job?.cancel()
        load.job = loaderScope.launch {
            if (settling) delay(QueryDelayMillis)
            load.result = null
            library.getList(source).collect { load.result = source to it }
        }
    }
    return null
}

private fun retain(scope: String) {
    pageLoads.keys.filter { it != scope }.forEach { key ->
        pageLoads.remove(key)?.job?.cancel()
    }
}

private fun LazyGridScope.loading() {
    item(key = "loading", span = { GridItemSpan(maxLineSpan) }, contentType = "loading") {
        Box(Modifier.fillMaxWidth().padding(48.dp), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = AppColors.progressIndicators)
        }
    }
}

private fun <T : MediaItem> LazyGridScope.rows(
    list: LazyList<T>,
    prefix: String,
    content: @Composable (T?, Int) -> Unit,
) {
    items(
        count = list.size,
        key = { "${prefix}_$it" },
        span = { GridItemSpan(maxLineSpan) },
        contentType = { prefix },
    ) { index ->
        val entry = remember(list, index) { list[index] }
        content(rememberEntry(entry), index)
    }
}

private fun LazyGridScope.albumGrid(
    albums: LazyList<Album>,
    nav: AppNavigationViewModel,
    library: MediaLibrary,
) {
    items(count = albums.size, key = { "album_$it" }, contentType = { "album" }) { index ->
        val entry = remember(albums, index) { albums[index] }
        AlbumCell(rememberEntry(entry), library) { nav.pushPage(AppPage.Album(it.id)) }
    }
}

private fun LazyGridScope.trackRows(
    tracks: LazyList<Track>,
    list: TrackList,
    library: MediaLibrary,
    player: Player,
    nav: AppNavigationViewModel,
) {
    rows(tracks, "track") { track, index ->
        TrackRow(track, library) {
            player.play(list, index)
            nav.changePlayerState(PlayerSheet.Expanded)
        }
    }
}

private class CoverScrollGate {
    var position = 0f
}

private suspend fun CoverScrollGate.awaitSettled(threshold: Float) {
    var lastPosition = position
    var lastFrame = 0L
    var slowFrames = 0
    while (slowFrames < CoverSettleFrames) {
        withFrameNanos { now ->
            if (lastFrame != 0L) {
                val elapsed = (now - lastFrame).coerceAtLeast(1L)
                val speed = abs(position - lastPosition) * 1_000_000_000f / elapsed
                slowFrames = if (speed <= threshold) slowFrames + 1 else 0
            }
            lastPosition = position
            lastFrame = now
        }
    }
}

@Composable
private fun <T> rememberEntry(entry: Entry<T>): T? {
    var value by remember(entry) { mutableStateOf(entry.peek()) }
    LaunchedEffect(entry) {
        if (value == null) entry.observe().collect { if (it != null) value = it }
    }
    return value
}

@Composable
private fun Cover(
    item: MediaItem?,
    library: MediaLibrary,
    modifier: Modifier,
    corner: Dp,
    icon: ImageVector,
    pixels: Int,
) {
    val gate = remember(item?.coverArt) { CoverScrollGate() }
    val art = rememberCover(item, library, pixels, gate)
    Box(
        modifier
            .clip(RoundedCornerShape(corner))
            .onGloballyPositioned { gate.position = it.positionInWindow().y }
            .background(AppColors.placeholder),
        contentAlignment = Alignment.Center,
    ) {
        when (art) {
            is CoverArt.Ready -> Image(
                bitmap = art.bitmap.asImageBitmap(),
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )

            CoverArt.Missing -> Icon(
                icon,
                contentDescription = null,
                tint = AppColors.secondary,
                modifier = Modifier.fillMaxSize(0.4f),
            )

            CoverArt.Loading -> Unit
        }
    }
}

@Composable
private fun rememberCover(
    item: MediaItem?,
    library: MediaLibrary,
    pixels: Int,
    gate: CoverScrollGate,
): CoverArt {
    if (item == null || item.coverArt.isBlank()) return CoverArt.Missing
    val flow = remember(item.coverArt, library, pixels) { library.coverArt(item, pixels) }
    var art by remember(flow) { mutableStateOf<CoverArt>(CoverArt.Loading) }
    val threshold = with(LocalDensity.current) { SlowCoverScroll.toPx() }
    LaunchedEffect(flow, gate, threshold) {
        gate.awaitSettled(threshold)
        flow.collect { art = it }
    }
    return art
}

@Composable
private fun ListRow(
    title: String?,
    subtitle: String?,
    cover: MediaItem?,
    icon: ImageVector,
    library: MediaLibrary,
    modifier: Modifier = Modifier,
    artSize: Dp = AppSizes.trackAlbumArt,
    corner: Dp = AppSizes.trackArtCorner,
    trailing: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null,
) {
    Row(
        modifier
            .fillMaxWidth()
            .then(if (onClick == null) Modifier else Modifier.clickable(onClick = onClick))
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Cover(
            cover,
            library,
            Modifier.size(artSize),
            corner,
            icon,
            RowCoverPixels,
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            if (title == null) {
                Skeleton(Modifier.fillMaxWidth(0.45f))
                Spacer(Modifier.height(6.dp))
                Skeleton(Modifier.fillMaxWidth(0.3f), 10.dp)
            } else {
                Text(
                    title,
                    style = AppTextStyles.listTitle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (subtitle != null) {
                    Text(
                        subtitle,
                        style = AppTextStyles.listSubtitle,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        if (trailing != null) {
            Spacer(Modifier.width(8.dp))
            trailing()
        }
    }
}

@Composable
private fun TrackRow(track: Track?, library: MediaLibrary, onClick: () -> Unit) {
    ListRow(
        title = track?.title,
        subtitle = track?.artist,
        cover = track,
        icon = AppIcons.MusicNote,
        library = library,
        onClick = if (track == null) null else onClick,
        trailing = if (track == null) null else {
            {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (track.offline) {
                        Icon(
                            AppIcons.DownloadArrow,
                            contentDescription = "Available offline",
                            tint = AppColors.offlineAvailable,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                    }
                    Text(track.duration.shortLabel(), style = AppTextStyles.listSubtitle)
                }
            }
        },
    )
}

@Composable
private fun PlaylistRow(playlist: Playlist?, library: MediaLibrary, onClick: (Playlist) -> Unit) {
    ListRow(
        title = playlist?.name,
        subtitle = playlist?.let { "${it.songCount} songs" },
        cover = playlist,
        icon = AppIcons.QueueMusic,
        library = library,
        artSize = AppSizes.playlistAlbumArt,
        corner = AppSizes.playlistArtCorner,
        onClick = if (playlist == null) null else { { onClick(playlist) } },
    )
}

@Composable
private fun ArtistRow(artist: Artist?, library: MediaLibrary, onClick: (Artist) -> Unit) {
    ListRow(
        title = artist?.name,
        subtitle = null,
        cover = artist,
        icon = AppIcons.Artist,
        library = library,
        artSize = AppSizes.artistAlbumArt,
        corner = AppSizes.artistArtCorner,
        onClick = if (artist == null) null else { { onClick(artist) } },
    )
}

@Composable
private fun AlbumCell(album: Album?, library: MediaLibrary, onClick: (Album) -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .then(if (album == null) Modifier else Modifier.clickable { onClick(album) })
            .padding(4.dp),
    ) {
        Cover(
            album,
            library,
            Modifier.fillMaxWidth().aspectRatio(1f),
            AppSizes.albumArtCorner,
            AppIcons.Album,
            CellCoverPixels,
        )
        Spacer(Modifier.height(8.dp))
        if (album == null) {
            Skeleton(Modifier.fillMaxWidth(0.7f))
        } else {
            Text(
                album.name,
                style = AppTextStyles.listTitle,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                album.artist,
                style = AppTextStyles.listSubtitle,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun Skeleton(modifier: Modifier, height: Dp = 12.dp) {
    Box(modifier.height(height).clip(RoundedCornerShape(6.dp)).background(AppColors.placeholder))
}

private fun Duration.shortLabel(): String {
    val seconds = inWholeSeconds.coerceAtLeast(0)
    val hours = seconds / 3600
    val minutes = (seconds % 3600) / 60
    val rest = seconds % 60
    return if (hours > 0) "$hours:${minutes.pad()}:${rest.pad()}" else "$minutes:${rest.pad()}"
}

private fun Long.pad(): String = toString().padStart(2, '0')
