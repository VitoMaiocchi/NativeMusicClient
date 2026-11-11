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
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import ch.vitomaiocchi.navidromeclient.interfaces.MediaLibrary
import ch.vitomaiocchi.navidromeclient.interfaces.Player
import ch.vitomaiocchi.navidromeclient.ui.AppNavigationViewModel
import ch.vitomaiocchi.navidromeclient.ui.PlayerSheet
import kotlin.math.roundToInt

@Composable
internal fun HomeScreen2(
    nav: AppNavigationViewModel,
    library: MediaLibrary,
    player: Player,
) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val collapsedHeight = with(density) { maxHeight.toPx() - 100.dp.toPx() }

        val state = remember {
            AnchoredDraggableState(nav.playerState)
        }

        SideEffect {
            state.updateAnchors(
                DraggableAnchors {
                    PlayerSheet.Collapsed at collapsedHeight
                    PlayerSheet.Expanded at 0f
                    PlayerSheet.Queue at 0f
                }
            )
        }

        LaunchedEffect(nav.playerState) {
            state.animateTo(nav.playerState)
        }

        LaunchedEffect(state) {
            snapshotFlow { state.settledValue }
                .collect(nav::changePlayerState)
        }

        Box(Modifier.fillMaxSize().background(Color.DarkGray))

        Box(
            Modifier
                .fillMaxWidth()
                .height(maxHeight)
                .offset { IntOffset(0, state.requireOffset().roundToInt()) }
                .background(Color.White)
                .anchoredDraggable(state, Orientation.Vertical)
        )
    }
}