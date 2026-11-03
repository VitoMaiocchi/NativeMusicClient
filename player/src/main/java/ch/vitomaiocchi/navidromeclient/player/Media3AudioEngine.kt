/*
Type III File
This file is completly AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
The real audio engine over one ExoPlayer. It plays a single item at a time, builds the MediaSession and serves the streaming cache.
*/

package ch.vitomaiocchi.navidromeclient.player

import android.app.PendingIntent
import android.content.Context
import android.net.Uri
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
import java.io.File
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow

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
            true,
        )
        .setHandleAudioBecomingNoisy(true)
        .setWakeMode(C.WAKE_MODE_NETWORK)
        .setLoadControl(
            DefaultLoadControl.Builder()
                .setBufferDurationsMs(
                    20_000,
                    60_000,
                    2_500,
                    5_000,
                )
                .build()
        )
        .build()

    private val session: MediaSession = MediaSession.Builder(
        context,
        SessionRoutingPlayer(player, controls),
    )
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

    @Volatile
    private var interrupted = false

    override val positionMs: Long
        get() = player.currentPosition.coerceAtLeast(0)

    override val durationMs: Long
        get() = player.duration.takeIf { it != C.TIME_UNSET } ?: 0L

    init {
        SessionRegistry.publish(session)
        Thread({ StreamingCache.get(appContext) }, "media-cache-warmup").apply {
            isDaemon = true
            start()
        }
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
                if (!isPlaying) return
                startSessionService()
                if (interrupted) {
                    interrupted = false
                    _events.tryEmit(AudioEngineEvent.Resumed)
                }
            }

            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                if (playWhenReady) return
                if (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS ||
                    reason == Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY
                ) {
                    interrupted = true
                    _events.tryEmit(AudioEngineEvent.Interrupted)
                }
            }
        })
    }

    override fun load(request: AudioRequest) {
        SessionRegistry.publish(session)
        startSessionService()
        val item = MediaItem.Builder()
            .setMediaId(request.mediaId)
            .setCustomCacheKey(request.mediaId)
            .setUri(uriFor(request))
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(request.title)
                    .setArtist(request.artist)
                    .setAlbumArtist(request.artist)
                    .setDurationMs(request.durationMs)
                    .setIsPlayable(true)
                    .setIsBrowsable(false)
                    .build()
            )
            .build()
        player.setMediaSource(
            mediaSourceFactory(request.headers, useCache = !request.isFile).createMediaSource(item)
        )
        player.prepare()
    }

    override fun updateArtwork(mediaId: String, artwork: ByteArray?) {
        if (artwork == null) return
        for (index in 0 until player.mediaItemCount) {
            val item = player.getMediaItemAt(index)
            if (item.mediaId != mediaId) continue
            val metadata = item.mediaMetadata.buildUpon()
                .setArtworkData(artwork, MediaMetadata.PICTURE_TYPE_FRONT_COVER)
                .build()
            player.replaceMediaItem(index, item.buildUpon().setMediaMetadata(metadata).build())
            return
        }
    }

    private fun uriFor(request: AudioRequest): Uri =
        if (request.isFile && !request.uri.contains("://")) {
            Uri.fromFile(File(request.uri))
        } else {
            Uri.parse(request.uri)
        }

    private fun mediaSourceFactory(headers: Map<String, String>, useCache: Boolean): MediaSource.Factory {
        val upstream = DefaultDataSource.Factory(
            appContext,
            DefaultHttpDataSource.Factory()
                .setUserAgent(USER_AGENT)
                .setConnectTimeoutMs(CONNECT_TIMEOUT_MS)
                .setReadTimeoutMs(READ_TIMEOUT_MS)
                .setAllowCrossProtocolRedirects(true)
                .setDefaultRequestProperties(headers),
        )
        val cache = if (useCache) StreamingCache.get(appContext) else null
        val dataSource = if (cache != null) {
            CacheDataSource.Factory()
                .setCache(cache)
                .setUpstreamDataSourceFactory(upstream)
                .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
        } else {
            upstream
        }
        return DefaultMediaSourceFactory(dataSource)
            .setLoadErrorHandlingPolicy(DefaultLoadErrorHandlingPolicy(LOAD_RETRIES))
    }

    override fun play() {
        SessionRegistry.publish(session)
        startSessionService()
        player.play()
    }

    override fun pause() {
        player.pause()
    }

    override fun seekTo(positionMs: Long) {
        player.seekTo(positionMs)
    }

    override fun stop() {
        player.stop()
    }

    override fun release() {
        SessionRegistry.clear(session)
        session.release()
        player.release()
    }

    private fun startSessionService() {
        PlayerSessionService.start(appContext)
    }

    private companion object {
        const val SESSION_ID = "navidrome-client"
        const val TAG = "Media3AudioEngine"

        const val CONNECT_TIMEOUT_MS = 15_000

        const val READ_TIMEOUT_MS = 15_000

        const val LOAD_RETRIES = 3

        const val USER_AGENT = "NavidromeClient"

        val INSTANCE_IDS = java.util.concurrent.atomic.AtomicLong()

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
