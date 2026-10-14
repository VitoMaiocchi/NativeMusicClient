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
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import ch.vitomaiocchi.navidromeclient.ui.theme.AppColors
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * A row that can be pulled to the right to reveal [color], running [onSwipe] if it is let
 * go past [SwipeThreshold] and always springing back, so the action stays repeatable
 * instead of removing the row. The reveal is capped at [SwipeMaxDrag] so the colour
 * behind it never runs out.
 */
private val SwipeThreshold = 40.dp
private val SwipeMaxDrag = 80.dp
private const val SwipeSnapBackMillis = 200

@Composable
internal fun SwipeableTile(
    onSwipe: () -> Unit,
    modifier: Modifier = Modifier,
    color: Color = AppColors.accentFallback,
    content: @Composable () -> Unit,
) {
    val thresholdPx = with(LocalDensity.current) { SwipeThreshold.toPx() }
    val maxDragPx = with(LocalDensity.current) { SwipeMaxDrag.toPx() }
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    var offset by remember { mutableFloatStateOf(0f) }
    val snapBack = remember { SnapBack() }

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
                    onDragStarted = { snapBack.job?.cancel() },
                    onDragStopped = {
                        if (offset > thresholdPx) onSwipe()
                        snapBack.job = scope.launch {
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
                    .width(with(LocalDensity.current) { offset.toDp() })
                    .background(color),
            )
            content()
        }
    }
}

/** Holds the spring-back animation so a new drag can cut it short. */
private class SnapBack {
    var job: Job? = null
}
