package ch.vitomaiocchi.navidromeclient.ui.screens

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.shape.CircleShape
import ch.vitomaiocchi.navidromeclient.ui.util.ArtShape
import ch.vitomaiocchi.navidromeclient.ui.util.Cover
import ch.vitomaiocchi.navidromeclient.ui.util.SkeletonLine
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
import ch.vitomaiocchi.navidromeclient.ui.util.ReactionIndicators
import ch.vitomaiocchi.navidromeclient.ui.util.TrackListItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val RowCoverPixels = 128

private const val CellCoverPixels = 300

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
    offline: State<Set<String>>,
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
            trackRows(tracks, list, library, player, nav, offline)
        }

        AppPage.Settings -> {
            retain("settings")
            item(span = { GridItemSpan(maxLineSpan) }, contentType = "settings") {
                Text(
                    "placeholder settings page",
                    Modifier.padding(AppSizes.l),
                    style = AppTextStyles.detail,
                )
            }
        }

        is AppPage.Album -> {
            val list = TrackList.Album(page.albumId)
            val tracks = loaded("album_${page.albumId}", list, library) ?: return loading()
            trackRows(tracks, list, library, player, nav, offline)
        }

        is AppPage.Playlist -> {
            val list = TrackList.Playlist(page.playlistId)
            val tracks = loaded("playlist_${page.playlistId}", list, library) ?: return loading()
            trackRows(tracks, list, library, player, nav, offline)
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
        Box(Modifier.fillMaxWidth().padding(AppSizes.item), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = AppColors.muted)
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
    offline: State<Set<String>>,
) {
    rows(tracks, "track") { track, index ->
        TrackListItem(
            track = track,
            cover = rememberCover(track, library, RowCoverPixels),
            offline = track != null && track.id in offline.value,
            onClick = {
                if (track != null) player.play(list, index, track)
                nav.changePlayerState(PlayerSheet.Expanded)
            },
            onSwipe = { if (track != null) player.queueAdd(track) },
        )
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
private fun ItemCover(
    item: MediaItem?,
    library: MediaLibrary,
    icon: ImageVector,
    pixels: Int,
    modifier: Modifier,
    shape: Shape = ArtShape,
) {
    Cover(rememberCover(item, library, pixels), icon, modifier, shape)
}

@Composable
internal fun rememberCover(item: MediaItem?, library: MediaLibrary, pixels: Int): CoverArt {
    if (item == null || item.coverArt.isBlank()) return CoverArt.Missing
    val entry = remember(item.coverArt, library, pixels) { library.coverArt(item.coverArt, pixels) }
    return rememberEntry(entry) ?: CoverArt.Loading
}

@Composable
private fun ListRow(
    title: String?,
    subtitle: String?,
    cover: MediaItem?,
    icon: ImageVector,
    library: MediaLibrary,
    modifier: Modifier = Modifier,
    artSize: Dp = AppSizes.item,
    shape: Shape = ArtShape,
    trailing: (@Composable () -> Unit)? = null,
    below: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null,
) {
    Row(
        modifier
            .fillMaxWidth()
            .then(if (onClick == null) Modifier else Modifier.clickable(onClick = onClick))
            .padding(horizontal = AppSizes.m, vertical = AppSizes.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ItemCover(cover, library, icon, RowCoverPixels, Modifier.size(artSize), shape)
        Spacer(Modifier.width(AppSizes.m))
        Column(Modifier.weight(1f)) {
            if (title == null) {
                SkeletonLine(AppTextStyles.body, Modifier.fillMaxWidth(AppSizes.PROMINENT))
                SkeletonLine(AppTextStyles.detail, Modifier.fillMaxWidth(AppSizes.FADED))
            } else {
                Text(
                    title,
                    style = AppTextStyles.body,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (subtitle != null) {
                    Text(
                        subtitle,
                        style = AppTextStyles.detail,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (below != null) below()
            }
        }
        if (trailing != null) {
            Spacer(Modifier.width(AppSizes.s))
            trailing()
        }
    }
}

@Composable
private fun PlaylistRow(playlist: Playlist?, library: MediaLibrary, onClick: (Playlist) -> Unit) {
    ListRow(
        title = playlist?.name,
        subtitle = playlist?.let { "${it.songCount} songs" },
        cover = playlist,
        icon = AppIcons.QueueMusic,
        library = library,
        artSize = AppSizes.bar,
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
        shape = CircleShape,
        onClick = if (artist == null) null else { { onClick(artist) } },
        below = artist?.let { { ReactionIndicators(it.starred, it.userRating, Modifier.padding(top = AppSizes.xs)) } },
    )
}

@Composable
private fun AlbumCell(album: Album?, library: MediaLibrary, onClick: (Album) -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .then(if (album == null) Modifier else Modifier.clickable { onClick(album) })
            .padding(AppSizes.xs),
    ) {
        ItemCover(album, library, AppIcons.Album, CellCoverPixels, Modifier.fillMaxWidth().aspectRatio(1f))
        Spacer(Modifier.height(AppSizes.s))
        if (album == null) {
            SkeletonLine(AppTextStyles.body, Modifier.fillMaxWidth(AppSizes.PROMINENT))
        } else {
            Text(
                album.name,
                style = AppTextStyles.body,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                album.artist,
                style = AppTextStyles.detail,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            ReactionIndicators(album.starred, album.userRating, Modifier.padding(top = AppSizes.xs))
        }
    }
}
