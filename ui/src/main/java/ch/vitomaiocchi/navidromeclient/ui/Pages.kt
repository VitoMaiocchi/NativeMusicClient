package ch.vitomaiocchi.navidromeclient.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.paging.compose.collectAsLazyPagingItems
import kotlinx.coroutines.flow.Flow
import ch.vitomaiocchi.navidromeclient.interfaces.ImageSource
import ch.vitomaiocchi.navidromeclient.interfaces.MediaLibrary
import ch.vitomaiocchi.navidromeclient.interfaces.Player
import ch.vitomaiocchi.navidromeclient.interfaces.types.CoverArt
import ch.vitomaiocchi.navidromeclient.interfaces.types.SortOrder
import ch.vitomaiocchi.navidromeclient.interfaces.types.SortType
import ch.vitomaiocchi.navidromeclient.interfaces.types.Track
import ch.vitomaiocchi.navidromeclient.interfaces.types.TrackList
import ch.vitomaiocchi.navidromeclient.interfaces.types.TrackListItem
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first

// ---------- Navigation ----------

sealed interface AppPage {
    data object Playlists : AppPage
    data object Albums : AppPage
    data object Tracks : AppPage
    data object Search : AppPage
    data class Album(val albumId: String) : AppPage
    data class Playlist(val playlistId: String) : AppPage
    data class Artist(val artistId: String) : AppPage
}

class AppNavigationViewModel : ViewModel() {
    var pageStack by mutableStateOf<List<AppPage>>(listOf(AppPage.Playlists))
        private set
    var playerState by mutableStateOf(PlayerSheet.Collapsed)
        private set

    fun pushPage(page: AppPage) { pageStack = pageStack + page }
    fun popPage() { if (pageStack.size > 1) pageStack = pageStack.dropLast(1) }
    fun setRoot(page: AppPage) { pageStack = listOf(page) }
    fun changePlayerState(state: PlayerSheet) { playerState = state }
}

// ---------- Pages ----------

/** The backend sorts; the ui just has to ask for something. */
private val LibrarySort = TrackList.Library(SortType.MOST_PLAYED, SortOrder.DESCENDING)

@Composable
fun AppPageWidget(
    page: AppPage,
    nav: AppNavigationViewModel,
    library: MediaLibrary,
    imageSource: ImageSource,
    player: Player,
) {
    when (page) {
        AppPage.Playlists -> {
            val playlists by rememberFlow(library) { library.getPlaylists() }
                .collectAsState(emptyList())
            PageTemplate("Playlists", nav) {
                rows(playlists.size) { i ->
                    val playlist = playlists[i]
                    ListRow(
                        playlist.name,
                        "${playlist.songCount} songs",
                        rememberCoverArt(imageSource, playlist, ListCoverSize),
                    ) { nav.pushPage(AppPage.Playlist(playlist.id)) }
                }
            }
        }

        AppPage.Albums -> {
            val albums = rememberFlow(library) {
                library.getAlbums(SortType.MOST_PLAYED, SortOrder.DESCENDING)
            }.collectAsLazyPagingItems()
            PageTemplate("Albums", nav, columns = 4) {
                items(albums.itemCount) { i ->
                    albums[i]?.let { album ->
                        Tile(
                            album.name,
                            rememberCoverArt(imageSource, album, TileCoverSize),
                        ) { nav.pushPage(AppPage.Album(album.id)) }
                    }
                }
            }
        }

        AppPage.Tracks -> {
            val items by rememberFlow(library) { library.getTracks(LibrarySort) }
                .collectAsState(emptyList())
            val tracks = rememberTracks(items)
            PageTemplate("Top Tracks", nav) {
                rows(tracks.size) { i ->
                    val track = tracks[i]
                    ListRow(
                        track.title,
                        track.artist,
                        rememberCoverArt(imageSource, track, ListCoverSize),
                    ) { player.play(LibrarySort, i) }
                }
            }
        }

        AppPage.Search -> Surface(Modifier.fillMaxSize(), color = PageBackground) {
            Box(Modifier.fillMaxSize(), Alignment.Center) {
                Text("Page not implemented: Search", color = PageForeground)
            }
        }

        is AppPage.Album -> {
            val trackList = TrackList.Album(page.albumId)
            val album by rememberFlow(library, page.albumId) { library.album(page.albumId) }
                .collectAsState(initial = null)
            val items by rememberFlow(library, trackList) { library.getTracks(trackList) }
                .collectAsState(emptyList())
            val tracks = rememberTracks(items)
            PageTemplate(
                album?.name ?: "Album",
                nav,
                cover = album?.let { rememberCoverArt(imageSource, it, HeaderCoverSize) },
            ) {
                rows(tracks.size) { i ->
                    val track = tracks[i]
                    ListRow(
                        track.title,
                        track.artist,
                        rememberCoverArt(imageSource, track, ListCoverSize),
                    ) { player.play(trackList, i) }
                }
            }
        }

        is AppPage.Playlist -> {
            val trackList = TrackList.Playlist(page.playlistId)
            val playlist by rememberFlow(library, page.playlistId) { library.playlist(page.playlistId) }
                .collectAsState(initial = null)
            val items by rememberFlow(library, trackList) { library.getTracks(trackList) }
                .collectAsState(emptyList())
            val tracks = rememberTracks(items)
            PageTemplate(
                playlist?.name ?: "Playlist",
                nav,
                cover = playlist?.let { rememberCoverArt(imageSource, it, HeaderCoverSize) },
            ) {
                rows(tracks.size) { i ->
                    val track = tracks[i]
                    ListRow(
                        track.title,
                        track.artist,
                        rememberCoverArt(imageSource, track, ListCoverSize),
                    ) { player.play(trackList, i) }
                }
            }
        }

        is AppPage.Artist -> {
            val artist by rememberFlow(library, page.artistId) { library.artist(page.artistId) }
                .collectAsState(initial = null)
            val albums by rememberFlow(library, page.artistId) { library.artistAlbums(page.artistId) }
                .collectAsState(emptyList())
            PageTemplate(
                artist?.name ?: "Artist",
                nav,
                cover = artist?.let { rememberCoverArt(imageSource, it, HeaderCoverSize) },
                columns = 3,
            ) {
                items(albums.size) { i ->
                    val album = albums[i]
                    Tile(album.name, rememberCoverArt(imageSource, album, TileCoverSize)) {
                        nav.pushPage(AppPage.Album(album.id))
                    }
                }
            }
        }
    }
}

/**
 * The library hands back a fresh flow per call, so hold on to one: keying
 * [collectAsState] on a new instance every recomposition restarts collection
 * every recomposition, which the paged lists do not survive.
 */
@Composable
private fun <T> rememberFlow(vararg keys: Any?, producer: () -> Flow<T>): Flow<T> =
    remember(*keys) { producer() }

/** Fetches what each row stands for. Rows that have gone away are dropped. */
@Composable
private fun rememberTracks(items: List<TrackListItem>): List<Track> {
    var tracks by remember { mutableStateOf(emptyList<Track>()) }
    LaunchedEffect(items) {
        tracks = coroutineScope {
            items.map { item -> async { item.fetch().first() } }.awaitAll().filterNotNull()
        }
    }
    return tracks
}

// ---------- Building blocks ----------

/** Soft pastel page background. */
private val PageBackground = Color(0xFFF3EEDF) // warm cream
private val PageForeground = Color(0xFF3A3A3A) // dark text, readable on pastels
private val PageForegroundMuted = Color(0xFF6B6558)

private fun LazyGridScope.rows(count: Int, content: @Composable (Int) -> Unit) =
    items(count, span = { GridItemSpan(maxLineSpan) }) { content(it) }

private val ListCoverSize = 48.dp
private val TileCoverSize = 160.dp
private val HeaderCoverSize = 320.dp

@Composable
private fun ListRow(
    title: String,
    subtitle: String? = null,
    cover: Flow<CoverArt>? = null,
    onClick: (() -> Unit)? = null,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(enabled = onClick != null) { onClick?.invoke() }
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (cover != null) {
            CoverArtView(cover, Modifier.size(ListCoverSize))
            Spacer(Modifier.width(12.dp))
        }
        Column {
            Text(title, color = PageForeground, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = PageForegroundMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun Tile(label: String, cover: Flow<CoverArt>, onClick: () -> Unit) {
    Column(
        Modifier.padding(4.dp).clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        CoverArtView(
            cover,
            Modifier.fillMaxWidth().aspectRatio(1f),
            corner = 8.dp,
            contentDescription = label,
        )
        Text(
            label,
            Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
            color = PageForeground,
            style = MaterialTheme.typography.bodySmall,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Scrolling page with a header (optional cover + title) and a pinned top bar that fades in on scroll. */
@Composable
private fun PageTemplate(
    title: String,
    nav: AppNavigationViewModel,
    cover: Flow<CoverArt>? = null,
    columns: Int = 1,
    content: LazyGridScope.() -> Unit,
) {
    val gridState = rememberLazyGridState()
    val topInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val barHeight = topInset + 56.dp
    val background = PageBackground

    // Rough stand-in for the Flutter "title passed under the bar" measurement.
    val fade by remember {
        derivedStateOf {
            if (gridState.firstVisibleItemIndex > 0) 1f
            else (gridState.firstVisibleItemScrollOffset / 300f).coerceIn(0f, 1f)
        }
    }

    Surface(Modifier.fillMaxSize(), color = background) {
        Box {
            LazyVerticalGrid(
                columns = GridCells.Fixed(columns),
                modifier = Modifier.fillMaxSize(),
                state = gridState,
                contentPadding = PaddingValues(top = barHeight),
            ) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                        if (cover != null) {
                            CoverArtView(
                                cover,
                                Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 56.dp)
                                    .aspectRatio(1f),
                                corner = 12.dp,
                                contentDescription = title,
                            )
                        }
                        Text(
                            title,
                            Modifier.fillMaxWidth().padding(vertical = 16.dp),
                            color = PageForeground,
                            style = if (cover != null) MaterialTheme.typography.titleLarge
                            else MaterialTheme.typography.headlineLarge,
                            textAlign = if (cover != null) TextAlign.Center else TextAlign.Start,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                content()
            }

            Row(
                Modifier
                    .fillMaxWidth()
                    .height(barHeight)
                    .background(background.copy(alpha = fade))
                    .padding(top = topInset),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (nav.pageStack.size > 1) {
                    IconButton(onClick = nav::popPage) { Text("←", color = PageForeground) }
                } else Spacer(Modifier.width(16.dp))
                Text(
                    title,
                    Modifier.alpha(fade),
                    color = PageForeground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
