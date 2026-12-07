package ch.vitomaiocchi.navidromeclient.ui.util

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import ch.vitomaiocchi.navidromeclient.ui.theme.AppColors
import ch.vitomaiocchi.navidromeclient.ui.theme.AppSizes
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

private const val HideDelayMillis = 1_000L

private class Thumb(val top: Float, val height: Float, val range: Float, val scrollable: Int)

private fun LazyGridState.thumb(viewport: Float, minHeight: Float): Thumb? {
    val info = layoutInfo
    val total = info.totalItemsCount
    val visible = info.visibleItemsInfo
    val first = visible.firstOrNull() ?: return null
    val scrollable = total - visible.size
    if (scrollable <= 0 || viewport <= 0f) return null
    val rowItems = visible.count { it.offset.y == first.offset.y }
    val itemHeight = first.size.height.coerceAtLeast(1)
    val position = first.index + firstVisibleItemScrollOffset.toFloat() / itemHeight * rowItems
    val height = (viewport * visible.size / total).coerceIn(minHeight, viewport)
    val range = viewport - height
    return Thumb(range * (position / scrollable).coerceIn(0f, 1f), height, range, scrollable)
}

@Composable
internal fun ScrollbarBox(
    state: LazyGridState,
    modifier: Modifier = Modifier,
    content: @Composable (Modifier) -> Unit,
) {
    val density = LocalDensity.current
    val width = with(density) { AppSizes.xxs.toPx() }
    val margin = with(density) { AppSizes.xxs.toPx() }
    val touchWidth = with(density) { AppSizes.l.toPx() }
    val minHeight = with(density) { AppSizes.control.toPx() }
    val alpha = remember { Animatable(0f) }
    var dragging by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(state) {
        snapshotFlow { state.isScrollInProgress || dragging }.collectLatest { active ->
            if (active) {
                alpha.animateTo(1f, tween(AppSizes.ANIMATION_MILLIS))
            } else {
                delay(HideDelayMillis)
                alpha.animateTo(0f, tween(AppSizes.ANIMATION_MILLIS))
            }
        }
    }

    val drag = Modifier.pointerInput(state) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            if (alpha.value == 0f || down.position.x < size.width - touchWidth) return@awaitEachGesture
            val thumb = state.thumb(size.height.toFloat(), minHeight) ?: return@awaitEachGesture
            if (down.position.y !in thumb.top..thumb.top + thumb.height) return@awaitEachGesture

            down.consume()
            dragging = true
            val grab = down.position.y - thumb.top
            var seek: Job? = null
            try {
                while (true) {
                    val change = awaitPointerEvent(PointerEventPass.Initial).changes
                        .firstOrNull { it.id == down.id } ?: break
                    change.consume()
                    if (!change.pressed) break
                    val fraction = ((change.position.y - grab) / thumb.range).coerceIn(0f, 1f)
                    val target = (fraction * thumb.scrollable).toInt()
                    seek?.cancel()
                    seek = scope.launch { state.scrollToItem(target) }
                }
            } finally {
                dragging = false
            }
        }
    }

    Box(modifier) {
        content(drag)
        Spacer(
            Modifier
                .matchParentSize()
                .graphicsLayer { this.alpha = alpha.value }
                .drawBehind {
                    if (alpha.value == 0f) return@drawBehind
                    val thumb = state.thumb(size.height, minHeight) ?: return@drawBehind
                    drawRoundRect(
                        color = if (dragging) AppColors.secondary else AppColors.muted,
                        topLeft = Offset(size.width - width - margin, thumb.top),
                        size = Size(width, thumb.height),
                        cornerRadius = CornerRadius(width / 2f),
                    )
                },
        )
    }
}
