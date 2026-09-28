package ch.vitomaiocchi.navidromeclient.ui

import androidx.paging.PagingData
import ch.vitomaiocchi.navidromeclient.interfaces.ImageSource
import ch.vitomaiocchi.navidromeclient.interfaces.MediaLibrary
import ch.vitomaiocchi.navidromeclient.interfaces.Player
import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Album
import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Artist
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.CoverArt
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.PlayerState
import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Playlist
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.Queue
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SearchResult
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortOrder
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortType
import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Track
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.TrackList
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.TrackListItem
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

/** The smallest stand-ins the ui needs: fixed data, no async. */

internal fun testTrack(i: Int) = Track(
    id = "track$i",
    title = "Track $i",
    artist = "Artist $i",
    coverArt = "cover$i",
    artistId = "artist$i",
    albumId = "album$i",
    userRating = i % 6,
    duration = 3.minutes,
)

internal class TestTrackListItem(private val track: Track) : TrackListItem {
    override suspend fun fetch(): Flow<Track?> = flowOf(track)
}

internal class FakeImageSource : ImageSource {
    override fun coverArt(track: Track, size: Int): Flow<CoverArt> = flowOf(CoverArt.Missing)
    override fun coverArt(album: Album, size: Int): Flow<CoverArt> = flowOf(CoverArt.Missing)
    override fun coverArt(artist: Artist, size: Int): Flow<CoverArt> = flowOf(CoverArt.Missing)
    override fun coverArt(playlist: Playlist, size: Int): Flow<CoverArt> = flowOf(CoverArt.Missing)
}

internal open class FakeMediaLibrary(val playlists: List<Playlist> = emptyList()) : MediaLibrary {
    override fun getTracks(trackList: TrackList): Flow<List<TrackListItem>> =
        flowOf((1..5).map { TestTrackListItem(testTrack(it)) })

    override fun getAlbums(sortType: SortType, sortOrder: SortOrder): Flow<PagingData<Album>> =
        flowOf(PagingData.empty())

    override fun getArtists(sortType: SortType, sortOrder: SortOrder): Flow<PagingData<Artist>> =
        flowOf(PagingData.empty())

    override fun search(query: String): Flow<PagingData<SearchResult>> = flowOf(PagingData.empty())

    override fun getPlaylists(): Flow<List<Playlist>> = flowOf(playlists)
    override fun artistAlbums(artistId: String): Flow<List<Album>> = flowOf(emptyList())
    override fun track(id: String): Flow<Track?> = flowOf(null)
    override fun album(id: String): Flow<Album?> = flowOf(null)
    override fun artist(id: String): Flow<Artist?> = flowOf(null)
    override fun playlist(id: String): Flow<Playlist?> = flowOf(playlists.firstOrNull { it.id == id })

    override suspend fun setRating(trackId: String, rating: Int) = Unit
    override suspend fun setStarred(id: String, starred: Boolean) = Unit
    override suspend fun scrobble(trackId: String, timestamp: Duration) = Unit

    override suspend fun refresh(trackList: TrackList) = Unit
    override suspend fun refreshAlbums(sortType: SortType, sortOrder: SortOrder) = Unit
    override suspend fun refreshArtists(sortType: SortType, sortOrder: SortOrder) = Unit
    override suspend fun refreshPlaylists() = Unit
    override suspend fun refreshArtistAlbums(artistId: String) = Unit

    override fun getImageUrl(coverArtId: String, size: Int): String = ""
    override fun getAudioStreamUrl(trackId: String): String = ""
}

internal class FakePlayer : Player {
    private val stateFlow = MutableStateFlow(PlayerState.PLAYING)
    private val positionFlow = MutableStateFlow(Duration.ZERO)
    val current = MutableStateFlow<Track?>(null)
    val queueFlow = MutableStateFlow(Queue(null, emptyList(), emptyList(), TrackList.Empty))

    override val state: Flow<PlayerState> = stateFlow
    override val currentTrack: Flow<Track?> = current
    override val position: Flow<Duration> = positionFlow
    override val duration: Flow<Duration> = current.map { it?.duration ?: Duration.ZERO }
    override val queue: Flow<Queue> = queueFlow

    fun playQueue(tracks: List<Track>, activeSize: Int = tracks.size - 1) {
        val items = tracks.map { TestTrackListItem(it) }
        current.value = tracks.firstOrNull()
        queueFlow.value = Queue(
            current = items.firstOrNull(),
            activeQueue = items.drop(1).take(activeSize),
            passiveQueue = items.drop(1 + activeSize),
            trackList = TrackList.Empty,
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

/**
 * A player whose queue is a real list that moves when it is asked to, the way the
 * dummy backend does, and that writes down every move. A test can then tell what a
 * drag asked the player for from what the list chose to draw.
 */
internal class FakeOrderingPlayer(private val tracks: List<Track>, active: Int) : Player {

    private class Entry(val track: Track) : TrackListItem {
        override suspend fun fetch(): Flow<Track?> = flowOf(track)
    }

    private val entries = tracks.map { Entry(it) }
    private val activeQueue = entries.drop(1).take(active).toMutableList()
    private val passiveQueue = entries.drop(1 + active).toMutableList()

    /** Every move the list asked for, in the order it asked. */
    val moves = mutableListOf<Pair<Int, Int>>()

    private val flow = MutableStateFlow(queueNow())

    /** The track that is playing. */
    val nowPlaying: String get() = entries.first().track.id

    /** The rows the user queued, by track id. */
    val queued: List<String> get() = activeQueue.map { it.track.id }

    /** The rows that will follow on their own, by track id. */
    val autoplay: List<String> get() = passiveQueue.map { it.track.id }

    private fun queueNow() = Queue(
        current = entries.first(),
        activeQueue = activeQueue.toList(),
        passiveQueue = passiveQueue.toList(),
        trackList = TrackList.Empty,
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

    /** The track lands at the end of the user's queued rows, as the player puts it. */
    override fun queueAdd(track: Track) {
        activeQueue += Entry(track)
        flow.value = queueNow()
    }
    override fun queueRemove(index: Int) = Unit
}
