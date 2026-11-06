/*
Type II File
Both humans and (AI/autonomous agents) may modify this file.
However all AI changes must be kept to an absolute minimum.
AI agents may not write or modify any comments. Any AI code
must be written in a way where it is understandable without comments.
*/

package ch.vitomaiocchi.navidromeclient.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ch.vitomaiocchi.navidromeclient.interfaces.MediaLibrary
import ch.vitomaiocchi.navidromeclient.interfaces.Player
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.Entry
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.LazyList
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.Queue
import ch.vitomaiocchi.navidromeclient.interfaces.types.Track
import ch.vitomaiocchi.navidromeclient.ui.theme.AppColors
import ch.vitomaiocchi.navidromeclient.ui.theme.AppIcons
import ch.vitomaiocchi.navidromeclient.ui.util.QueueItem
import ch.vitomaiocchi.navidromeclient.ui.util.LocalScrollGate
import ch.vitomaiocchi.navidromeclient.ui.util.rememberScrollGate
import kotlinx.coroutines.flow.firstOrNull
import sh.calvin.reorderable.ReorderableCollectionItemScope
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.ReorderableLazyListState
import sh.calvin.reorderable.rememberReorderableLazyListState

private val SectionHeading = TextStyle(
    fontSize = 11.sp,
    fontWeight = FontWeight.Bold,
    letterSpacing = 1.2.sp,
    color = AppColors.textMuted,
)

private val SectionIcon = 13.dp

private val HandleBox = 40.dp
private val HandleIcon = 24.dp

private const val NowPlayingHeading = "h-now-playing"
private const val NextUpHeading = "h-next-up"
private const val AutoplayHeading = "h-autoplay"

private const val CurrentRowKey = "row-current"

@Composable
internal fun QueueWidget(
    player: Player,
    library: MediaLibrary,
    modifier: Modifier = Modifier,
    onReorderingChange: (Boolean) -> Unit = {},
) {
    val queue by player.queue.collectAsState(initial = null)
    val rows = remember { QueueRows() }
    var reordering by remember { mutableStateOf(false) }

    val listState = rememberLazyListState()
    val scrollGate = rememberScrollGate(listState)
    val reorderState = rememberReorderableLazyListState(listState) { from, to ->
        rows.move(from.key, to.key)?.let { player.queueMove(it.from, it.to) }
    }

    val dragging = reorderState.isAnyItemDragging
    LaunchedEffect(dragging) {
        reordering = dragging
        onReorderingChange(dragging)
        if (!dragging) rows.dropped()
    }

    LaunchedEffect(queue, reordering) {
        if (!reordering) rows.sync(queue)
    }

    Box(modifier.background(AppColors.background)) {
        val drawn = rows.rows
        if (queue != null && drawn.isEmpty()) {
            Text(
                "Queue is empty",
                Modifier.align(Alignment.Center),
                style = TextStyle(color = AppColors.textSecondary),
            )
        }
        CompositionLocalProvider(LocalScrollGate provides scrollGate) {
            LazyColumn(
                Modifier.fillMaxSize(),
                state = listState,
                contentPadding = PaddingValues(top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()),
            ) {
                item(key = NowPlayingHeading) { SectionHeader("Now Playing") }
                Section(rows.playingRows, rows, library, reorderState)

                if (rows.activeRows.isNotEmpty()) {
                    item(key = NextUpHeading) { SectionHeader("Next Up") }
                    Section(rows.activeRows, rows, library, reorderState)
                }
                if (rows.autoplayRows.isNotEmpty()) {
                    item(key = AutoplayHeading) { SectionHeader("Autoplay", AppIcons.AllInclusive) }
                    Section(rows.autoplayRows, rows, library, reorderState)
                }
            }
        }
    }
}

private fun LazyListScope.Section(
    rows: List<QueueRow>,
    queueRows: QueueRows,
    library: MediaLibrary,
    reorderState: ReorderableLazyListState,
) {
    items(rows, key = { it.key }) { row ->
        ReorderableItem(reorderState, key = row.key) { isDragging ->
            LaunchedEffect(isDragging) { if (isDragging) queueRows.beginDrag(row) }
            QueueRowTile(
                row = row,
                rows = queueRows,
                library = library,
                modifier = if (isDragging) Modifier.background(AppColors.elevated) else Modifier,
                handle = { DragHandle() },
            )
        }
    }
}

@Composable
private fun QueueRowTile(
    row: QueueRow,
    rows: QueueRows,
    library: MediaLibrary,
    modifier: Modifier = Modifier,
    handle: (@Composable () -> Unit)? = null,
) {
    val current = row.track
    if (row.current && current != null) {
        QueueItem(current, library, current = true)
        return
    }

    val entry = remember(row.list, row.index) { row.list?.get(row.index) } ?: return
    val resolvedTrack = remember(entry) { mutableStateOf(entry.peek()) }
    val gate = LocalScrollGate.current
    LaunchedEffect(entry, gate) {
        val known = entry.peek()
        if (known != null) {
            resolvedTrack.value = known
            return@LaunchedEffect
        }
        gate.awaitIdle()
        rows.resolve(row)?.let { resolvedTrack.value = it }
    }

    QueueItem(
        track = resolvedTrack.value,
        library = library,
        modifier = modifier,
        trailing = handle,
    )
}

@Composable
private fun SectionHeader(title: String, icon: ImageVector? = null) {
    Row(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title.uppercase(), style = SectionHeading)
        if (icon != null) {
            Spacer(Modifier.size(6.dp))
            Icon(icon, contentDescription = null, Modifier.size(SectionIcon), tint = AppColors.textFaint)
        }
    }
}

@Composable
private fun ReorderableCollectionItemScope.DragHandle() {
    val haptics = LocalHapticFeedback.current
    Box(Modifier.size(HandleBox), contentAlignment = Alignment.Center) {
        Icon(
            AppIcons.DragHandle,
            contentDescription = "Reorder",
            Modifier
                .draggableHandle(
                    onDragStarted = { haptics.performHapticFeedback(HapticFeedbackType.LongPress) },
                    onDragStopped = { haptics.performHapticFeedback(HapticFeedbackType.ContextClick) },
                )
                .size(HandleIcon),
            tint = AppColors.textFaint,
        )
    }
}

internal enum class QueueSection { Current, Active, Passive }

internal data class QueueRow(
    val key: String,
    val section: QueueSection,
    val index: Int,
    val list: LazyList<Track>?,
    val track: Track?,
) {
    val current: Boolean get() = section == QueueSection.Current
}

internal data class QueueMove(val from: Int, val to: Int)

internal class QueueRows {

    private val drawn = mutableStateListOf<QueueRow>()

    private var dragged: String? by mutableStateOf(null)

    private var dragPinned by mutableStateOf(false)

    val rows: List<QueueRow> get() = drawn

    var activeSize by mutableStateOf(0)
        private set

    val currentIndex: Int get() = drawn.indexOfFirst { it.current }

    val playingRows: List<QueueRow> get() = playingRowsState.value

    val activeRows: List<QueueRow> get() = activeRowsState.value

    val autoplayRows: List<QueueRow> get() = autoplayRowsState.value

    private val playingRowsState = derivedStateOf {
        drawn.firstOrNull { it.current }?.let { listOf(it) } ?: emptyList()
    }
    private val activeRowsState = derivedStateOf { split(active = true) }
    private val autoplayRowsState = derivedStateOf { split(active = false) }

    fun entry(row: QueueRow): Entry<Track>? =
        if (row.current) null else row.list?.get(row.index)

    fun sync(queue: Queue?) {
        if (queue == null) {
            drawn.clear()
            activeSize = 0
            return
        }

        val incoming = ArrayList<QueueRow>(1 + queue.activeQueue.size + queue.passiveQueue.size)

        queue.current?.let { incoming += QueueRow(CurrentRowKey, QueueSection.Current, 0, null, it) }

        val active = queue.activeQueue
        for (i in 0 until active.size) {
            incoming += QueueRow("a$i", QueueSection.Active, i, active, null)
        }
        val passive = queue.passiveQueue
        for (i in 0 until passive.size) {
            incoming += QueueRow("p$i", QueueSection.Passive, i, passive, null)
        }

        if (drawn.size != incoming.size || incoming.indices.any { drawn[it] != incoming[it] }) {
            drawn.clear()
            drawn.addAll(incoming)
        }
        activeSize = active.size
    }

    fun beginDrag(row: QueueRow) {
        if (row.current || dragged == row.key) return
        val index = drawn.indexOfFirst { it.key == row.key }
        if (index < 0) return
        dragged = row.key
        dragPinned = queueIndexOf(index) < activeSize
    }

    fun dropped() {
        dragged = null
    }

    fun move(fromKey: Any?, toKey: Any?): QueueMove? {
        val from = drawn.indexOfFirst { it.key == fromKey }
        val to = drawn.indexOfFirst { it.key == toKey }
        if (from < 0 || to < 0 || from == to) return null

        val fromQueue = queueIndexOf(from)
        val moved = drawn.removeAt(from)
        drawn.add(to, moved)
        val toQueue = queueIndexOf(to)
        val pinned = pinned(fromQueue, toQueue, activeSize)
        activeSize = pinned
        if (moved.key == dragged) dragPinned = pinned > toQueue
        return if (fromQueue == toQueue) null else QueueMove(fromQueue, toQueue)
    }

    suspend fun resolve(row: QueueRow): Track? {
        val entry = entry(row) ?: return null
        return entry.peek() ?: entry.observe().firstOrNull { it != null }
    }

    private fun split(active: Boolean): List<QueueRow> {
        val out = ArrayList<QueueRow>()
        var queued = 0
        for (row in drawn) {
            if (row.current) continue
            val isActive = if (row.key == dragged) dragPinned else queued < activeSize
            if (isActive == active) out += row
            if (isActive) queued++
        }
        return out
    }

    private fun queueIndexOf(index: Int): Int {
        var queued = 0
        for (i in 0 until index) if (!drawn[i].current) queued++
        return queued
    }
}

private fun pinned(from: Int, to: Int, activeSize: Int): Int = when {
    from < activeSize && to >= activeSize -> activeSize - 1
    from >= activeSize && to < activeSize -> activeSize + 1
    else -> activeSize
}

