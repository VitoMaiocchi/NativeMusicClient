/*
Type II File
Both humans and (AI/autonomous agents) may modify this file.
However all AI changes must be kept to an absolute minimum.
AI agents may not write or modify any comments. Any AI code
must be written in a way where it is understandable without comments.
*/

package ch.vitomaiocchi.navidromeclient.ui.screens

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListItemInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import ch.vitomaiocchi.navidromeclient.interfaces.MediaLibrary
import ch.vitomaiocchi.navidromeclient.interfaces.Player
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.CoverArt
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.Queue
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.QueueItem
import ch.vitomaiocchi.navidromeclient.ui.theme.AppColors
import ch.vitomaiocchi.navidromeclient.ui.theme.AppIcons
import ch.vitomaiocchi.navidromeclient.ui.theme.AppSizes
import ch.vitomaiocchi.navidromeclient.ui.theme.AppTextStyles
import ch.vitomaiocchi.navidromeclient.ui.util.TrackListItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch

private const val QueueCoverPixels = 128
private const val ExtendThreshold = 10

private enum class QueueSection { Playing, Active, Passive }

private sealed interface QueueRow {
    val key: Any
}

private data class Heading(val section: QueueSection) : QueueRow {
    override val key: Any get() = section
}

private data class Entry(val item: QueueItem, val current: Boolean) : QueueRow {
    override val key: Any get() = item.uid
}

@Composable
internal fun Queue(
    library: MediaLibrary,
    player: Player,
) {
    val queue by player.queue.collectAsState()
    val offline = library.offlineTracks.collectAsState()
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val rows = remember { mutableStateListOf<QueueRow>().apply { sync(player.queue.value) } }
    var synced by remember { mutableStateOf<Queue?>(player.queue.value) }
    val reorder = remember(listState, scope) {
        ReorderState(listState, rows, scope) { key ->
            haptics.performHapticFeedback(HapticFeedbackType.GestureEnd)
            rows.drop(key, player.queue.value, player)
        }
    }

    val density = LocalDensity.current
    val edgeSize = with(density) { 72.dp.toPx() }
    val maxScrollSpeed = with(density) { 900.dp.toPx() }
    val dragElevation = with(density) { AppSizes.s.toPx() }

    LaunchedEffect(reorder.active) {
        if (reorder.active) reorder.run(edgeSize, maxScrollSpeed)
    }

    LaunchedEffect(queue, reorder.active) {
        if (!reorder.active && synced != queue) {
            rows.sync(queue)
            synced = queue
        }
    }

    LaunchedEffect(listState) {
        snapshotFlow {
            val last = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            (last >= rows.size - ExtendThreshold) to rows.size
        }
            .distinctUntilChanged()
            .filter { (nearEnd, _) -> nearEnd }
            .collect { if (player.queue.value.passiveHasMore) player.extendQueue() }
    }

    Box(Modifier.fillMaxSize().background(AppColors.background)) {
        if (queue.current == null && queue.active.isEmpty() && queue.passive.isEmpty()) {
            Text("Queue is empty", Modifier.align(Alignment.Center), style = AppTextStyles.detail)
        }

        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding(),
                bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding(),
            ),
        ) {
            items(rows, key = { it.key }, contentType = { it::class }) { row ->
                when (row) {
                    is Heading -> {
                        val shown = row.section != QueueSection.Active || reorder.active || rows.hasActive()
                        if (shown) SectionHeading(row.section)
                    }

                    is Entry -> {
                        val dragged = reorder.key == row.key
                        val cover = rememberCover(row.item.track, library, QueueCoverPixels)
                        val available by remember(row.item.track.id, offline) {
                            derivedStateOf { row.item.track.id in offline.value }
                        }

                        TrackListItem(
                            track = row.item.track,
                            cover = cover,
                            offline = available,
                            // The dragged row is positioned manually; the others animate into place.
                            modifier = (if (dragged) Modifier.zIndex(1f) else Modifier.animateItem())
                                .graphicsLayer {
                                    translationY = reorder.offsetOf(row.key)
                                    shadowElevation = if (dragged) dragElevation else 0f
                                }
                                .background(if (dragged) AppColors.surface else AppColors.background),
                            onClick = if (row.current) null else { { player.skipTo(row.item.uid) } },
                            onSwipe = if (row.current) null else { { swipe(row, player) } },
                            onRemove = if (row.current) null else { { player.queueRemove(row.item.uid) } },
                            playing = row.current,
                            dragHandle = if (row.current) null else Modifier.pointerInput(row.key) {
                                detectDragGestures(
                                    onDragStart = {
                                        haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
                                        reorder.start(row.key)
                                    },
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

            items(queue.passiveRemaining, key = { "pending-$it" }, contentType = { "pending" }) {
                TrackListItem(track = null, cover = CoverArt.Loading)
            }
        }
    }
}

@Composable
private fun SectionHeading(section: QueueSection) {
    Row(
        Modifier.fillMaxWidth().padding(start = AppSizes.m, end = AppSizes.m, top = AppSizes.xl, bottom = AppSizes.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val title = when (section) {
            QueueSection.Playing -> "Now Playing"
            QueueSection.Active -> "Next Up"
            QueueSection.Passive -> "Autoplay"
        }
        Text(title.uppercase(), style = AppTextStyles.overline)
        if (section == QueueSection.Passive) {
            Spacer(Modifier.size(AppSizes.xs))
            Icon(
                AppIcons.AllInclusive,
                contentDescription = null,
                modifier = Modifier.size(AppSizes.m),
                tint = AppColors.secondary,
            )
        }
    }
}

private fun MutableList<QueueRow>.sync(queue: Queue) {
    val next = buildList {
        queue.current?.let {
            add(Heading(QueueSection.Playing))
            add(Entry(it, current = true))
        }
        add(Heading(QueueSection.Active))
        queue.active.forEach { add(Entry(it, current = false)) }
        if (queue.passive.isNotEmpty() || queue.passiveRemaining > 0) {
            add(Heading(QueueSection.Passive))
            queue.passive.forEach { add(Entry(it, current = false)) }
        }
    }
    if (toList() != next) {
        clear()
        addAll(next)
    }
}

private fun List<QueueRow>.movable(index: Int): Boolean = when (val row = getOrNull(index)) {
    is Entry -> !row.current
    is Heading -> row.section == QueueSection.Passive
    null -> false
}

private fun List<QueueRow>.sectionAt(index: Int): QueueSection =
    (index downTo 0).firstNotNullOfOrNull { (getOrNull(it) as? Heading)?.section } ?: QueueSection.Active

private fun List<QueueRow>.hasActive(): Boolean {
    val start = indexOfFirst { it is Heading && it.section == QueueSection.Active }
    return start >= 0 && getOrNull(start + 1) is Entry
}

private fun List<QueueRow>.drop(key: Any, queue: Queue, player: Player) {
    val index = indexOfFirst { it.key == key }
    val entry = getOrNull(index) as? Entry ?: return
    val active = sectionAt(index) == QueueSection.Active
    val after = (getOrNull(index - 1) as? Entry)?.takeIf { !it.current }?.item?.uid

    val uid = entry.item.uid
    val wasActive = queue.active.any { it.uid == uid }
    val source = if (wasActive) queue.active else queue.passive
    val wasAfter = source.getOrNull(source.indexOfFirst { it.uid == uid } - 1)?.uid
    if (active != wasActive || after != wasAfter) player.queueMove(uid, active, after)
}

private fun swipe(entry: Entry, player: Player) {
    val queue = player.queue.value
    val uid = entry.item.uid
    if (queue.active.any { it.uid == uid }) {
        player.queueMove(uid, true, null)
    } else {
        player.queueMove(uid, true, queue.active.lastOrNull()?.uid)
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
    private val rows: MutableList<QueueRow>,
    private val scope: CoroutineScope,
    private val onDrop: (Any) -> Unit,
) {
    /** Row being dragged (or settling after release). */
    var key by mutableStateOf<Any?>(null)
        private set

    /** True while the finger is down. */
    var active by mutableStateOf(false)
        private set

    private var startTop by mutableFloatStateOf(0f)
    private var delta by mutableFloatStateOf(0f)
    private var settleJob: Job? = null

    fun offsetOf(track: Any): Float {
        if (key != track) return 0f
        val item = list.itemInfo(track) ?: return 0f
        return startTop + delta - item.offset
    }

    fun start(track: Any) {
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
        val track = key ?: return
        onDrop(track)
        settleJob = scope.launch {
            list.itemInfo(track)?.let { item ->
                Animatable(delta).animateTo(item.offset - startTop) { delta = value }
            }
            if (key == track) {
                key = null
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

            val item = list.itemInfo(key ?: continue) ?: continue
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
            visible.firstOrNull { it.index == item.index - 1 && rows.movable(it.index) && center < it.midpoint }
                ?: visible.firstOrNull { it.index == item.index + 1 && rows.movable(it.index) && center > it.midpoint }
                ?: return

        rows.add(neighbor.index, rows.removeAt(item.index))
    }
}

private fun LazyListState.itemInfo(key: Any): LazyListItemInfo? =
    layoutInfo.visibleItemsInfo.firstOrNull { it.key == key }

private val LazyListItemInfo.midpoint: Float get() = offset + size / 2f