/*
Type III File
This file is completly AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
The compact text codec for a stored playback snapshot: the opaque queue string, the source track list, the position and the play intent.
*/

package ch.vitomaiocchi.navidromeclient.player.store

import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortOrder
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortType
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.TrackList
import ch.vitomaiocchi.navidromeclient.player.interfaces.types.StoredPlayback
import java.nio.charset.StandardCharsets
import java.util.Base64
import kotlin.time.Duration.Companion.milliseconds

internal object PlaybackCodec {

    private const val VERSION = "P1"

    fun encode(playback: StoredPlayback): String = buildList {
        add(VERSION)
        add("Q")
        playback.queue.split('\n').forEach(::add)
        add("Q.")
        add(listLine(playback.trackList))
        add("T|${playback.position.inWholeMilliseconds}")
        add("W|${if (playback.playWhenReady) "1" else "0"}")
    }.joinToString("\n")

    fun decode(text: String): StoredPlayback? {
        if (text.length > MAX_TEXT_LENGTH) return null
        val lines = text.split('\n')
        if (lines.firstOrNull() != VERSION) return null

        var queue: String? = null
        var trackList: TrackList = TrackList.Empty
        var positionMs = 0L
        var playWhenReady = false

        val body = ArrayList<String>()
        var open = false
        for (line in lines.drop(1)) {
            if (open) {
                if (line == "Q.") {
                    queue = body.joinToString("\n")
                    body.clear()
                    open = false
                } else {
                    body += line
                }
                continue
            }
            if (line == "Q") {
                open = true
                continue
            }
            val parts = line.split('|')
            try {
                when (parts[0]) {
                    "Q" -> queue = decodeText(parts[1])
                    "L" -> trackList = decodeList(parts) ?: return null
                    "T" -> positionMs = parts[1].toLong()
                    "W" -> playWhenReady = parts[1] == "1"
                }
            } catch (e: RuntimeException) {
                return null
            }
        }
        if (open) queue = body.joinToString("\n")

        val stored = queue ?: return null
        if (positionMs < 0) return null
        return StoredPlayback(stored, trackList, positionMs.milliseconds, playWhenReady)
    }

    private fun listLine(list: TrackList): String = when (list) {
        TrackList.Empty -> "L|E"
        is TrackList.Album -> "L|ALB|${encodeText(list.albumId)}"
        is TrackList.Playlist -> "L|PL|${encodeText(list.playlistId)}"
        is TrackList.Library -> "L|LIB|${list.sortType.name}|${list.sortOrder.name}|${encodeText(list.query)}"
    }

    private fun decodeList(parts: List<String>): TrackList? = when (parts.getOrNull(1)) {
        "E" -> TrackList.Empty
        "ALB" -> TrackList.Album(decodeText(parts[2]))
        "PL" -> TrackList.Playlist(decodeText(parts[2]))
        "LIB" -> TrackList.Library(
            SortType.valueOf(parts[2]),
            SortOrder.valueOf(parts[3]),
            decodeText(parts[4]),
        )
        else -> null
    }

    private val encoder = Base64.getUrlEncoder().withoutPadding()

    private val decoder = Base64.getUrlDecoder()

    private fun encodeText(value: String): String =
        encoder.encodeToString(value.toByteArray(StandardCharsets.UTF_8))

    private fun decodeText(value: String): String =
        String(decoder.decode(value), StandardCharsets.UTF_8)

    private const val MAX_TEXT_LENGTH = 8 * 1024 * 1024
}
