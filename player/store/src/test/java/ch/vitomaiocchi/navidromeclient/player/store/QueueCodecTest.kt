/*
Type III File
This file is completly AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
Round trip and rejection tests for the persisted queue text format.
*/

package ch.vitomaiocchi.navidromeclient.player.store

import ch.vitomaiocchi.navidromeclient.interfaces.types.Track
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortOrder
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortType
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.TrackList
import ch.vitomaiocchi.navidromeclient.player.interfaces.types.PersistedQueue
import ch.vitomaiocchi.navidromeclient.player.interfaces.types.QueueSlice
import kotlin.time.Duration.Companion.seconds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class QueueCodecTest {

    private fun track(id: String, offline: Boolean = false): Track = Track(
        id = id,
        coverArt = "$id|cover",
        title = "$id title",
        artist = "$id artist",
        artistId = "$id artist id",
        albumId = "$id album",
        userRating = 4,
        duration = 213.seconds,
        offline = offline,
    )

    @Test
    fun `round trips every slice kind`() {
        val queue = PersistedQueue(
            trackList = TrackList.Library(SortType.RECENTLY_ADDED, SortOrder.ASCENDING, "a|b"),
            current = track("current", offline = true),
            history = listOf(QueueSlice.QueueTrack(track("old"))),
            activeQueue = listOf(QueueSlice.QueueTrack(track("queued"))),
            passiveQueue = listOf(
                QueueSlice.TrackListSlice(3, 9),
                QueueSlice.QueueTrack(track("manual")),
                QueueSlice.TrackListSlice(11, 12),
            ),
        )

        assertEquals(queue, QueueCodec.decode(QueueCodec.encode(queue)))
    }

    @Test
    fun `round trips an empty queue`() {
        val queue = PersistedQueue(
            trackList = TrackList.Album("album"),
            current = null,
            history = emptyList(),
            activeQueue = emptyList(),
            passiveQueue = emptyList(),
        )

        assertEquals(queue, QueueCodec.decode(QueueCodec.encode(queue)))
    }

    @Test
    fun `merges adjacent ranges from old payloads`() {
        val queue = PersistedQueue(
            trackList = TrackList.Playlist("playlist"),
            current = null,
            history = emptyList(),
            activeQueue = listOf(QueueSlice.TrackListSlice(0, 2), QueueSlice.TrackListSlice(2, 5)),
            passiveQueue = emptyList(),
        )

        val decoded = QueueCodec.decode(QueueCodec.encode(queue))

        assertEquals(listOf(QueueSlice.TrackListSlice(0, 5)), decoded?.activeQueue)
    }

    @Test
    fun `rejects unknown payloads`() {
        assertNull(QueueCodec.decode(""))
        assertNull(QueueCodec.decode("old-format"))
        assertNull(QueueCodec.decode("PQ0\nL|ALB|abc"))
    }
}
