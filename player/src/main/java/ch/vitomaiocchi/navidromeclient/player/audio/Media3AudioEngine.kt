/*
Type III File
This file is completly AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
The real audio engine over one ExoPlayer. It plays a single item at a time and serves streamed audio through the on-disk cache.
*/

package ch.vitomaiocchi.navidromeclient.player.audio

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
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import java.io.File
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
class Media3AudioEngine(context: Context) : AudioEngine {

    private val appContext: Context = context.applicationContext

    private val factories = object : LinkedHashMap<SourceKey, MediaSource.Factory>(FACTORY_CACHE_SIZE, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<SourceKey, MediaSource.Factory>) =
            size > FACTORY_CACHE_SIZE
    }

    private val lock = Any()

    private val engineListeners = ArrayList<Player.Listener>(1)

    @Volatile
    private var player: ExoPlayer? = null

    private fun engine(): ExoPlayer = player ?: synchronized(lock) {
        player ?: createPlayer().also { player = it }
    }

    private fun createPlayer(): ExoPlayer = ExoPlayer.Builder(appContext)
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
        .also { created -> engineListeners.forEach(created::addListener) }

    private val _events = MutableSharedFlow<EngineEvent>(
        extraBufferCapacity = 32,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )

    override val events: Flow<EngineEvent> = _events

    @Volatile
    private var interrupted = false

    override val positionMs: Long
        get() = player?.currentPosition?.coerceAtLeast(0) ?: 0L

    override val durationMs: Long
        get() = player?.duration?.takeIf { it != C.TIME_UNSET } ?: 0L

    init {
        Thread({ StreamingCache.get(appContext) }, "media-cache-warmup").apply {
            isDaemon = true
            start()
        }
        addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                when (playbackState) {
                    Player.STATE_BUFFERING -> _events.tryEmit(EngineEvent.Buffering)
                    Player.STATE_READY -> _events.tryEmit(EngineEvent.Ready)
                    Player.STATE_ENDED -> _events.tryEmit(EngineEvent.Ended)
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                _events.tryEmit(EngineEvent.Failed(error))
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (!isPlaying) return
                if (interrupted) {
                    interrupted = false
                    _events.tryEmit(EngineEvent.Resumed)
                }
            }

            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                if (playWhenReady) return
                if (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS ||
                    reason == Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY
                ) {
                    interrupted = true
                    _events.tryEmit(EngineEvent.Interrupted)
                }
            }
        })
    }

    private fun addListener(listener: Player.Listener) = synchronized(lock) {
        engineListeners.add(listener)
        player?.addListener(listener)
    }

    override fun load(request: AudioRequest) {
        interrupted = false
        val player = engine()
        player.pause()
        val item = MediaItem.Builder()
            .setMediaId(request.mediaId)
            .setCustomCacheKey(request.mediaId)
            .setUri(uriFor(request))
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(request.title)
                    .setArtist(request.artist)
                    .setDurationMs(request.durationMs)
                    .setIsPlayable(true)
                    .setIsBrowsable(false)
                    .build()
            )
            .build()
        player.setMediaSource(
            mediaSourceFactory(request.headers, cached = !request.local).createMediaSource(item)
        )
        player.prepare()
    }

    private fun uriFor(request: AudioRequest): Uri =
        if (request.local && !request.uri.contains("://")) {
            Uri.fromFile(File(request.uri))
        } else {
            Uri.parse(request.uri)
        }

    private fun mediaSourceFactory(headers: Map<String, String>, cached: Boolean): MediaSource.Factory {
        val cache = if (cached) StreamingCache.get(appContext) else null
        val key = SourceKey(headers, cache != null)
        synchronized(factories) {
            factories[key]?.let { return it }
            return buildSourceFactory(headers, cache).also { factories[key] = it }
        }
    }

    private fun buildSourceFactory(headers: Map<String, String>, cache: Cache?): MediaSource.Factory {
        val upstream = DefaultDataSource.Factory(
            appContext,
            DefaultHttpDataSource.Factory()
                .setUserAgent(USER_AGENT)
                .setConnectTimeoutMs(CONNECT_TIMEOUT_MS)
                .setReadTimeoutMs(READ_TIMEOUT_MS)
                .setAllowCrossProtocolRedirects(true)
                .setDefaultRequestProperties(headers),
        )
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
        engine().play()
    }

    override fun pause() {
        player?.pause()
    }

    override fun seekTo(positionMs: Long) {
        engine().seekTo(positionMs)
    }

    override fun release() {
        synchronized(lock) {
            player?.release()
            player = null
        }
    }

    private data class SourceKey(val headers: Map<String, String>, val cached: Boolean)

    private companion object {
        const val FACTORY_CACHE_SIZE = 4

        const val CONNECT_TIMEOUT_MS = 15_000

        const val READ_TIMEOUT_MS = 15_000

        const val LOAD_RETRIES = 3

        const val USER_AGENT = "NavidromeClient"
    }
}
