/*
Type III File
This file is completly AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
Fake library, lazy list and audio engine helpers used by the player tests.
*/

package ch.vitomaiocchi.navidromeclient.player.playback

import ch.vitomaiocchi.navidromeclient.interfaces.MediaLibrary
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.AudioSource
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.CoverArt
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.Entry
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.LazyList
import ch.vitomaiocchi.navidromeclient.interfaces.types.MediaItem
import ch.vitomaiocchi.navidromeclient.interfaces.types.Track
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.AbstractList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.TrackList
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.PlayerState
import ch.vitomaiocchi.navidromeclient.player.interfaces.AudioEngine
import ch.vitomaiocchi.navidromeclient.player.interfaces.types.AudioRequest
import ch.vitomaiocchi.navidromeclient.player.interfaces.types.EngineEvent
import ch.vitomaiocchi.navidromeclient.player.interfaces.PlaybackStore
import ch.vitomaiocchi.navidromeclient.player.interfaces.types.StoredPlayback

internal fun testTrack(index: Int, duration: Duration = 3.minutes): Track = Track(
    id = "track$index",
    title = "Track $index",
    artist = "Artist",
    coverArt = "cover$index",
    artistId = "artist",
    albumId = "album",
    userRating = 0,
    duration = duration,
    offline = false,
)

internal class FakeLazyList<T>(private val entries: List<Entry<T>>) : LazyList<T> {
    override val size: Int get() = entries.size
    override fun get(index: Int): Entry<T> = entries[index]
    override fun slice(from: Int, count: Int): LazyList<T> {
        val start = from.coerceIn(0, entries.size)
        val end = (start + count.coerceAtLeast(0)).coerceIn(start, entries.size)
        return FakeLazyList(entries.subList(start, end))
    }
}

internal class FakeLibrary(
    private val tracks: List<Track>,
    private val offlineFlow: Flow<Boolean> = flowOf(false),
    private val sourceFor: (Track) -> AudioSource = { AudioSource.Network("stream/${it.id}") },
    private val coverArtFailure: Boolean = false,
) : MediaLibrary {

    var fetchCount = 0
        private set

    val scrobbles = mutableListOf<String>()

    val items: List<Entry<Track>> = tracks.map { track -> FakeEntry(track) { fetchCount++ } }

    override fun offline(): Flow<Boolean> = offlineFlow

    @Suppress("UNCHECKED_CAST")
    override fun <T : MediaItem> getList(list: AbstractList<T>): Flow<LazyList<T>> {
        if (list !is TrackList) return flowOf(FakeLazyList<MediaItem>(emptyList())) as Flow<LazyList<T>>
        return flowOf(FakeLazyList(items)) as Flow<LazyList<T>>
    }

    @Suppress("UNCHECKED_CAST")
    override fun <T : MediaItem> getItem(id: String): Flow<T?> = flowOf(tracks.find { it.id == id } as T?)

    override fun <T : MediaItem> refresh(list: AbstractList<T>) = Unit

    override suspend fun setRating(item: MediaItem, rating: Int) = Unit

    override suspend fun setStarred(item: MediaItem, starred: Boolean) = Unit

    override suspend fun scrobble(track: Track, timestamp: Duration) {
        scrobbles += track.id
    }

    override fun coverArt(item: MediaItem, size: Int): Flow<CoverArt> =
        if (coverArtFailure) flow { throw IllegalStateException("cover art failed") }
        else flowOf(CoverArt.Missing)

    override fun audioSource(track: Track): AudioSource = sourceFor(track)

    fun failNextResolve(index: Int) {
        (items[index] as FakeEntry).failures++
    }

    override fun setOfflineCacheSize(sizes: List<Pair<AbstractList<*>, Int>>, globalMax: Int) = Unit

    override fun getOfflineCacheSize(): Flow<List<Triple<AbstractList<*>, Int, Int>>> =
        flowOf(emptyList())

    override fun currentlyDownloading(): Flow<Triple<Track?, Int, Int>> =
        flowOf(Triple(null, 0, 0))
}

internal class FakeEntry(val track: Track, private val onFetch: () -> Unit) : Entry<Track> {
    private var fetched = false

    var failures = 0

    override fun peek(): Track? = if (fetched) track else null

    override fun observe(): Flow<Track?> {
        if (failures > 0) {
            failures--
            return flowOf(null)
        }
        fetched = true
        onFetch()
        return flowOf(track)
    }
}

internal class InMemoryPlayerStore : PlaybackStore {

    var initial: StoredPlayback? = null

    private var queue: String? = null

    private var trackList: TrackList? = null

    private var position: Duration? = null

    private var playWhenReady: Boolean? = null

    var saveCount = 0
        private set

    var queueSaveCount = 0
        private set

    var stateSaveCount = 0
        private set

    val saved: StoredPlayback?
        get() {
            val base = initial
            if (base == null && queue == null && position == null) return null
            return StoredPlayback(
                queue = queue ?: base?.queue ?: "",
                trackList = trackList ?: base?.trackList ?: TrackList.Empty,
                position = position ?: base?.position ?: Duration.ZERO,
                playWhenReady = playWhenReady ?: base?.playWhenReady ?: false,
            )
        }

    override fun load(): StoredPlayback? = saved

    override fun saveQueue(queue: String, trackList: TrackList) {
        this.queue = queue
        this.trackList = trackList
        saveCount++
        queueSaveCount++
    }

    override fun saveState(position: Duration, playWhenReady: Boolean) {
        this.position = position
        this.playWhenReady = playWhenReady
        saveCount++
        stateSaveCount++
    }
}

internal class FakeAudioEngine(private val clock: () -> Long = { 0L }) : AudioEngine {

    private val _events = MutableSharedFlow<EngineEvent>(
        extraBufferCapacity = 32,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )

    override val events: Flow<EngineEvent> = _events

    val loaded = mutableListOf<AudioRequest>()

    private var durationMsValue = 0L
    private var basePosition = 0L
    private var startedAt = 0L
    private var playing = false

    var failOnPlay = false

    var stopped = false
        private set

    override val positionMs: Long
        get() = if (playing) (basePosition + (clock() - startedAt)).coerceAtMost(durationMsValue) else basePosition

    override val durationMs: Long
        get() = durationMsValue

    override fun load(request: AudioRequest) {
        loaded += request
        durationMsValue = request.durationMs
        basePosition = 0
        playing = false
        stopped = false
    }

    override fun play() {
        startedAt = clock()
        playing = true
        if (failOnPlay) {
            playing = false
            _events.tryEmit(EngineEvent.Failed())
        } else {
            _events.tryEmit(EngineEvent.Ready)
        }
    }

    override fun pause() {
        if (playing) basePosition = positionMs
        playing = false
        _events.tryEmit(EngineEvent.Ready)
    }

    override fun seekTo(positionMs: Long) {
        basePosition = positionMs.coerceIn(0, durationMsValue)
        startedAt = clock()
    }

    override fun release() {
        playing = false
    }

    fun finishTrack() {
        basePosition = durationMsValue
        playing = false
        _events.tryEmit(EngineEvent.Ended)
    }

    fun fail() {
        if (playing) basePosition = positionMs
        playing = false
        _events.tryEmit(EngineEvent.Failed())
    }

    fun buffering() {
        _events.tryEmit(EngineEvent.Buffering)
    }

    fun interrupt() {
        if (playing) basePosition = positionMs
        playing = false
        _events.tryEmit(EngineEvent.Interrupted)
    }

    fun resume() {
        startedAt = clock()
        playing = true
        _events.tryEmit(EngineEvent.Resumed)
    }
}
