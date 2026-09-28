package ch.vitomaiocchi.navidromeclient.ui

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
import ch.vitomaiocchi.navidromeclient.interfaces.ImageSource
import ch.vitomaiocchi.navidromeclient.interfaces.Player
import ch.vitomaiocchi.navidromeclient.interfaces.types.Queue
import ch.vitomaiocchi.navidromeclient.interfaces.types.Track
import ch.vitomaiocchi.navidromeclient.interfaces.types.TrackListItem
import ch.vitomaiocchi.navidromeclient.ui.theme.AppColors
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

/**
 * The queue, as one list with three headings in it: the track that is playing,
 * then the rows the user queued behind it, then what will follow on its own. Only
 * the queued rows can be dragged, and they carry a handle that says so.
 */
@Composable
internal fun QueueWidget(
    player: Player,
    imageSource: ImageSource,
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

    // Whether a drag is in the air, as the list itself sees it. The row being
    // dragged is not asked: it can scroll out of the list and never report back.
    val dragging = reorderState.isAnyItemDragging
    LaunchedEffect(dragging) {
        reordering = dragging
        onReorderingChange(dragging)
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

            val current = rows.currentIndex
            // Rows a drag has carried up past the track that is playing. They are
            // drawn where the finger put them and everything under them moves down
            // to make room, so the playing track keeps its place until the row is
            // let go and settles at the head of the queue - as far forward as a row
            // can go. Without this the lifted row is simply painted over the playing
            // track, which reads as that track having been replaced by the dragged one.
            if (current > 0) reorderable(drawn.take(current), rows, imageSource, reorderState)

            drawn.getOrNull(current)?.let { row ->
                item(key = row.key) {
                    // No handle, so it cannot be picked up, but it is a place to drop
                    // onto: a row dragged there takes the last place it is allowed.
                    ReorderableItem(reorderState, key = row.key) {
                        QueueRowTile(row, rows, imageSource)
                    }
                }
            }

            val below = drawn.drop(current + 1)
            val nextUp = below.filter { it.key in rows.activeKeys }
            val autoplay = below.filterNot { it.key in rows.activeKeys }
            if (nextUp.isNotEmpty()) {
                item(key = NextUpHeading) { SectionHeader("Next Up") }
                reorderable(nextUp, rows, imageSource, reorderState)
            }
            if (autoplay.isNotEmpty()) {
                item(key = AutoplayHeading) { SectionHeader("Autoplay", AppIcons.AllInclusive) }
                reorderable(autoplay, rows, imageSource, reorderState)
            }
        }
    }
}

/** A run of rows the user may rearrange, each with the handle that starts it. */
private fun LazyListScope.reorderable(
    rows: List<QueueRow>,
    queueRows: QueueRows,
    imageSource: ImageSource,
    reorderState: ReorderableLazyListState,
) {
    // The key of the row and the key the list is built with have to be the same
    // one: it is how a drag finds the row it is moving.
    items(rows, key = { it.key }) { row ->
        ReorderableItem(reorderState, key = row.key) { isDragging ->
            QueueRowTile(
                row = row,
                rows = queueRows,
                imageSource = imageSource,
                // The row in the air is lifted onto its own colour. Without it the
                // row is drawn over whatever it passes - the current track and the
                // two headings are all it can pass over - and the two rows' art and
                // text land on top of each other.
                modifier = if (isDragging) Modifier.background(AppColors.elevated) else Modifier,
                handle = { DragHandle() },
            )
        }
    }
}

/**
 * One row of the queue, resolved on demand. Only the rows the list actually
 * composes call [TrackListItem.fetch], so a queue whose autoplay tail is the whole
 * library reads the handful of rows on screen and nothing else. The row keeps its
 * height while its track is on the way, so the list never jumps as they land.
 *
 * A row with no [handle] is the one that is playing: it cannot be picked up, so
 * nothing is drawn at its end.
 */
@Composable
private fun QueueRowTile(
    row: QueueRow,
    rows: QueueRows,
    imageSource: ImageSource,
    modifier: Modifier = Modifier,
    handle: (@Composable () -> Unit)? = null,
) {
    var track by remember(row.entry) { mutableStateOf(rows.cached(row.entry)) }
    LaunchedEffect(row.entry) { track = rows.resolve(row.entry) }

    val resolved = track
    when {
        resolved == null -> ListItem(
            title = "",
            imageSource = imageSource,
            modifier = modifier,
            trailing = handle,
        )
        handle == null -> QueueCurrentTrackTile(resolved, imageSource)
        else -> QueueTrackTile(resolved, imageSource, modifier = modifier, handle = handle)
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

/** One row of the queue: which entry it is, and where it sits among its own. */
internal data class QueueRow(val key: String, val entry: TrackListItem, val current: Boolean)

/** One drop, in the indices [Player.queueMove] counts in. */
internal data class QueueMove(val from: Int, val to: Int)

/**
 * The rows the queue draws, in the order it draws them. The player's queue is
 * the input, and a row the user drops is moved here and told to the player in
 * the same breath: the list never has to wait for the player to come back round
 * before it shows the drop, which is the difference between smooth and stutter.
 *
 * Rows are kept as the player's own [TrackListItem]s and are read only when a row
 * is drawn ([resolve]), never while the list is being put together: a queue whose
 * autoplay tail is a ten thousand row tracklist costs the same to sync as an
 * empty one.
 */
internal class QueueRows {

    private val drawn = mutableStateListOf<QueueRow>()

    /**
     * One key per queue entry, handing the same entry the same key on every sync
     * so a row is not rebuilt - and re-read - when the queue is emitted again.
     * Keyed by identity: two rows for the same track are two entries and get two
     * keys, and an entry the player resolved by hand keeps its row.
     */
    private val keys = IdentityHashMap<TrackListItem, String>()
    private var nextKey = 0

    /** What each queue entry turned out to be, so it is only fetched once. */
    private val fetched = IdentityHashMap<TrackListItem, Track>()

    /** The rows, in the order they are drawn. */
    val rows: List<QueueRow> get() = drawn

    /** How many rows at the head of the queue the user queued themselves. */
    var activeSize by mutableStateOf(0)
        private set

    /** Where the track that is playing sits among [rows], or -1 while nothing is playing. */
    val currentIndex: Int get() = drawn.indexOfFirst { it.current }

    /**
     * The rows the user queued themselves, by key. A row dragged past the playing
     * track is still one of them: where it is drawn is a question for the drag, not
     * for which half of the queue it belongs to.
     */
    val activeKeys: Set<String>
        get() {
            val active = LinkedHashSet<String>(activeSize)
            for (row in drawn) {
                if (row.current) continue
                if (active.size == activeSize) break
                active += row.key
            }
            return active
        }

    /**
     * Puts [fromKey] where [toKey] is, the same move [Player.queueMove] is asked
     * for, and hands back the pair of queue indices to tell it about. A row may be
     * dropped on the playing track, which draws it there and pushes the rest down;
     * the player is told the head of the queue, the first place it can name.
     */
    fun move(fromKey: Any?, toKey: Any?): QueueMove? {
        val from = drawn.indexOfFirst { it.key == fromKey }
        val to = drawn.indexOfFirst { it.key == toKey }
        if (from < 0 || to < 0 || from == to) return null

        val fromQueue = queueIndexOf(from)
        drawn.add(to, drawn.removeAt(from))
        val toQueue = queueIndexOf(to)
        activeSize = pinned(fromQueue, toQueue, activeSize)
        return QueueMove(fromQueue, toQueue)
    }

    /** How many queued rows sit above [index]: the index the player knows that row by. */
    private fun queueIndexOf(index: Int): Int {
        var queued = 0
        for (i in 0 until index) if (!drawn[i].current) queued++
        return queued
    }

    /**
     * Reads the player's queue in: the rows, their order and where the split sits.
     * No entry is read here - that is [resolve]'s job, and only ever for a row that
     * is on screen.
     */
    fun sync(queue: Queue?) {
        if (queue == null) {
            drawn.clear()
            activeSize = 0
            return
        }

        val entries = listOfNotNull(queue.current) + queue.activeQueue + queue.passiveQueue
        val incoming = entries.mapIndexed { index, entry ->
            QueueRow(
                key = keys.getOrPut(entry) { "q${nextKey++}" },
                entry = entry,
                current = index == 0 && queue.current != null,
            )
        }

        if (drawn.toList() != incoming) {
            drawn.clear()
            drawn.addAll(incoming)
        }
        activeSize = queue.activeQueue.size
    }

    /** The track a row draws, if its entry has been read already. */
    fun cached(entry: TrackListItem): Track? = fetched[entry]

    /** Reads [entry], once ever: every later caller gets the same track. */
    suspend fun resolve(entry: TrackListItem): Track? =
        cached(entry) ?: entry.fetch().firstOrNull { it != null }?.also { fetched[entry] = it }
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
