/*
Type II File
Both humans and (AI/autonomous agents) may modify this file.
However all AI changes must be kept to an absolute minimum.
AI agents may not write or modify any comments. Any AI code
must be written in a way where it is understandable without comments.
*/

package ch.vitomaiocchi.navidromeclient.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.AnchoredDraggableState
import androidx.compose.foundation.gestures.DraggableAnchors
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.anchoredDraggable
import androidx.compose.foundation.gestures.animateTo
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Velocity
import ch.vitomaiocchi.navidromeclient.interfaces.MediaLibrary
import ch.vitomaiocchi.navidromeclient.interfaces.Player
import ch.vitomaiocchi.navidromeclient.ui.AppNavigationViewModel
import ch.vitomaiocchi.navidromeclient.ui.AppPage
import ch.vitomaiocchi.navidromeclient.ui.PlayerSheet
import ch.vitomaiocchi.navidromeclient.ui.theme.AppIcons
import ch.vitomaiocchi.navidromeclient.ui.theme.AppSizes
import kotlinx.coroutines.launch

private const val FLING_VELOCITY_THRESHOLD = 1000f

private val NavigationItems = listOf(
    AppPage.Playlists to AppIcons.QueueMusic,
    AppPage.Tracks to AppIcons.MusicNote,
    AppPage.Albums to AppIcons.Album,
    AppPage.Artists to AppIcons.Artist,
    AppPage.Settings to AppIcons.Settings,
)

@Composable
private fun Background(
    nav: AppNavigationViewModel,
    library: MediaLibrary,
    player: Player,
) {
    val title = when (nav.pageStack.lastOrNull()) {
        AppPage.Playlists -> "Playlists"
        AppPage.Tracks -> "Tracks"
        AppPage.Albums -> "Albums"
        AppPage.Artists -> "Artists"
        AppPage.Settings -> "Settings"
        is AppPage.Album -> "Album"
        is AppPage.Playlist -> "Playlist"
        is AppPage.Artist -> "Artist"
        null -> ""
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color(0xFFE3F2FD)),
        contentAlignment = Alignment.Center,
    ) {
        Text(title)
    }
}

@Composable
private fun Navigation(nav: AppNavigationViewModel) {
    Row(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .navigationBarsPadding(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        NavigationItems.forEach { (page, icon) ->
            IconButton(
                onClick = { nav.pushPage(page, newStack = true) },
                modifier = Modifier.weight(1f),
            ) {
                Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

@Composable
internal fun HomeScreen2(
    nav: AppNavigationViewModel,
    library: MediaLibrary,
    player: Player,
) {
    val scope = rememberCoroutineScope()

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .clipToBounds()
            .background(Color.DarkGray)
    ) {
        val density = LocalDensity.current
        val height = constraints.maxHeight.toFloat()
        val collapsed = height - with(density) {
            (AppSizes.miniPlayerHeight + AppSizes.navigationHeight).toPx()
        }

        val anchors = remember(height, collapsed) {
            DraggableAnchors {
                PlayerSheet.Collapsed at collapsed
                PlayerSheet.Expanded at 0f
                PlayerSheet.Queue at -height
            }
        }

        val state = remember { AnchoredDraggableState(nav.playerState) }
        val queueConnection = remember(state) { queueNestedScrollConnection(state) }

        val offset = remember(state, collapsed, height) {
            { state.safeOffset(collapsed, height) }
        }

        val expanded = remember(offset, collapsed) {
            { (1f - offset() / collapsed).coerceIn(0f, 1f) }
        }

        val fullPlayerAlpha = remember(expanded) {
            { (expanded() / AppSizes.PLAYER_HIDE_FACTOR).coerceIn(0f, 1f) }
        }

        val showFull by remember(expanded) { derivedStateOf { expanded() > 0f } }
        val showCompact by remember(fullPlayerAlpha) {
            derivedStateOf { fullPlayerAlpha() < 1f }
        }

        SideEffect { state.updateAnchors(anchors) }

        LaunchedEffect(nav.playerState) {
            if (state.targetValue != nav.playerState) state.animateTo(nav.playerState)
        }

        LaunchedEffect(state) {
            snapshotFlow { state.settledValue }.collect(nav::changePlayerState)
        }

        // Background Page
        Box(
            Modifier
                .fillMaxWidth()
                .height(with(density) { collapsed.toDp() })
        ) {
            Background(nav, library, player)
        }

        // Player sheet
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer { translationY = offset().coerceAtLeast(0f) }
                .background(Color.Black)
                .anchoredDraggable(state, Orientation.Vertical)
        ) {
            if (showFull) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = fullPlayerAlpha() }
                ) {
                    PlayerFull(nav, library, player)
                }
            }

            if (showCompact) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(AppSizes.miniPlayerHeight)
                        .align(Alignment.TopCenter)
                        .graphicsLayer { alpha = 1f - fullPlayerAlpha() }
                        .clickable {
                            scope.launch {
                                state.animateTo(PlayerSheet.Expanded)
                            }
                        }
                ) {
                    PlayerCompact(library, player)
                }
            }
        }

        // Queue
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer { translationY = size.height + offset() }
                .nestedScroll(queueConnection)
        ) {
            Queue(library, player)
        }

        // Bottom navigation
        Box(
            Modifier
                .fillMaxWidth()
                .height(AppSizes.navigationHeight)
                .align(Alignment.BottomCenter)
                .graphicsLayer {
                    translationY = size.height *
                            (expanded() / AppSizes.NAVIGATION_HIDE_FACTOR).coerceIn(0f, 1f)
                }
                .anchoredDraggable(state, Orientation.Vertical)
        ) {
            Navigation(nav)
        }
    }
}

private fun queueNestedScrollConnection(
    state: AnchoredDraggableState<PlayerSheet>,
): NestedScrollConnection = object : NestedScrollConnection {
    private var sheetDragged = false

    private fun drag(delta: Float): Offset {
        val consumed = state.dispatchRawDelta(delta)
        if (consumed != 0f) sheetDragged = true
        return Offset(0f, consumed)
    }

    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset =
        if (source == NestedScrollSource.UserInput &&
            available.y < 0f &&
            state.offset > state.anchors.positionOf(PlayerSheet.Queue)
        ) drag(available.y) else Offset.Zero

    override fun onPostScroll(
        consumed: Offset,
        available: Offset,
        source: NestedScrollSource,
    ): Offset =
        if (source == NestedScrollSource.UserInput &&
            available.y > 0f &&
            state.offset < 0f
        ) drag(available.y) else Offset.Zero

    override suspend fun onPreFling(available: Velocity): Velocity {
        if (!sheetDragged) return Velocity.Zero

        return try {
            val expanded = state.anchors.positionOf(PlayerSheet.Expanded)
            val queue = state.anchors.positionOf(PlayerSheet.Queue)
            val goExpanded = available.y > FLING_VELOCITY_THRESHOLD ||
                    state.offset > (expanded + queue) / 2f

            state.animateTo(if (goExpanded) PlayerSheet.Expanded else PlayerSheet.Queue)
            Velocity(0f, available.y)
        } finally {
            sheetDragged = false
        }
    }

    override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
        sheetDragged = false
        return Velocity.Zero
    }
}

private fun AnchoredDraggableState<PlayerSheet>.safeOffset(
    collapsedOffset: Float,
    heightPx: Float,
): Float = offset.takeIf { it.isFinite() } ?: when (currentValue) {
    PlayerSheet.Collapsed -> collapsedOffset
    PlayerSheet.Expanded -> 0f
    PlayerSheet.Queue -> -heightPx
}