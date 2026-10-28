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
import ch.vitomaiocchi.navidromeclient.interfaces.types.Album
import ch.vitomaiocchi.navidromeclient.interfaces.types.Artist
import ch.vitomaiocchi.navidromeclient.interfaces.types.Playlist
import ch.vitomaiocchi.navidromeclient.interfaces.types.Track
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.AlbumList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.PlaylistList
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

/**
 * The page shape and every page drawn in it.
 *
 * [AppPageWidget] routes an [AppPage] to its page: playlists, albums, an artist, search,
 * and the one tracklist page that backs Top Tracks, Liked Songs, an album and a playlist.
 * [PageTemplate] is the chrome they share - a header that scrolls away under a pinned title
 * bar whose title fades in as the header's slides under it - and [PageHeader], [HeaderTitle]
 * and [TitleBar] are its pieces. The offline mark travels with whichever title is on
 * screen: exactly one of the two is composed at a time.
 *
 * The lazy rows resolve their own entry through [rememberEntryValue], which remembers the
 * value as the row's rather than the entry's, so a refresh - which re-emits fresh entries
 * for every row - does not blank the whole list. While a page is loading, [LoadingPage]
 * holds still for [SpinnerDelayMillis] so a warm read never flashes a spinner on the way to
 * content it already had. [rememberFlow] pins the flow a page reads, because the library
 * hands back a fresh one per call, and [row] and [rows] lay full width content out on a grid
 * that is otherwise built for tiles.
 */
private const val NoQuery = ""

private val LibrarySort = TrackList.Library(SortType.TOP_RATED, SortOrder.DESCENDING, NoQuery)

private val StarredTracksSort = TrackList.Library(SortType.STARRED_DATE, SortOrder.DESCENDING, NoQuery)

private val AlbumsSort = AlbumList.Library(SortType.TOP_RATED, SortOrder.DESCENDING, NoQuery)

private val TopBarHeight = 56.dp

private val TitleFadeSpan = 32.dp

private val AlbumColumns = 4
private val ArtistColumns = 3

private val ArtistRowSpacing = 20.dp
private val ArtistColumnSpacing = 12.dp

private val PlaylistCoverInset = 72.dp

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

        AppPage.Settings -> SettingsPage(library)

        AppPage.StarredTracks -> TrackListPage(
            title = "Liked Songs",
            trackList = StarredTracksSort,
            cover = CoverModel.Star,
            nav = nav,
            library = library,
            player = player,
        )

        is AppPage.Album -> {
            val album by rememberFlow(library, page.albumId) { library.getItem<Album>(page.albumId) }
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
            val playlist by rememberFlow(library, page.playlistId) { library.getItem<Playlist>(page.playlistId) }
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
    val loaded by rememberFlow(library) { library.getList(PlaylistList) }.collectAsState(initial = null)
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
            val playlist = rememberEntryValue(playlists[i]) ?: return@rows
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
    val loaded by rememberFlow(library) { library.getList(AlbumsSort) }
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
    val loadedArtist by rememberFlow(library, artistId) { library.getItem<Artist>(artistId) }
        .collectAsState(initial = null)
    val loadedAlbums by rememberFlow(library, artistId) { library.getList(AlbumList.Artist(artistId)) }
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
            val album = rememberEntryValue(albums[i])
            if (album != null) {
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
}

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
    val loaded by rememberFlow(library, trackList) { library.getList(trackList) }.collectAsState(initial = null)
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

@Composable
internal fun <T> rememberEntryValue(entry: Entry<T>): T? {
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
        Surface(backdrop, color = AppColors.background) {}
        return
    }
    Surface(backdrop, color = AppColors.background) {
        Box(Modifier.fillMaxSize(), Alignment.Center) {
            CircularProgressIndicator(color = AppColors.progressIndicators)
        }
    }
}

private const val SpinnerDelayMillis = 150L

@Composable
private fun rememberSpinnerVisible(): Boolean {
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(SpinnerDelayMillis)
        visible = true
    }
    return visible
}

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
    val offline by rememberFlow(library) { library.offline() }.collectAsState(initial = false)
    val barHeight = topInset + TopBarHeight
    val density = LocalDensity.current
    val barBottom = with(density) { barHeight.toPx() }
    val fadeSpan = with(density) { TitleFadeSpan.toPx() }

    var titleBottom by remember { mutableFloatStateOf(Float.MAX_VALUE) }
    val opacity = remember {
        derivedStateOf { ((barBottom - titleBottom) / fadeSpan).coerceIn(0f, 1f) }
    }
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

@Composable
internal fun <T> rememberFlow(vararg keys: Any?, producer: () -> Flow<T>): Flow<T> =
    remember(*keys) { producer() }

private fun LazyGridScope.row(content: @Composable () -> Unit) =
    item(span = { GridItemSpan(maxLineSpan) }) { content() }

private fun LazyGridScope.rows(count: Int, content: @Composable (Int) -> Unit) =
    items(count, span = { GridItemSpan(maxLineSpan) }) { content(it) }
