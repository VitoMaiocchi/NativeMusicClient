/*
Type III File
This file is completely AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
Player implementation on ExoPlayer with MediaSession, notification, foreground service and scrobbling on one player thread.
*/

package ch.vitomaiocchi.navidromeclient.player.playback

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Handler
import android.os.HandlerThread
import android.os.Process
import android.os.SystemClock
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player as Media3Player
import androidx.media3.common.util.BitmapLoader
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.CacheBitmapLoader
import androidx.media3.session.MediaController
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionToken
import ch.vitomaiocchi.navidromeclient.interfaces.MediaLibrary
import ch.vitomaiocchi.navidromeclient.interfaces.Player
import ch.vitomaiocchi.navidromeclient.interfaces.types.Track
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.AudioSource
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.CoverArt
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.Entry
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.LazyList
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.Queue
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.QueueItem
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.Connection
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.PlayerState
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.Progress
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.TrackList
import ch.vitomaiocchi.navidromeclient.player.interfaces.PlayerQueue
import ch.vitomaiocchi.navidromeclient.player.interfaces.PlayerStore
import ch.vitomaiocchi.navidromeclient.player.interfaces.types.PersistedPlayback
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executor
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.android.asCoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull

@androidx.annotation.OptIn(UnstableApi::class)
internal object AudioCache {
    private var cache: SimpleCache? = null

    @Synchronized
    fun get(context: Context): SimpleCache {
        cache?.let { return it }
        val created = SimpleCache(
            File(context.cacheDir, "audio"),
            LeastRecentlyUsedCacheEvictor(300L * 1024 * 1024),
            StandaloneDatabaseProvider(context),
        )
        cache = created
        return created
    }
}

internal object PlaybackSessionHolder {
    @Volatile
    var session: MediaSession? = null
}

@androidx.annotation.OptIn(UnstableApi::class)
internal class CoverBitmapLoader(private val library: MediaLibrary) : BitmapLoader {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun supportsMimeType(mimeType: String): Boolean = mimeType.startsWith("image/")

    override fun decodeBitmap(data: ByteArray): ListenableFuture<Bitmap> {
        val future = SettableFuture.create<Bitmap>()
        future.setException(UnsupportedOperationException("decodeBitmap"))
        return future
    }

    override fun loadBitmap(uri: Uri): ListenableFuture<Bitmap> {
        val future = SettableFuture.create<Bitmap>()
        val raw = uri.toString()
        if (!raw.startsWith(COVER_SCHEME)) {
            future.setException(IllegalArgumentException("unsupported uri"))
            return future
        }
        val id = raw.removePrefix(COVER_SCHEME)
        val entry = library.coverArt(id, 512)
        val ready = entry.peek()
        if (ready != null) {
            complete(future, ready)
        } else {
            scope.launch {
                val value = entry.observe().first { it != null }!!
                complete(future, value)
            }
        }
        return future
    }

    private fun complete(future: SettableFuture<Bitmap>, art: CoverArt) {
        when (art) {
            is CoverArt.Ready -> {
                val bitmap = art.bitmap.copy(Bitmap.Config.ARGB_8888, false) ?: art.bitmap
                future.set(bitmap)
            }
            is CoverArt.Missing -> future.setException(IllegalStateException("missing cover"))
            CoverArt.Loading -> future.setException(IllegalStateException("cover still loading"))
        }
    }

    private companion object {
        const val COVER_SCHEME = "navidrome-cover://"
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
class ExoPlayerPlayer(
    context: Context,
    library: MediaLibrary,
    queue: PlayerQueue,
    store: PlayerStore,
) : Player {
    private val appContext: Context = context.applicationContext
    private val mediaLibrary: MediaLibrary = library
    private val playerQueue: PlayerQueue = queue
    private val playerStore: PlayerStore = store

    private val thread = HandlerThread("player", Process.THREAD_PRIORITY_AUDIO).apply { start() }
    private val handler = Handler(thread.looper)
    private val dispatcher = handler.asCoroutineDispatcher()
    private val scope = CoroutineScope(SupervisorJob() + dispatcher)
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _state = MutableStateFlow(PlayerState.STOPPED)
    private val _currentTrack = MutableStateFlow<Track?>(null)
    private val _progress = MutableStateFlow(
        Progress(Duration.ZERO, Duration.ZERO, Duration.ZERO, false),
    )
    private var contextSize: Int? = null
    private val _queue = MutableStateFlow(Queue(TrackList.Empty, null, emptyList(), emptyList(), false))

    override val state: StateFlow<PlayerState> get() = _state.asStateFlow()
    override val currentTrack: StateFlow<Track?> get() = _currentTrack.asStateFlow()
    override val progress: StateFlow<Progress> get() = _progress.asStateFlow()
    override val queue: StateFlow<Queue> get() = _queue.asStateFlow()

    private lateinit var dataSourceFactory: DataSource.Factory
    private lateinit var exo: ExoPlayer
    private lateinit var forwardingPlayer: ForwardingPlayer
    private lateinit var session: MediaSession
    private var controller: MediaController? = null

    private val mediaItems = HashMap<Long, MediaItem>()
    private val knownTracks = ConcurrentHashMap<String, Track>()

    private var windowJob: Job? = null
    private var extensionJob: Job? = null

    private var retryAttempt = 0
    private var pendingRetry: Runnable? = null

    private var playStartElapsed: Long? = null
    private var accumulatedPlayMs = 0L
    private var scrobbledUid: Long? = null

    private val scrobbleRunnable = Runnable { fireScrobble() }

    private val positionSaveRunnable = object : Runnable {
        override fun run() {
            savePlayback()
            if (exo.isPlaying) handler.postDelayed(this, POSITION_SAVE_INTERVAL_MS)
        }
    }

    init {
        handler.post { initialize() }
    }

    private fun initialize() {
        dataSourceFactory = buildDataSourceFactory()
        exo = ExoPlayer.Builder(appContext)
            .setLooper(thread.looper)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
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
                    .setBufferDurationsMs(30_000, 120_000, 1_000, 2_000)
                    .build(),
            )
            .build()
        exo.addListener(playerListener)
        restore()
        buildSession()
        connectController()
        collectLibrary()
    }

    private fun restore() {
        val persisted = runBlocking { playerStore.load() }
        persisted.queue?.let { playerQueue.restore(it) }
        sync()
        val restored = playerQueue.queue
        if (restored.passiveHasMore) {
            scope.launch {
                contextSize = mediaLibrary.getList(restored.context).first().size
                publishQueue()
            }
        }
        val playback = persisted.playback
        val savedUid = playback?.currentUid
        if (savedUid != null && savedUid == playerQueue.queue.current?.uid) {
            exo.seekTo(playback.position.inWholeMilliseconds.coerceAtLeast(0))
        }
        publishProgress()
        publishState()
    }

    private fun collectLibrary() {
        scope.launch {
            mediaLibrary.connection.collect { sync() }
        }
        scope.launch {
            mediaLibrary.offlineTracks.collect { sync() }
        }
    }

    private fun buildSession() {
        forwardingPlayer = object : ForwardingPlayer(exo) {
            override fun seekToNext() {
                this@ExoPlayerPlayer.next()
            }

            override fun seekToNextMediaItem() {
                this@ExoPlayerPlayer.next()
            }

            override fun seekToPrevious() {
                this@ExoPlayerPlayer.previous()
            }

            override fun seekToPreviousMediaItem() {
                this@ExoPlayerPlayer.previous()
            }

            override fun getAvailableCommands(): Media3Player.Commands = Media3Player.Commands.Builder()
                .addAll(super.getAvailableCommands())
                .addAll(
                    Media3Player.COMMAND_SEEK_TO_NEXT,
                    Media3Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
                    Media3Player.COMMAND_SEEK_TO_PREVIOUS,
                    Media3Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM,
                )
                .build()
        }
        val builder = MediaSession.Builder(appContext, forwardingPlayer)
            .setBitmapLoader(CacheBitmapLoader(CoverBitmapLoader(mediaLibrary)))
        val launchIntent = appContext.packageManager.getLaunchIntentForPackage(appContext.packageName)
        if (launchIntent != null) {
            val pendingIntent = PendingIntent.getActivity(
                appContext,
                0,
                launchIntent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            builder.setSessionActivity(pendingIntent)
        }
        session = builder.build()
        PlaybackSessionHolder.session = session
    }

    private fun connectController() {
        val token = SessionToken(
            appContext,
            ComponentName(appContext, PlaybackService::class.java),
        )
        val future = MediaController.Builder(appContext, token)
            .setApplicationLooper(thread.looper)
            .buildAsync()
        future.addListener(
            { runCatching { controller = future.get() } },
            Executor { command -> handler.post(command) },
        )
    }

    private fun buildDataSourceFactory(): DataSource.Factory {
        val http = DefaultHttpDataSource.Factory()
            .setConnectTimeoutMs(8_000)
            .setReadTimeoutMs(15_000)
            .setAllowCrossProtocolRedirects(true)
        val cacheFactory = CacheDataSource.Factory()
            .setCache(AudioCache.get(appContext))
            .setUpstreamDataSourceFactory(http)
        val defaultFactory = DefaultDataSource.Factory(appContext, cacheFactory)
        val resolver = ResolvingDataSource.Resolver { dataSpec -> resolveDataSpec(dataSpec) }
        return ResolvingDataSource.Factory(defaultFactory, resolver)
    }

    private fun resolveDataSpec(dataSpec: DataSpec): DataSpec {
        val uri = dataSpec.uri
        if (uri.scheme != TRACK_SCHEME) return dataSpec
        val trackId = uri.lastPathSegment ?: throw IOException("missing track id")
        val track = knownTracks[trackId] ?: throw IOException("unknown track $trackId")
        val source = try {
            runBlocking { withTimeout(AUDIO_SOURCE_TIMEOUT_MS) { mediaLibrary.audioSource(track) } }
        } catch (cancellation: CancellationException) {
            throw IOException("audio source cancelled", cancellation)
        } catch (throwable: Throwable) {
            AudioSource.Failed
        }
        return when (source) {
            is AudioSource.File -> dataSpec.withUri(Uri.fromFile(File(source.path)))
            is AudioSource.Network -> dataSpec
                .withUri(Uri.parse(source.url))
                .withAdditionalHeaders(source.headers)
            AudioSource.Failed -> throw IOException("audio source failed")
        }
    }

    private fun isPlayable(track: Track): Boolean =
        mediaLibrary.connection.value == Connection.ONLINE || track.id in mediaLibrary.offlineTracks.value

    private fun mediaItem(uid: Long, track: Track): MediaItem {
        knownTracks[track.id] = track
        return mediaItems.getOrPut(uid) {
            MediaItem.Builder()
                .setMediaId(uid.toString())
                .setUri("$TRACK_SCHEME://track/${track.id}")
                .setCustomCacheKey(track.id)
                .setMediaMetadata(
                    MediaMetadata.Builder()
                        .setTitle(track.title)
                        .setArtist(track.artist)
                        .setDurationMs(track.duration.inWholeMilliseconds)
                        .setArtworkUri(Uri.parse("$COVER_SCHEME${track.coverArt}"))
                        .build(),
                )
                .build()
        }
    }

    private fun sync() {
        val current = playerQueue.queue.current
        val desired = ArrayList<QueueItem>(WINDOW + 1)
        current?.let { desired.add(it) }
        desired.addAll(playerQueue.upcoming(WINDOW, ::isPlayable))
        val desiredUids = desired.map { it.uid }
        mediaItems.keys.retainAll(desiredUids.toSet())

        val exoUid = exo.currentMediaItem?.mediaId?.toLongOrNull()
        if (current?.uid != exoUid) {
            if (desired.isEmpty()) {
                exo.clearMediaItems()
            } else {
                exo.setMediaItems(desired.map { mediaItem(it.uid, it.track) }, 0, 0)
                exo.prepare()
            }
        } else if (current == null) {
            exo.clearMediaItems()
        } else {
            val currentIndex = exo.currentMediaItemIndex
            val desiredAfter = desired.drop(1)
            val exoAfter = (currentIndex + 1 until exo.mediaItemCount)
                .mapNotNull { exo.getMediaItemAt(it).mediaId.toLongOrNull() }
            var keep = 0
            while (keep < desiredAfter.size && keep < exoAfter.size && desiredAfter[keep].uid == exoAfter[keep]) {
                keep++
            }
            if (exoAfter.size > keep) {
                exo.removeMediaItems(currentIndex + 1 + keep, exo.mediaItemCount)
            }
            if (desiredAfter.size > keep) {
                val toAdd = desiredAfter.drop(keep).map { mediaItem(it.uid, it.track) }
                exo.addMediaItems(currentIndex + 1 + keep, toAdd)
            }
            if (currentIndex > 0) {
                exo.removeMediaItems(0, currentIndex)
            }
        }

        publishQueue()
        playerStore.saveQueue(playerQueue.save())
        maybeExtend()
    }

    private fun publishQueue() {
        val queue = playerQueue.queue
        val size = contextSize
        val remaining = if (queue.passiveHasMore && size != null) {
            (size - playerQueue.contextNext).coerceAtLeast(0)
        } else {
            0
        }
        val snapshot = queue.copy(passiveRemaining = remaining)
        _queue.value = snapshot
        _currentTrack.value = snapshot.current?.track
    }

    private fun publishState() {
        val playbackState = exo.playbackState
        _state.value = when {
            playbackState == Media3Player.STATE_BUFFERING && exo.playWhenReady -> PlayerState.BUFFERING
            exo.isPlaying -> PlayerState.PLAYING
            playbackState == Media3Player.STATE_IDLE || playbackState == Media3Player.STATE_ENDED -> PlayerState.STOPPED
            else -> PlayerState.PAUSED
        }
    }

    private fun publishProgress() {
        val track = playerQueue.queue.current?.track
        val exoDuration = exo.duration
        val durationMs = if (exoDuration == C.TIME_UNSET || exoDuration <= 0) {
            track?.duration?.inWholeMilliseconds ?: 0
        } else {
            exoDuration
        }
        _progress.value = Progress(
            position = exo.currentPosition.coerceAtLeast(0).milliseconds,
            duration = durationMs.coerceAtLeast(0).milliseconds,
            measuredAt = SystemClock.elapsedRealtime().milliseconds,
            playing = exo.isPlaying,
        )
    }

    private fun savePlayback() {
        val current = playerQueue.queue.current
        val position = if (current == null) 0L else exo.currentPosition.coerceAtLeast(0)
        playerStore.savePlayback(
            PersistedPlayback(current?.uid, position.milliseconds, exo.isPlaying),
        )
    }

    private val playerListener = object : Media3Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            publishState()
            publishProgress()
            onPlayingChanged(isPlaying)
        }

        override fun onPositionDiscontinuity(
            oldPosition: Media3Player.PositionInfo,
            newPosition: Media3Player.PositionInfo,
            reason: Int,
        ) {
            publishProgress()
            savePlayback()
            rescheduleScrobble()
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            handleTransition(mediaItem, reason)
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Media3Player.STATE_READY) retryAttempt = 0
            publishState()
            publishProgress()
        }

        override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) {
            publishProgress()
        }

        override fun onPlayerError(error: PlaybackException) {
            handleError()
        }
    }

    private fun handleTransition(mediaItem: MediaItem?, reason: Int) {
        if (reason != Media3Player.MEDIA_ITEM_TRANSITION_REASON_AUTO &&
            reason != Media3Player.MEDIA_ITEM_TRANSITION_REASON_SEEK
        ) {
            publishProgress()
            return
        }
        val exoUid = mediaItem?.mediaId?.toLongOrNull()
        if (exoUid != playerQueue.queue.current?.uid) {
            if (!playerQueue.advance(::isPlayable)) {
                exo.pause()
            }
        }
        retryAttempt = 0
        resetScrobble()
        sync()
        publishProgress()
        savePlayback()
    }

    private fun handleError() {
        val current = playerQueue.queue.current
        if (current != null && !isPlayable(current.track)) {
            if (playerQueue.advance(::isPlayable)) sync() else exo.pause()
            return
        }
        pendingRetry?.let { handler.removeCallbacks(it) }
        pendingRetry = null
        val online = mediaLibrary.connection.value != Connection.OFFLINE
        if (online && retryAttempt == 0) {
            retryAttempt = 1
            val retry = Runnable {
                pendingRetry = null
                exo.prepare()
            }
            pendingRetry = retry
            handler.postDelayed(retry, RETRY_DELAY_MS)
        } else {
            retryAttempt = 0
            if (playerQueue.advance(::isPlayable)) sync() else exo.pause()
        }
    }

    private fun onPlayingChanged(isPlaying: Boolean) {
        val now = SystemClock.elapsedRealtime()
        if (isPlaying) {
            if (playStartElapsed == null) playStartElapsed = now
            schedulePositionSave()
            rescheduleScrobble()
        } else {
            playStartElapsed?.let {
                accumulatedPlayMs += (now - it).coerceAtLeast(0)
                playStartElapsed = null
            }
            cancelPositionSave()
            handler.removeCallbacks(scrobbleRunnable)
            savePlayback()
        }
    }

    private fun schedulePositionSave() {
        handler.removeCallbacks(positionSaveRunnable)
        handler.postDelayed(positionSaveRunnable, POSITION_SAVE_INTERVAL_MS)
    }

    private fun cancelPositionSave() {
        handler.removeCallbacks(positionSaveRunnable)
    }

    private fun resetScrobble() {
        handler.removeCallbacks(scrobbleRunnable)
        accumulatedPlayMs = 0
        playStartElapsed = if (exo.isPlaying) SystemClock.elapsedRealtime() else null
        scrobbledUid = null
        rescheduleScrobble()
    }

    private fun accumulatedPlayed(now: Long): Long {
        val running = playStartElapsed?.let { (now - it).coerceAtLeast(0) } ?: 0
        return accumulatedPlayMs + running
    }

    private fun currentDurationMs(): Long {
        val exoDuration = exo.duration
        if (exoDuration != C.TIME_UNSET && exoDuration > 0) return exoDuration
        return playerQueue.queue.current?.track?.duration?.inWholeMilliseconds ?: 0
    }

    private fun rescheduleScrobble() {
        handler.removeCallbacks(scrobbleRunnable)
        val current = playerQueue.queue.current ?: return
        if (scrobbledUid == current.uid) return
        if (!exo.isPlaying) return
        val duration = currentDurationMs()
        if (duration <= 0) return
        val target = minOf(duration / 2, MAX_SCROBBLE_DELAY_MS)
        val remaining = target - accumulatedPlayed(SystemClock.elapsedRealtime())
        if (remaining <= 0) handler.post(scrobbleRunnable) else handler.postDelayed(scrobbleRunnable, remaining)
    }

    private fun fireScrobble() {
        val current = playerQueue.queue.current ?: return
        if (scrobbledUid == current.uid) return
        scrobbledUid = current.uid
        val track = current.track
        val timestamp = System.currentTimeMillis().milliseconds
        ioScope.launch {
            runCatching { mediaLibrary.scrobble(track, timestamp) }
        }
    }

    private fun maybeExtend() {
        if (windowJob?.isActive == true) return
        if (extensionJob?.isActive == true) return
        val snapshot = playerQueue.queue
        if (snapshot.passiveHasMore && snapshot.passive.size < EXTEND_THRESHOLD) {
            extendQueueInternal()
        }
    }

    private fun extendQueueInternal() {
        if (!playerQueue.queue.passiveHasMore) return
        if (extensionJob?.isActive == true) return
        val context = playerQueue.queue.context
        val expected = playerQueue.contextNext
        val anchor = playerQueue.contextAnchor
        extensionJob = scope.launch {
            val snapshot = mediaLibrary.getList(context).first()
            contextSize = snapshot.size
            publishQueue()
            val start = resolveContinueIndex(snapshot, expected, anchor)
            val toExclusive = minOf(start + LOAD_SIZE, snapshot.size)
            if (start >= snapshot.size) {
                playerQueue.appendContext(emptyList(), hasMore = false)
                sync()
                return@launch
            }
            val tracks = loadRange(snapshot, start, toExclusive)
            playerQueue.appendContext(tracks, hasMore = toExclusive < snapshot.size)
            sync()
        }
    }

    private fun loadWindowForPlay(trackList: TrackList, index: Int, track: Track) {
        windowJob?.cancel()
        extensionJob?.cancel()
        windowJob = scope.launch {
            val snapshot = mediaLibrary.getList(trackList).first()
            contextSize = snapshot.size
            publishQueue()
            val start = resolveStartIndex(snapshot, index, track.id)
            val toExclusive = minOf(start + LOAD_SIZE, snapshot.size)
            if (start >= snapshot.size) {
                playerQueue.appendContext(emptyList(), hasMore = false)
                sync()
                return@launch
            }
            val tracks = loadRange(snapshot, start, toExclusive)
            playerQueue.appendContext(tracks, hasMore = toExclusive < snapshot.size)
            sync()
        }
    }

    private suspend fun loadRange(snapshot: LazyList<Track>, from: Int, toExclusive: Int): List<Track> {
        val tracks = ArrayList<Track>(maxOf(0, toExclusive - from))
        for (index in from until toExclusive) {
            val track = loadEntry(snapshot[index]) ?: break
            tracks.add(track)
        }
        return tracks
    }

    private suspend fun loadEntry(entry: Entry<Track>): Track? =
        entry.peek() ?: withTimeoutOrNull(ENTRY_TIMEOUT_MS) { entry.observe().first { it != null } }

    private fun resolveStartIndex(snapshot: LazyList<Track>, index: Int, trackId: String): Int {
        if (index in 0 until snapshot.size && snapshot[index].peek()?.id == trackId) return index + 1
        val from = maxOf(0, index - SEARCH_RADIUS)
        val to = minOf(snapshot.size - 1, index + SEARCH_RADIUS)
        if (from <= to) {
            for (candidate in from..to) {
                if (snapshot[candidate].peek()?.id == trackId) return candidate + 1
            }
        }
        return (index + 1).coerceIn(0, snapshot.size)
    }

    private fun resolveContinueIndex(snapshot: LazyList<Track>, expected: Int, anchor: String?): Int {
        if (anchor == null) return expected.coerceIn(0, snapshot.size)
        val previous = expected - 1
        if (previous in 0 until snapshot.size && snapshot[previous].peek()?.id == anchor) {
            return expected.coerceIn(0, snapshot.size)
        }
        val from = maxOf(0, previous - SEARCH_RADIUS)
        val to = minOf(snapshot.size - 1, previous + SEARCH_RADIUS)
        if (from <= to) {
            for (candidate in from..to) {
                if (snapshot[candidate].peek()?.id == anchor) return candidate + 1
            }
        }
        return expected.coerceIn(0, snapshot.size)
    }

    override fun seekTo(position: Duration) {
        handler.post {
            exo.seekTo(position.inWholeMilliseconds.coerceAtLeast(0))
            publishProgress()
            savePlayback()
            rescheduleScrobble()
        }
    }

    override fun play(trackList: TrackList, index: Int, track: Track) {
        handler.post {
            pendingRetry?.let { handler.removeCallbacks(it) }
            pendingRetry = null
            retryAttempt = 0
            accumulatedPlayMs = 0
            playStartElapsed = null
            scrobbledUid = null
            contextSize = null
            playerQueue.play(trackList, index, track, emptyList(), hasMore = true)
            loadWindowForPlay(trackList, index, track)
            sync()
            exo.play()
        }
    }

    override fun play() {
        handler.post {
            if (exo.mediaItemCount == 0) return@post
            if (exo.playbackState == Media3Player.STATE_IDLE || exo.playbackState == Media3Player.STATE_ENDED) {
                exo.prepare()
            }
            exo.play()
        }
    }

    override fun pause() {
        handler.post {
            exo.pause()
            savePlayback()
        }
    }

    override fun next() {
        handler.post {
            if (!playerQueue.advance(::isPlayable)) {
                exo.pause()
                return@post
            }
            val newUid = playerQueue.queue.current?.uid
            val nextUid = (exo.currentMediaItemIndex + 1)
                .takeIf { it < exo.mediaItemCount }
                ?.let { exo.getMediaItemAt(it).mediaId.toLongOrNull() }
            if (newUid != null && nextUid == newUid) {
                exo.seekToNextMediaItem()
            } else {
                sync()
            }
        }
    }

    override fun previous() {
        handler.post {
            if (exo.currentPosition > PREVIOUS_RESTART_MS) {
                exo.seekTo(0)
                publishProgress()
                savePlayback()
                rescheduleScrobble()
            } else if (playerQueue.previous()) {
                sync()
            } else {
                exo.seekTo(0)
                publishProgress()
                savePlayback()
            }
        }
    }

    override fun queueAdd(track: Track) {
        handler.post {
            playerQueue.add(track)
            sync()
        }
    }

    override fun queueMove(uid: Long, active: Boolean, after: Long?) {
        handler.post {
            playerQueue.move(uid, active, after)
            sync()
        }
    }

    override fun queueRemove(uid: Long) {
        handler.post {
            playerQueue.remove(uid)
            sync()
        }
    }

    override fun skipTo(uid: Long) {
        handler.post {
            val wasPlaying = exo.playWhenReady || exo.isPlaying
            if (playerQueue.skipTo(uid)) {
                sync()
                if (wasPlaying) exo.play()
            }
        }
    }

    override fun extendQueue() {
        handler.post {
            if (windowJob?.isActive != true) extendQueueInternal()
        }
    }

    private companion object {
        const val WINDOW = 4
        const val LOAD_SIZE = 100
        const val EXTEND_THRESHOLD = 20
        const val SEARCH_RADIUS = 50
        const val ENTRY_TIMEOUT_MS = 30_000L
        const val AUDIO_SOURCE_TIMEOUT_MS = 10_000L
        const val RETRY_DELAY_MS = 2_000L
        const val POSITION_SAVE_INTERVAL_MS = 10_000L
        const val MAX_SCROBBLE_DELAY_MS = 4L * 60_000
        const val PREVIOUS_RESTART_MS = 3_000L
        const val TRACK_SCHEME = "navidrome"
        const val COVER_SCHEME = "navidrome-cover://"
    }
}
