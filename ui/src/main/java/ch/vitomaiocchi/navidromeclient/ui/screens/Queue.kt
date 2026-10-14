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
import androidx.compose.ui.graphics.Color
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
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.Queue
import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Track
import ch.vitomaiocchi.navidromeclient.ui.theme.AppColors
import ch.vitomaiocchi.navidromeclient.ui.theme.AppIcons
import ch.vitomaiocchi.navidromeclient.ui.util.FaintInk
import ch.vitomaiocchi.navidromeclient.ui.util.ListItem
import ch.vitomaiocchi.navidromeclient.ui.util.QueueCurrentTrackTile
import ch.vitomaiocchi.navidromeclient.ui.util.QueueTrackTile
import java.util.IdentityHashMap
import kotlinx.coroutines.flow.firstOrNull
import sh.calvin.reorderable.ReorderableCollectionItemScope
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.ReorderableLazyListState
import sh.calvin.reorderable.rememberReorderableLazyListState

/**
 * The queue: one list under three headings - the track that is playing, the rows the user
 * queued behind it, then what will follow on its own - where only the queued rows can be
 * dragged and they carry a handle that says so. The track that is playing alone has no
 * handle, which is what keeps it in place, and the sheet is told a drag is in the air so it
 * does not read the gesture as a pull towards the player.
 *
 * [QueueRows] mirrors the player's queue and keeps the rows as the player's own [Entry]
 * handles, reading one only when it is drawn, so a queue whose autoplay tail is a ten
 * thousand row tracklist costs the same to sync as an empty one. A dropped row is moved
 * there and told to the player in the same breath, so the list never waits for the player
 * before it shows the drop. Where a row sits is not fixed to a section: both halves are one
 * list with one boundary, and a row in the air carries the boundary with it, so a queued row
 * dropped among the autoplay rows stays there - the player counts the queued rows, so a row
 * crossing the split takes one with it, and [pinned] mirrors that rule while the drag is
 * still in the air.
 */
private val SectionHeading = TextStyle(
    fontSize = 11.sp,
    fontWeight = FontWeight.Bold,
    letterSpacing = 1.2.sp,
    color = Color(0x8AFFFFFF),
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

private fun LazyListScope.Section(
    rows: List<QueueRow>,
    queueRows: QueueRows,
    library: MediaLibrary,
    reorderState: ReorderableLazyListState,
) {
    items(rows, key = { it.key }) { row ->
        ReorderableItem(reorderState, key = row.key) { isDragging ->
            LaunchedEffect(isDragging) { if (isDragging) row.entry?.let(queueRows::beginDrag) }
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
        QueueCurrentTrackTile(current, library)
        return
    }

    val entry = row.entry ?: return
    val resolvedTrack = remember { mutableStateOf(entry.peek()) }
    LaunchedEffect(entry) {
        val known = entry.peek()
        if (known != null) {
            resolvedTrack.value = known
            return@LaunchedEffect
        }
        rows.resolve(entry)?.let { resolvedTrack.value = it }
    }

    val resolved = resolvedTrack.value
    if (resolved == null) {
        ListItem(
            title = "",
            library = library,
            modifier = modifier,
            trailing = handle,
        )
    } else {
        QueueTrackTile(resolved, library, modifier = modifier, handle = handle ?: {})
    }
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
            Icon(icon, contentDescription = null, Modifier.size(SectionIcon), tint = FaintInk)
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
            tint = FaintInk,
        )
    }
}

internal data class QueueRow(
    val key: String,
    val entry: Entry<Track>?,
    val track: Track?,
    val current: Boolean,
)

internal data class QueueMove(val from: Int, val to: Int)

internal class QueueRows {

    private val drawn = mutableStateListOf<QueueRow>()

    private val keys = IdentityHashMap<Entry<Track>, String>()
    private var nextKey = 0

    private var dragged: Entry<Track>? by mutableStateOf(null)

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

    fun sync(queue: Queue?) {
        if (queue == null) {
            drawn.clear()
            activeSize = 0
            return
        }

        val seen = identitySet<Entry<Track>>()
        val incoming = ArrayList<QueueRow>()
        var queuedRows = 0

        queue.current?.let { incoming += QueueRow(CurrentRowKey, null, it, true) }

        val active = queue.activeQueue
        for (i in 0 until active.size) {
            val entry = active[i]
            if (!seen.add(entry)) continue
            incoming += QueueRow(keys.getOrPut(entry) { "q${nextKey++}" }, entry, null, false)
            queuedRows++
        }
        val passive = queue.passiveQueue
        for (i in 0 until passive.size) {
            val entry = passive[i]
            if (!seen.add(entry)) continue
            incoming += QueueRow(keys.getOrPut(entry) { "q${nextKey++}" }, entry, null, false)
        }

        if (drawn.toList() != incoming) {
            drawn.clear()
            drawn.addAll(incoming)
        }
        activeSize = queuedRows
    }

    fun beginDrag(entry: Entry<Track>) {
        if (dragged === entry) return
        val index = drawn.indexOfFirst { it.entry === entry }
        if (index < 0 || drawn[index].current) return
        dragged = entry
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
        if (moved.entry === dragged) dragPinned = pinned > toQueue
        return if (fromQueue == toQueue) null else QueueMove(fromQueue, toQueue)
    }

    suspend fun resolve(entry: Entry<Track>): Track? =
        entry.peek() ?: entry.observe().firstOrNull { it != null }

    private fun split(active: Boolean): List<QueueRow> {
        val out = ArrayList<QueueRow>()
        var queued = 0
        for (row in drawn) {
            if (row.current) continue
            val isActive = if (row.entry === dragged) dragPinned else queued < activeSize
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

private fun <T> identitySet(): MutableSet<T> =
    java.util.Collections.newSetFromMap(IdentityHashMap())
