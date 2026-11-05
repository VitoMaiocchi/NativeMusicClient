/*
Type III File
This file is completly AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
Tests that the session timeline is a small window around the current track, that building it reads only the window and that unchanged rows keep their media item.
*/

package ch.vitomaiocchi.navidromeclient.player.session

import androidx.media3.common.MediaMetadata
import ch.vitomaiocchi.navidromeclient.interfaces.types.Track
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.Entry
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.LazyList
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.Queue
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.TrackList
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class QueueWindowTest {

    private val window = QueueWindow({ track, _ -> metadata(track) })

    @Test
    fun `a huge queue becomes a window of at most forty one rows`() {
        val rows = CountingList(50_000)
        val queue = Queue(TrackList.Empty, track(0), rows.slice(0, 25_000), rows.slice(25_000, 25_000))

        val playlist = window.build(queue, track(0), 0)

        assertTrue(playlist.size <= 41)
        assertEquals(track(0).id, playlist[0].mediaItem.mediaId)
        assertTrue(rows.count <= 41)
    }

    @Test
    fun `unchanged rows keep the same media item when the queue changes`() {
        val rows = CountingList(100)
        val first = window.build(Queue(TrackList.Empty, track(0), rows.slice(0, 50), rows.slice(50, 50)), track(0), 0)
        val second = window.build(Queue(TrackList.Empty, track(0), rows.slice(0, 50), rows.slice(50, 50)), track(0), 0)

        assertEquals(first.size, second.size)
        for (index in first.indices) assertSame(first[index], second[index])
    }

    @Test
    fun `the current row is rebuilt when its duration arrives`() {
        val rows = CountingList(10)
        val queue = Queue(TrackList.Empty, track(0), rows.slice(0, 5), rows.slice(5, 5))

        val first = window.build(queue, track(0), 0)
        val second = window.build(queue, track(0), 4.minutes.inWholeMilliseconds)

        assertSame(first[1], second[1])
        assertTrue(first[0] !== second[0])
        assertEquals(4.minutes.inWholeMilliseconds * 1_000, second[0].durationUs)
    }

    @Test
    fun `unloaded rows are placeholders until their track arrives`() {
        val queue = Queue(TrackList.Empty, null, PendingList(3), PendingList(0))

        val playlist = window.build(queue, null, 0)

        assertEquals(3, playlist.size)
        assertTrue(playlist.all { it.isPlaceholder })
    }

    private fun metadata(track: Track): MediaMetadata = MediaMetadata.Builder()
        .setTitle(track.title)
        .setArtist(track.artist)
        .build()

    private fun track(index: Int): Track = Track(
        id = "track$index",
        coverArt = "",
        title = "Track $index",
        artist = "Artist",
        artistId = "artist",
        albumId = "album",
        userRating = 0,
        duration = 3.minutes,
        offline = false,
    )

    private class CountingList(
        private val total: Int,
        private val reads: IntArray = intArrayOf(0),
        private val offset: Int = 0,
    ) : LazyList<Track> {

        val count: Int get() = reads[0]

        override val size: Int get() = total

        override fun get(index: Int): Entry<Track> {
            reads[0]++
            val track = Track(
                id = "track${offset + index}",
                coverArt = "",
                title = "Track ${offset + index}",
                artist = "Artist",
                artistId = "artist",
                albumId = "album",
                userRating = 0,
                duration = 3.minutes,
                offline = false,
            )
            return object : Entry<Track> {
                override fun peek(): Track = track
                override fun observe(): Flow<Track?> = flowOf(track)
            }
        }

        override fun slice(from: Int, count: Int): LazyList<Track> = CountingList(
            count.coerceAtMost(total - from).coerceAtLeast(0),
            reads,
            offset + from,
        )
    }

    private class PendingList(override val size: Int) : LazyList<Track> {
        override fun get(index: Int): Entry<Track> = object : Entry<Track> {
            override fun peek(): Track? = null
            override fun observe(): Flow<Track?> = flowOf(null)
        }

        override fun slice(from: Int, count: Int): LazyList<Track> = PendingList(
            count.coerceAtMost(size - from).coerceAtLeast(0),
        )
    }
}
