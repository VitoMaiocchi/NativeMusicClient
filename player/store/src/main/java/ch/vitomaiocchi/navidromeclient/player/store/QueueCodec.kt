/*
Type III File
This file is completly AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
The compact text codec for a persisted queue. Ranges into the source track list stay ranges, only user queued tracks and history entries carry track data.
*/

package ch.vitomaiocchi.navidromeclient.player.store

import ch.vitomaiocchi.navidromeclient.interfaces.types.Track
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortOrder
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortType
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.TrackList
import ch.vitomaiocchi.navidromeclient.player.interfaces.types.PersistedQueue
import ch.vitomaiocchi.navidromeclient.player.interfaces.types.QueueSlice
import java.nio.charset.StandardCharsets
import java.util.Base64
import kotlin.time.Duration.Companion.milliseconds

internal object QueueCodec {

    private const val VERSION = "PQ1"

    fun encode(queue: PersistedQueue): String {
        val rows = queue.activeQueue.size + queue.passiveQueue.size + queue.history.size + 3
        val text = StringBuilder(rows * BUILDER_PER_ROW)
        text.append(VERSION)
        text.append("\nL|")
        appendList(text, queue.trackList)
        text.append("\nC|")
        val current = queue.current
        if (current == null) text.append('-') else appendTrack(text, current)
        for (slice in queue.activeQueue) {
            text.append("\nA|")
            appendSlice(text, slice)
        }
        for (slice in queue.passiveQueue) {
            text.append("\nP|")
            appendSlice(text, slice)
        }
        for (slice in queue.history) {
            text.append("\nH|")
            appendSlice(text, slice)
        }
        return text.toString()
    }

    fun decode(text: String): PersistedQueue? {
        if (text.length > MAX_TEXT_LENGTH) return null
        val lines = text.split('\n')
        if (lines.firstOrNull() != VERSION) return null

        var trackList: TrackList = TrackList.Empty
        var current: Track? = null
        val active = ArrayList<QueueSlice>()
        val passive = ArrayList<QueueSlice>()
        val history = ArrayList<QueueSlice>()

        for (index in 1 until lines.size) {
            val parts = lines[index].split('|')
            try {
                when (parts[0]) {
                    "L" -> trackList = decodeList(parts) ?: return null
                    "C" -> current = if (parts[1] == "-") null else track(parts, 1)
                    "A" -> active += slice(parts, 1) ?: return null
                    "P" -> passive += slice(parts, 1) ?: return null
                    "H" -> {
                        if (history.size >= MAX_HISTORY) return null
                        history += slice(parts, 1) ?: return null
                    }
                }
            } catch (e: RuntimeException) {
                return null
            }
        }
        return PersistedQueue(
            trackList = trackList,
            current = current,
            history = history,
            activeQueue = merge(active),
            passiveQueue = merge(passive),
        )
    }

    private fun appendSlice(text: StringBuilder, slice: QueueSlice) {
        when (slice) {
            is QueueSlice.TrackListSlice -> {
                text.append("R|").append(slice.start).append('|').append(slice.end)
            }

            is QueueSlice.QueueTrack -> {
                text.append("T|")
                appendTrack(text, slice.track)
            }
        }
    }

    private fun slice(parts: List<String>, from: Int): QueueSlice? = when (parts[from]) {
        "R" -> QueueSlice.TrackListSlice(parts[from + 1].toInt(), parts[from + 2].toInt())
        "T" -> QueueSlice.QueueTrack(track(parts, from + 1))
        else -> null
    }

    private fun appendList(out: StringBuilder, list: TrackList) {
        when (list) {
            TrackList.Empty -> out.append("E")
            is TrackList.Album -> {
                out.append("ALB|")
                appendText(out, list.albumId)
            }

            is TrackList.Playlist -> {
                out.append("PL|")
                appendText(out, list.playlistId)
            }

            is TrackList.Library -> {
                out.append("LIB|").append(list.sortType.name).append('|').append(list.sortOrder.name).append('|')
                appendText(out, list.query)
            }
        }
    }

    private fun decodeList(parts: List<String>): TrackList? = when (parts.getOrNull(1)) {
        "E" -> TrackList.Empty
        "ALB" -> TrackList.Album(untext(parts[2]))
        "PL" -> TrackList.Playlist(untext(parts[2]))
        "LIB" -> TrackList.Library(
            SortType.valueOf(parts[2]),
            SortOrder.valueOf(parts[3]),
            untext(parts[4]),
        )
        else -> null
    }

    private fun appendTrack(text: StringBuilder, track: Track) {
        appendText(text, track.id)
        text.append('|')
        appendText(text, track.coverArt)
        text.append('|')
        appendText(text, track.title)
        text.append('|')
        appendText(text, track.artist)
        text.append('|')
        appendText(text, track.artistId)
        text.append('|')
        appendText(text, track.albumId)
        text.append('|')
        text.append(track.userRating)
        text.append('|')
        text.append(track.duration.inWholeMilliseconds)
        text.append('|')
        text.append(if (track.offline) '1' else '0')
    }

    private fun track(parts: List<String>, from: Int): Track = Track(
        id = untext(parts[from]),
        coverArt = untext(parts[from + 1]),
        title = untext(parts[from + 2]),
        artist = untext(parts[from + 3]),
        artistId = untext(parts[from + 4]),
        albumId = untext(parts[from + 5]),
        userRating = parts[from + 6].toInt(),
        duration = parts[from + 7].toLong().milliseconds,
        offline = parts[from + 8] == "1",
    )

    private fun merge(slices: List<QueueSlice>): List<QueueSlice> {
        if (slices.size < 2) return slices
        val out = ArrayList<QueueSlice>(slices.size)
        for (slice in slices) {
            if (slice is QueueSlice.TrackListSlice && slice.end <= slice.start) continue
            val last = out.lastOrNull()
            if (last is QueueSlice.TrackListSlice && slice is QueueSlice.TrackListSlice &&
                last.end == slice.start
            ) {
                out[out.size - 1] = QueueSlice.TrackListSlice(last.start, slice.end)
            } else {
                out += slice
            }
        }
        return out
    }

    private fun appendText(text: StringBuilder, value: String) {
        text.append(encoder.encodeToString(value.toByteArray(StandardCharsets.UTF_8)))
    }

    private fun untext(value: String): String =
        String(decoder.decode(value), StandardCharsets.UTF_8)

    private val encoder: Base64.Encoder = Base64.getUrlEncoder().withoutPadding()

    private val decoder: Base64.Decoder = Base64.getUrlDecoder()

    private const val MAX_TEXT_LENGTH = 4 * 1024 * 1024

    private const val MAX_HISTORY = 1_000

    private const val BUILDER_PER_ROW = 112
}
