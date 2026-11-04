/*
Type III File
This file is completly AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
Tests that the session transport commands drive the playback queue instead of the engine playlist.
*/

package ch.vitomaiocchi.navidromeclient.player.session

import androidx.media3.common.Player
import ch.vitomaiocchi.navidromeclient.interfaces.Player as AudioPlayer
import ch.vitomaiocchi.navidromeclient.interfaces.types.Track
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.Entry
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.LazyList
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.Queue
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.PlayerState
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.TrackList
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionTransportTest {

    private val player = FakePlayer()

    private val transport = SessionTransport(player)

    @Test
    fun `play and pause from the session reach the player`() {
        transport.setPlayWhenReady(true)
        assertEquals(listOf("play"), player.calls)

        transport.setPlayWhenReady(false)
        assertEquals(listOf("play", "pause"), player.calls)
    }

    @Test
    fun `prepare resumes a paused player but not a playing or buffering one`() {
        transport.prepare(PlayerState.PAUSED)
        transport.prepare(PlayerState.PLAYING)
        transport.prepare(PlayerState.BUFFERING)
        transport.prepare(PlayerState.STOPPED)

        assertEquals(listOf("play", "play"), player.calls)
    }

    @Test
    fun `skipping and going back walk the queue`() {
        transport.seek(0, 0, Player.COMMAND_SEEK_TO_NEXT, 0)
        transport.seek(0, 0, Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM, 0)
        transport.seek(0, 0, Player.COMMAND_SEEK_TO_PREVIOUS, 0)
        transport.seek(0, 0, Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM, 0)

        assertEquals(listOf("next", "next", "previous", "previous"), player.calls)
    }

    @Test
    fun `seeking inside the current track clamps and converts the position`() {
        transport.seek(0, 4_200, Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM, 0)
        transport.seek(0, -10, Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM, 0)

        assertEquals(listOf(4_200.milliseconds, Duration.ZERO), player.seeks)
    }

    @Test
    fun `seeking to another timeline item is ignored`() {
        transport.seek(3, 1_000, Player.COMMAND_SEEK_TO_MEDIA_ITEM, 0)

        assertTrue(player.calls.isEmpty())
        assertTrue(player.seeks.isEmpty())
    }
}

private class FakePlayer : AudioPlayer {

    val calls = mutableListOf<String>()

    val seeks = mutableListOf<Duration>()

    override val state: Flow<PlayerState> = MutableStateFlow(PlayerState.STOPPED)
    override val currentTrack: Flow<Track?> = MutableStateFlow(null)
    override val position: Flow<Duration> = MutableStateFlow(Duration.ZERO)
    override val duration: Flow<Duration> = MutableStateFlow(Duration.ZERO)
    override val queue: Flow<Queue> = MutableStateFlow(
        Queue(TrackList.Empty, null, EmptyList(), EmptyList())
    )

    override fun seekTo(position: Duration) {
        calls += "seekTo"
        seeks += position
    }

    override fun play(trackList: TrackList, index: Int) {
        calls += "playList"
    }

    override fun play() {
        calls += "play"
    }

    override fun pause() {
        calls += "pause"
    }

    override fun next() {
        calls += "next"
    }

    override fun previous() {
        calls += "previous"
    }

    override fun queueAdd(track: Track) = Unit

    override fun queueMove(from: Int, to: Int) = Unit

    override fun queueRemove(index: Int) = Unit
}

private class EmptyList<T> : LazyList<T> {
    override val size: Int = 0

    override fun get(index: Int): Entry<T> = throw IndexOutOfBoundsException()

    override fun slice(from: Int, count: Int): LazyList<T> = this
}
