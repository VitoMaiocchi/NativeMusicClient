/*
Type III File
This file is completly AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
Tests that the stored playback snapshot round trips every track list kind and rejects malformed payloads.
*/

package ch.vitomaiocchi.navidromeclient.player.store

import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortOrder
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortType
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.TrackList
import ch.vitomaiocchi.navidromeclient.player.interfaces.types.StoredPlayback
import kotlin.time.Duration.Companion.milliseconds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlaybackCodecTest {

    private fun playback(
        trackList: TrackList,
        queue: String = "Q1\nA|0",
        position: Long = 1_234,
        playWhenReady: Boolean = true,
    ) = StoredPlayback(queue, trackList, position.milliseconds, playWhenReady)

    @Test
    fun `every track list kind survives the codec`() {
        val lists = listOf(
            TrackList.Empty,
            TrackList.Album("album|with\nchars"),
            TrackList.Playlist("playlist %"),
            TrackList.Library(SortType.TOP_RATED, SortOrder.ASCENDING, "a|b\nc"),
        )
        for (list in lists) {
            val stored = playback(list)
            assertEquals(stored, PlaybackCodec.decode(PlaybackCodec.encode(stored)))
        }
    }

    @Test
    fun `the play intent survives the codec`() {
        val stored = playback(TrackList.Empty, playWhenReady = false)
        assertEquals(stored, PlaybackCodec.decode(PlaybackCodec.encode(stored)))
    }

    @Test
    fun `payloads written with the single line queue field still decode`() {
        val queue = "Q1\nA|0"
        val encoded = java.util.Base64.getUrlEncoder().withoutPadding()
            .encodeToString(queue.toByteArray(Charsets.UTF_8))
        val stored = PlaybackCodec.decode("P1\nQ|$encoded\nL|E\nT|5\nW|0")
        assertEquals(StoredPlayback(queue, TrackList.Empty, 5.milliseconds, false), stored)
    }

    @Test
    fun `malformed payloads are rejected`() {
        assertNull(PlaybackCodec.decode(""))
        assertNull(PlaybackCodec.decode("garbage"))
        assertNull(PlaybackCodec.decode("P1\nQ|==="))
        assertNull(PlaybackCodec.decode("P1\nT|-1\nQ|AAAA"))
    }
}
