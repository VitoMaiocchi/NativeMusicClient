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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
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
import androidx.compose.ui.unit.dp
import ch.vitomaiocchi.navidromeclient.interfaces.MediaLibrary
import ch.vitomaiocchi.navidromeclient.interfaces.Player
import ch.vitomaiocchi.navidromeclient.ui.AppNavigationViewModel
import ch.vitomaiocchi.navidromeclient.ui.PlayerSheet
import ch.vitomaiocchi.navidromeclient.ui.theme.AppSizes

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
    ) {
        val density = LocalDensity.current
        val heightPx = with(density) { maxHeight.toPx() }
        val navHeightPx = with(density) { AppSizes.navigationHeight.toPx() }

        val collapsedOffset = heightPx - with(density) {
            (AppSizes.miniPlayerHeight + AppSizes.navigationHeight).toPx()
        }

        val anchors = remember(collapsedOffset, heightPx) {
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

        Box(
            Modifier
                .fillMaxSize()
                .background(Color.DarkGray)
        )

        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val offset = state.offset
                    translationY = if (offset.isFinite()) {
                        offset
                    } else {
                        when (state.currentValue) {
                            PlayerSheet.Collapsed -> collapsedOffset
                            PlayerSheet.Expanded -> 0f
                            PlayerSheet.Queue -> -heightPx
                        }
                    }
                }
                .background(Color.White)
                .anchoredDraggable(state, Orientation.Vertical)
        )

        Queue(state)

        Box(
            Modifier
                .fillMaxWidth()
                .height(AppSizes.navigationHeight)
                .align(Alignment.BottomCenter)
                .graphicsLayer {
                    val offset = state.offset
                    val safeOffset = if (offset.isFinite()) {
                        offset
                    } else {
                        when (state.currentValue) {
                            PlayerSheet.Collapsed -> collapsedOffset
                            PlayerSheet.Expanded -> 0f
                            PlayerSheet.Queue -> -heightPx
                        }
                    }

                    val expanded = (
                            1f - safeOffset / collapsedOffset
                            ).coerceIn(0f, 1f)

                    val hidden = (
                            expanded / AppSizes.navigationHideFactor
                            ).coerceIn(0f, 1f)

                    translationY = size.height * hidden
                }
                .background(Color.Blue)
                .anchoredDraggable(state, Orientation.Vertical)
        )
    }
}

@Composable
private fun Queue(
    state: AnchoredDraggableState<PlayerSheet>,
) {
    val listState = rememberLazyListState()

    LaunchedEffect(state) {
        snapshotFlow { state.targetValue }
            .collect { target ->
                if (target == PlayerSheet.Queue)
                    listState.scrollToItem(0)
            }
    }

    val connection = remember(state, listState) {
        object : NestedScrollConnection {
            private var dismiss: Boolean? = null

            override fun onPreScroll(
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                if (
                    source != NestedScrollSource.UserInput ||
                    available.y == 0f
                ) return Offset.Zero

                if (dismiss == null) {
                    dismiss = available.y > 0f &&
                            !listState.canScrollBackward &&
                            state.offset.isFinite() &&
                            state.offset < 0f
                }

                if (dismiss != true)
                    return Offset.Zero

                return Offset(
                    0f,
                    state.dispatchRawDelta(available.y)
                )
            }

            override suspend fun onPreFling(
                available: Velocity,
            ): Velocity {
                if (dismiss != true) {
                    dismiss = null
                    return Velocity.Zero
                }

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
                    dismiss = null
                }
            }

            override suspend fun onPostFling(
                consumed: Velocity,
                available: Velocity,
            ): Velocity {
                dismiss = null
                return Velocity.Zero
            }
        }
    }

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
            .background(Color(0xFFEEEEEE))
            .nestedScroll(connection)
    ) {
        LazyColumn(state = listState) {
            item(key = "header", contentType = "header") {
                Text(
                    "Queue",
                    Modifier.padding(20.dp)
                )
            }

            items(
                count = 30,
                key = { it },
                contentType = { "track" },
            ) {
                Text(
                    "Track ${it + 1}",
                    Modifier
                        .fillMaxWidth()
                        .padding(20.dp)
                )
            }
        }
    }
}