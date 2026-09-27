package ch.vitomaiocchi.navidromeclient.ui
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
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
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

enum class PlayerState { Collapsed, Expanded, Queue }

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(
    nav: AppNavigationViewModel,
    playerActive: Boolean = true,
    miniPlayerHeight: Dp = 60.dp,
    navigationHeight: Dp = 80.dp,
) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val screenPx = with(density) { maxHeight.toPx() }
        val miniPx = with(density) { miniPlayerHeight.toPx() }
        val navPx = with(density) { navigationHeight.toPx() }
        val growth = screenPx - miniPx - navPx

        // True while a queue item is being dragged; the sheet ignores scroll/fling meanwhile.
        var reordering by remember { mutableStateOf(false) }

        val state = remember {
            AnchoredDraggableState(
                initialValue = PlayerState.Collapsed,
                // Commit as soon as you've dragged past ~35% toward the next anchor.
                positionalThreshold = { distance -> distance * 0.35f },
                // A light flick is enough to change page.
                velocityThreshold = { with(density) { 60.dp.toPx() } },
                // Quick, deterministic snap — no lingering motion after release.
                snapAnimationSpec = tween(durationMillis = 120, easing = FastOutSlowInEasing),
                // Heavily damped decay: kills the momentum fling almost immediately,
                // so the snap tween takes over instead of a long physics glide.
                decayAnimationSpec = exponentialDecay(frictionMultiplier = 8f),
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

        LaunchedEffect(nav.playerState) { state.animateTo(nav.playerState) }
        LaunchedEffect(state) {
            snapshotFlow { state.settledValue }.collect { nav.changePlayerState(it) }
        }

        // Back closes the sheet step by step, then pops pages.
        BackHandler(enabled = nav.playerState != PlayerState.Collapsed || nav.pageStack.size > 1) {
            when (nav.playerState) {
                PlayerState.Queue -> nav.changePlayerState(PlayerState.Expanded)
                PlayerState.Expanded -> nav.changePlayerState(PlayerState.Collapsed)
                PlayerState.Collapsed -> nav.popPage()
            }
        }

        // Background (current page)
        Box(
            Modifier
                .fillMaxWidth()
                .height(maxHeight - navigationHeight - if (playerActive) miniPlayerHeight else 0.dp)
                .graphicsLayer { alpha = if (factor() >= 1f) 0f else 1f }
        ) { AppPageWidget(nav.pageStack.last(), nav) }

        // Player + navbar
        Column(Modifier.align(Alignment.BottomCenter)) {
            if (playerActive) {
                PlayerPlaceholder(
                    Modifier
                        .fillMaxWidth()
                        .animatedHeight { lerp(miniPx, screenPx, factor().coerceIn(0f, 1f)) }
                        // Only the collapsed mini player responds to a tap by expanding.
                        .clickable(enabled = nav.playerState == PlayerState.Collapsed) {
                            nav.changePlayerState(PlayerState.Expanded)
                        }
                        .anchoredDraggable(state, Orientation.Vertical)
                )
            }
            NavBarPlaceholder(
                onSelect = nav::setRoot,
                modifier = Modifier
                    .fillMaxWidth()
                    .animatedHeight { navPx * (1f - factor()).coerceIn(0f, 1f) },
            )
        }

        // Queue slides in over the expanded player
        val connection = remember(state, growth) {
            SheetConnection(state, queueOffset = -2 * growth, isReordering = { reordering })
        }
        QueuePlaceholder(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxSize()
                .graphicsLayer {
                    val q = (factor() - 1f).coerceIn(0f, 1f)
                    translationY = (1f - q) * screenPx
                }
                .nestedScroll(connection),
            onReorderingChange = { reordering = it },
        )
    }
}

// ---------- Placeholders (replace each with the real thing) ----------

@Composable
fun PlayerPlaceholder(modifier: Modifier = Modifier) =
    Placeholder("Player", Color(0xFFA5D6A7), modifier)

/** Background is a warm pastel orange; use a deep warm brown so labels read clearly. */
private val NavBarBackground = Color(0xFFFFCC80)
private val NavBarLabel = Color(0xFF5D4037)

@Composable
fun NavBarPlaceholder(onSelect: (AppPage) -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxSize().background(NavBarBackground),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        listOf(
            "Playlists" to AppPage.Playlists,
            "Albums" to AppPage.Albums,
            "Tracks" to AppPage.Tracks,
            "Search" to AppPage.Search,
        ).forEach { (name, page) ->
            TextButton(onClick = { onSelect(page) }, Modifier.weight(1f)) {
                Text(name, color = NavBarLabel)
            }
        }
    }
}

@Composable
fun QueuePlaceholder(
    modifier: Modifier = Modifier,
    onReorderingChange: (Boolean) -> Unit = {},
) {
    var queue by remember { mutableStateOf(List(40) { "Queue item $it" }) }
    val listState = rememberLazyListState()
    val reorderState = rememberReorderableLazyListState(listState) { from, to ->
        queue = queue.toMutableList().apply { add(to.index, removeAt(from.index)) }
    }

    Box(modifier.background(Color(0xFFCE93D8))) {
        // LazyColumn only composes visible rows, so the queue is already lazy.
        LazyColumn(Modifier.fillMaxSize(), state = listState) {
            items(queue, key = { it }) { label ->
                ReorderableItem(reorderState, key = label) { isDragging ->
                    val elevation by animateDpAsState(if (isDragging) 8.dp else 0.dp)
                    Surface(shadowElevation = elevation, color = Color(0xFFCE93D8)) {
                        Text(
                            label,
                            Modifier
                                .fillMaxWidth()
                                .longPressDraggableHandle(
                                    onDragStarted = { onReorderingChange(true) },
                                    onDragStopped = { onReorderingChange(false) },
                                )
                                .padding(16.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Placeholder(name: String, color: Color, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize().background(color), contentAlignment = Alignment.Center) {
        Text(name)
    }
}

// ---------- Sheet plumbing ----------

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