/*
Type II File
Both humans and (AI/autonomous agents) may modify this file.
However all AI changes must be kept to an absolute minimum.
AI agents may not write or modify any comments. Any AI code
must be written in a way where it is understandable without comments.
*/

package ch.vitomaiocchi.navidromeclient.ui.screens

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animate
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.lerp
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import ch.vitomaiocchi.navidromeclient.ui.util.Cover
import ch.vitomaiocchi.navidromeclient.ui.util.ScrollbarBox
import ch.vitomaiocchi.navidromeclient.ui.util.LargeArtShape
import ch.vitomaiocchi.navidromeclient.interfaces.MediaLibrary
import ch.vitomaiocchi.navidromeclient.interfaces.Player
import ch.vitomaiocchi.navidromeclient.interfaces.types.Album
import ch.vitomaiocchi.navidromeclient.interfaces.types.Artist
import ch.vitomaiocchi.navidromeclient.interfaces.types.MediaItem
import ch.vitomaiocchi.navidromeclient.interfaces.types.Playlist
import ch.vitomaiocchi.navidromeclient.interfaces.types.Track
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.CoverArt
import ch.vitomaiocchi.navidromeclient.ui.AppNavigationViewModel
import ch.vitomaiocchi.navidromeclient.ui.AppPage
import ch.vitomaiocchi.navidromeclient.ui.PlayerSheet
import ch.vitomaiocchi.navidromeclient.ui.theme.AppColors
import ch.vitomaiocchi.navidromeclient.ui.theme.AppIcons
import ch.vitomaiocchi.navidromeclient.ui.theme.AppSizes
import ch.vitomaiocchi.navidromeclient.ui.theme.AppTextStyles
import ch.vitomaiocchi.navidromeclient.ui.util.FavouriteButton
import ch.vitomaiocchi.navidromeclient.ui.util.RatingStars
import ch.vitomaiocchi.navidromeclient.ui.util.SortRow
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

private const val CoverPixels = 600
private const val RestoreTimeoutMillis = 3_000L
private const val GridColumns = 3
private const val LoadingKey = "loading"

private class HeaderCollapse(initialProgress: Float) : NestedScrollConnection {
    var distance by mutableFloatStateOf(0f)
    var progress by mutableFloatStateOf(initialProgress)
    val offset get() = progress * distance
    val barAlpha get() = ((progress - AppSizes.PROMINENT) / (1f - AppSizes.PROMINENT)).coerceIn(0f, 1f)

    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        if (distance == 0f) return Offset.Zero
        val used = minOf(-available.y, distance - offset).coerceAtLeast(0f)
        progress = ((offset + used) / distance).coerceIn(0f, 1f)
        return Offset(0f, -used)
    }

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        if (distance == 0f) return Offset.Zero
        val used = minOf(available.y, offset).coerceAtLeast(0f)
        progress = ((offset - used) / distance).coerceIn(0f, 1f)
        return Offset(0f, used)
    }
}

@Composable
internal fun Background(
    nav: AppNavigationViewModel,
    library: MediaLibrary,
    player: Player,
) {
    val page = nav.pageStack.lastOrNull() ?: return

    Box(Modifier.fillMaxSize().background(AppColors.background)) {
        // Fresh scroll/collapse state per page instance, even if the same page is pushed twice
        key(nav.pageStack.size, page) {
            PageContent(page, nav, library, player)
        }
    }
}

@Composable
private fun PageContent(
    page: AppPage,
    nav: AppNavigationViewModel,
    library: MediaLibrary,
    player: Player,
) {
    val savedIndex = remember { page.scrollIndex }
    val savedOffset = remember { page.scrollOffset }
    val gridState = rememberLazyGridState(savedIndex, savedOffset)
    val offline = library.offlineTracks.collectAsState()
    var restoring by remember { mutableStateOf((savedIndex > 0 || savedOffset > 0) && !page.isLoaded()) }

    LaunchedEffect(gridState) {
        if (!restoring) return@LaunchedEffect
        val loaded = withTimeoutOrNull(RestoreTimeoutMillis) {
            snapshotFlow { gridState.layoutInfo }.first { info ->
                info.totalItemsCount > savedIndex && info.visibleItemsInfo.none { it.key == LoadingKey }
            }
        }
        val misplaced = gridState.firstVisibleItemIndex != savedIndex ||
            gridState.firstVisibleItemScrollOffset != savedOffset
        if (loaded != null && misplaced) gridState.scrollToItem(savedIndex, savedOffset)
        restoring = false
    }

    DisposableEffect(gridState) {
        onDispose {
            if (!restoring) {
                page.scrollIndex = gridState.firstVisibleItemIndex
                page.scrollOffset = gridState.firstVisibleItemScrollOffset
            }
        }
    }

    val detail = remember(page, library) { page.detail(library) }
    val slack = with(LocalDensity.current) { AppSizes.l.toPx() }
    val wasScrolled = page.scrollIndex > 0 || page.scrollOffset > 0
    val collapse = remember {
        HeaderCollapse(if (wasScrolled) 1f else 0f).apply { if (detail == null) distance = slack }
    }

    val scope = rememberCoroutineScope()
    val atTop by remember {
        derivedStateOf {
            gridState.firstVisibleItemIndex == 0 &&
                gridState.firstVisibleItemScrollOffset == 0 &&
                collapse.progress == 0f
        }
    }
    val canPop = nav.pageStack.size > 1
    BackHandler(enabled = nav.playerState == PlayerSheet.Collapsed && (canPop || !atTop)) {
        if (canPop) {
            nav.popPage()
        } else {
            scope.launch {
                launch { animate(collapse.progress, 0f) { value, _ -> collapse.progress = value } }
                gridState.animateScrollToItem(0)
            }
        }
    }

    Column(Modifier.fillMaxSize().nestedScroll(collapse)) {
        if (detail != null) {
            CoverHeader(page, detail, nav, library, collapse)
        } else {
            Header(page, nav, collapse)
        }

        ScrollbarBox(
            gridState,
            Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = if (restoring) 0f else 1f },
        ) { drag ->
            LazyVerticalGrid(
                columns = GridCells.Fixed(GridColumns),
                state = gridState,
                contentPadding = PaddingValues(end = AppSizes.xs),
                modifier = Modifier.fillMaxSize().then(drag),
            ) {
                content(page, nav, library, player, offline)
            }
        }
    }
}

@Composable
private fun Header(
    page: AppPage,
    nav: AppNavigationViewModel,
    collapse: HeaderCollapse,
) {
    val title = page.label()
    val searchable = page as? AppPage.SortableList
    val expanded = 1f - collapse.progress
    val titleStyle = lerp(AppTextStyles.title, AppTextStyles.display, expanded)

    Column(
        Modifier
            .fillMaxWidth()
            .background(AppColors.background)
            .statusBarsPadding(),
    ) {
        val canPop = nav.pageStack.size > 1
        Row(
            Modifier
                .fillMaxWidth()
                .height(AppSizes.bar + AppSizes.l * expanded)
                .padding(start = if (canPop) 0.dp else AppSizes.l, end = AppSizes.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (canPop) BackButton(nav)

            if (searchable != null && searchable.editingQuery) {
                SearchField(
                    searchable,
                    title,
                    nav.playerState == PlayerSheet.Collapsed,
                    Modifier.weight(1f).padding(end = AppSizes.m),
                )
            } else {
                Text(
                    title,
                    style = titleStyle,
                    maxLines = 1,
                    modifier = Modifier.weight(1f).padding(start = if (canPop) AppSizes.xs else 0.dp),
                )

                if (searchable != null) {
                    IconButton(onClick = { searchable.editingQuery = true }) {
                        Icon(AppIcons.Search, contentDescription = "Search", tint = AppColors.primary)
                    }
                }
            }
        }

        if (searchable != null) SortRow(searchable)
    }
}

@Composable
private fun CoverHeader(
    page: AppPage,
    detail: Flow<MediaItem?>,
    nav: AppNavigationViewModel,
    library: MediaLibrary,
    collapse: HeaderCollapse,
) {
    val item by detail.collectAsState(null)
    val art = rememberHeaderArt(item, library)
    val bitmap = (art as? CoverArt.Ready)?.bitmap?.let { remember(it) { it.asImageBitmap() } }
    val title = item?.title ?: page.label()
    val album = item as? Album
    val density = LocalDensity.current
    val collapsedHeight = WindowInsets.statusBars.getTop(density) + with(density) { AppSizes.bar.roundToPx() }

    Box(Modifier.fillMaxWidth().background(AppColors.background)) {
        Box(
            Modifier
                .fillMaxWidth()
                .clipToBounds()
                .layout { measurable, constraints ->
                    val content = measurable.measure(constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity))
                    val visible = (content.height - collapse.offset.roundToInt()).coerceAtLeast(collapsedHeight)
                    layout(content.width, visible) { content.place(0, visible - content.height) }
                },
        ) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .onSizeChanged { collapse.distance = (it.height - collapsedHeight).coerceAtLeast(0).toFloat() },
            ) {
                if (bitmap != null) {
                    Image(
                        bitmap = bitmap,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        alpha = AppSizes.FADED,
                        modifier = Modifier
                            .matchParentSize()
                            .graphicsLayer {
                                renderEffect = BlurEffect(AppSizes.BACKDROP_BLUR, AppSizes.BACKDROP_BLUR, TileMode.Mirror)
                            },
                    )
                    Box(
                        Modifier
                            .matchParentSize()
                            .background(Brush.verticalGradient(listOf(AppColors.background.copy(alpha = 0f), AppColors.background))),
                    )
                }

                Column(
                    Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(top = AppSizes.bar)
                        .graphicsLayer { alpha = 1f - collapse.barAlpha },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Cover(art, page.coverIcon(), Modifier.size(AppSizes.headerArt), page.coverShape(), title)

                    Text(
                        title,
                        style = AppTextStyles.title,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(start = AppSizes.xl, end = AppSizes.xl, top = AppSizes.l),
                    )

                    if (album != null) {
                        Text(
                            album.artist,
                            style = AppTextStyles.detail,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .padding(top = AppSizes.xs)
                                .clip(RoundedCornerShape(AppSizes.xs))
                                .clickable(enabled = album.artistId.isNotBlank()) {
                                    nav.pushPage(AppPage.Artist(album.artistId))
                                }
                                .padding(horizontal = AppSizes.s, vertical = AppSizes.xxs),
                        )
                    }

                    when (val rated = item) {
                        is Album -> HeaderReactions(rated, rated.starred, rated.userRating, library)
                        is Artist -> HeaderReactions(rated, rated.starred, rated.userRating, library)
                        else -> Unit
                    }

                    Spacer(Modifier.height(AppSizes.l))
                }
            }
        }

        Row(
            Modifier
                .fillMaxWidth()
                .drawBehind { drawRect(AppColors.background.copy(alpha = collapse.barAlpha)) }
                .statusBarsPadding()
                .height(AppSizes.bar),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (nav.pageStack.size > 1) BackButton(nav) else Spacer(Modifier.width(AppSizes.xs))

            Text(
                title,
                style = AppTextStyles.title,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = AppSizes.m)
                    .graphicsLayer { alpha = collapse.barAlpha },
            )
        }
    }
}

@Composable
private fun HeaderReactions(item: MediaItem, starred: Boolean, rating: Int, library: MediaLibrary) {
    val scope = rememberCoroutineScope()
    var starredLocally by remember(item) { mutableStateOf<Boolean?>(null) }
    var ratedLocally by remember(item) { mutableStateOf<Int?>(null) }
    val shownStarred = starredLocally ?: starred
    val shownRating = ratedLocally ?: rating

    Row(Modifier.padding(top = AppSizes.xs), verticalAlignment = Alignment.CenterVertically) {
        FavouriteButton(shownStarred, onToggle = {
            starredLocally = !shownStarred
            scope.launch { runCatching { library.setStarred(item, !shownStarred) } }
        })
        RatingStars(shownRating, onRate = { next ->
            ratedLocally = next
            scope.launch { runCatching { library.setRating(item, next) } }
        })
    }
}

@Composable
private fun BackButton(nav: AppNavigationViewModel) {
    IconButton(onClick = nav::popPage) {
        Icon(AppIcons.ArrowBack, contentDescription = "Back", tint = AppColors.primary)
    }
}

@Composable
private fun rememberHeaderArt(item: MediaItem?, library: MediaLibrary): CoverArt {
    if (item == null) return CoverArt.Loading
    val coverArt = item.coverArt.takeIf { it.isNotBlank() } ?: return CoverArt.Missing
    val entry = remember(coverArt, library) { library.coverArt(coverArt, CoverPixels) }
    val art by remember(entry) { entry.observe() }.collectAsState(entry.peek())
    return art ?: CoverArt.Loading
}

private fun AppPage.detail(library: MediaLibrary): Flow<MediaItem?>? = when (this) {
    is AppPage.Album -> library.getAlbum(albumId)
    is AppPage.Playlist -> library.getPlaylist(playlistId)
    is AppPage.Artist -> library.getArtist(artistId)
    else -> null
}

private fun AppPage.coverShape(): Shape =
    if (this is AppPage.Artist) CircleShape else LargeArtShape

private fun AppPage.coverIcon(): ImageVector = when (this) {
    is AppPage.Artist -> AppIcons.Artist
    is AppPage.Playlist -> AppIcons.QueueMusic
    else -> AppIcons.Album
}

private val MediaItem.title: String
    get() = when (this) {
        is Album -> name
        is Artist -> name
        is Playlist -> name
        is Track -> title
    }

private fun AppPage.label(): String =
    when (this) {
        AppPage.Playlists -> "Playlists"
        AppPage.Tracks -> "Tracks"
        AppPage.Albums -> "Albums"
        AppPage.Artists -> "Artists"
        AppPage.Settings -> "Settings"
        is AppPage.Album -> "Album"
        is AppPage.Playlist -> "Playlist"
        is AppPage.Artist -> "Artist"
    }

@Composable
private fun SearchField(page: AppPage.SortableList, title: String, backEnabled: Boolean, modifier: Modifier) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }

    fun close() {
        page.query = ""
        page.editingQuery = false
    }

    BackHandler(enabled = backEnabled, onBack = ::close)

    val textStyle = AppTextStyles.body

    Row(
        modifier
            .height(AppSizes.control)
            .clip(RoundedCornerShape(50))
            .background(AppColors.surface)
            .padding(start = AppSizes.m),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            AppIcons.Search,
            contentDescription = null,
            tint = AppColors.secondary,
            modifier = Modifier.size(AppSizes.l),
        )

        BasicTextField(
            value = page.query,
            onValueChange = { page.query = it },
            singleLine = true,
            textStyle = textStyle,
            cursorBrush = SolidColor(AppColors.primary),
            modifier = Modifier.weight(1f).padding(horizontal = AppSizes.s).focusRequester(focus),
            decorationBox = { field ->
                Box(contentAlignment = Alignment.CenterStart) {
                    if (page.query.isEmpty()) {
                        Text(
                            "Search ${title.lowercase()}",
                            style = textStyle.copy(color = AppColors.secondary),
                            maxLines = 1,
                        )
                    }
                    field()
                }
            },
        )

        Box(
            Modifier.size(AppSizes.control).clip(CircleShape).clickable(onClick = ::close),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                AppIcons.Close,
                contentDescription = "Close search",
                tint = AppColors.secondary,
                modifier = Modifier.size(AppSizes.l),
            )
        }
    }
}