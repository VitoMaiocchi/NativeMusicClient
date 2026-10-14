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
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import ch.vitomaiocchi.navidromeclient.interfaces.MediaLibrary
import ch.vitomaiocchi.navidromeclient.interfaces.Player
import ch.vitomaiocchi.navidromeclient.ui.theme.AppColors
import ch.vitomaiocchi.navidromeclient.ui.AppNavigationViewModel
import ch.vitomaiocchi.navidromeclient.ui.PlayerSheet
import kotlin.math.roundToInt

/**
 * The whole app: the page that is open, the player above it and the queue above that. The
 * three are one sheet pulled up in two steps - collapsed shows the mini player above the
 * navigation bar, expanded the player alone, queue the queue - so the drag between them is
 * one gesture on one value: the [AnchoredDraggableState] anchors sit at 0, -growth and
 * -2 * growth, and factor() maps the live offset onto 0..2, read only from layout and draw.
 * With nothing playing the sheet is pinned collapsed, the queue running out taking the
 * player with it, and back closes the sheet one stop at a time before it pops pages.
 * SheetConnection lets upward drags through to the sheet until it is fully open and passes
 * leftover downward ones to the top of the queue, and animatedHeight sizes a box from a
 * pixel value that is still moving.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun HomeScreen(
    nav: AppNavigationViewModel,
    library: MediaLibrary,
    player: Player,
    miniPlayerHeight: Dp = 60.dp,
    navigationHeight: Dp = 80.dp,
) {
    val track by player.currentTrack.collectAsState(initial = null)
    val playerActive = track != null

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

        SideEffect {
            state.updateAnchors(
                DraggableAnchors {
                    PlayerSheet.Collapsed at 0f
                    PlayerSheet.Expanded at -growth
                    PlayerSheet.Queue at -2 * growth
                }
            )
        }

        fun factor(): Float {
            if (!playerActive) return 0f
            val offset = state.offset
            return if (offset.isNaN()) 0f else (-offset / growth).coerceIn(0f, 2f)
        }

        val showMini by remember(growth, playerActive) { derivedStateOf { factor() < ExpandFade } }
        val showFull by remember(growth, playerActive) { derivedStateOf { factor() > 0f } }

        LaunchedEffect(playerActive) {
            if (!playerActive) nav.changePlayerState(PlayerSheet.Collapsed)
        }

        LaunchedEffect(nav.playerState) { state.animateTo(nav.playerState) }
        LaunchedEffect(state) {
            snapshotFlow { state.settledValue }.collect { nav.changePlayerState(it) }
        }

        BackHandler(enabled = nav.playerState != PlayerSheet.Collapsed || nav.pageStack.size > 1) {
            when (nav.playerState) {
                PlayerSheet.Queue -> nav.changePlayerState(PlayerSheet.Expanded)
                PlayerSheet.Expanded -> nav.changePlayerState(PlayerSheet.Collapsed)
                PlayerSheet.Collapsed -> nav.popPage()
            }
        }

        Box(
            Modifier
                .fillMaxWidth()
                .height(screenHeight - navigationHeight - if (playerActive) miniPlayerHeight else 0.dp)
                .graphicsLayer { alpha = if (factor() >= 1f) 0f else 1f },
        ) {
            AppPageWidget(nav.pageStack.last(), nav, library, player)
        }

        Column(Modifier.align(Alignment.BottomCenter)) {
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
                        .fillMaxWidth()
                        .animatedHeight { lerp(miniPx, screenPx, factor().coerceIn(0f, 1f)) }
                        .clickable(enabled = nav.playerState == PlayerSheet.Collapsed) {
                            nav.changePlayerState(PlayerSheet.Expanded)
                        }
                        .anchoredDraggable(state, Orientation.Vertical),
                )
            }
            NavigationBarWidget(
                nav = nav,
                modifier = Modifier
                    .fillMaxWidth()
                    .animatedHeight { navPx * (1f - factor()).coerceIn(0f, 1f) },
            )
        }

        val connection = remember(state, growth) {
            SheetConnection(state, queueOffset = -2 * growth, isReordering = { reordering })
        }
        QueueWidget(
            player = player,
            library = library,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxSize()
                .graphicsLayer {
                    val revealed = (factor() - 1f).coerceIn(0f, 1f)
                    translationY = (1f - revealed) * screenPx
                }
                .nestedScroll(connection),
            onReorderingChange = { reordering = it },
        )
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

private fun Modifier.animatedHeight(px: () -> Float) = layout { measurable, constraints ->
    val height = px().roundToInt().coerceAtLeast(0)
    val placeable = measurable.measure(constraints.copy(minHeight = height, maxHeight = height))
    layout(placeable.width, height) { placeable.place(0, 0) }
}
