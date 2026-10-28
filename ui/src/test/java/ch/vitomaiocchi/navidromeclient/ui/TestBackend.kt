package ch.vitomaiocchi.navidromeclient.ui

import ch.vitomaiocchi.navidromeclient.interfaces.MediaLibrary
import ch.vitomaiocchi.navidromeclient.interfaces.Player
import ch.vitomaiocchi.navidromeclient.interfaces.types.Album
import ch.vitomaiocchi.navidromeclient.interfaces.types.Artist
import ch.vitomaiocchi.navidromeclient.interfaces.types.MediaItem
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.AudioSource
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.CoverArt
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.Entry
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.LazyList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.PlayerState
import ch.vitomaiocchi.navidromeclient.interfaces.types.Playlist
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.Queue
import ch.vitomaiocchi.navidromeclient.interfaces.types.Track
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.AbstractList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.AlbumList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.ArtistList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.PlaylistList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.TrackList
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

/**
 * The smallest stand-ins the ui needs: fixed data and no async, plus a player whose queue
 * is a real list that moves when it is asked to and that writes down every move, so a test
 * can tell what a drag asked the player for from what the list chose to draw.
 */
internal fun testTrack(i: Int) = Track(
    id = "track$i",
    title = "Track $i",
    artist = "Artist $i",
    coverArt = "cover$i",
    artistId = "artist$i",
    albumId = "album$i",
    userRating = i % 6,
    duration = 3.minutes,
    offline = false,
)

internal class TestTrackEntry(private val track: Track) : Entry<Track> {
    override fun peek(): Track = track
    override fun observe(): Flow<Track?> = flowOf(track)
}

internal class TestLazyList<T>(private val entries: List<Entry<T>>) : LazyList<T> {
    override val size: Int get() = entries.size
    override fun get(index: Int): Entry<T> = entries[index]
    override fun slice(from: Int, count: Int): LazyList<T> {
        val start = from.coerceIn(0, entries.size)
        val end = (start + count.coerceAtLeast(0)).coerceIn(start, entries.size)
        return TestLazyList(entries.subList(start, end))
    }
}

internal fun <T> testLazyList(values: List<T>): LazyList<T> =
    TestLazyList(values.map { value ->
        object : Entry<T> {
            override fun peek(): T = value
            override fun observe(): Flow<T?> = flowOf(value)
        }
    })

internal fun testTrackList(tracks: List<Track>): LazyList<Track> =
    TestLazyList(tracks.map { TestTrackEntry(it) })

internal open class FakeMediaLibrary(val playlists: List<Playlist> = emptyList()) : MediaLibrary {

    /** The rows a list read answers with; a test overrides the kind it cares about. */
    protected open fun tracksFor(list: TrackList): Flow<LazyList<Track>> =
        flowOf(testTrackList((1..5).map { testTrack(it) }))

    protected open fun albumsFor(list: AlbumList): Flow<LazyList<Album>> = flowOf(testLazyList(emptyList()))

    protected open fun artistsFor(list: ArtistList): Flow<LazyList<Artist>> = flowOf(testLazyList(emptyList()))

    protected open fun playlistsFor(list: PlaylistList): Flow<LazyList<Playlist>> = flowOf(testLazyList(playlists))

    override fun offline(): Flow<Boolean> = flowOf(false)

    @Suppress("UNCHECKED_CAST")
    override fun <T : MediaItem> getList(list: AbstractList<T>): Flow<LazyList<T>> {
        val rows: Flow<LazyList<MediaItem>> = when (list) {
            is TrackList -> tracksFor(list)
            is AlbumList -> albumsFor(list)
            is ArtistList -> artistsFor(list)
            is PlaylistList -> playlistsFor(list)
        }
        return rows as Flow<LazyList<T>>
    }

    @Suppress("UNCHECKED_CAST")
    override fun <T : MediaItem> getItem(id: String): Flow<T?> =
        flowOf(playlists.firstOrNull { it.id == id } as T?)

    override fun <T : MediaItem> refresh(list: AbstractList<T>) = Unit

    override suspend fun setRating(item: MediaItem, rating: Int) = Unit
    override suspend fun setStarred(item: MediaItem, starred: Boolean) = Unit
    override suspend fun scrobble(track: Track, timestamp: Duration) = Unit

    override fun coverArt(item: MediaItem, size: Int): Flow<CoverArt> = flowOf(CoverArt.Missing)

    override fun audioSource(track: Track): AudioSource = AudioSource.Network("stream://${track.id}")

    /** The priorities the page has submitted, reported back like the real source does. */
    val cacheSizes = MutableStateFlow<List<Pair<AbstractList<*>, Int>>>(emptyList())

    val cacheBudget = mutableListOf<Int>()

    override fun setOfflineCacheSize(sizes: List<Pair<AbstractList<*>, Int>>, globalMax: Int) {
        cacheBudget += globalMax
        cacheSizes.value = sizes
    }

    override fun getOfflineCacheSize(): Flow<List<Triple<AbstractList<*>, Int, Int>>> =
        cacheSizes.map { sizes -> sizes.map { (list, _) -> Triple(list, 0, 0) } }

    override fun currentlyDownloading(): Flow<Triple<Track?, Int, Int>> =
        flowOf(Triple(null, 0, 0))
}

internal class FakePlayer : Player {
    private val stateFlow = MutableStateFlow(PlayerState.PLAYING)
    private val positionFlow = MutableStateFlow(Duration.ZERO)
    val current = MutableStateFlow<Track?>(null)
    val queueFlow = MutableStateFlow(
        Queue(
            trackList = TrackList.Empty,
            current = null,
            activeQueue = testLazyList(emptyList()),
            passiveQueue = testLazyList(emptyList()),
        )
    )

    override val state: Flow<PlayerState> = stateFlow
    override val currentTrack: Flow<Track?> = current
    override val position: Flow<Duration> = positionFlow
    override val duration: Flow<Duration> = current.map { it?.duration ?: Duration.ZERO }
    override val queue: Flow<Queue> = queueFlow

    fun playQueue(tracks: List<Track>, activeSize: Int = tracks.size - 1) {
        current.value = tracks.firstOrNull()
        queueFlow.value = Queue(
            trackList = TrackList.Empty,
            current = tracks.firstOrNull(),
            activeQueue = testTrackList(tracks.drop(1).take(activeSize)),
            passiveQueue = testTrackList(tracks.drop(1 + activeSize)),
        )
    }

    override fun seekTo(position: Duration) = Unit
    override fun play(trackList: TrackList, index: Int) = Unit
    override fun play() = Unit
    override fun pause() = Unit
    override fun next() = Unit
    override fun previous() = Unit
    override fun queueAdd(track: Track) = Unit
    override fun queueMove(from: Int, to: Int) = Unit
    override fun queueRemove(index: Int) = Unit
}

internal class FakeOrderingPlayer(private val tracks: List<Track>, active: Int) : Player {

    private class Entry(val track: Track) : ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.Entry<Track> {
        override fun peek(): Track = track
        override fun observe(): Flow<Track?> = flowOf(track)
    }

    private val entries = tracks.map { Entry(it) }
    private val activeQueue = entries.drop(1).take(active).toMutableList()
    private val passiveQueue = entries.drop(1 + active).toMutableList()

    val moves = mutableListOf<Pair<Int, Int>>()

    private val flow = MutableStateFlow(queueNow())

    val nowPlaying: String get() = entries.first().track.id

    val queued: List<String> get() = activeQueue.map { it.track.id }

    val autoplay: List<String> get() = passiveQueue.map { it.track.id }

    private fun queueNow() = Queue(
        trackList = TrackList.Empty,
        current = entries.first().track,
        activeQueue = TestLazyList(activeQueue.toList()),
        passiveQueue = TestLazyList(passiveQueue.toList()),
    )

    override val state: Flow<PlayerState> = flowOf(PlayerState.PLAYING)
    override val currentTrack: Flow<Track?> = flowOf(entries.first().track)
    override val position: Flow<Duration> = flowOf(Duration.ZERO)
    override val duration: Flow<Duration> = flowOf(entries.first().track.duration)
    override val queue: Flow<Queue> = flow

    override fun queueMove(from: Int, to: Int) {
        moves += from to to
        val all = (activeQueue + passiveQueue).toMutableList()
        if (from !in all.indices || to !in all.indices) return
        all.add(to, all.removeAt(from))
        val split = when {
            from < activeQueue.size && to >= activeQueue.size -> activeQueue.size - 1
            from >= activeQueue.size && to < activeQueue.size -> activeQueue.size + 1
            else -> activeQueue.size
        }
        activeQueue.clear()
        passiveQueue.clear()
        activeQueue.addAll(all.take(split))
        passiveQueue.addAll(all.drop(split))
        flow.value = queueNow()
    }

    override fun seekTo(position: Duration) = Unit
    override fun play(trackList: TrackList, index: Int) = Unit
    override fun play() = Unit
    override fun pause() = Unit
    override fun next() = Unit
    override fun previous() = Unit

    override fun queueAdd(track: Track) {
        activeQueue += Entry(track)
        flow.value = queueNow()
    }
    override fun queueRemove(index: Int) = Unit
}
