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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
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
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val navigationHeight = AppSizes.navigationHeight
        val navigationHeightPx = with(density) { navigationHeight.toPx() }
        val collapsedOffset = with(density) {
            (maxHeight - AppSizes.miniPlayerHeight - navigationHeight).toPx()
        }

        val anchors = remember(collapsedOffset) {
            DraggableAnchors {
                PlayerSheet.Collapsed at collapsedOffset
                PlayerSheet.Expanded at 0f
            }
        }

        val state = remember {
            AnchoredDraggableState(
                if (nav.playerState == PlayerSheet.Collapsed)
                    PlayerSheet.Collapsed else PlayerSheet.Expanded
            )
        }

        SideEffect { state.updateAnchors(anchors) }

        LaunchedEffect(nav.playerState) {
            val target = if (nav.playerState == PlayerSheet.Collapsed)
                PlayerSheet.Collapsed else PlayerSheet.Expanded

            if (state.targetValue != target) state.animateTo(target)
        }

        LaunchedEffect(state) {
            snapshotFlow { state.settledValue }.collect { settled ->
                val target = if (settled == PlayerSheet.Collapsed)
                    PlayerSheet.Collapsed
                else if (nav.playerState == PlayerSheet.Queue)
                    PlayerSheet.Queue
                else PlayerSheet.Expanded

                if (nav.playerState != target) nav.changePlayerState(target)
            }
        }

        Box(Modifier.fillMaxSize().background(Color.DarkGray))

        // Player
        Box(
            Modifier
                .fillMaxSize()
                .offset { IntOffset(0, state.requireOffset().roundToInt()) }
                .background(Color.White)
                .anchoredDraggable(state, Orientation.Vertical)
        )

        // Navigation
        Box(
            Modifier
                .fillMaxWidth()
                .height(navigationHeight)
                .align(Alignment.BottomCenter)
                .offset {
                    val expanded = (
                            1f - state.requireOffset() / collapsedOffset
                            ).coerceIn(0f, 1f)

                    val hideProgress = (
                            expanded / AppSizes.navigationHideFactor
                            ).coerceIn(0f, 1f)

                    IntOffset(0, (navigationHeightPx * hideProgress).roundToInt())
                }
                .background(Color.Blue)
                .anchoredDraggable(state, Orientation.Vertical)
        )
    }
}