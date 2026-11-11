/*
Type II File
Both humans and (AI/autonomous agents) may modify this file.
However all AI changes must be kept to an absolute minimum.
AI agents may not write or modify any comments. Any AI code
must be written in a way where it is understandable without comments.
*/

package ch.vitomaiocchi.navidromeclient.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListItemInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import ch.vitomaiocchi.navidromeclient.interfaces.MediaLibrary
import ch.vitomaiocchi.navidromeclient.interfaces.Player
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

private const val NONE = -1
private const val HEADER_ITEMS = 1
private val RowColor = Color(0xFFEEEEEE)

@Composable
internal fun Queue(
    library: MediaLibrary,
    player: Player,
) {
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val tracks = remember { mutableStateListOf<Int>().apply { addAll(0 until 30) } }
    val reorder = remember(listState, scope) { ReorderState(listState, tracks, scope) }

    val density = LocalDensity.current
    val edgeSize = with(density) { 72.dp.toPx() }
    val maxScrollSpeed = with(density) { 900.dp.toPx() }
    val dragElevation = with(density) { 8.dp.toPx() }

    LaunchedEffect(reorder.active) {
        if (reorder.active) reorder.run(edgeSize, maxScrollSpeed)
    }

    Box(Modifier.fillMaxSize().background(RowColor)) {
        LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
            item(key = "header", contentType = "header") {
                Text("Queue", Modifier.padding(20.dp))
            }

            items(tracks, key = { it }, contentType = { "track" }) { track ->
                val dragged = reorder.key == track

                QueueRow(
                    track = track,
                    // The dragged row is positioned manually; the others animate into place.
                    modifier = if (dragged) Modifier.zIndex(1f) else Modifier.animateItem(),
                    translationY = { reorder.offsetOf(track) },
                    elevation = if (dragged) dragElevation else 0f,
                    handle = Modifier.pointerInput(track) {
                        detectDragGestures(
                            onDragStart = { reorder.start(track) },
                            onDragEnd = reorder::end,
                            onDragCancel = reorder::end,
                            onDrag = { change, amount ->
                                change.consume()
                                reorder.drag(amount.y)
                            },
                        )
                    },
                )
            }
        }
    }
}

@Composable
private fun QueueRow(
    track: Int,
    modifier: Modifier,
    translationY: () -> Float,
    elevation: Float,
    handle: Modifier,
) {
    Row(
        modifier
            .fillMaxWidth()
            .graphicsLayer {
                this.translationY = translationY()
                shadowElevation = elevation
            }
            .background(RowColor),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("Track ${track + 1}", Modifier.weight(1f).padding(20.dp))

        Box(handle.size(48.dp), contentAlignment = Alignment.Center) {
            Text("⠿", fontSize = 22.sp)
        }
    }
}

/**
 * Drag-to-reorder state.
 *
 * The dragged row's position is derived from the finger instead of being patched after each
 * swap: it is drawn at `startTop + delta` (viewport coordinates), i.e. translated by the
 * difference to wherever the list currently lays it out. Swaps and auto-scroll therefore
 * can never make it jump.
 */
@Stable
private class ReorderState(
    private val list: LazyListState,
    private val tracks: MutableList<Int>,
    private val scope: CoroutineScope,
) {
    /** Row being dragged (or settling after release). */
    var key by mutableIntStateOf(NONE)
        private set

    /** True while the finger is down. */
    var active by mutableStateOf(false)
        private set

    private var startTop by mutableFloatStateOf(0f)
    private var delta by mutableFloatStateOf(0f)
    private var settleJob: Job? = null

    fun offsetOf(track: Int): Float {
        if (key != track) return 0f
        val item = list.itemInfo(track) ?: return 0f
        return startTop + delta - item.offset
    }

    fun start(track: Int) {
        val item = list.itemInfo(track) ?: return
        // Continue from the current visual position (matters when re-grabbing a settling row).
        val top = if (key == track) startTop + delta else item.offset.toFloat()
        settleJob?.cancel()
        startTop = top
        delta = 0f
        key = track
        active = true
    }

    fun drag(dy: Float) {
        delta += dy
    }

    fun end() {
        if (!active) return
        active = false
        val track = key
        settleJob = scope.launch {
            list.itemInfo(track)?.let { item ->
                Animatable(delta).animateTo(item.offset - startTop) { delta = value }
            }
            if (key == track) {
                key = NONE
                delta = 0f
            }
        }
    }

    /** Frame loop: edge auto-scroll plus at most one swap per frame. Runs while [active]. */
    suspend fun run(edgeSize: Float, maxSpeed: Float) {
        var lastFrame = 0L
        while (true) {
            val frame = withFrameNanos { it }
            val dt = if (lastFrame == 0L) 0f
            else ((frame - lastFrame) / 1_000_000_000f).coerceAtMost(0.05f)
            lastFrame = frame

            val item = list.itemInfo(key) ?: continue
            val center = startTop + delta + item.size / 2f

            autoScroll(center, dt, edgeSize, maxSpeed)
            swapWithNeighbor(item, center)
        }
    }

    private fun autoScroll(center: Float, dt: Float, edgeSize: Float, maxSpeed: Float) {
        val layout = list.layoutInfo
        val fromTop = center - layout.viewportStartOffset
        val fromBottom = layout.viewportEndOffset - center

        val speed = when {
            fromTop < edgeSize && list.canScrollBackward ->
                -maxSpeed * ((edgeSize - fromTop) / edgeSize).coerceIn(0f, 1f)

            fromBottom < edgeSize && list.canScrollForward ->
                maxSpeed * ((edgeSize - fromBottom) / edgeSize).coerceIn(0f, 1f)

            else -> 0f
        }

        if (speed != 0f) list.dispatchRawDelta(speed * dt)
    }

    private fun swapWithNeighbor(item: LazyListItemInfo, center: Float) {
        val visible = list.layoutInfo.visibleItemsInfo
        val neighbor =
            visible.firstOrNull { it.index == item.index - 1 && it.key is Int && center < it.midpoint }
                ?: visible.firstOrNull { it.index == item.index + 1 && it.key is Int && center > it.midpoint }
                ?: return

        tracks.add(neighbor.index - HEADER_ITEMS, tracks.removeAt(item.index - HEADER_ITEMS))
    }
}

private fun LazyListState.itemInfo(key: Int): LazyListItemInfo? =
    layoutInfo.visibleItemsInfo.firstOrNull { it.key == key }

private val LazyListItemInfo.midpoint: Float get() = offset + size / 2f