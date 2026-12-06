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

    private val items = HashMap<String, SimpleBasePlayer.MediaItemData>(ROWS * 2)

    private val art = HashSet<String>(ROWS * 2)

    private val durations = HashMap<String, Long>(ROWS * 2)

    private val occurrences = HashMap<String, Int>(ROWS)

    private val rows = ArrayList<Track?>(ROWS)

    private val keptItems = HashMap<String, SimpleBasePlayer.MediaItemData>(ROWS * 2)

    private val keptArt = HashSet<String>(ROWS * 2)

    private val keptDurations = HashMap<String, Long>(ROWS * 2)

    fun build(
        queue: Queue,
        current: Track?,
        currentDurationMs: Long,
    ): ImmutableList<SimpleBasePlayer.MediaItemData> {
        rows.clear()
        current?.let { rows.add(it) }
        append(rows, queue.activeQueue)
        append(rows, queue.passiveQueue)

        val built = ImmutableList.builder<SimpleBasePlayer.MediaItemData>()
        keptItems.clear()
        keptArt.clear()
        keptDurations.clear()
        occurrences.clear()
        for ((index, track) in rows.withIndex()) {
            if (track == null) {
                val uid = "pending:$index"
                val item = items[uid] ?: placeholder(uid)
                keptItems[uid] = item
                built.add(item)
                continue
            }
            if (index == 0 && current != null) {
                val uid = "current:${track.id}"
                val metadata = metadataFor(track, true)
                val duration = currentDurationMs.takeIf { it > 0 } ?: track.duration.inWholeMilliseconds
                val existing = items[uid]
                val hasArt = metadata.artworkData != null
                val item = if (existing != null && durations[uid] == duration && art.contains(uid) == hasArt) {
                    existing
                } else {
                    mediaItem(track, uid, duration, metadata)
                }
                if (hasArt) keptArt.add(uid)
                keptDurations[uid] = duration
                keptItems[uid] = item
                built.add(item)
                continue
            }
            val occurrence = (occurrences[track.id] ?: 0).also { occurrences[track.id] = it + 1 }
            val uid = "queue:${track.id}#$occurrence"
            val item = items[uid] ?: mediaItem(track, uid, 0, metadataFor(track, false))
            keptItems[uid] = item
            built.add(item)
        }
        items.clear()
        items.putAll(keptItems)
        art.clear()
        art.addAll(keptArt)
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
        metadata: MediaMetadata,
    ): SimpleBasePlayer.MediaItemData {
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

        const val ROWS = SIDE * 2 + 1
    }
}
