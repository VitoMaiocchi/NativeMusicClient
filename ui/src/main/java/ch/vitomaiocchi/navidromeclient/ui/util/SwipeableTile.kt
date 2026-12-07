/*
Type II File
Both humans and (AI/autonomous agents) may modify this file.
However all AI changes must be kept to an absolute minimum.
AI agents may not write or modify any comments. Any AI code
must be written in a way where it is understandable without comments.
*/

package ch.vitomaiocchi.navidromeclient.ui.util

import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import ch.vitomaiocchi.navidromeclient.ui.theme.AppColors
import ch.vitomaiocchi.navidromeclient.ui.theme.AppIcons
import kotlin.math.roundToInt
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

private val SwipeThreshold = 40.dp
private val SwipeMaxDrag = 80.dp
private val SwipeIconSize = 24.dp
private const val SwipeSnapBackMillis = 200

@Composable
internal fun SwipeableTile(
    onSwipe: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val thresholdPx = with(LocalDensity.current) { SwipeThreshold.toPx() }
    val maxDragPx = with(LocalDensity.current) { SwipeMaxDrag.toPx() }
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    var offset by remember { mutableFloatStateOf(0f) }
    var snapBack by remember { mutableStateOf<Job?>(null) }

    Box(modifier) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .draggable(
                    orientation = Orientation.Horizontal,
                    state = rememberDraggableState { delta ->
                        val before = offset
                        offset = (before + delta).coerceIn(0f, maxDragPx)
                        if ((before < thresholdPx) != (offset < thresholdPx)) {
                            haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
                        }
                    },
                    onDragStarted = { snapBack?.cancel() },
                    onDragStopped = {
                        if (offset > thresholdPx) onSwipe()
                        snapBack = scope.launch {
                            animate(
                                offset,
                                0f,
                                animationSpec = tween(SwipeSnapBackMillis, easing = LinearOutSlowInEasing),
                            ) { value, _ ->
                                offset = value
                            }
                        }
                    },
                )
                .height(IntrinsicSize.Min),
        ) {
            Box(
                Modifier
                    .fillMaxHeight()
                    .layout { measurable, constraints ->
                        val width = offset.roundToInt().coerceIn(0, constraints.maxWidth)
                        val placeable = measurable.measure(
                            constraints.copy(minWidth = width, maxWidth = width),
                        )
                        layout(width, placeable.height) { placeable.place(0, 0) }
                    }
                    .clipToBounds()
                    .background(AppColors.swipeAction),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    AppIcons.Queue,
                    contentDescription = null,
                    tint = AppColors.swipeIcon,
                    modifier = Modifier
                        .requiredSize(SwipeIconSize)
                        .graphicsLayer { alpha = (offset / thresholdPx).coerceIn(0f, 1f) },
                )
            }
            content()
        }
    }
}
