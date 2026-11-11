package ch.vitomaiocchi.navidromeclient.ui.screens

import androidx.compose.foundation.background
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
        listOf(
            AppPage.Playlists to AppIcons.QueueMusic,
            AppPage.Tracks to AppIcons.MusicNote,
            AppPage.Albums to AppIcons.Album,
            AppPage.Artists to AppIcons.Artist,
            AppPage.Settings to AppIcons.Settings,
        ).forEach { (page, icon) ->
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
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .clipToBounds()
            .background(Color.DarkGray)
    ) {
        val height = constraints.maxHeight.toFloat()
        val collapsed = height - with(LocalDensity.current) {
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
        val queueConnection = remember(state) {
            queueNestedScrollConnection(state)
        }

        val showFull by remember(state, collapsed, height) {
            derivedStateOf {
                state.safeOffset(collapsed, height) < collapsed
            }
        }

        val showCompact by remember(state, collapsed, height) {
            derivedStateOf {
                state.safeOffset(collapsed, height) >
                        collapsed * (1f - AppSizes.PLAYER_HIDE_FACTOR)
            }
        }

        SideEffect { state.updateAnchors(anchors) }

        LaunchedEffect(nav.playerState) {
            if (state.targetValue != nav.playerState)
                state.animateTo(nav.playerState)
        }

        LaunchedEffect(state) {
            snapshotFlow { state.settledValue }
                .collect(nav::changePlayerState)
        }

        Box(
            Modifier
                .fillMaxWidth()
                .height(with(LocalDensity.current) { collapsed.toDp() })
        ) {
            Background(nav, library, player)
        }

        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    translationY = state.safeOffset(collapsed, height)
                        .coerceAtLeast(0f)
                }
                .background(Color.Black)
                .anchoredDraggable(state, Orientation.Vertical)
        ) {
            if (showFull) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            val offset = state.safeOffset(collapsed, height)
                            val expanded = (1f - offset / collapsed)
                                .coerceIn(0f, 1f)

                            alpha = (expanded / AppSizes.PLAYER_HIDE_FACTOR)
                                .coerceIn(0f, 1f)
                        }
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
                        .graphicsLayer {
                            val offset = state.safeOffset(collapsed, height)
                            val expanded = (1f - offset / collapsed)
                                .coerceIn(0f, 1f)

                            alpha = 1f - (
                                    expanded / AppSizes.PLAYER_HIDE_FACTOR
                                    ).coerceIn(0f, 1f)
                        }
                ) {
                    PlayerCompact(library, player)
                }
            }
        }

        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    translationY = size.height +
                            state.safeOffset(collapsed, height)
                }
                .nestedScroll(queueConnection)
        ) {
            Queue(library, player)
        }

        Box(
            Modifier
                .fillMaxWidth()
                .height(AppSizes.navigationHeight)
                .align(Alignment.BottomCenter)
                .graphicsLayer {
                    val expanded = (
                            1f - state.safeOffset(collapsed, height) / collapsed
                            ).coerceIn(0f, 1f)

                    translationY = size.height *
                            (expanded / AppSizes.NAVIGATION_HIDE_FACTOR)
                                .coerceIn(0f, 1f)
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

    override fun onPreScroll(
        available: Offset,
        source: NestedScrollSource,
    ): Offset {
        if (source != NestedScrollSource.UserInput || available.y >= 0f)
            return Offset.Zero

        if (state.offset <= state.anchors.positionOf(PlayerSheet.Queue))
            return Offset.Zero

        val consumed = state.dispatchRawDelta(available.y)
        sheetDragged = sheetDragged || consumed != 0f
        return Offset(0f, consumed)
    }

    override fun onPostScroll(
        consumed: Offset,
        available: Offset,
        source: NestedScrollSource,
    ): Offset {
        if (source != NestedScrollSource.UserInput || available.y <= 0f)
            return Offset.Zero

        if (state.offset >= 0f)
            return Offset.Zero

        val consumedY = state.dispatchRawDelta(available.y)
        sheetDragged = sheetDragged || consumedY != 0f
        return Offset(0f, consumedY)
    }

    override suspend fun onPreFling(available: Velocity): Velocity {
        if (!sheetDragged) return Velocity.Zero

        return try {
            val expanded = state.anchors.positionOf(PlayerSheet.Expanded)
            val queue = state.anchors.positionOf(PlayerSheet.Queue)

            state.animateTo(
                if (available.y > 1000f || state.offset > (expanded + queue) / 2f)
                    PlayerSheet.Expanded
                else
                    PlayerSheet.Queue
            )

            Velocity(0f, available.y)
        } finally {
            sheetDragged = false
        }
    }

    override suspend fun onPostFling(
        consumed: Velocity,
        available: Velocity,
    ): Velocity {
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