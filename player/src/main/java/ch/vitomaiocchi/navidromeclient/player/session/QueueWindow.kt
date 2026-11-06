/*
Type III File
This file is completly AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
Turns a queue into the short media3 timeline window that sits around the current track, reusing one media item object per row so unchanged rows are never rebuilt.
*/

package ch.vitomaiocchi.navidromeclient.player.session

import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.SimpleBasePlayer
import androidx.media3.common.util.UnstableApi
import ch.vitomaiocchi.navidromeclient.interfaces.types.Track
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.LazyList
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.Queue
import com.google.common.collect.ImmutableList

@UnstableApi
internal class QueueWindow(
    private val metadataFor: (Track, Boolean) -> MediaMetadata,
    private val side: Int = SIDE,
) {

    private val items = HashMap<String, SimpleBasePlayer.MediaItemData>()

    private val durations = HashMap<String, Long>()

    fun build(
        queue: Queue,
        current: Track?,
        currentDurationMs: Long,
    ): ImmutableList<SimpleBasePlayer.MediaItemData> {
        val rows = ArrayList<Track?>(side * 2 + 1)
        current?.let { rows.add(it) }
        append(rows, queue.activeQueue)
        append(rows, queue.passiveQueue)

        val built = ImmutableList.builder<SimpleBasePlayer.MediaItemData>()
        val kept = HashMap<String, SimpleBasePlayer.MediaItemData>(rows.size * 2)
        val keptDurations = HashMap<String, Long>(rows.size * 2)
        val occurrences = HashMap<String, Int>()
        for ((index, track) in rows.withIndex()) {
            val uid: String
            val item: SimpleBasePlayer.MediaItemData
            if (track == null) {
                uid = "pending:$index"
                item = items[uid] ?: placeholder(uid)
            } else if (index == 0 && current != null) {
                uid = "current:${track.id}"
                val duration = currentDurationMs.takeIf { it > 0 }
                    ?: track.duration.inWholeMilliseconds
                item = items[uid]?.takeIf { durations[uid] == duration }
                    ?: mediaItem(track, uid, duration, loadArtwork = true)
                keptDurations[uid] = duration
            } else {
                val occurrence = (occurrences[track.id] ?: 0).also { occurrences[track.id] = it + 1 }
                uid = "queue:${track.id}#$occurrence"
                item = items[uid] ?: mediaItem(track, uid, 0)
            }
            kept[uid] = item
            built.add(item)
        }
        items.clear()
        items.putAll(kept)
        durations.clear()
        durations.putAll(keptDurations)
        return built.build()
    }

    private fun append(rows: MutableList<Track?>, entries: LazyList<Track>) {
        val limit = minOf(entries.size, side)
        for (index in 0 until limit) rows.add(entries[index].peek())
    }

    private fun placeholder(uid: String): SimpleBasePlayer.MediaItemData =
        SimpleBasePlayer.MediaItemData.Builder(uid)
            .setMediaItem(MediaItem.Builder().setMediaId(uid).build())
            .setIsPlaceholder(true)
            .setDurationUs(C.TIME_UNSET)
            .build()

    private fun mediaItem(
        track: Track,
        uid: String,
        knownDurationMs: Long,
        loadArtwork: Boolean = false,
    ): SimpleBasePlayer.MediaItemData {
        val metadata = metadataFor(track, loadArtwork)
        val duration = (knownDurationMs.takeIf { it > 0 } ?: track.duration.inWholeMilliseconds)
            .let { if (it > 0) it * 1_000 else C.TIME_UNSET }
        return SimpleBasePlayer.MediaItemData.Builder(uid)
            .setMediaItem(MediaItem.Builder().setMediaId(track.id).setMediaMetadata(metadata).build())
            .setMediaMetadata(metadata)
            .setDurationUs(duration)
            .setIsSeekable(duration != C.TIME_UNSET)
            .build()
    }

    private companion object {
        const val SIDE = 20
    }
}
