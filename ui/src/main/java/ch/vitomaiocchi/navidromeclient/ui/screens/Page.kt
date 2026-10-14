package ch.vitomaiocchi.navidromeclient.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ch.vitomaiocchi.navidromeclient.interfaces.MediaLibrary
import ch.vitomaiocchi.navidromeclient.interfaces.Player
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortOrder
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortType
import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Track
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.TrackList
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.Entry
import ch.vitomaiocchi.navidromeclient.ui.theme.AppColors
import ch.vitomaiocchi.navidromeclient.ui.theme.AppSizes
import ch.vitomaiocchi.navidromeclient.ui.theme.AppTextStyles
import ch.vitomaiocchi.navidromeclient.ui.AppNavigationViewModel
import ch.vitomaiocchi.navidromeclient.ui.AppPage
import ch.vitomaiocchi.navidromeclient.ui.PlayerSheet
import ch.vitomaiocchi.navidromeclient.ui.theme.AppIcons
import ch.vitomaiocchi.navidromeclient.ui.util.AlbumArt
import ch.vitomaiocchi.navidromeclient.ui.util.AlbumArtBlurred
import ch.vitomaiocchi.navidromeclient.ui.util.CoverModel
import ch.vitomaiocchi.navidromeclient.ui.util.ListItem
import ch.vitomaiocchi.navidromeclient.ui.util.PlaceholderArt
import ch.vitomaiocchi.navidromeclient.ui.util.TrackTile
import ch.vitomaiocchi.navidromeclient.ui.util.cover
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow

/** The backend sorts; the ui just has to ask for something. */
private val LibrarySort = TrackList.Library(SortType.TOP_RATED, SortOrder.DESCENDING)

/** "Liked songs": the library ordered by when tracks were starred, newest first. */
private val StarredTracksSort = TrackList.Library(SortType.STARRED_DATE, SortOrder.DESCENDING)

private val TopBarHeight = 56.dp

/** How much room the header title has to travel once it passes under the top bar. */
private val TitleFadeSpan = 32.dp

private val AlbumColumns = 4
private val ArtistColumns = 3

private val ArtistRowSpacing = 20.dp
private val ArtistColumnSpacing = 12.dp

private val PlaylistCoverInset = 72.dp

// ---------- Pages ----------

@Composable
internal fun AppPageWidget(
    page: AppPage,
    nav: AppNavigationViewModel,
    library: MediaLibrary,
    player: Player,
) {
    when (page) {
        AppPage.Playlists -> PlaylistsPage(nav, library)

        AppPage.Albums -> AlbumsPage(nav, library)

        AppPage.Tracks -> TrackListPage(
            title = "Top Tracks",
            trackList = LibrarySort,
            nav = nav,
            library = library,
            player = player,
        )

        AppPage.Search -> SearchPage(nav, library, player)

        AppPage.StarredTracks -> TrackListPage(
            title = "Liked Songs",
            trackList = StarredTracksSort,
            cover = CoverModel.Star,
            nav = nav,
            library = library,
            player = player,
        )

        is AppPage.Album -> {
            val album by rememberFlow(library, page.albumId) { library.album(page.albumId) }
                .collectAsState(initial = null)
            TrackListPage(
                title = album?.name ?: "Album",
                trackList = TrackList.Album(page.albumId),
                cover = album?.cover,
                placeholder = album == null,
                nav = nav,
                library = library,
                player = player,
            )
        }

        is AppPage.Playlist -> {
            val playlist by rememberFlow(library, page.playlistId) { library.playlist(page.playlistId) }
                .collectAsState(initial = null)
            TrackListPage(
                title = playlist?.name ?: "Playlist",
                trackList = TrackList.Playlist(page.playlistId),
                cover = playlist?.cover,
                placeholder = playlist == null,
                nav = nav,
                library = library,
                player = player,
            )
        }

        is AppPage.Artist -> ArtistPage(page.artistId, nav, library)
    }
}

@Composable
private fun PlaylistsPage(nav: AppNavigationViewModel, library: MediaLibrary) {
    val loaded by rememberFlow(library) { library.getPlaylists() }.collectAsState(initial = null)
    val playlists = loaded ?: run {
        LoadingPage()
        return
    }

    PageTemplate("Playlists", nav, library) {
        row {
            ListItem(
                title = "Liked Songs",
                library = library,
                cover = CoverModel.Star,
                artSize = AppSizes.playlistAlbumArt,
                corner = AppSizes.playlistArtCorner,
            ) { nav.pushPage(AppPage.StarredTracks) }
        }
        rows(playlists.size) { i ->
            val playlist = playlists[i]
            ListItem(
                title = playlist.name,
                subtitle = "${playlist.songCount} songs",
                library = library,
                cover = playlist.cover,
                artSize = AppSizes.playlistAlbumArt,
                corner = AppSizes.playlistArtCorner,
            ) { nav.pushPage(AppPage.Playlist(playlist.id)) }
        }
    }
}

@Composable
private fun AlbumsPage(nav: AppNavigationViewModel, library: MediaLibrary) {
    val loaded by rememberFlow(library) { library.getAlbums(SortType.TOP_RATED, SortOrder.DESCENDING) }
        .collectAsState(initial = null)
    val albums = loaded
    if (albums == null || albums.size == 0) {
        LoadingPage()
        return
    }

    PageTemplate("Albums", nav, library, columns = AlbumColumns) {
        items(albums.size) { i ->
            val album = rememberEntryValue(albums[i])
            if (album == null) {
                // A slot whose album is still on the way. It keeps its place and
                // its size, and shows the same gray placeholder the cover art
                // would, so the grid never reflows and never opens a hole.
                PlaceholderArt(
                    Modifier.aspectRatio(1f).padding(4.dp),
                    corner = AppSizes.albumArtCorner,
                )
            } else {
                AlbumArt(
                    album.cover,
                    library,
                    Modifier
                        .aspectRatio(1f)
                        .padding(4.dp)
                        .clickable { nav.pushPage(AppPage.Album(album.id)) },
                    corner = AppSizes.albumArtCorner,
                    contentDescription = album.name,
                )
            }
        }
    }
}

@Composable
private fun ArtistPage(artistId: String, nav: AppNavigationViewModel, library: MediaLibrary) {
    val loadedArtist by rememberFlow(library, artistId) { library.artist(artistId) }
        .collectAsState(initial = null)
    val loadedAlbums by rememberFlow(library, artistId) { library.artistAlbums(artistId) }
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
            val album = albums[i]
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

/** A list of tracks under a header. Everything that shows tracks is this. */
@Composable
private fun TrackListPage(
    title: String,
    trackList: TrackList,
    nav: AppNavigationViewModel,
    library: MediaLibrary,
    player: Player,
    cover: CoverModel? = null,
    placeholder: Boolean = false,
) {
    val loaded by rememberFlow(library, trackList) { library.getTracks(trackList) }.collectAsState(initial = null)
    val items = loaded
    if (placeholder || items == null) {
        LoadingPage()
        return
    }

    PageTemplate(title, nav, library, cover = cover) {
        rows(items.size) { i ->
            TrackRow(
                item = items[i],
                position = i,
                trackList = trackList,
                library = library,
                player = player,
                nav = nav,
            )
        }
    }
}

/**
 * One row of a tracklist, resolved on demand. Only the rows the grid actually
 * composes observe their entry, so a list of thousands names its first page and
 * reads nothing else until the user scrolls. The row keeps its place - and the
 * same height - while its page is still on the way, so the list never jumps as
 * pages land.
 */
@Composable
private fun TrackRow(
    item: Entry<Track>,
    position: Int,
    trackList: TrackList,
    library: MediaLibrary,
    player: Player,
    nav: AppNavigationViewModel,
) {
    val resolved = rememberEntryValue(item)
    if (resolved == null) {
        ListItem(title = "", library = library)
    } else {
        TrackTile(
            track = resolved,
            library = library,
            onClick = {
                player.play(trackList, position)
                nav.changePlayerState(PlayerSheet.Expanded)
            },
            onSwipeToQueue = { player.queueAdd(resolved) },
        )
    }
}

/**
 * Resolves one lazy row, or null while its page is still on the way.
 *
 * The row is peeked first: a value that is already in hand is used as it is, and
 * only a row that is still unknown is observed.
 *
 * The value is remembered as the row's, not the entry's. A refresh re-emits the
 * list with fresh entries for every row, and keying on the entry would throw the
 * row away and blank it on every write - the whole list blinks once even when
 * nothing about it changed. So an entry that peeks the same value leaves the row
 * exactly as it was, an entry that peeks a different one replaces it at once, and
 * an entry that peeks nothing leaves the row drawing what it had until it yields
 * something.
 */
@Composable
private fun <T> rememberEntryValue(entry: Entry<T>): T? {
    val resolved = remember { mutableStateOf(entry.peek()) }
    LaunchedEffect(entry) {
        val known = entry.peek()
        if (known != null) {
            resolved.value = known
            return@LaunchedEffect
        }
        entry.observe().collect { fetched -> if (fetched != null) resolved.value = fetched }
    }
    return resolved.value
}

@Composable
private fun LoadingPage() {
    val backdrop = Modifier.fillMaxSize()
    if (!rememberSpinnerVisible()) {
        // Hold still for the first split second. A warm page answers its read in
        // well under a frame, so it never gets past this and never flashes a
        // spinner on the way to content it already had.
        Surface(backdrop, color = AppColors.background) {}
        return
    }
    Surface(backdrop, color = AppColors.background) {
        Box(Modifier.fillMaxSize(), Alignment.Center) {
            CircularProgressIndicator(color = AppColors.progressIndicators)
        }
    }
}

/**
 * How long a read may stay outstanding before the spinner is worth showing. A
 * warm read never reaches the end of it; a cold one shows the spinner promptly.
 */
private const val SpinnerDelayMillis = 150L

/** Whether the spinner should be on screen yet, or the page should hold still. */
@Composable
private fun rememberSpinnerVisible(): Boolean {
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(SpinnerDelayMillis)
        visible = true
    }
    return visible
}

// ---------- The page shape ----------

/**
 * Every page: a header that scrolls away, a bar pinned on top of it whose title
 * fades in as the header's title slides under it, and the caller's rows below.
 */
@Composable
private fun PageTemplate(
    title: String,
    nav: AppNavigationViewModel,
    library: MediaLibrary,
    cover: CoverModel? = null,
    columns: Int = 1,
    rowSpacing: Dp = 0.dp,
    columnSpacing: Dp = 0.dp,
    content: LazyGridScope.() -> Unit,
) {
    val gridState = rememberLazyGridState()
    val topInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    // The page chrome watches connectivity for its own title; the library pings
    // the server on a timer behind this, so the indicator comes and goes live.
    val offline by rememberFlow(library) { library.offline() }.collectAsState(initial = false)
    val barHeight = topInset + TopBarHeight
    val density = LocalDensity.current
    val barBottom = with(density) { barHeight.toPx() }
    val fadeSpan = with(density) { TitleFadeSpan.toPx() }

    // Where the header's title is right now, in window pixels. It scrolls with the
    // page, so this one measurement is all the fade needs: read it inside the draw
    // and layer lambdas to keep scrolling off the recomposition path.
    var titleBottom by remember { mutableFloatStateOf(Float.MAX_VALUE) }
    val opacity = remember {
        derivedStateOf { ((barBottom - titleBottom) / fadeSpan).coerceIn(0f, 1f) }
    }
    // Once the bar's title has taken over from the header's, the connectivity
    // mark belongs beside *it*: at the top of the page the header's own title is
    // the one on screen, and the mark beside the (still invisible) bar title
    // would sit on top of it. Exactly one of the two is composed at a time.
    val barTitleShowing by remember { derivedStateOf { opacity.value > 0.5f } }

    Surface(Modifier.fillMaxSize(), color = AppColors.background) {
        Box {
            LazyVerticalGrid(
                columns = GridCells.Fixed(columns),
                modifier = Modifier.fillMaxSize(),
                state = gridState,
                verticalArrangement = Arrangement.spacedBy(rowSpacing),
                horizontalArrangement = Arrangement.spacedBy(columnSpacing),
            ) {
                row {
                    PageHeader(
                        title = title,
                        library = library,
                        cover = cover,
                        topInset = topInset,
                        offline = offline && !barTitleShowing,
                        onTitleBottom = { titleBottom = it },
                    )
                }
                content()
            }
            TitleBar(title, nav, topInset, barHeight, offline && barTitleShowing) { opacity.value }
        }
    }
}

@Composable
private fun PageHeader(
    title: String,
    library: MediaLibrary,
    cover: CoverModel?,
    topInset: Dp,
    offline: Boolean,
    onTitleBottom: (Float) -> Unit,
) {
    Box(Modifier.fillMaxWidth()) {
        // Let a page with cover art fill the top of itself with it, softened and
        // faded into the background the title and the rows are drawn on.
        if (cover != null) {
            AlbumArtBlurred(
                cover,
                library,
                Modifier.fillMaxWidth().aspectRatio(1f),
                opacity = 0.25f,
                fade = true,
            )
        }
        Column(Modifier.fillMaxWidth()) {
            if (cover == null) {
                HeaderTitle(
                    title = title,
                    style = AppTextStyles.pageTitleBig,
                    padding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp + topInset, bottom = 16.dp),
                    textAlign = TextAlign.Start,
                    offline = offline,
                    onTitleBottom = onTitleBottom,
                )
            } else {
                AlbumArt(
                    cover,
                    library,
                    Modifier
                        .fillMaxWidth()
                        .padding(start = PlaylistCoverInset, end = PlaylistCoverInset, top = PlaylistCoverInset)
                        .aspectRatio(1f),
                    corner = AppSizes.fullArtCorner,
                    contentDescription = title,
                )
                HeaderTitle(
                    title = title,
                    style = AppTextStyles.fullTitle,
                    padding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp),
                    textAlign = TextAlign.Center,
                    offline = offline,
                    onTitleBottom = onTitleBottom,
                )
            }
        }
    }
}

/**
 * The page's own, big title. The connectivity indicator travels with it, so at
 * the top of the page the mark sits beside the title the user is actually
 * looking at, and scrolls away with it as the bar's copy fades in.
 */
@Composable
private fun HeaderTitle(
    title: String,
    style: TextStyle,
    padding: PaddingValues,
    textAlign: TextAlign,
    offline: Boolean,
    onTitleBottom: (Float) -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            // Measured with the padding still inside it, so the bottom handed back
            // is the bottom of the whole header title *including* its padding. The
            // bar's title only starts fading in once that has gone under the bar,
            // and the big title clears the bar at rest, which is the point: measure
            // the text alone and the bar's title is already a third drawn over the
            // big one before the page is even scrolled.
            .onGloballyPositioned { onTitleBottom(it.positionInRoot().y + it.size.height) }
            .padding(padding),
        horizontalArrangement = if (textAlign == TextAlign.Center) Arrangement.Center else Arrangement.Start,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            title,
            Modifier.weight(1f, fill = false),
            style = style,
            textAlign = textAlign,
        )
        if (offline) {
            Spacer(Modifier.width(8.dp))
            Icon(
                AppIcons.CloudOff,
                contentDescription = "Offline",
                tint = AppColors.textSecondary,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

@Composable
private fun TitleBar(
    title: String,
    nav: AppNavigationViewModel,
    topInset: Dp,
    barHeight: Dp,
    offline: Boolean,
    opacity: () -> Float,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(barHeight)
            .drawBehind { drawRect(AppColors.background.copy(alpha = opacity())) }
            .padding(top = topInset),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (nav.pageStack.size > 1) {
            IconButton(onClick = nav::popPage) {
                Icon(AppIcons.ArrowBack, contentDescription = "Back", tint = AppColors.textPrimary)
            }
        } else {
            Spacer(Modifier.width(16.dp))
        }
        Text(
            title,
            Modifier
                .weight(1f, fill = false)
                .graphicsLayer { alpha = opacity() }
                .padding(start = 8.dp, end = if (offline) 8.dp else 16.dp),
            style = AppTextStyles.pageTitle,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (offline) {
            // Faded in with the title: until the header's own title has scrolled
            // under the bar, the mark that belongs beside a title is the one in
            // the header, and this one would otherwise sit on top of it.
            Icon(
                AppIcons.CloudOff,
                contentDescription = "Offline",
                tint = AppColors.textSecondary,
                modifier = Modifier.size(16.dp).graphicsLayer { alpha = opacity() },
            )
            Spacer(Modifier.width(16.dp))
        }
    }
}

// ---------- Loading the data ----------

/**
 * The library hands back a fresh flow per call, so hold on to one: keying
 * [collectAsState] on a new instance every recomposition restarts collection
 * every recomposition, which the paged lists do not survive.
 */
@Composable
private fun <T> rememberFlow(vararg keys: Any?, producer: () -> Flow<T>): Flow<T> =
    remember(*keys) { producer() }

/** One full width row out of a grid that is otherwise built for tiles. */
private fun LazyGridScope.row(content: @Composable () -> Unit) =
    item(span = { GridItemSpan(maxLineSpan) }) { content() }

/** The same, for a run of rows. */
private fun LazyGridScope.rows(count: Int, content: @Composable (Int) -> Unit) =
    items(count, span = { GridItemSpan(maxLineSpan) }) { content(it) }
