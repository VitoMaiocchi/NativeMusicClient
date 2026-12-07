/*
Type II File
Both humans and (AI/autonomous agents) may modify this file.
However all AI changes must be kept to an absolute minimum.
AI agents may not write or modify any comments. Any AI code
must be written in a way where it is understandable without comments.
*/

package ch.vitomaiocchi.navidromeclient.ui.util

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import ch.vitomaiocchi.navidromeclient.ui.theme.AppColors
import ch.vitomaiocchi.navidromeclient.ui.theme.AppIcons
import ch.vitomaiocchi.navidromeclient.ui.theme.AppSizes
import kotlin.math.abs
import kotlin.math.roundToInt
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

@Composable
internal fun SwipeableTile(
    onSwipe: (() -> Unit)?,
    modifier: Modifier = Modifier,
    onSwipeBack: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val thresholdPx = with(LocalDensity.current) { AppSizes.control.toPx() }
    val maxDragPx = with(LocalDensity.current) { (AppSizes.control * 2).toPx() }
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val minOffset = if (onSwipeBack != null) -maxDragPx else 0f
    val maxOffset = if (onSwipe != null) maxDragPx else 0f

    var offset by remember { mutableFloatStateOf(0f) }
    var snapBack by remember { mutableStateOf<Job?>(null) }

    Box(
        modifier
            .clipToBounds()
            .draggable(
                orientation = Orientation.Horizontal,
                state = rememberDraggableState { delta ->
                    val before = abs(offset)
                    offset = (offset + delta).coerceIn(minOffset, maxOffset)
                    if ((before < thresholdPx) != (abs(offset) < thresholdPx)) {
                        haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
                    }
                },
                onDragStarted = { snapBack?.cancel() },
                onDragStopped = {
                    if (offset > thresholdPx) onSwipe?.invoke()
                    if (offset < -thresholdPx) onSwipeBack?.invoke()
                    snapBack = scope.launch {
                        animate(
                            offset,
                            0f,
                            animationSpec = tween(AppSizes.ANIMATION_MILLIS, easing = LinearOutSlowInEasing),
                        ) { value, _ ->
                            offset = value
                        }
                    }
                },
            ),
    ) {
        Box(Modifier.matchParentSize()) {
            SwipeReveal(AppIcons.Queue, AppColors.primary, Alignment.CenterStart, thresholdPx) { offset }
            SwipeReveal(AppIcons.Delete, AppColors.destructive, Alignment.CenterEnd, thresholdPx) { -offset }
        }
        Box(Modifier.graphicsLayer { translationX = offset }) {
            content()
        }
    }
}

@Composable
private fun BoxScope.SwipeReveal(
    icon: ImageVector,
    color: Color,
    alignment: Alignment,
    thresholdPx: Float,
    revealed: () -> Float,
) {
    Box(
        Modifier
            .align(alignment)
            .fillMaxHeight()
            .layout { measurable, constraints ->
                val width = revealed().roundToInt().coerceIn(0, constraints.maxWidth)
                val placeable = measurable.measure(
                    constraints.copy(minWidth = width, maxWidth = width),
                )
                layout(width, placeable.height) { placeable.place(0, 0) }
            }
            .clipToBounds()
            .background(color),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = AppColors.background,
            modifier = Modifier
                .requiredSize(AppSizes.xl)
                .graphicsLayer { alpha = (revealed() / thresholdPx).coerceIn(0f, 1f) },
        )
    }
}
