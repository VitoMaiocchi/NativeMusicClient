package ch.vitomaiocchi.navidromeclient.player

import ch.vitomaiocchi.navidromeclient.interfaces.MediaLibrary
import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Album
import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Artist
import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Playlist
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.AudioSource
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.CoverArt
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.Entry
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.LazyList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SearchResult
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortOrder
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortType
import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Track
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.TrackList
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.flowOf

/** A track with a predictable id, so a test can name the row it expects. */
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

/** A [LazyList] over entries that are already made, so the test does not build one. */
internal class FakeLazyList<T>(private val entries: List<Entry<T>>) : LazyList<T> {
    override val size: Int get() = entries.size
    override fun get(index: Int): Entry<T> = entries[index]
    override fun slice(from: Int, count: Int): LazyList<T> {
        val start = from.coerceIn(0, entries.size)
        val end = (start + count.coerceAtLeast(0)).coerceIn(start, entries.size)
        return FakeLazyList(entries.subList(start, end))
    }
}

/**
 * Hands out rows that count how often they are read. That counter is how the
 * laziness rule is checked: playing a tracklist must read one row, not all of
 * them.
 */
internal class FakeLibrary(
    private val tracks: List<Track>,
    private val sourceFor: (Track) -> AudioSource = { AudioSource.Network("stream/${it.id}") },
) : MediaLibrary {

    var fetchCount = 0
        private set

    val scrobbles = mutableListOf<String>()

    val items: List<Entry<Track>> = tracks.map { track -> FakeEntry(track) { fetchCount++ } }

    override fun offline(): Flow<Boolean> = flowOf(false)

    override fun getTracks(trackList: TrackList): Flow<LazyList<Track>> = flowOf(FakeLazyList(items))

    override fun getAlbums(sortType: SortType, sortOrder: SortOrder): Flow<LazyList<Album>> =
        flowOf(FakeLazyList(emptyList()))

    override fun getArtists(sortType: SortType, sortOrder: SortOrder): Flow<LazyList<Artist>> =
        flowOf(FakeLazyList(emptyList()))

    override fun search(query: String): Flow<LazyList<SearchResult>> = flowOf(FakeLazyList(emptyList()))

    override fun getPlaylists(): Flow<List<Playlist>> = flowOf(emptyList())

    override fun artistAlbums(artistId: String): Flow<List<Album>> = flowOf(emptyList())

    override fun track(id: String): Flow<Track?> = flowOf(tracks.find { it.id == id })

    override fun album(id: String): Flow<Album?> = flowOf(null)

    override fun artist(id: String): Flow<Artist?> = flowOf(null)

    override fun playlist(id: String): Flow<Playlist?> = flowOf(null)

    override suspend fun setRating(trackId: String, rating: Int) = Unit

    override suspend fun setStarred(id: String, starred: Boolean) = Unit

    override suspend fun scrobble(trackId: String, timestamp: Duration) {
        scrobbles += trackId
    }

    override suspend fun refresh(trackList: TrackList) = Unit

    override suspend fun refreshAlbums(sortType: SortType, sortOrder: SortOrder) = Unit

    override suspend fun refreshArtists(sortType: SortType, sortOrder: SortOrder) = Unit

    override suspend fun refreshPlaylists() = Unit

    override suspend fun refreshArtistAlbums(artistId: String) = Unit

    override fun coverArt(track: Track, size: Int): Flow<CoverArt> = flowOf(CoverArt.Missing)

    override fun coverArt(album: Album, size: Int): Flow<CoverArt> = flowOf(CoverArt.Missing)

    override fun coverArt(artist: Artist, size: Int): Flow<CoverArt> = flowOf(CoverArt.Missing)

    override fun coverArt(playlist: Playlist, size: Int): Flow<CoverArt> = flowOf(CoverArt.Missing)

    override fun audioSource(track: Track): AudioSource = sourceFor(track)
}

internal class FakeEntry(val track: Track, private val onFetch: () -> Unit) : Entry<Track> {
    private var fetched = false

    // A row counts as read only once it has been observed; before that there is
    // nothing to peek, which is what keeps the fetch count honest.
    override fun peek(): Track? = if (fetched) track else null

    override fun observe(): Flow<Track?> {
        fetched = true
        onFetch()
        return flowOf(track)
    }
}

/**
 * An engine with a clock the test controls. Position is derived from [clock], so
 * virtual time advances it exactly as a real decoder would; [finishTrack] and
 * [fail] stand in for the media reaching its end or erroring out.
 */
internal class FakeAudioEngine(private val clock: () -> Long = { 0L }) : AudioEngine {

    private val _events = MutableSharedFlow<AudioEngineEvent>(
        extraBufferCapacity = 32,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )

    override val events: Flow<AudioEngineEvent> = _events

    val loaded = mutableListOf<AudioRequest>()

    private var durationMsValue = 0L
    private var basePosition = 0L
    private var startedAt = 0L
    private var playing = false

    /** When set, every [play] fails instead of becoming ready (a dead source). */
    var failOnPlay = false

    override val positionMs: Long
        get() = if (playing) (basePosition + (clock() - startedAt)).coerceAtMost(durationMsValue) else basePosition

    override val durationMs: Long
        get() = durationMsValue

    override fun load(request: AudioRequest) {
        loaded += request
        durationMsValue = request.durationMs
        basePosition = 0
        playing = false
    }

    override fun play() {
        startedAt = clock()
        playing = true
        if (failOnPlay) {
            playing = false
            _events.tryEmit(AudioEngineEvent.Failed())
        } else {
            _events.tryEmit(AudioEngineEvent.Ready)
        }
    }

    override fun pause() {
        if (playing) basePosition = positionMs
        playing = false
        _events.tryEmit(AudioEngineEvent.Ready)
    }

    override fun seekTo(positionMs: Long) {
        basePosition = positionMs.coerceIn(0, durationMsValue)
        startedAt = clock()
    }

    override fun release() {
        playing = false
    }

    /** The track reached its end by itself. */
    fun finishTrack() {
        basePosition = durationMsValue
        playing = false
        _events.tryEmit(AudioEngineEvent.Ended)
    }

    fun fail() {
        // A real player knows where it stopped; keeping it lets a retry resume there.
        if (playing) basePosition = positionMs
        playing = false
        _events.tryEmit(AudioEngineEvent.Failed())
    }
}
