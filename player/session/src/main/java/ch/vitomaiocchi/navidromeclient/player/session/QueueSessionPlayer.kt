/*
Type III File
This file is completly AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
The Player the MediaSession sees. It exposes the queue as a read-only timeline and routes every transport command into the playback.
*/

package ch.vitomaiocchi.navidromeclient.player.session

import android.os.Looper
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player as Media3Player
import androidx.media3.common.SimpleBasePlayer
import androidx.media3.common.util.UnstableApi
import ch.vitomaiocchi.navidromeclient.interfaces.Player
import ch.vitomaiocchi.navidromeclient.interfaces.types.Track
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.LazyList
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
    private var positionMs: Long = 0

    private var playlistQueue: Queue? = null
    private var playlistCurrentId: String? = null
    private var playlistDurationMs: Long = -1
    private var playlist: ImmutableList<MediaItemData> = ImmutableList.of()

    private val transport = SessionTransport(playback)

    private var state: State = buildState()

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
        this.current = current
        this.durationMs = nextDurationMs
        this.queue = queue
        state = buildState()
        invalidateState()
    }

    fun updatePosition(position: Duration) {
        val next = clampPosition(position.inWholeMilliseconds)
        if (next == positionMs) return
        positionMs = next
        state = buildState()
        invalidateState()
    }

    private fun clampPosition(value: Long): Long {
        val lower = value.coerceAtLeast(0)
        return if (durationMs > 0) lower.coerceAtMost(durationMs) else lower
    }

    fun refreshTimeline() {
        state = buildState(rebuildPlaylist = true)
        invalidateState()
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

    private fun currentIndex(): Int = if (current == null) C.INDEX_UNSET else 0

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
            .setContentPositionMs(SimpleBasePlayer.PositionSupplier.getConstant(clampPosition(positionMs)))

        if (current != null) {
            builder.setContentBufferedPositionMs(
                SimpleBasePlayer.PositionSupplier.getConstant(clampPosition(positionMs)),
            )
        }
        return builder.build()
    }

    private fun buildPlaylist(queue: Queue): ImmutableList<MediaItemData> {
        val builder = ImmutableList.builder<MediaItemData>()
        var index = 0
        current?.let { builder.add(mediaItemData(it, index++, durationMs, loadArtwork = true)) }
        index = append(builder, queue.activeQueue, index)
        append(builder, queue.passiveQueue, index)
        return builder.build()
    }

    private fun append(
        builder: ImmutableList.Builder<MediaItemData>,
        entries: LazyList<Track>,
        start: Int,
    ): Int {
        var index = start
        val limit = minOf(entries.size, TIMELINE_WINDOW)
        for (i in 0 until limit) {
            val track = entries[i].peek()
            if (track == null) {
                builder.add(
                    MediaItemData.Builder("pending-$index")
                        .setMediaItem(MediaItem.Builder().setMediaId("pending-$index").build())
                        .setIsPlaceholder(true)
                        .setDurationUs(C.TIME_UNSET)
                        .build()
                )
            } else {
                builder.add(mediaItemData(track, index, 0))
            }
            index++
        }
        return index
    }

    private fun mediaItemData(
        track: Track,
        index: Int,
        knownDurationMs: Long,
        loadArtwork: Boolean = false,
    ): MediaItemData {
        val metadata = metadataFor(track, loadArtwork)
        val duration = (knownDurationMs.takeIf { it > 0 } ?: track.duration.inWholeMilliseconds)
            .let { if (it > 0) it * 1_000 else C.TIME_UNSET }
        return MediaItemData.Builder("${track.id}#$index")
            .setMediaItem(MediaItem.Builder().setMediaId(track.id).setMediaMetadata(metadata).build())
            .setMediaMetadata(metadata)
            .setDurationUs(duration)
            .setIsSeekable(duration != C.TIME_UNSET)
            .build()
    }

    private companion object {
        const val TIMELINE_WINDOW = 128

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
