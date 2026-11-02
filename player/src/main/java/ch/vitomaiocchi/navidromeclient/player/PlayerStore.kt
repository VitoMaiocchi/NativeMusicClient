/*
Type III File
This file is completly AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
The persistence seam for the player queue and state, with an Android SharedPreferences implementation and a compact text codec.
*/

package ch.vitomaiocchi.navidromeclient.player

import android.content.Context
import ch.vitomaiocchi.navidromeclient.interfaces.types.Track
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.PlayerState
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortOrder
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortType
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.TrackList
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

internal data class StoredPlayer(
    val trackList: TrackList?,
    val queue: StoredQueue,
    val positionMs: Long,
    val playWhenReady: Boolean,
    val state: PlayerState,
)

internal interface PlayerStore {
    fun load(): StoredPlayer?

    fun save(player: StoredPlayer)

    object None : PlayerStore {
        override fun load(): StoredPlayer? = null
        override fun save(player: StoredPlayer) = Unit
    }
}

internal class SharedPreferencesPlayerStore(context: Context) : PlayerStore {

    private val preferences = context.applicationContext
        .getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)

    override fun load(): StoredPlayer? = preferences.getString(KEY, null)?.let(PlayerStateCodec::decode)

    override fun save(player: StoredPlayer) {
        preferences.edit().putString(KEY, PlayerStateCodec.encode(player)).apply()
    }

    private companion object {
        const val PREFERENCES = "player_state"
        const val KEY = "state"
    }
}

internal object PlayerStateCodec {

    private const val VERSION = "v1"

    fun encode(player: StoredPlayer): String = buildList {
        add(VERSION)
        add(listLine(player.trackList))
        player.queue.segments.forEach { segment ->
            when (segment) {
                is StoredSegment.Run -> add("S|R|${segment.start}|${segment.size}")
                is StoredSegment.Item -> add("S|T|${trackFields(segment.track)}")
            }
        }
        add("A|${player.queue.activeSize}")
        add("C|${player.queue.current?.let(::trackFields) ?: "-"}")
        player.queue.history.forEach { add("H|${trackFields(it)}") }
        add("P|${player.positionMs}")
        add("W|${if (player.playWhenReady) 1 else 0}")
        add("T|${player.state.name}")
    }.joinToString("\n")

    fun decode(text: String): StoredPlayer? {
        val lines = text.split('\n')
        if (lines.firstOrNull() != VERSION) return null

        var trackList: TrackList? = null
        var activeSize = 0
        var current: Track? = null
        var positionMs = 0L
        var playWhenReady = false
        var state = PlayerState.STOPPED
        val segments = mutableListOf<StoredSegment>()
        val history = mutableListOf<Track>()

        for (line in lines.drop(1)) {
            val parts = line.split('|')
            try {
                when (parts[0]) {
                    "L" -> trackList = decodeList(parts)
                    "S" -> segments += when (parts[1]) {
                        "R" -> StoredSegment.Run(parts[2].toInt(), parts[3].toInt())
                        "T" -> StoredSegment.Item(decodeTrack(parts.drop(2)))
                        else -> return null
                    }
                    "A" -> activeSize = parts[1].toInt()
                    "C" -> current = if (parts[1] == "-") null else decodeTrack(parts.drop(1))
                    "H" -> history += decodeTrack(parts.drop(1))
                    "P" -> positionMs = parts[1].toLong()
                    "W" -> playWhenReady = parts[1] == "1"
                    "T" -> state = PlayerState.valueOf(parts[1])
                }
            } catch (e: RuntimeException) {
                return null
            }
        }

        return StoredPlayer(
            trackList = trackList,
            queue = StoredQueue(segments, activeSize, current, history),
            positionMs = positionMs,
            playWhenReady = playWhenReady,
            state = state,
        )
    }

    private fun listLine(list: TrackList?): String = when (list) {
        null, TrackList.Empty -> "L|E"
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

    private fun trackFields(track: Track): String = listOf(
        encodeText(track.id),
        encodeText(track.coverArt),
        encodeText(track.title),
        encodeText(track.artist),
        encodeText(track.artistId),
        encodeText(track.albumId),
        track.userRating.toString(),
        track.duration.inWholeMilliseconds.toString(),
        if (track.offline) "1" else "0",
    ).joinToString("|")

    private fun decodeTrack(parts: List<String>): Track = Track(
        id = decodeText(parts[0]),
        coverArt = decodeText(parts[1]),
        title = decodeText(parts[2]),
        artist = decodeText(parts[3]),
        artistId = decodeText(parts[4]),
        albumId = decodeText(parts[5]),
        userRating = parts[6].toInt(),
        duration = parts[7].toLong().milliseconds,
        offline = parts[8] == "1",
    )

    private fun encodeText(value: String): String =
        Base64.getUrlEncoder().withoutPadding().encodeToString(value.toByteArray(StandardCharsets.UTF_8))

    private fun decodeText(value: String): String =
        String(Base64.getUrlDecoder().decode(value), StandardCharsets.UTF_8)
}
