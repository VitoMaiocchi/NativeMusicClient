package ch.vitomaiocchi.navidromeclient.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.AnchoredDraggableState
import androidx.compose.foundation.gestures.DraggableAnchors
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.anchoredDraggable
import androidx.compose.foundation.gestures.animateTo
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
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
import ch.vitomaiocchi.navidromeclient.ui.PlayerSheet
import ch.vitomaiocchi.navidromeclient.ui.theme.AppSizes

@Composable
private fun Background(
    nav: AppNavigationViewModel,
    library: MediaLibrary,
    player: Player,
) {
    Box(
        Modifier
            .fillMaxSize()
            .background(Color(0xFFE3F2FD)),
        contentAlignment = Alignment.Center,
    ) {
        Text("Background")
    }
}

@Composable
private fun Navigation(
    nav: AppNavigationViewModel,
) {
    Box(
        Modifier
            .fillMaxSize()
            .background(Color(0xFFEDE7F6)),
        contentAlignment = Alignment.Center,
    ) {
        Text("Navigation")
    }
}

@Composable
private fun PlayerFull(
    nav: AppNavigationViewModel,
    library: MediaLibrary,
    player: Player,
) {
    Box(
        Modifier
            .fillMaxSize()
            .background(Color(0xFFE8F5E9)),
        contentAlignment = Alignment.Center,
    ) {
        Text("PlayerFull")
    }
}

@Composable
private fun PlayerCompact(
    library: MediaLibrary,
    player: Player,
) {
    Box(
        Modifier
            .fillMaxSize()
            .background(Color(0xFFFFF3E0)),
        contentAlignment = Alignment.Center,
    ) {
        Text("PlayerCompact")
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
        val heightPx = constraints.maxHeight.toFloat()
        val collapsedOffset = heightPx - with(LocalDensity.current) {
            (AppSizes.miniPlayerHeight + AppSizes.navigationHeight).toPx()
        }

        val anchors = remember(heightPx, collapsedOffset) {
            DraggableAnchors {
                PlayerSheet.Collapsed at collapsedOffset
                PlayerSheet.Expanded at 0f
                PlayerSheet.Queue at -heightPx
            }
        }

        val state = remember {
            AnchoredDraggableState(nav.playerState)
        }

        SideEffect {
            state.updateAnchors(anchors)
        }

        LaunchedEffect(nav.playerState) {
            if (state.targetValue != nav.playerState)
                state.animateTo(nav.playerState)
        }

        LaunchedEffect(state) {
            snapshotFlow { state.settledValue }
                .collect(nav::changePlayerState)
        }

        // Queue nested scrolling
        val queueConnection = remember(state) {
            object : NestedScrollConnection {
                private var sheetDragged = false

                override fun onPreScroll(
                    available: Offset,
                    source: NestedScrollSource,
                ): Offset {
                    if (
                        source != NestedScrollSource.UserInput ||
                        available.y >= 0f
                    ) return Offset.Zero

                    val offset = state.offset
                    val queue = state.anchors.positionOf(PlayerSheet.Queue)

                    if (!offset.isFinite() || offset <= queue)
                        return Offset.Zero

                    val consumed = state.dispatchRawDelta(available.y)

                    if (consumed != 0f)
                        sheetDragged = true

                    return Offset(0f, consumed)
                }

                override fun onPostScroll(
                    consumed: Offset,
                    available: Offset,
                    source: NestedScrollSource,
                ): Offset {
                    if (
                        source != NestedScrollSource.UserInput ||
                        available.y <= 0f
                    ) return Offset.Zero

                    val offset = state.offset

                    if (!offset.isFinite() || offset >= 0f)
                        return Offset.Zero

                    val consumedY = state.dispatchRawDelta(available.y)

                    if (consumedY != 0f)
                        sheetDragged = true

                    return Offset(0f, consumedY)
                }

                override suspend fun onPreFling(
                    available: Velocity,
                ): Velocity {
                    if (!sheetDragged)
                        return Velocity.Zero

                    return try {
                        val expanded = state.anchors.positionOf(PlayerSheet.Expanded)
                        val queue = state.anchors.positionOf(PlayerSheet.Queue)
                        val midpoint = (expanded + queue) / 2f

                        state.animateTo(
                            if (
                                available.y > 1000f ||
                                state.offset > midpoint
                            ) {
                                PlayerSheet.Expanded
                            } else {
                                PlayerSheet.Queue
                            }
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
        }

        // Permanent background
        Background(nav, library, player)

        // Full player
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val offset = state.safeOffset(collapsedOffset, heightPx)

                    translationY = offset.coerceAtLeast(0f)
                    alpha = (1f - offset / collapsedOffset).coerceIn(0f, 1f)
                }
                .anchoredDraggable(state, Orientation.Vertical)
        ) {
            PlayerFull(nav, library, player)
        }

        // Compact player
        Box(
            Modifier
                .fillMaxWidth()
                .height(AppSizes.miniPlayerHeight)
                .align(Alignment.TopCenter)
                .graphicsLayer {
                    val offset = state.safeOffset(collapsedOffset, heightPx)

                    translationY = offset
                    alpha = (offset / collapsedOffset).coerceIn(0f, 1f)
                }
        ) {
            PlayerCompact(library, player)
        }

        // Queue
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val offset = state.offset
                    val sheetOffset = if (offset.isFinite()) {
                        offset
                    } else if (state.currentValue == PlayerSheet.Queue) {
                        -size.height
                    } else {
                        0f
                    }

                    translationY = size.height + sheetOffset
                }
                .nestedScroll(queueConnection)
        ) {
            Queue(library, player)
        }

        // Navigation
        Box(
            Modifier
                .fillMaxWidth()
                .height(AppSizes.navigationHeight)
                .align(Alignment.BottomCenter)
                .graphicsLayer {
                    val offset = state.safeOffset(collapsedOffset, heightPx)
                    val expanded = (1f - offset / collapsedOffset)
                        .coerceIn(0f, 1f)

                    translationY = size.height *
                            (expanded / AppSizes.navigationHideFactor).coerceIn(0f, 1f)
                }
                .anchoredDraggable(state, Orientation.Vertical)
        ) {
            Navigation(nav)
        }
    }
}
private fun AnchoredDraggableState<PlayerSheet>.safeOffset(
    collapsedOffset: Float,
    heightPx: Float,
): Float {
    return offset.takeIf { it.isFinite() } ?: when (currentValue) {
        PlayerSheet.Collapsed -> collapsedOffset
        PlayerSheet.Expanded -> 0f
        PlayerSheet.Queue -> -heightPx
    }
}