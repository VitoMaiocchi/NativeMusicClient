package ch.vitomaiocchi.navidromeclient.player

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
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
 * [PlayerSessionService] to serve, and playback starts that service so the
 * platform has somewhere to post the notification. Artwork is not built yet - see
 * player/README.md.
 *
 * The player is configured for a lossy mobile connection: a network wake lock so
 * playback survives the screen turning off, an audio-focus-aware attribute set,
 * a data source with connect/read timeouts and a retry policy, a larger buffer,
 * per-item request headers, and an on-disk [StreamingCache] so a replay or a
 * short drop never goes back to the network.
 */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal class Media3AudioEngine(
    context: Context,
    controls: MediaControls,
) : AudioEngine {

    private val appContext: Context = context.applicationContext

    private val player: ExoPlayer = ExoPlayer.Builder(context)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                .build(),
            // Take audio focus, so a call or another player pauses or ducks this.
            /* handleAudioFocus= */ true,
        )
        // Pause when the headphones are unplugged rather than blasting the speaker.
        .setHandleAudioBecomingNoisy(true)
        // Hold the cpu and the radio while audio is playing, so a stream is not cut
        // when the screen turns off. Needs the WAKE_LOCK permission (the manifest).
        .setWakeMode(C.WAKE_MODE_NETWORK)
        .setLoadControl(
            DefaultLoadControl.Builder()
                // Buffer a healthy amount so a short drop is absorbed, not heard.
                .setBufferDurationsMs(
                    /* minBufferMs= */ 20_000,
                    /* maxBufferMs= */ 60_000,
                    /* bufferForPlaybackMs= */ 2_500,
                    /* bufferForPlaybackAfterRebufferMs= */ 5_000,
                )
                .build()
        )
        .build()

    private val session: MediaSession = MediaSession.Builder(
        context,
        SessionRoutingPlayer(player, controls),
    )
        // Media3 requires the id to be unique across every session in the process.
        // Production builds exactly one engine, but tests build one per composition
        // root, so the id carries a per-instance suffix. Nothing looks the session up
        // by id - the service takes it from [SessionRegistry].
        .setId("$SESSION_ID-${INSTANCE_IDS.incrementAndGet()}")
        .apply {
            launchIntent(appContext)?.let { setSessionActivity(it) }
        }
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

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                // Nothing binds to PlayerSessionService (the app drives the
                // player in-process), so the platform has no service to post the
                // notification from. Start it once audio is really playing - not
                // on play() - so Media3 can always put it in the foreground, and a
                // stream that errors before it plays never leaves a service that
                // must go foreground within the platform's deadline.
                if (isPlaying) startSessionService()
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
        // Built per load so the request's own headers ride along; the cache and the
        // http timeouts are the same for every load.
        player.setMediaSource(mediaSourceFactory(request.headers).createMediaSource(item))
        player.prepare()
    }

    /**
     * The source chain for one load: on-disk cache in front of http. The cache is
     * consulted first, so a replayed or already-buffered track never touches the
     * network; a miss fetches through [DefaultHttpDataSource] with the load's
     * headers and fails fast enough (the timeouts) for the retry policy to act.
     */
    private fun mediaSourceFactory(headers: Map<String, String>): MediaSource.Factory {
        val upstream = DefaultDataSource.Factory(
            appContext,
            DefaultHttpDataSource.Factory()
                .setConnectTimeoutMs(CONNECT_TIMEOUT_MS)
                .setReadTimeoutMs(READ_TIMEOUT_MS)
                .setAllowCrossProtocolRedirects(true)
                .setDefaultRequestProperties(headers),
        )
        val cached = CacheDataSource.Factory()
            .setCache(StreamingCache.get(appContext))
            .setUpstreamDataSourceFactory(upstream)
            // A cached stream the cache cannot serve falls back to the network.
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
        return DefaultMediaSourceFactory(cached)
            // More retries than the default, so a transient drop is retried at the
            // source before the player ever hears about it.
            .setLoadErrorHandlingPolicy(DefaultLoadErrorHandlingPolicy(LOAD_RETRIES))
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

    private fun startSessionService() {
        try {
            appContext.startForegroundService(Intent(appContext, PlayerSessionService::class.java))
        } catch (e: IllegalStateException) {
            // Playback was started where a foreground service may not be (a
            // background restriction); the audio still plays, just without the
            // notification until the next foreground start.
            Log.w(TAG, "Could not start the media session service", e)
        }
    }

    private companion object {
        const val SESSION_ID = "navidrome-client"
        const val TAG = "Media3AudioEngine"

        /** Give up on a connect after this long, then let the retry policy act. */
        const val CONNECT_TIMEOUT_MS = 15_000

        /** A silent socket this long is treated as a drop rather than hanging. */
        const val READ_TIMEOUT_MS = 15_000

        /** Transient load failures the source retries before the player sees them. */
        const val LOAD_RETRIES = 6

        /** Distinguishes the sessions of several engines in one process (tests). */
        val INSTANCE_IDS = java.util.concurrent.atomic.AtomicLong()

        /** Tapping the notification's body opens the app. */
        fun launchIntent(context: Context): PendingIntent? =
            context.packageManager.getLaunchIntentForPackage(context.packageName)?.let {
                PendingIntent.getActivity(
                    context,
                    0,
                    it,
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                )
            }
    }
}
