package ch.vitomaiocchi.navidromeclient.dummy

import ch.vitomaiocchi.navidromeclient.interfaces.MediaLibrary
import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Album
import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Artist
import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Playlist
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SearchResult
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortOrder
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortType
import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Track
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.TrackList
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.LazyList
import kotlin.time.Duration
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/**
 * Serves [DummyData] instead of a server. Reads return fixed values, writes are
 * accepted and dropped, and refresh does nothing - there is nothing to re-read.
 */
class DummyMediaLibrary : MediaLibrary {

    override fun getTracks(trackList: TrackList): Flow<LazyList<Track>> =
        flowOf(dummyLazyList(DummyData.tracksFor(trackList)))

    override fun getAlbums(sortType: SortType, sortOrder: SortOrder): Flow<LazyList<Album>> =
        flowOf(dummyLazyList(DummyData.albums))

    override fun getArtists(sortType: SortType, sortOrder: SortOrder): Flow<LazyList<Artist>> =
        flowOf(dummyLazyList(DummyData.artists))

    override fun search(query: String): Flow<LazyList<SearchResult>> = flowOf(
        dummyLazyList(
            buildList {
                DummyData.albums.filter { it.name.matches(query) }.forEach { add(SearchResult.AlbumResult(it)) }
                DummyData.artists.filter { it.name.matches(query) }.forEach { add(SearchResult.ArtistResult(it)) }
                DummyData.playlists.filter { it.name.matches(query) }.forEach { add(SearchResult.PlaylistResult(it)) }
                DummyData.tracks.filter { it.title.matches(query) }.forEach { add(SearchResult.TrackResult(it)) }
            }
        )
    )

    override fun getPlaylists(): Flow<List<Playlist>> = flowOf(DummyData.playlists)

    override fun artistAlbums(artistId: String): Flow<List<Album>> =
        flowOf(DummyData.albums.filter { it.artistId == artistId })

    override fun track(id: String): Flow<Track?> = flowOf(DummyData.tracks.find { it.id == id })
    override fun album(id: String): Flow<Album?> = flowOf(DummyData.albums.find { it.id == id })
    override fun artist(id: String): Flow<Artist?> = flowOf(DummyData.artists.find { it.id == id })
    override fun playlist(id: String): Flow<Playlist?> = flowOf(DummyData.playlists.find { it.id == id })

    override suspend fun setRating(trackId: String, rating: Int) = Unit
    override suspend fun setStarred(id: String, starred: Boolean) = Unit
    override suspend fun scrobble(trackId: String, timestamp: Duration) = Unit

    override suspend fun refresh(trackList: TrackList) = Unit
    override suspend fun refreshAlbums(sortType: SortType, sortOrder: SortOrder) = Unit
    override suspend fun refreshArtists(sortType: SortType, sortOrder: SortOrder) = Unit
    override suspend fun refreshPlaylists() = Unit
    override suspend fun refreshArtistAlbums(artistId: String) = Unit

    /** Not a real url: nothing should try to load it. */
    override fun getImageUrl(coverArtId: String, size: Int): String =
        "https://dummy.invalid/cover/$coverArtId?size=$size"

    override fun getAudioStreamUrl(trackId: String): String = "https://dummy.invalid/stream/$trackId"

    private fun String.matches(query: String) = contains(query, ignoreCase = true)
}
