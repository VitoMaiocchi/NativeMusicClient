package ch.vitomaiocchi.navidromeclient.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.AnchoredDraggableState
import androidx.compose.foundation.gestures.animateTo
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ch.vitomaiocchi.navidromeclient.ui.PlayerSheet
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.platform.LocalDensity

@Composable
internal fun Queue(
    state: AnchoredDraggableState<PlayerSheet>,
) {
    val listState = rememberLazyListState()
    val tracks = remember {
        mutableStateListOf<Int>().apply { addAll(0 until 30) }
    }

    val density = LocalDensity.current
    val edgeSize = with(density) { 72.dp.toPx() }
    val maxScrollSpeed = with(density) { 900.dp.toPx() }

    var draggedTrack by remember { mutableStateOf<Int?>(null) }
    var draggedIndex by remember { mutableIntStateOf(-1) }
    var dragOffset by remember { mutableFloatStateOf(0f) }
    var dragCenter by remember { mutableFloatStateOf(0f) }
    var dragDirection by remember { mutableIntStateOf(0) }

    fun reorder(track: Int) {
        val visible = listState.layoutInfo.visibleItemsInfo
        val dragged = visible.firstOrNull { it.key == track } ?: return

        val from = draggedIndex
        if (from < 0 || dragged.index - 1 != from || dragDirection == 0)
            return

        var targetIndex = -1
        var targetOffset = 0
        var targetLayoutIndex = -1

        for (item in visible) {
            val key = item.key as? Int ?: continue
            val to = item.index - 1

            if (to !in tracks.indices || to == from || tracks[to] != key)
                continue

            val midpoint = item.offset + item.size / 2f

            val crossed = if (dragDirection > 0)
                to > from && dragCenter > midpoint
            else
                to < from && dragCenter < midpoint

            if (!crossed)
                continue

            if (
                targetIndex < 0 ||
                (dragDirection > 0 && item.index < targetLayoutIndex) ||
                (dragDirection < 0 && item.index > targetLayoutIndex)
            ) {
                targetIndex = to
                targetOffset = item.offset
                targetLayoutIndex = item.index
            }
        }

        if (targetIndex < 0)
            return

        dragOffset -= (targetOffset - dragged.offset).toFloat()

        Snapshot.withMutableSnapshot {
            tracks.add(targetIndex, tracks.removeAt(from))
            draggedIndex = targetIndex
        }
    }

    LaunchedEffect(state) {
        snapshotFlow { state.targetValue }
            .collect { target ->
                if (target == PlayerSheet.Queue)
                    listState.scrollToItem(0)
            }
    }

    LaunchedEffect(draggedTrack) {
        val track = draggedTrack ?: return@LaunchedEffect
        var lastFrame = 0L

        while (true) {
            val frame = withFrameNanos { it }
            val dt = if (lastFrame == 0L) 0f
            else ((frame - lastFrame) / 1_000_000_000f).coerceAtMost(0.05f)

            lastFrame = frame

            if (dt == 0f)
                continue

            val layout = listState.layoutInfo

            if (layout.visibleItemsInfo.none { it.key == track })
                continue

            val topDistance = dragCenter - layout.viewportStartOffset
            val bottomDistance = layout.viewportEndOffset - dragCenter

            val speed = when {
                topDistance < edgeSize && listState.canScrollBackward ->
                    -maxScrollSpeed *
                            ((edgeSize - topDistance) / edgeSize).coerceIn(0f, 1f)

                bottomDistance < edgeSize && listState.canScrollForward ->
                    maxScrollSpeed *
                            ((edgeSize - bottomDistance) / edgeSize).coerceIn(0f, 1f)

                else -> 0f
            }

            if (speed == 0f)
                continue

            val consumed = listState.scrollBy(speed * dt)

            if (consumed != 0f) {
                dragOffset += consumed
                dragDirection = consumed.compareTo(0f)
                reorder(track)
            }
        }
    }

    val connection = remember(state, listState) {
        object : NestedScrollConnection {
            private var dismiss: Boolean? = null

            override fun onPreScroll(
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                if (
                    source != NestedScrollSource.UserInput ||
                    available.y == 0f
                ) return Offset.Zero

                val offset = state.offset
                val queue = state.anchors.positionOf(PlayerSheet.Queue)

                dismiss = offset.isFinite() && when {
                    available.y > 0f ->
                        !listState.canScrollBackward && offset < 0f

                    else ->
                        offset > queue
                }

                if (dismiss != true)
                    return Offset.Zero

                return Offset(0f, state.dispatchRawDelta(available.y))
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (dismiss != true) {
                    dismiss = null
                    return Velocity.Zero
                }

                return try {
                    val expanded = state.anchors.positionOf(PlayerSheet.Expanded)
                    val queue = state.anchors.positionOf(PlayerSheet.Queue)
                    val midpoint = (expanded + queue) / 2f

                    state.animateTo(
                        if (available.y > 1000f || state.offset > midpoint)
                            PlayerSheet.Expanded
                        else
                            PlayerSheet.Queue
                    )

                    Velocity(0f, available.y)
                } finally {
                    dismiss = null
                }
            }

            override suspend fun onPostFling(
                consumed: Velocity,
                available: Velocity,
            ): Velocity {
                dismiss = null
                return Velocity.Zero
            }
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer {
                val offset = state.offset
                val sheetOffset = if (offset.isFinite()) {
                    offset
                } else if (state.currentValue == PlayerSheet.Queue) {
                    -size.height
                } else {
                    0f
                }

                translationY = size.height + sheetOffset
            }
            .background(Color(0xFFEEEEEE))
            .nestedScroll(connection)
    ) {
        LazyColumn(state = listState) {
            item(key = "header", contentType = "header") {
                Text("Queue", Modifier.padding(20.dp))
            }

            items(
                items = tracks,
                key = { it },
                contentType = { "track" },
            ) { track ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .graphicsLayer {
                            translationY =
                                if (draggedTrack == track) dragOffset else 0f
                        }
                        .background(Color(0xFFEEEEEE)),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "Track ${track + 1}",
                        Modifier
                            .weight(1f)
                            .padding(20.dp)
                    )

                    Box(
                        Modifier
                            .size(48.dp)
                            .pointerInput(track) {
                                detectDragGestures(
                                    onDragStart = {
                                        val item = listState.layoutInfo.visibleItemsInfo
                                            .firstOrNull { it.key == track }

                                        if (item != null) {
                                            draggedIndex = item.index - 1
                                            dragCenter = item.offset + item.size / 2f
                                            dragOffset = 0f
                                            dragDirection = 0
                                            draggedTrack = track
                                        }
                                    },
                                    onDragEnd = {
                                        draggedTrack = null
                                        draggedIndex = -1
                                        dragOffset = 0f
                                        dragDirection = 0
                                    },
                                    onDragCancel = {
                                        draggedTrack = null
                                        draggedIndex = -1
                                        dragOffset = 0f
                                        dragDirection = 0
                                    },
                                    onDrag = { change, amount ->
                                        change.consume()

                                        if (amount.y != 0f) {
                                            dragCenter += amount.y
                                            dragOffset += amount.y
                                            dragDirection = amount.y.compareTo(0f)
                                            reorder(track)
                                        }
                                    }
                                )
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("⠿", fontSize = 22.sp)
                    }
                }
            }
        }
    }
}