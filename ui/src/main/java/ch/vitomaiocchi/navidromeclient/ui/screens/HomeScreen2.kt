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
import androidx.compose.foundation.layout.offset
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
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import ch.vitomaiocchi.navidromeclient.interfaces.MediaLibrary
import ch.vitomaiocchi.navidromeclient.interfaces.Player
import ch.vitomaiocchi.navidromeclient.ui.AppNavigationViewModel
import ch.vitomaiocchi.navidromeclient.ui.PlayerSheet
import ch.vitomaiocchi.navidromeclient.ui.theme.AppSizes
import kotlin.math.roundToInt
@Composable
internal fun HomeScreen2(
    nav: AppNavigationViewModel,
    library: MediaLibrary,
    player: Player,
) {
    BoxWithConstraints(Modifier.fillMaxSize().clipToBounds()) {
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

        Box(Modifier.fillMaxSize().background(Color.DarkGray))

        Box(
            Modifier
                .fillMaxSize()
                .offset { IntOffset(0, state.requireOffset().roundToInt()) }
                .background(Color.White)
                .anchoredDraggable(state, Orientation.Vertical)
        )

        Queue(
            state = state,
            heightPx = heightPx,
        )

        Box(
            Modifier
                .fillMaxWidth()
                .height(AppSizes.navigationHeight)
                .align(Alignment.BottomCenter)
                .offset {
                    val expanded = (
                            1f - state.requireOffset() / collapsedOffset
                            ).coerceIn(0f, 1f)

                    val hide = (
                            expanded / AppSizes.navigationHideFactor
                            ).coerceIn(0f, 1f)

                    IntOffset(0, (navHeightPx * hide).roundToInt())
                }
                .background(Color.Blue)
                .anchoredDraggable(state, Orientation.Vertical)
        )
    }
}

@Composable
private fun Queue(
    state: AnchoredDraggableState<PlayerSheet>,
    heightPx: Float,
) {
    val listState = rememberLazyListState()

    LaunchedEffect(state.targetValue) {
        if (state.targetValue == PlayerSheet.Queue)
            listState.scrollToItem(0)
    }

    val connection = remember(state, listState, heightPx) {
        object : NestedScrollConnection {
            private var dismiss: Boolean? = null

            override fun onPreScroll(
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                if (source != NestedScrollSource.UserInput || available.y == 0f)
                    return Offset.Zero

                if (dismiss == null) {
                    dismiss = available.y > 0f &&
                            !listState.canScrollBackward &&
                            state.requireOffset() < 0f
                }

                return if (dismiss == true)
                    Offset(0f, state.dispatchRawDelta(available.y))
                else
                    Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (dismiss != true) {
                    dismiss = null
                    return Velocity.Zero
                }

                return try {
                    state.animateTo(
                        if (
                            available.y > 1000f ||
                            state.requireOffset() > -heightPx / 2f
                        ) PlayerSheet.Expanded else PlayerSheet.Queue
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
            .offset {
                IntOffset(
                    0,
                    (heightPx + state.requireOffset()).roundToInt()
                )
            }
            .background(Color(0xFFEEEEEE))
            .nestedScroll(connection)
    ) {
        LazyColumn(state = listState) {
            item(key = "header") {
                Text("Queue", Modifier.padding(20.dp))
            }

            items(30) {
                Text(
                    "Track ${it + 1}",
                    Modifier.fillMaxWidth().padding(20.dp)
                )
            }
        }
    }
}