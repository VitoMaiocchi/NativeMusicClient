/*
Type II File
Both humans and (AI/autonomous agents) may modify this file.
However all AI changes must be kept to an absolute minimum.
AI agents may not write or modify any comments. Any AI code
must be written in a way where it is understandable without comments.
*/

package ch.vitomaiocchi.navidromeclient.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.AnchoredDraggableState
import androidx.compose.foundation.gestures.DraggableAnchors
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.anchoredDraggable
import androidx.compose.foundation.gestures.animateTo
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import ch.vitomaiocchi.navidromeclient.interfaces.MediaLibrary
import ch.vitomaiocchi.navidromeclient.interfaces.Player
import ch.vitomaiocchi.navidromeclient.interfaces.types.Album
import ch.vitomaiocchi.navidromeclient.interfaces.types.Playlist
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortOrder
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.TrackList
import ch.vitomaiocchi.navidromeclient.ui.theme.AppColors
import ch.vitomaiocchi.navidromeclient.ui.theme.AppIcons
import ch.vitomaiocchi.navidromeclient.ui.AppNavigationViewModel
import ch.vitomaiocchi.navidromeclient.ui.AppPage
import ch.vitomaiocchi.navidromeclient.ui.PlayerSheet
import ch.vitomaiocchi.navidromeclient.ui.screens.pages.AlbumsPage
import ch.vitomaiocchi.navidromeclient.ui.screens.pages.ArtistsPage
import ch.vitomaiocchi.navidromeclient.ui.screens.pages.ArtistPage
import ch.vitomaiocchi.navidromeclient.ui.screens.pages.PlaylistsPage
import ch.vitomaiocchi.navidromeclient.ui.screens.pages.SettingsPage
import ch.vitomaiocchi.navidromeclient.ui.screens.pages.TrackListPage
import ch.vitomaiocchi.navidromeclient.ui.util.SortSelector
import ch.vitomaiocchi.navidromeclient.ui.util.rememberFlow
import ch.vitomaiocchi.navidromeclient.ui.util.rememberSettledQuery

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun HomeScreen(
    nav: AppNavigationViewModel,
    library: MediaLibrary,
    player: Player,
    miniPlayerHeight: Dp = 60.dp,
    navigationHeight: Dp = 80.dp,
) {
    val trackState = player.currentTrack.collectAsState(initial = null)
    val playerActive by remember(player, trackState) { derivedStateOf { trackState.value != null } }

    BoxWithConstraints(Modifier.fillMaxSize().background(AppColors.background)) {
        val density = LocalDensity.current
        val screenHeight = maxHeight
        val screenPx = with(density) { screenHeight.toPx() }
        val miniPx = with(density) { miniPlayerHeight.toPx() }
        val navPx = with(density) { navigationHeight.toPx() }
        val growth = screenPx - miniPx - navPx

        var reordering by remember { mutableStateOf(false) }

        val state = remember {
            AnchoredDraggableState(
                initialValue = PlayerSheet.Collapsed,
                positionalThreshold = { distance -> distance * 0.35f },
                velocityThreshold = { with(density) { 60.dp.toPx() } },
                snapAnimationSpec = tween(durationMillis = 120, easing = FastOutSlowInEasing),
                decayAnimationSpec = exponentialDecay(frictionMultiplier = 8f),
            )
        }

        val anchors = remember(growth) {
            DraggableAnchors {
                PlayerSheet.Collapsed at 0f
                PlayerSheet.Expanded at -growth
                PlayerSheet.Queue at -2 * growth
            }
        }

        SideEffect { state.updateAnchors(anchors) }

        fun factor(): Float {
            if (!playerActive) return 0f
            val offset = state.offset
            return if (offset.isNaN()) 0f else (-offset / growth).coerceIn(0f, 2f)
        }

        val showMini by remember(growth, playerActive) { derivedStateOf { factor() < ExpandFade } }
        val showFull by remember(growth, playerActive) { derivedStateOf { factor() > 0f } }
        val showQueue by remember(growth, playerActive) { derivedStateOf { factor() > 1f } }

        LaunchedEffect(playerActive) {
            if (!playerActive) nav.changePlayerState(PlayerSheet.Collapsed)
        }

        LaunchedEffect(nav.playerState) { state.animateTo(nav.playerState) }
        LaunchedEffect(state) {
            snapshotFlow { state.settledValue }.collect { nav.changePlayerState(it) }
        }
        LaunchedEffect(showQueue) {
            if (!showQueue) reordering = false
        }

        NavigationBackHandler(nav)

        Box(
            Modifier
                .fillMaxWidth()
                .height(screenHeight - navigationHeight - if (playerActive) miniPlayerHeight else 0.dp)
                .graphicsLayer { alpha = if (factor() >= 1f) 0f else 1f },
        ) {
            AppPageWidget(nav, library, player)
        }

        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(screenHeight)) {
            if (playerActive) {
                PlayerWidget(
                    player = player,
                    nav = nav,
                    library = library,
                    miniHeight = miniPlayerHeight,
                    fullHeight = screenHeight,
                    factor = { factor() },
                    showMini = showMini,
                    showFull = showFull,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(screenHeight)
                        .graphicsLayer {
                            translationY = lerp(
                                screenPx - miniPx - navPx,
                                0f,
                                factor().coerceIn(0f, 1f),
                            )
                        }
                        .clickable(enabled = nav.playerState == PlayerSheet.Collapsed) {
                            nav.changePlayerState(PlayerSheet.Expanded)
                        }
                        .anchoredDraggable(state, Orientation.Vertical),
                )
            }
            NavigationBarWidget(
                nav = nav,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(navigationHeight)
                    .graphicsLayer { translationY = navPx * factor().coerceIn(0f, 1f) },
            )
        }

        val onReorderingChange = remember { { value: Boolean -> reordering = value } }
        val connection = remember(state, growth) {
            SheetConnection(state, queueOffset = -2 * growth, isReordering = { reordering })
        }
        QueueWidget(
            player = player,
            library = library,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxSize()
                .then(if (showQueue) Modifier else Modifier.height(0.dp))
                .graphicsLayer {
                    val revealed = (factor() - 1f).coerceIn(0f, 1f)
                    translationY = (1f - revealed) * screenPx
                }
                .nestedScroll(connection),
            onReorderingChange = onReorderingChange,
        )
    }
}

@Composable
private fun NavigationBackHandler(nav: AppNavigationViewModel) {
    BackHandler(enabled = nav.playerState != PlayerSheet.Collapsed || nav.pageStack.size > 1) {
        when (nav.playerState) {
            PlayerSheet.Queue -> nav.changePlayerState(PlayerSheet.Expanded)
            PlayerSheet.Expanded -> nav.changePlayerState(PlayerSheet.Collapsed)
            PlayerSheet.Collapsed -> nav.popPage()
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
private class SheetConnection(
    private val state: AnchoredDraggableState<PlayerSheet>,
    private val queueOffset: Float,
    private val isReordering: () -> Boolean,
) : NestedScrollConnection {

    private fun Float.toOffset() = Offset(0f, this)

    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        if (isReordering() || source != NestedScrollSource.UserInput || available.y >= 0f) return Offset.Zero
        return state.dispatchRawDelta(available.y).toOffset()
    }

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        if (isReordering() || source != NestedScrollSource.UserInput || available.y <= 0f) return Offset.Zero
        return state.dispatchRawDelta(available.y).toOffset()
    }

    override suspend fun onPreFling(available: Velocity): Velocity {
        val notFullyOpen = state.offset > queueOffset + 0.5f
        if (isReordering() || available.y >= 0f || !notFullyOpen) return Velocity.Zero
        state.settle(available.y)
        return available
    }

    override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
        if (isReordering()) return Velocity.Zero
        state.settle(available.y)
        return available
    }
}

@Composable
private fun AppPageWidget(nav: AppNavigationViewModel, library: MediaLibrary, player: Player) {
    when (val page = nav.pageStack.last()) {
        AppPage.Playlists -> PlaylistsPage(nav, library)

        AppPage.Albums -> AlbumsPage(AppPage.Albums, nav, library)

        AppPage.Tracks -> {
            val query = rememberSettledQuery(AppPage.Tracks.query.trim())
            TrackListPage(
                title = "Tracks",
                trackList = remember(AppPage.Tracks.sortType, query) {
                    TrackList.Library(AppPage.Tracks.sortType, SortOrder.DESCENDING, query)
                },
                nav = nav,
                library = library,
                player = player,
                searchQuery = AppPage.Tracks.query,
                onSearchQueryChange = { AppPage.Tracks.query = it },
                subheader = {
                    SortSelector(AppPage.Tracks.sortType, onSelect = { AppPage.Tracks.sortType = it })
                },
            )
        }

        AppPage.Artists -> ArtistsPage(AppPage.Artists, nav, library)

        AppPage.Settings -> SettingsPage(library)

        is AppPage.Album -> {
            val album by rememberFlow(library, page.albumId) { library.getItem<Album>(page.albumId) }
                .collectAsState(initial = null)
            TrackListPage(
                title = album?.name ?: "Album",
                trackList = remember(page.albumId) { TrackList.Album(page.albumId) },
                nav = nav,
                library = library,
                player = player,
                cover = album,
                placeholder = album == null,
            )
        }

        is AppPage.Playlist -> {
            val playlist by rememberFlow(library, page.playlistId) { library.getItem<Playlist>(page.playlistId) }
                .collectAsState(initial = null)
            TrackListPage(
                title = playlist?.name ?: "Playlist",
                trackList = remember(page.playlistId) { TrackList.Playlist(page.playlistId) },
                nav = nav,
                library = library,
                player = player,
                cover = playlist,
                placeholder = playlist == null,
            )
        }

        is AppPage.Artist -> ArtistPage(page.artistId, nav, library)
    }
}

private val Tabs: List<Tab> = listOf(
    Tab("Playlists", AppIcons.QueueMusic, AppPage.Playlists),
    Tab("Albums", AppIcons.Album, AppPage.Albums),
    Tab("Tracks", AppIcons.MusicNote, AppPage.Tracks),
    Tab("Artists", AppIcons.Artist, AppPage.Artists),
    Tab("Settings", AppIcons.Settings, AppPage.Settings),
)

private data class Tab(val label: String, val icon: ImageVector, val page: AppPage)

@Composable
private fun NavigationBarWidget(nav: AppNavigationViewModel, modifier: Modifier = Modifier) {
    Row(
        modifier
            .background(Color.Black)
            .padding(bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Tabs.forEach { tab ->
            IconButton(
                onClick = { nav.pushPage(tab.page, newStack = true) },
                modifier = Modifier.size(BarIconButton),
            ) {
                Icon(tab.icon, contentDescription = tab.label, Modifier.size(BarIcon), tint = Color.White)
            }
        }
    }
}

private val BarIconButton = 48.dp
private val BarIcon = 24.dp

