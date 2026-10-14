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

/** Section headings: small, spaced out and quiet. */
private val SectionHeading = TextStyle(
    fontSize = 11.sp,
    fontWeight = FontWeight.Bold,
    letterSpacing = 1.2.sp,
    color = Color(0x8AFFFFFF),
)

private val SectionIcon = 13.dp

/** The width the drag handle sits in, so it does not shift the row's text. */
private val HandleBox = 40.dp
private val HandleIcon = 24.dp

// Headings carry their own keys so a row can never take a heading's place.
private const val NowPlayingHeading = "h-now-playing"
private const val NextUpHeading = "h-next-up"
private const val AutoplayHeading = "h-autoplay"

/** The one row that is playing has a key of its own, so it never changes row. */
private const val CurrentRowKey = "row-current"

/**
 * The queue, as one list with three headings in it: the track that is playing,
 * then the rows the user queued behind it, then what will follow on its own. Only
 * the queued rows can be dragged, and they carry a handle that says so.
 */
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
        // The drop has already been drawn: tell the player the same move it shows.
        rows.move(from.key, to.key)?.let { player.queueMove(it.from, it.to) }
    }

    // Whether a drag is in the air, as the list itself sees it.
    val dragging = reorderState.isAnyItemDragging
    LaunchedEffect(dragging) {
        reordering = dragging
        onReorderingChange(dragging)
        // The row is down: it stays where it was let go, as the player now has it.
        if (!dragging) rows.dropped()
    }

    // While a row is being dragged the list is ahead of the player, so the player
    // is left alone until the row is down and the two can be put back in step.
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
            // Clear of the status bar, which the sheet slides up underneath.
            contentPadding = PaddingValues(top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()),
        ) {
            item(key = NowPlayingHeading) { SectionHeader("Now Playing") }
            Section(rows.playingRows, rows, library, reorderState)

            // The queued rows and the autoplay rows are the same kind of row in the
            // same list; only the heading between them says which is which. A drag
            // reads that boundary better than a special section would: it can carry a
            // row across it, and the row is redrawn under the other heading.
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

/**
 * A run of rows under one heading. Every row here can be lifted and dropped on;
 * only the one that is playing has no handle, which is what keeps it in place.
 */
private fun LazyListScope.Section(
    rows: List<QueueRow>,
    queueRows: QueueRows,
    library: MediaLibrary,
    reorderState: ReorderableLazyListState,
) {
    // The key of the row and the key the list is built with have to be the same
    // one: it is how a drag finds the row it is moving.
    items(rows, key = { it.key }) { row ->
        ReorderableItem(reorderState, key = row.key) { isDragging ->
            // The lift is the only moment the row in the air can be named: the move
            // callback only ever names the row a drag is over, and the row being
            // carried cannot be asked - it can leave the list and never report back.
            // So take it here, and [QueueRows] holds it for the length of the drag.
            LaunchedEffect(isDragging) { if (isDragging) row.entry?.let(queueRows::beginDrag) }
            QueueRowTile(
                row = row,
                rows = queueRows,
                library = library,
                // The row in the air is lifted onto its own colour. Without it the
                // row is drawn over whatever it passes and the two rows' art and
                // text land on top of each other.
                modifier = if (isDragging) Modifier.background(AppColors.elevated) else Modifier,
                handle = { DragHandle() },
            )
        }
    }
}

/**
 * One row of the queue, resolved on demand. Only the rows the list actually
 * composes ask their entry for a track, so a queue whose autoplay tail is the
 * whole library reads the handful of rows on screen and nothing else. The row
 * keeps its height while its track is on the way, so the list never jumps as
 * they land.
 *
 * The row that is playing draws itself its own way and takes no [handle], so it
 * cannot be picked up.
 */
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
    // Peek first: a row that is already in hand is drawn now, and only a row that
    // is still unknown is read. The track belongs to the row, not the entry: a
    // rewritten queue that hands out a fresh entry for an unchanged row keeps
    // drawing what it had instead of blinking.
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

/**
 * The grip at the end of a queued row. Holding it lifts the row, and the sheet
 * is told a drag is in the air - which is what keeps it from reading the gesture
 * as a pull towards the player.
 */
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

// ---------- The rows ----------

/**
 * One row of the queue: which entry it is, and how it is drawn. The row that is
 * playing carries its [Track] because the queue already knows it; every other row
 * carries the lazy [entry] it will be read from.
 */
internal data class QueueRow(
    val key: String,
    val entry: Entry<Track>?,
    val track: Track?,
    val current: Boolean,
)

/** One drop, in the indices [Player.queueMove] counts in. */
internal data class QueueMove(val from: Int, val to: Int)

/**
 * The rows the queue draws, in the order it draws them. The player's queue is
 * the input, and a row the user drops is moved here and told to the player in
 * the same breath: the list never has to wait for the player to come back round
 * before it shows the drop, which is the difference between smooth and stutter.
 *
 * Rows are kept as the player's own [Entry] handles and are read only when a row
 * is drawn ([resolve]), never while the list is being put together: a queue whose
 * autoplay tail is a ten thousand row tracklist costs the same to sync as an
 * empty one.
 *
 * Where a row sits is not fixed to a section. Both halves are one list with one
 * boundary, and while a row is in the air the boundary is where the finger has
 * carried it: a queued row dropped among the autoplay rows stays there, because
 * the list draws it there and tells the player the same move.
 */
internal class QueueRows {

    private val drawn = mutableStateListOf<QueueRow>()

    /**
     * One key per queue entry, handing the same entry the same key on every sync
     * so a row is not rebuilt - and re-read - when the queue is emitted again.
     * Keyed by identity: two rows for the same track are two entries and get two
     * keys, and an entry the player resolved by hand keeps its row.
     */
    private val keys = IdentityHashMap<Entry<Track>, String>()
    private var nextKey = 0

    /** The row the finger is carrying, or null when no drag is in the air. */
    private var dragged: Entry<Track>? by mutableStateOf(null)

    /** Which side of the boundary the dragged row is on right now. */
    private var dragPinned by mutableStateOf(false)

    /** The rows, in the order they are drawn. */
    val rows: List<QueueRow> get() = drawn

    /** How many rows at the head of the queue the user queued themselves. */
    var activeSize by mutableStateOf(0)
        private set

    /** Where the track that is playing sits among [rows], or -1 while nothing is playing. */
    val currentIndex: Int get() = drawn.indexOfFirst { it.current }

    /** The one row that is playing, alone under its heading, wherever the drag has it. */
    val playingRows: List<QueueRow> get() = playingRowsState.value

    /** The rows the user queued, in the order they are drawn. */
    val activeRows: List<QueueRow> get() = activeRowsState.value

    /** The rows that will follow on their own, in the order they are drawn. */
    val autoplayRows: List<QueueRow> get() = autoplayRowsState.value

    // The three lists above are worked out once per change and then handed out as
    // they are. A queue's autoplay tail can be the whole library, and the split is
    // walked row by row: doing it inside the list's own draw would walk it again on
    // every frame of a drag.
    private val playingRowsState = derivedStateOf {
        drawn.firstOrNull { it.current }?.let { listOf(it) } ?: emptyList()
    }
    private val activeRowsState = derivedStateOf { split(active = true) }
    private val autoplayRowsState = derivedStateOf { split(active = false) }

    /**
     * Reads the player's queue in: the rows, their order and where the split sits.
     * No entry is read here - that is [resolve]'s job, and only ever for a row that
     * is on screen. A queue that names the same entry twice draws that entry once,
     * as the player would only ever play it once.
     */
    fun sync(queue: Queue?) {
        if (queue == null) {
            drawn.clear()
            activeSize = 0
            return
        }

        // The player is not expected to name the same row twice, but the list is
        // keyed by row: a repeated entry would be two rows with one key, which the
        // list cannot tell apart. Draw it once, as the player would only ever play
        // it once too.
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

    /**
     * Notes which row the finger has hold of, and which side of the boundary it
     * is on. Called the moment a row is lifted; the row then stays noted until the
     * drag is over, however far it is carried.
     */
    fun beginDrag(entry: Entry<Track>) {
        if (dragged === entry) return
        val index = drawn.indexOfFirst { it.entry === entry }
        if (index < 0 || drawn[index].current) return
        dragged = entry
        dragPinned = queueIndexOf(index) < activeSize
    }

    /** The drag is over: the row stays where it was let go, as the player now has it. */
    fun dropped() {
        dragged = null
    }

    /**
     * Puts the row being dragged where [toKey] is, the same move [Player.queueMove]
     * is asked for, and hands back the pair of queue indices to tell it about. A row
     * may be dropped on the playing track, which draws it there and pushes the rest
     * down; the player is told the head of the queue, the first place it can name.
     */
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
        // The row carries the boundary with it, so it is drawn under the heading
        // the move is taking it to - not back where it came from.
        if (moved.entry === dragged) dragPinned = pinned > toQueue
        // Two places that are the same queued row are the same place to the player -
        // a row let go over the track that is playing is already at the head of the
        // queue - so there is nothing to tell it.
        return if (fromQueue == toQueue) null else QueueMove(fromQueue, toQueue)
    }

    /**
     * The track a row draws. An entry that already has it in hand is taken from
     * [Entry.peek] as it is; only a row that is still unknown is observed, and it
     * is read at most once because the entry keeps what it yielded.
     */
    suspend fun resolve(entry: Entry<Track>): Track? =
        entry.peek() ?: entry.observe().firstOrNull { it != null }

    /**
     * The rows on one side of the boundary, in order. The boundary is counted row
     * by row, so the row in the air can sit on either side without the list being
     * rebuilt: the rows above it that are still queued move nothing, and the rows
     * below it gain a place the moment it leaves their side.
     */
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

    /** How many queued rows sit above [index]: the index the player knows that row by. */
    private fun queueIndexOf(index: Int): Int {
        var queued = 0
        for (i in 0 until index) if (!drawn[i].current) queued++
        return queued
    }
}

/**
 * Whether the split between queued and autoplay rows shifts when one is dragged
 * over it: the player counts the queued rows, so a row crossing the split takes
 * one with it. The player is the one that decides this; the queue mirrors it so
 * the headings stay where the row is while the drag is still in the air.
 */
private fun pinned(from: Int, to: Int, activeSize: Int): Int = when {
    from < activeSize && to >= activeSize -> activeSize - 1
    from >= activeSize && to < activeSize -> activeSize + 1
    else -> activeSize
}

/** A set that tells queue rows apart the way the queue does: by identity. */
private fun <T> identitySet(): MutableSet<T> =
    java.util.Collections.newSetFromMap(IdentityHashMap())
