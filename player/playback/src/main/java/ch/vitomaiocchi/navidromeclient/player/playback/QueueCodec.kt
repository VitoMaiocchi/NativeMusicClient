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

    fun encode(queue: StoredQueue): String = buildList {
        add(VERSION)
        queue.segments.forEach { segment ->
            when (segment) {
                is StoredSegment.Run -> add("S|R|${segment.start}|${segment.size}")
                is StoredSegment.Item -> add("S|T|${fields(segment.track)}")
            }
        }
        add("A|${queue.activeSize}")
        add("C|${queue.current?.let(::fields) ?: "-"}")
        queue.history.forEach { add("H|${fields(it)}") }
    }.joinToString("\n")

    fun decode(text: String): StoredQueue? {
        if (text.length > MAX_TEXT_LENGTH) return null
        val lines = text.split('\n')
        if (lines.firstOrNull() != VERSION) return null

        var activeSize = 0
        var current: Track? = null
        val segments = mutableListOf<StoredSegment>()
        val history = mutableListOf<Track>()

        for (line in lines.drop(1)) {
            val parts = line.split('|')
            try {
                when (parts[0]) {
                    "S" -> segments += when (parts[1]) {
                        "R" -> StoredSegment.Run(parts[2].toInt(), parts[3].toInt())
                        "T" -> StoredSegment.Item(track(parts.drop(2)))
                        else -> return null
                    }
                    "A" -> activeSize = parts[1].toInt()
                    "C" -> current = if (parts[1] == "-") null else track(parts.drop(1))
                    "H" -> history += track(parts.drop(1))
                }
            } catch (e: RuntimeException) {
                return null
            }
        }

        if (segments.size > MAX_SEGMENTS || history.size > MAX_HISTORY || activeSize < 0) return null
        return StoredQueue(segments, activeSize, current, history)
    }

    private fun fields(track: Track): String = listOf(
        text(track.id),
        text(track.coverArt),
        text(track.title),
        text(track.artist),
        text(track.artistId),
        text(track.albumId),
        track.userRating.toString(),
        track.duration.inWholeMilliseconds.toString(),
        if (track.offline) "1" else "0",
    ).joinToString("|")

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

    private fun text(value: String): String =
        Base64.getUrlEncoder().withoutPadding().encodeToString(value.toByteArray(StandardCharsets.UTF_8))

    private fun unText(value: String): String =
        String(Base64.getUrlDecoder().decode(value), StandardCharsets.UTF_8)

    private const val MAX_TEXT_LENGTH = 4 * 1024 * 1024

    private const val MAX_SEGMENTS = 10_000

    private const val MAX_HISTORY = 1_000
}
