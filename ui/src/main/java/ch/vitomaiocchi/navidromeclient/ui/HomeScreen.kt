package ch.vitomaiocchi.navidromeclient.ui
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.AnchoredDraggableState
import androidx.compose.foundation.gestures.DraggableAnchors
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.anchoredDraggable
import androidx.compose.foundation.gestures.animateTo
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import ch.vitomaiocchi.navidromeclient.interfaces.ImageSource
import ch.vitomaiocchi.navidromeclient.interfaces.MediaLibrary
import ch.vitomaiocchi.navidromeclient.interfaces.Player
import ch.vitomaiocchi.navidromeclient.interfaces.types.PlayerState
import ch.vitomaiocchi.navidromeclient.interfaces.types.Queue
import ch.vitomaiocchi.navidromeclient.interfaces.types.Track
import kotlin.math.roundToInt
import kotlin.time.Duration
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

/** Where the player sheet is parked. Not to be confused with the playback [PlayerState]. */
enum class PlayerSheet { Collapsed, Expanded, Queue }

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(
    nav: AppNavigationViewModel,
    library: MediaLibrary,
    imageSource: ImageSource,
    player: Player,
    playerActive: Boolean = true,
    miniPlayerHeight: Dp = 60.dp,
    navigationHeight: Dp = 80.dp,
) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val screenPx = with(density) { maxHeight.toPx() }
        val miniPx = with(density) { miniPlayerHeight.toPx() }
        val navPx = with(density) { navigationHeight.toPx() }
        val growth = screenPx - miniPx - navPx

        // True while a queue item is being dragged; the sheet ignores scroll/fling meanwhile.
        var reordering by remember { mutableStateOf(false) }

        val state = remember {
            AnchoredDraggableState(
                initialValue = PlayerSheet.Collapsed,
                // Commit as soon as you've dragged past ~35% toward the next anchor.
                positionalThreshold = { distance -> distance * 0.35f },
                // A light flick is enough to change page.
                velocityThreshold = { with(density) { 60.dp.toPx() } },
                // Quick, deterministic snap — no lingering motion after release.
                snapAnimationSpec = tween(durationMillis = 120, easing = FastOutSlowInEasing),
                // Heavily damped decay: kills the momentum fling almost immediately,
                // so the snap tween takes over instead of a long physics glide.
                decayAnimationSpec = exponentialDecay(frictionMultiplier = 8f),
            )
        }

        // Offsets are negative going up: 0 = collapsed, -growth = expanded, -2*growth = queue.
        SideEffect {
            state.updateAnchors(
                DraggableAnchors {
                    PlayerSheet.Collapsed at 0f
                    PlayerSheet.Expanded at -growth
                    PlayerSheet.Queue at -2 * growth
                }
            )
        }

        // 0..2, same meaning as your AnimationController value. Read only in layout/draw lambdas.
        fun factor(): Float {
            val o = state.offset
            return if (o.isNaN()) 0f else (-o / growth).coerceIn(0f, 2f)
        }

        LaunchedEffect(nav.playerState) { state.animateTo(nav.playerState) }
        LaunchedEffect(state) {
            snapshotFlow { state.settledValue }.collect { nav.changePlayerState(it) }
        }

        // Back closes the sheet step by step, then pops pages.
        BackHandler(enabled = nav.playerState != PlayerSheet.Collapsed || nav.pageStack.size > 1) {
            when (nav.playerState) {
                PlayerSheet.Queue -> nav.changePlayerState(PlayerSheet.Expanded)
                PlayerSheet.Expanded -> nav.changePlayerState(PlayerSheet.Collapsed)
                PlayerSheet.Collapsed -> nav.popPage()
            }
        }

        // Background (current page)
        Box(
            Modifier
                .fillMaxWidth()
                .height(maxHeight - navigationHeight - if (playerActive) miniPlayerHeight else 0.dp)
                .graphicsLayer { alpha = if (factor() >= 1f) 0f else 1f }
        ) { AppPageWidget(nav.pageStack.last(), nav, library, imageSource, player) }

        // Player + navbar
        Column(Modifier.align(Alignment.BottomCenter)) {
            if (playerActive) {
                PlayerPlaceholder(
                    player,
                    imageSource,
                    Modifier
                        .fillMaxWidth()
                        .animatedHeight { lerp(miniPx, screenPx, factor().coerceIn(0f, 1f)) }
                        // Only the collapsed mini player responds to a tap by expanding.
                        .clickable(enabled = nav.playerState == PlayerSheet.Collapsed) {
                            nav.changePlayerState(PlayerSheet.Expanded)
                        }
                        .anchoredDraggable(state, Orientation.Vertical)
                )
            }
            NavBarPlaceholder(
                onSelect = nav::setRoot,
                modifier = Modifier
                    .fillMaxWidth()
                    .animatedHeight { navPx * (1f - factor()).coerceIn(0f, 1f) },
            )
        }

        // Queue slides in over the expanded player
        val connection = remember(state, growth) {
            SheetConnection(state, queueOffset = -2 * growth, isReordering = { reordering })
        }
        QueuePlaceholder(
            player,
            imageSource,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxSize()
                .graphicsLayer {
                    val q = (factor() - 1f).coerceIn(0f, 1f)
                    translationY = (1f - q) * screenPx
                }
                .nestedScroll(connection),
            onReorderingChange = { reordering = it },
        )
    }
}

// ---------- Player and queue ----------

private val PlayerCoverSize = 240.dp
private val MiniCoverSize = 40.dp

@Composable
fun PlayerPlaceholder(player: Player, imageSource: ImageSource, modifier: Modifier = Modifier) {
    val track by player.currentTrack.collectAsState(initial = null)
    val playback by player.state.collectAsState(initial = PlayerState.STOPPED)
    val position by player.position.collectAsState(initial = Duration.ZERO)
    val duration by player.duration.collectAsState(initial = Duration.ZERO)
    val playing = playback == PlayerState.PLAYING

    // Same composable collapsed (60dp mini player) and expanded, so the layout
    // has to follow the height the sheet animates through.
    val cover = track?.let { rememberCoverArt(imageSource, it, PlayerCoverSize) }

    BoxWithConstraints(modifier.fillMaxSize().background(PlayerBackground)) {
        if (maxHeight < 160.dp) {
            Row(
                Modifier.fillMaxWidth().align(Alignment.Center).padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CoverArtView(cover, Modifier.size(MiniCoverSize), corner = 4.dp)
                Spacer(Modifier.width(12.dp))
                Text(
                    track?.title ?: "Nothing playing",
                    Modifier.weight(1f, fill = false),
                    color = PlayerForeground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    track?.artist ?: playback.name,
                    Modifier.weight(1f).padding(start = 12.dp),
                    color = PlayerForegroundMuted,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        } else {
            Column(
                Modifier.fillMaxWidth().align(Alignment.Center).padding(horizontal = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                CoverArtView(
                    cover,
                    Modifier.fillMaxWidth(0.55f).aspectRatio(1f).padding(bottom = 16.dp),
                    corner = 12.dp,
                )
                Text(
                    track?.title ?: "Nothing playing",
                    color = PlayerForeground,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    track?.artist ?: playback.name,
                    color = PlayerForegroundMuted,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (duration > Duration.ZERO) {
                    LinearProgressIndicator(
                        progress = { (position / duration).toFloat().coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    )
                    Text(
                        "${position.clock} / ${duration.clock}",
                        color = PlayerForegroundMuted,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                TextButton(onClick = { if (playing) player.pause() else player.play() }) {
                    Text(if (playing) "Pause" else "Play", color = PlayerForeground)
                }
            }
        }
    }
}

private val PlayerBackground = Color(0xFFA5D6A7)
private val PlayerForeground = Color(0xFF1B3B22)
private val PlayerForegroundMuted = Color(0xFF3F6B48)
private val QueueBackground = Color(0xFFCE93D8)
private val QueueCurrentBackground = Color(0xFFB583C9)
private val QueueForeground = Color(0xFF33203A)

/** m:ss */
private val Duration.clock: String
    get() = "$inWholeMinutes:${(inWholeSeconds % 60).toString().padStart(2, '0')}"

/** Background is a warm pastel orange; use a deep warm brown so labels read clearly. */
private val NavBarBackground = Color(0xFFFFCC80)
private val NavBarLabel = Color(0xFF5D4037)

@Composable
fun NavBarPlaceholder(onSelect: (AppPage) -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxSize().background(NavBarBackground),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        listOf(
            "Playlists" to AppPage.Playlists,
            "Albums" to AppPage.Albums,
            "Tracks" to AppPage.Tracks,
            "Search" to AppPage.Search,
        ).forEach { (name, page) ->
            TextButton(onClick = { onSelect(page) }, Modifier.weight(1f)) {
                Text(name, color = NavBarLabel)
            }
        }
    }
}

private data class QueueRow(val key: String, val track: Track, val current: Boolean)

/**
 * The queue as one flat list: the current track, then the rows the user queued,
 * then autoplay. The split is only visible through the background colour.
 */
@Composable
private fun rememberQueueRows(queue: Queue?): List<QueueRow> {
    var rows by remember { mutableStateOf(emptyList<QueueRow>()) }
    LaunchedEffect(queue) {
        if (queue == null) {
            rows = emptyList()
            return@LaunchedEffect
        }
        val current = queue.current
        val items = listOfNotNull(current) + queue.activeQueue + queue.passiveQueue
        val fetched = coroutineScope { items.map { async { it.fetch().first() } }.awaitAll() }

        // The same track can sit in the queue twice, so repeats need their own key.
        val seen = mutableMapOf<String, Int>()
        rows = fetched.mapIndexedNotNull { index, track ->
            if (track == null) return@mapIndexedNotNull null
            val occurrence = (seen[track.id] ?: 0) + 1
            seen[track.id] = occurrence
            QueueRow(
                key = "${track.id}#$occurrence",
                track = track,
                current = current != null && index == 0,
            )
        }
    }
    return rows
}

private val QueueCoverSize = 40.dp

@Composable
fun QueuePlaceholder(
    player: Player,
    imageSource: ImageSource,
    modifier: Modifier = Modifier,
    onReorderingChange: (Boolean) -> Unit = {},
) {
    val queue by player.queue.collectAsState(initial = null)
    val rows = rememberQueueRows(queue)
    val listState = rememberLazyListState()

    // The current track leads the list but is not one of the queue's indices.
    val lead by rememberUpdatedState(if (queue?.current != null) 1 else 0)
    val reorderState = rememberReorderableLazyListState(listState) { from, to ->
        player.queueMove(from.index - lead, to.index - lead)
    }

    Box(modifier.background(QueueBackground)) {
        if (rows.isEmpty()) {
            Text("Queue is empty", Modifier.align(Alignment.Center), color = QueueForeground)
        }
        // LazyColumn only composes visible rows, so the queue is already lazy.
        LazyColumn(Modifier.fillMaxSize(), state = listState) {
            items(rows, key = { it.key }) { row ->
                ReorderableItem(reorderState, key = row.key) { isDragging ->
                    val elevation by animateDpAsState(if (isDragging) 8.dp else 0.dp)
                    Surface(
                        shadowElevation = elevation,
                        color = if (row.current) QueueCurrentBackground else QueueBackground,
                    ) {
                        Row(
                            Modifier.fillMaxWidth().padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CoverArtView(
                                rememberCoverArt(imageSource, row.track, QueueCoverSize),
                                Modifier.size(QueueCoverSize),
                                corner = 4.dp,
                            )
                            Spacer(Modifier.width(12.dp))
                            Text(
                                row.track.title,
                                Modifier.weight(1f),
                                color = QueueForeground,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (row.current) {
                                Text(
                                    "playing",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = QueueForeground,
                                )
                            } else {
                                Text(
                                    "\u2261",
                                    Modifier
                                        .longPressDraggableHandle(
                                            onDragStarted = { onReorderingChange(true) },
                                            onDragStopped = { onReorderingChange(false) },
                                        )
                                        .padding(start = 16.dp),
                                    color = QueueForeground,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

// ---------- Sheet plumbing ----------

/** Sheet takes upward drags until fully open, and takes leftover downward drags when the list is at the top. */
@OptIn(ExperimentalFoundationApi::class)
private class SheetConnection(
    private val state: AnchoredDraggableState<PlayerSheet>,
    private val queueOffset: Float,
    private val isReordering: () -> Boolean,
) : NestedScrollConnection {

    private fun Float.toOffset() = Offset(0f, this)

    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        if (isReordering() || source != NestedScrollSource.UserInput || available.y >= 0f) return Offset.Zero
        return state.dispatchRawDelta(available.y).toOffset()
    }

    override fun onPostScroll(
        consumed: Offset,
        available: Offset,
        source: NestedScrollSource,
    ): Offset {
        if (isReordering() || source != NestedScrollSource.UserInput || available.y <= 0f) return Offset.Zero
        return state.dispatchRawDelta(available.y).toOffset()
    }

    override suspend fun onPreFling(available: Velocity): Velocity {
        val notFullyOpen = state.offset > queueOffset + 0.5f
        if (isReordering() || available.y >= 0f || !notFullyOpen) return Velocity.Zero
        state.settle(available.y)
        return available
    }

    override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
        if (isReordering()) return Velocity.Zero
        state.settle(available.y)
        return available
    }
}

private fun Modifier.animatedHeight(px: () -> Float) = layout { measurable, constraints ->
    val h = px().roundToInt().coerceAtLeast(0)
    val p = measurable.measure(constraints.copy(minHeight = h, maxHeight = h))
    layout(p.width, h) { p.place(0, 0) }
}