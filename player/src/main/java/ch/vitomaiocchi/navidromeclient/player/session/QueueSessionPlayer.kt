/*
Type III File
This file is completly AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
The Player the MediaSession sees. It exposes the queue as a read-only timeline and routes every transport command into the playback.
*/

package ch.vitomaiocchi.navidromeclient.player.session

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.media3.common.C
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player as Media3Player
import androidx.media3.common.SimpleBasePlayer
import androidx.media3.common.util.UnstableApi
import ch.vitomaiocchi.navidromeclient.interfaces.Player
import ch.vitomaiocchi.navidromeclient.interfaces.types.Track
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.Queue
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.PlayerState
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal class QueueSessionPlayer(
    looper: Looper,
    private val playback: Player,
    private val metadataFor: (Track, Boolean) -> MediaMetadata,
) : SimpleBasePlayer(looper) {

    private var playbackState: PlayerState = PlayerState.STOPPED
    private var current: Track? = null
    private var queue: Queue? = null
    private var durationMs: Long = 0

    @Volatile
    private var positionMs: Long = 0

    @Volatile
    private var positionAnchorMs: Long = SystemClock.elapsedRealtime()

    @Volatile
    private var advancing: Boolean = false

    private val livePosition = SimpleBasePlayer.PositionSupplier {
        val base = positionMs
        if (!advancing) base else clampPosition(base + (SystemClock.elapsedRealtime() - positionAnchorMs))
    }

    private fun positionSupplier(): SimpleBasePlayer.PositionSupplier =
        if (advancing) livePosition else SimpleBasePlayer.PositionSupplier.getConstant(positionMs)

    private var playlistQueue: Queue? = null
    private var playlistCurrentId: String? = null
    private var playlistDurationMs: Long = -1
    private var playlist: ImmutableList<MediaItemData> = ImmutableList.of()

    private val transport = SessionTransport(playback)

    private val window = QueueWindow(metadataFor)

    private var currentIndexInPlaylist: Int = C.INDEX_UNSET

    private var state: State = buildState()

    private val refreshHandler = Handler(applicationLooper)

    private val refreshTask = Runnable {
        state = buildState(rebuildPlaylist = true)
        invalidateState()
    }

    fun update(
        playbackState: PlayerState,
        current: Track?,
        duration: Duration,
        queue: Queue,
    ) {
        val nextDurationMs = duration.inWholeMilliseconds.coerceAtLeast(0)
        if (this.playbackState == playbackState &&
            this.current?.id == current?.id &&
            this.durationMs == nextDurationMs &&
            this.queue === queue
        ) {
            return
        }
        this.playbackState = playbackState
        val wasAdvancing = advancing
        this.advancing = playbackState == PlayerState.PLAYING
        if (advancing && !wasAdvancing) positionAnchorMs = SystemClock.elapsedRealtime()
        this.current = current
        this.durationMs = nextDurationMs
        this.queue = queue
        state = buildState()
        invalidateState()
    }

    fun updatePosition(position: Duration) {
        val next = clampPosition(position.inWholeMilliseconds)
        if (next == positionMs) return
        val jumped = kotlin.math.abs(next - livePosition.get()) > SEEK_TOLERANCE_MS
        positionMs = next
        positionAnchorMs = SystemClock.elapsedRealtime()
        if (jumped || !advancing) {
            state = buildState()
            invalidateState()
        }
    }

    private fun clampPosition(value: Long): Long {
        val lower = value.coerceAtLeast(0)
        return if (durationMs > 0) lower.coerceAtMost(durationMs) else lower
    }

    fun refreshTimeline() {
        refreshHandler.removeCallbacks(refreshTask)
        refreshHandler.post(refreshTask)
    }

    override fun getState(): State = state

    override fun handleSetPlayWhenReady(playWhenReady: Boolean): ListenableFuture<*> {
        transport.setPlayWhenReady(playWhenReady)
        return Futures.immediateVoidFuture()
    }

    override fun handlePrepare(): ListenableFuture<*> {
        transport.prepare(playbackState)
        return Futures.immediateVoidFuture()
    }

    override fun handleStop(): ListenableFuture<*> {
        transport.stop()
        return Futures.immediateVoidFuture()
    }

    override fun handleRelease(): ListenableFuture<*> = Futures.immediateVoidFuture()

    override fun handleSeek(mediaItemIndex: Int, positionMs: Long, seekCommand: Int): ListenableFuture<*> {
        transport.seek(mediaItemIndex, positionMs, seekCommand, currentIndex())
        return Futures.immediateVoidFuture()
    }

    private fun currentIndex(): Int = currentIndexInPlaylist

    private fun buildState(rebuildPlaylist: Boolean = false): State {
        val queue = queue ?: return State.Builder()
            .setAvailableCommands(COMMANDS)
            .setPlaylist(ImmutableList.of())
            .setPlaybackState(Media3Player.STATE_IDLE)
            .setPlayWhenReady(false, Media3Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
            .setContentPositionMs(0)
            .build()

        if (rebuildPlaylist ||
            queue !== playlistQueue ||
            current?.id != playlistCurrentId ||
            durationMs != playlistDurationMs
        ) {
            playlist = buildPlaylist(queue)
            playlistQueue = queue
            playlistCurrentId = current?.id
            playlistDurationMs = durationMs
        }

        val media3State = when {
            playlist.isEmpty() -> Media3Player.STATE_IDLE
            playbackState == PlayerState.STOPPED -> Media3Player.STATE_READY
            playbackState == PlayerState.BUFFERING -> Media3Player.STATE_BUFFERING
            else -> Media3Player.STATE_READY
        }
        val playing = playbackState == PlayerState.PLAYING || playbackState == PlayerState.BUFFERING
        val builder = State.Builder()
            .setAvailableCommands(COMMANDS)
            .setPlaylist(playlist)
            .setPlaybackState(media3State)
            .setPlayWhenReady(playing, Media3Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
            .setIsLoading(media3State == Media3Player.STATE_BUFFERING)
            .setCurrentMediaItemIndex(if (playlist.isEmpty()) C.INDEX_UNSET else currentIndex())
            .setContentPositionMs(positionSupplier())

        if (current != null) {
            builder.setContentBufferedPositionMs(positionSupplier())
        }
        return builder.build()
    }

    private fun buildPlaylist(queue: Queue): ImmutableList<MediaItemData> {
        val playlist = window.build(queue, current, durationMs)
        currentIndexInPlaylist = if (playlist.isEmpty()) C.INDEX_UNSET else 0
        return playlist
    }

    private companion object {
        const val SEEK_TOLERANCE_MS = 1_000L
        val COMMANDS: Media3Player.Commands = Media3Player.Commands.Builder()
            .addAll(
                Media3Player.COMMAND_PLAY_PAUSE,
                Media3Player.COMMAND_PREPARE,
                Media3Player.COMMAND_STOP,
                Media3Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM,
                Media3Player.COMMAND_SEEK_TO_DEFAULT_POSITION,
                Media3Player.COMMAND_SEEK_BACK,
                Media3Player.COMMAND_SEEK_FORWARD,
                Media3Player.COMMAND_SEEK_TO_NEXT,
                Media3Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
                Media3Player.COMMAND_SEEK_TO_PREVIOUS,
                Media3Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM,
                Media3Player.COMMAND_GET_CURRENT_MEDIA_ITEM,
                Media3Player.COMMAND_GET_TIMELINE,
                Media3Player.COMMAND_GET_METADATA,
                Media3Player.COMMAND_GET_AUDIO_ATTRIBUTES,
            )
            .build()
    }
}
