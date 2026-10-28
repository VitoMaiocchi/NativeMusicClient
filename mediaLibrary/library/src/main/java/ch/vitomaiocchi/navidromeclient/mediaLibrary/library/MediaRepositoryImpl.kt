package ch.vitomaiocchi.navidromeclient.mediaLibrary.library

import ch.vitomaiocchi.navidromeclient.interfaces.MediaLibrary
import ch.vitomaiocchi.navidromeclient.interfaces.types.MediaItem
import ch.vitomaiocchi.navidromeclient.interfaces.types.Track
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.AudioSource
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.CoverArt
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.LazyList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.AbstractList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.AlbumList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.ArtistList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.PlaylistList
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
import kotlinx.coroutines.launch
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
 * the wire together. This class just wires them together: it takes the list the
 * caller named and hands it to the half that answers it.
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

    @Suppress("UNCHECKED_CAST")
    override fun <T : MediaItem> getList(list: AbstractList<T>): Flow<LazyList<T>> = when (list) {
        is TrackList -> complex.tracks(list)
        is AlbumList -> complex.albums(list)
        is ArtistList -> complex.artists(list)
        PlaylistList -> complex.playlists()
    } as Flow<LazyList<T>>

    // --- Rows ---

    @Suppress("UNCHECKED_CAST")
    override fun <T : MediaItem> getItem(id: String): Flow<T?> =
        simple.item<MediaItem>(id) as Flow<T?>

    // --- Writes ---

    override suspend fun setRating(item: MediaItem, rating: Int) = actions.setRating(item.id, rating)

    override suspend fun setStarred(item: MediaItem, starred: Boolean) = actions.setStarred(item.id, starred)

    override suspend fun scrobble(track: Track, timestamp: Duration) =
        actions.scrobble(track.id, timestamp)

    // --- Refresh ---

    override fun <T : MediaItem> refresh(list: AbstractList<T>) {
        // The declaration returns nothing, so the re-read leaves on the cache's own
        // scope: it outlives the caller and a reader sees the rewrite it makes.
        cache.scope.launch {
            when (list) {
                is TrackList -> complex.refreshTracks(list)
                is AlbumList -> complex.refreshAlbums(list)
                is ArtistList -> complex.refreshArtists(list)
                PlaylistList -> complex.refreshPlaylists()
            }
        }
    }

    // --- Media sources (covers + audio), handed straight to the sources seam ---

    override fun coverArt(item: MediaItem, size: Int): Flow<CoverArt> = sources.coverArt(item, size)

    override fun audioSource(track: Track): AudioSource = sources.audioSource(track)

    // --- Offline cache (currently a placeholder in the sources seam) ---

    override fun setOfflineCacheSize(sizes: List<Pair<AbstractList<*>, Int>>, globalMax: Int) =
        sources.setOfflineCacheSize(sizes, globalMax)

    override fun getOfflineCacheSize(): Flow<List<Triple<AbstractList<*>, Int, Int>>> =
        sources.getOfflineCacheSize()

    override fun currentlyDownloading(): Flow<Triple<Track?, Int, Int>> =
        sources.currentlyDownloading()
}
