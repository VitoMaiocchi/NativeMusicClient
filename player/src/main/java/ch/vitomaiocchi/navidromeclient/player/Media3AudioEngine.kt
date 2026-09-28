package ch.vitomaiocchi.navidromeclient.player

import android.content.Context
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow

/**
 * The real backend: one ExoPlayer, one item at a time, driven entirely by the
 * [AudioEngine] contract. Nothing about the queue lives here.
 *
 * It also owns the [MediaSession] the system drives, built over a
 * [SessionRoutingPlayer] that turns the transport into [MediaControls] calls, so
 * the notification and lock-screen buttons move the custom queue rather than
 * this one-item playlist. The session is published through [SessionRegistry] for
 * [PlayerSessionService] to serve. Artwork and the offline cache are not built
 * yet - see player/README.md.
 */
internal class Media3AudioEngine(
    context: Context,
    controls: MediaControls,
) : AudioEngine {

    private val player: ExoPlayer = ExoPlayer.Builder(context).build()

    private val session: MediaSession = MediaSession.Builder(
        context,
        SessionRoutingPlayer(player, controls),
    )
        .setId(SESSION_ID)
        .build()

    private val _events = MutableSharedFlow<AudioEngineEvent>(
        extraBufferCapacity = 32,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )

    override val events: Flow<AudioEngineEvent> = _events

    override val positionMs: Long
        get() = player.currentPosition.coerceAtLeast(0)

    override val durationMs: Long
        get() = player.duration.takeIf { it != C.TIME_UNSET } ?: 0L

    init {
        SessionRegistry.publish(session)
        player.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                when (playbackState) {
                    Player.STATE_BUFFERING -> _events.tryEmit(AudioEngineEvent.Buffering)
                    Player.STATE_READY -> _events.tryEmit(AudioEngineEvent.Ready)
                    Player.STATE_ENDED -> _events.tryEmit(AudioEngineEvent.Ended)
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                _events.tryEmit(AudioEngineEvent.Failed(error))
            }
        })
    }

    override fun load(request: AudioRequest) {
        // A service destroyed with the notification is recreated by the next bind;
        // re-publishing here means it finds a live session instead of none.
        SessionRegistry.publish(session)
        val item = MediaItem.Builder()
            .setMediaId(request.mediaId)
            .setUri(request.uri)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(request.title)
                    .setArtist(request.artist)
                    .build()
            )
            .build()
        player.setMediaItem(item)
        player.prepare()
    }

    override fun play() {
        SessionRegistry.publish(session)
        player.play()
    }

    override fun pause() {
        player.pause()
    }

    override fun seekTo(positionMs: Long) {
        player.seekTo(positionMs)
    }

    override fun release() {
        SessionRegistry.clear()
        session.release()
        player.release()
    }

    private companion object {
        const val SESSION_ID = "navidrome-client"
    }
}
