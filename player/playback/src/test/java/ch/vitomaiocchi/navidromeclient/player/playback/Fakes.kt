/*
Type III File
This file is completly AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
Test doubles for the player module: a prepared MediaLibrary, an in memory PlayerStore and a scripted AudioEngine.
*/

package ch.vitomaiocchi.navidromeclient.player

import ch.vitomaiocchi.navidromeclient.interfaces.MediaLibrary
import ch.vitomaiocchi.navidromeclient.interfaces.types.MediaItem
import ch.vitomaiocchi.navidromeclient.interfaces.types.Track
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.AudioSource
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.CoverArt
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.Entry
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.LazyList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.AbstractList
import ch.vitomaiocchi.navidromeclient.player.audio.AudioEngine
import ch.vitomaiocchi.navidromeclient.player.audio.AudioRequest
import ch.vitomaiocchi.navidromeclient.player.audio.EngineEvent
import ch.vitomaiocchi.navidromeclient.player.interfaces.PlayerStore
import ch.vitomaiocchi.navidromeclient.player.interfaces.types.PersistedPlayback
import ch.vitomaiocchi.navidromeclient.player.interfaces.types.PersistedQueue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf

internal fun track(id: String, offline: Boolean = false, seconds: Int = 100): Track = Track(
    id = id,
    coverArt = "$id-cover",
    title = "$id-title",
    artist = "$id-artist",
    artistId = "$id-artist-id",
    albumId = "$id-album",
    userRating = 0,
    duration = seconds.seconds,
    offline = offline,
)

internal fun LazyList<Track>.ids(): List<String> {
    val out = ArrayList<String>(size)
    for (index in 0 until size) out += get(index).peek()?.id ?: ""
    return out
}

internal class TestLazyList<T>(private val items: List<T>) : LazyList<T> {

    override val size: Int get() = items.size

    override fun get(index: Int): Entry<T> {
        require(index in 0 until size) { "index $index out of bounds (size $size)" }
        return object : Entry<T> {
            override fun peek(): T = items[index]
            override fun observe(): Flow<T> = flowOf(items[index])
        }
    }

    override fun slice(from: Int, count: Int): LazyList<T> {
        val start = from.coerceIn(0, size)
        val end = (start + count.coerceAtLeast(0)).coerceAtMost(size)
        return TestLazyList(items.subList(start, end))
    }
}

internal class FakeLibrary : MediaLibrary {

    private val lists = HashMap<AbstractList<*>, List<Track>>()

    val offlineState = MutableStateFlow(false)

    fun put(list: AbstractList<*>, tracks: List<Track>) {
        lists[list] = tracks
    }

    @Suppress("UNCHECKED_CAST")
    override fun <T : MediaItem> getList(list: AbstractList<T>): Flow<LazyList<T>> = flow {
        emit(TestLazyList((lists[list] ?: emptyList()) as List<T>))
    }

    override fun <T : MediaItem> getItem(id: String): Flow<T?> = flowOf(null)

    override fun <T : MediaItem> refresh(list: AbstractList<T>) = Unit

    override suspend fun scrobble(track: Track, timestamp: Duration) = Unit

    override suspend fun setRating(item: MediaItem, rating: Int) = Unit

    override suspend fun setStarred(item: MediaItem, starred: Boolean) = Unit

    override fun coverArt(item: MediaItem, size: Int): Flow<CoverArt> = flowOf(CoverArt.Missing)

    override fun audioSource(track: Track): AudioSource =
        AudioSource.Network("https://example.test/${track.id}")

    override fun setOfflineCacheSize(sizes: List<Pair<AbstractList<*>, Int>>, globalMax: Int) = Unit

    override fun getOfflineCacheSize(): Flow<List<Triple<AbstractList<*>, Int, Int>>> = flowOf(emptyList())

    override fun currentlyDownloading(): Flow<Triple<Track?, Int, Int>> = flowOf(Triple(null, 0, 0))

    override fun offline(): Flow<Boolean> = offlineState
}

internal class FakeStore : PlayerStore {

    @Volatile
    var queue: PersistedQueue? = null

    @Volatile
    var playback: PersistedPlayback? = null

    @Volatile
    var saves = 0

    override suspend fun saveQueue(queue: PersistedQueue) {
        this.queue = queue
        saves++
    }

    override suspend fun loadQueue(): PersistedQueue? = queue

    override suspend fun savePlayback(playback: PersistedPlayback) {
        this.playback = playback
    }

    override suspend fun loadPlayback(): PersistedPlayback? = playback
}

internal class FakeEngine : AudioEngine {

    private val eventFlow = MutableSharedFlow<EngineEvent>(extraBufferCapacity = 32)

    override val events: Flow<EngineEvent> = eventFlow

    val loaded = ArrayList<AudioRequest>()

    val seeks = ArrayList<Long>()

    var playing = false

    override var positionMs: Long = 0

    override var durationMs: Long = 0

    override fun load(request: AudioRequest) {
        loaded += request
        positionMs = 0
        durationMs = request.durationMs
    }

    override fun play() {
        playing = true
    }

    override fun pause() {
        playing = false
    }

    override fun seekTo(positionMs: Long) {
        this.positionMs = positionMs
        seeks += positionMs
    }

    override fun release() {
        playing = false
    }

    fun emit(event: EngineEvent) {
        eventFlow.tryEmit(event)
    }
}
