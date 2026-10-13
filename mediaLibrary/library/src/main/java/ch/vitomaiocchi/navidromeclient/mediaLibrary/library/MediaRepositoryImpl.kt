package ch.vitomaiocchi.navidromeclient.mediaLibrary.library

import ch.vitomaiocchi.navidromeclient.interfaces.MediaLibrary
import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Album
import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Artist
import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Playlist
import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Track
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.AudioSource
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.CoverArt
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.LazyList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SearchResult
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortOrder
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortType
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.TrackList
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.LocalLibrary
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.MediaSources
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.RemoteLibrary
import ch.vitomaiocchi.navidromeclient.mediaLibrary.library.actions.Actions
import ch.vitomaiocchi.navidromeclient.mediaLibrary.library.cache.MemoryCache
import ch.vitomaiocchi.navidromeclient.mediaLibrary.library.complex.Complex
import ch.vitomaiocchi.navidromeclient.mediaLibrary.library.simple.Simple
import ch.vitomaiocchi.navidromeclient.mediaLibrary.library.util.ConnectivityMonitor
import kotlinx.coroutines.flow.Flow
import kotlin.time.Duration

/**
 * The single implementation of the public [MediaLibrary].
 *
 * It knows only the three seams: it reads and writes through [LocalLibrary],
 * revalidates through [RemoteLibrary], and turns a row into drawable/playable
 * media through [MediaSources] - without ever naming a table, a DAO, a wire
 * protocol or an image loader. The work lives in three siblings - [Complex] for
 * the lazy lists, [Simple] for the rows, [Actions] for the writes - all sharing
 * one [MemoryCache], which holds one page per request, filled from disk and from
 * the wire together. This class just wires them together.
 */
class MediaRepositoryImpl(
    private val remote: RemoteLibrary,
    private val local: LocalLibrary,
    private val sources: MediaSources,
) : MediaLibrary {

    private val cache = MemoryCache()
    private val complex = Complex(remote, local, cache)
    private val simple = Simple(remote, local, cache)
    private val actions = Actions(remote, local)
    private val monitor = ConnectivityMonitor(remote)

    // --- Connectivity ---

    override fun offline(): Flow<Boolean> = monitor.offline

    // --- Lazy lists ---

    override fun getTracks(trackList: TrackList): Flow<LazyList<Track>> = complex.getTracks(trackList)

    override fun getAlbums(sortType: SortType, sortOrder: SortOrder): Flow<LazyList<Album>> =
        complex.getAlbums(sortType, sortOrder)

    override fun getArtists(sortType: SortType, sortOrder: SortOrder): Flow<LazyList<Artist>> =
        complex.getArtists(sortType, sortOrder)

    override fun search(query: String): Flow<LazyList<SearchResult>> = complex.search(query)

    // --- Rows ---

    override fun getPlaylists(): Flow<List<Playlist>> = simple.getPlaylists()

    override fun artistAlbums(artistId: String): Flow<List<Album>> = simple.artistAlbums(artistId)

    override fun track(id: String): Flow<Track?> = simple.track(id)

    override fun album(id: String): Flow<Album?> = simple.album(id)

    override fun artist(id: String): Flow<Artist?> = simple.artist(id)

    override fun playlist(id: String): Flow<Playlist?> = simple.playlist(id)

    // --- Writes ---

    override suspend fun setRating(trackId: String, rating: Int) = actions.setRating(trackId, rating)

    override suspend fun setStarred(id: String, starred: Boolean) = actions.setStarred(id, starred)

    override suspend fun scrobble(trackId: String, timestamp: Duration) =
        actions.scrobble(trackId, timestamp)

    // --- Refresh ---

    override suspend fun refresh(trackList: TrackList) = complex.refresh(trackList)

    override suspend fun refreshAlbums(sortType: SortType, sortOrder: SortOrder) =
        complex.refreshAlbums(sortType, sortOrder)

    override suspend fun refreshArtists(sortType: SortType, sortOrder: SortOrder) =
        complex.refreshArtists(sortType, sortOrder)

    override suspend fun refreshPlaylists() = simple.refreshPlaylists()

    override suspend fun refreshArtistAlbums(artistId: String) = simple.refreshArtistAlbums(artistId)

    // --- Media sources (covers + audio), handed straight to the sources seam ---

    override fun coverArt(track: Track, size: Int): Flow<CoverArt> = sources.coverArt(track, size)

    override fun coverArt(album: Album, size: Int): Flow<CoverArt> = sources.coverArt(album, size)

    override fun coverArt(artist: Artist, size: Int): Flow<CoverArt> = sources.coverArt(artist, size)

    override fun coverArt(playlist: Playlist, size: Int): Flow<CoverArt> =
        sources.coverArt(playlist, size)

    override fun audioSource(track: Track): AudioSource = sources.audioSource(track)
}
