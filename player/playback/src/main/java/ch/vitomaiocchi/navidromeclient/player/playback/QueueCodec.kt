/*
Type III File
This file is completly AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
The queue snapshot as data plus the compact text codec that lets it survive a restart.
*/

package ch.vitomaiocchi.navidromeclient.player.playback

import ch.vitomaiocchi.navidromeclient.interfaces.types.Track
import java.nio.charset.StandardCharsets
import java.util.Base64
import kotlin.time.Duration.Companion.milliseconds

internal data class StoredQueue(
    val segments: List<StoredSegment>,
    val activeSize: Int,
    val current: Track?,
    val history: List<Track>,
)

internal sealed interface StoredSegment {
    data class Run(val start: Int, val size: Int) : StoredSegment

    data class Item(val track: Track) : StoredSegment
}

internal object QueueCodec {

    private const val VERSION = "Q1"

    fun encode(queue: StoredQueue): String {
        val text = StringBuilder(BUILDER_PER_ROW * (queue.segments.size + queue.history.size + 2))
        text.append(VERSION)
        for (segment in queue.segments) {
            text.append('\n')
            when (segment) {
                is StoredSegment.Run -> text.append("S|R|")
                    .append(segment.start)
                    .append('|')
                    .append(segment.size)

                is StoredSegment.Item -> {
                    text.append("S|T|")
                    appendFields(text, segment.track)
                }
            }
        }
        text.append("\nA|").append(queue.activeSize)
        text.append("\nC|")
        val current = queue.current
        if (current == null) text.append('-') else appendFields(text, current)
        for (track in queue.history) {
            text.append("\nH|")
            appendFields(text, track)
        }
        return text.toString()
    }

    fun decode(text: String): StoredQueue? {
        if (text.length > MAX_TEXT_LENGTH) return null
        val lines = text.split('\n')
        if (lines.firstOrNull() != VERSION) return null

        var activeSize = 0
        var current: Track? = null
        val segments = mutableListOf<StoredSegment>()
        val history = mutableListOf<Track>()

        for (index in 1 until lines.size) {
            val parts = lines[index].split('|')
            try {
                when (parts[0]) {
                    "S" -> {
                        if (segments.size >= MAX_SEGMENTS) return null
                        segments += when (parts[1]) {
                            "R" -> StoredSegment.Run(parts[2].toInt(), parts[3].toInt())
                            "T" -> StoredSegment.Item(track(parts.subList(2, parts.size)))
                            else -> return null
                        }
                    }

                    "A" -> activeSize = parts[1].toInt()
                    "C" -> current = if (parts[1] == "-") null else track(parts.subList(1, parts.size))
                    "H" -> {
                        if (history.size >= MAX_HISTORY) return null
                        history += track(parts.subList(1, parts.size))
                    }
                }
            } catch (e: RuntimeException) {
                return null
            }
        }

        if (activeSize < 0) return null
        return StoredQueue(segments, activeSize, current, history)
    }

    private fun appendFields(text: StringBuilder, track: Track) {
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

    private fun track(parts: List<String>): Track = Track(
        id = unText(parts[0]),
        coverArt = unText(parts[1]),
        title = unText(parts[2]),
        artist = unText(parts[3]),
        artistId = unText(parts[4]),
        albumId = unText(parts[5]),
        userRating = parts[6].toInt(),
        duration = parts[7].toLong().milliseconds,
        offline = parts[8] == "1",
    )

    private val encoder: Base64.Encoder = Base64.getUrlEncoder().withoutPadding()

    private val decoder: Base64.Decoder = Base64.getUrlDecoder()

    private fun appendText(text: StringBuilder, value: String) {
        text.append(encoder.encodeToString(value.toByteArray(StandardCharsets.UTF_8)))
    }

    private fun unText(value: String): String =
        String(decoder.decode(value), StandardCharsets.UTF_8)

    private const val MAX_TEXT_LENGTH = 4 * 1024 * 1024

    private const val MAX_SEGMENTS = 10_000

    private const val MAX_HISTORY = 1_000

    private const val BUILDER_PER_ROW = 96
}
