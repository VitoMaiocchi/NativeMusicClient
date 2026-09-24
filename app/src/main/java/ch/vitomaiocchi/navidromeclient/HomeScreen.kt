package ch.vitomaiocchi.navidromeclient

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.AnchoredDraggableState
import androidx.compose.foundation.gestures.DraggableAnchors
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.anchoredDraggable
import androidx.compose.foundation.gestures.animateTo
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import kotlin.math.roundToInt
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.animation.core.tween

enum class PlayerState { Collapsed, Expanded, Queue }

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(
    requestedState: PlayerState,                    // app -> sheet
    onPlayerStateSettled: (PlayerState) -> Unit,    // sheet -> app
    playerActive: Boolean = true,
    isReordering: () -> Boolean = { false },
    miniPlayerHeight: Dp = 60.dp,
    navigationHeight: Dp = 80.dp,
) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val screenPx = with(density) { maxHeight.toPx() }
        val miniPx = with(density) { miniPlayerHeight.toPx() }
        val navPx = with(density) { navigationHeight.toPx() }
        val growth = screenPx - miniPx - navPx

        val state = remember {
            AnchoredDraggableState(
                initialValue = PlayerState.Collapsed,
                positionalThreshold = { distance -> distance * 0.5f },
                velocityThreshold = { with(density) { 125.dp.toPx() } },
                snapAnimationSpec = tween(160, easing = FastOutSlowInEasing),
                decayAnimationSpec = exponentialDecay(),
            )
        }

        // Offsets are negative going up: 0 = collapsed, -growth = expanded, -2*growth = queue.
        SideEffect {
            state.updateAnchors(
                DraggableAnchors {
                    PlayerState.Collapsed at 0f
                    PlayerState.Expanded at -growth
                    PlayerState.Queue at -2 * growth
                }
            )
        }

        // 0..2, same meaning as your AnimationController value. Read only in layout/draw lambdas.
        fun factor(): Float {
            val o = state.offset
            return if (o.isNaN()) 0f else (-o / growth).coerceIn(0f, 2f)
        }

        LaunchedEffect(requestedState) { state.animateTo(requestedState) }
        LaunchedEffect(state) {
            snapshotFlow { state.settledValue }.collect(onPlayerStateSettled)
        }

        // Background (current page)
        Box(
            Modifier
                .fillMaxWidth()
                .height(maxHeight - navigationHeight - if (playerActive) miniPlayerHeight else 0.dp)
                .graphicsLayer { alpha = if (factor() >= 1f) 0f else 1f }
        ) { Placeholder("Background", Color(0xFF90CAF9)) }

        // Player + navbar
        Column(Modifier.align(Alignment.BottomCenter)) {
            if (playerActive) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .animatedHeight { lerp(miniPx, screenPx, factor().coerceIn(0f, 1f)) }
                        .anchoredDraggable(state, Orientation.Vertical)
                ) { Placeholder("Player", Color(0xFFA5D6A7)) }
            }
            Box(
                Modifier
                    .fillMaxWidth()
                    .animatedHeight { navPx * (1f - factor()).coerceIn(0f, 1f) }
            ) { Placeholder("NavBar", Color(0xFFFFCC80)) }
        }

        // Queue slides in over the expanded player
        val connection = remember(state, growth) {
            SheetConnection(state, queueOffset = -2 * growth, isReordering = isReordering)
        }
        QueuePlaceholder(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxSize()
                .graphicsLayer {
                    val q = (factor() - 1f).coerceIn(0f, 1f)
                    translationY = (1f - q) * screenPx
                }
                .nestedScroll(connection)
        )
    }
}

/** Sheet takes upward drags until fully open, and takes leftover downward drags when the list is at the top. */
@OptIn(ExperimentalFoundationApi::class)
private class SheetConnection(
    private val state: AnchoredDraggableState<PlayerState>,
    private val queueOffset: Float,
    private val isReordering: () -> Boolean,
) : NestedScrollConnection {

    private fun Float.toOffset() = Offset(0f, this)

    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        if (isReordering() || source != NestedScrollSource.UserInput || available.y >= 0f) return Offset.Zero
        return state.dispatchRawDelta(available.y).toOffset()
    }

    override fun onPostScroll(
        consumed: Offset,
        available: Offset,
        source: NestedScrollSource,
    ): Offset {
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

private fun Modifier.animatedHeight(px: () -> Float) = layout { measurable, constraints ->
    val h = px().roundToInt().coerceAtLeast(0)
    val p = measurable.measure(constraints.copy(minHeight = h, maxHeight = h))
    layout(p.width, h) { p.place(0, 0) }
}

@Composable
private fun Placeholder(name: String, color: Color, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize().background(color), contentAlignment = Alignment.Center) {
        Text(name)
    }
}

@Composable
private fun QueuePlaceholder(modifier: Modifier = Modifier) {
    Box(modifier.background(Color(0xFFCE93D8))) {
        LazyColumn(Modifier.fillMaxSize()) {
            item { Text("Queue", Modifier.padding(16.dp)) }
            items(40) { Text("Queue item $it", Modifier.fillMaxWidth().padding(16.dp)) }
        }
    }
}