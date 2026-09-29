package ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces

import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortOrder
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortType
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.Album
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.Artist
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.Playlist
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.Track
import kotlinx.coroutines.flow.Flow

/** One membership row of a scoped, server-ordered list. */
data class TrackListEntry(val position: Int, val trackId: String)

/**
 * A server-sorted collection mirrored into the cache.
 *
 * Reads are page-aligned, so [window] only asks the server (through the caller)
 * for the slices it does not already hold. The store itself never talks to the
 * network; it is the library that pairs it with a [RemoteLibrary] fetch.
 */
interface CollectionStore<T : Any> {
    suspend fun slice(scopeKey: String, offset: Int, size: Int): List<T>
    suspend fun cachedCount(scopeKey: String, from: Int, to: Int): Int
    suspend fun total(scopeKey: String): Int?
    suspend fun setTotal(scopeKey: String, total: Int)

    /** Writes a fetched page at [offset] without touching the rest of the scope. */
    suspend fun write(scopeKey: String, offset: Int, items: List<T>)

    /** Rewrites the scope's head and drops everything after it. */
    suspend fun replace(scopeKey: String, items: List<T>)
}

/**
 * Everything the library needs from the cache, and nothing about how it is
 * stored. The single implementation is Room; no caller names a table or a DAO.
 */
interface LocalLibrary {
    fun observeTrack(id: String): Flow<Track?>
    fun observeAlbum(id: String): Flow<Album?>
    fun observeArtist(id: String): Flow<Artist?>
    fun observePlaylist(id: String): Flow<Playlist?>
    fun observePlaylists(): Flow<List<Playlist>>
    fun observeArtistAlbums(artistId: String): Flow<List<Album>>

    suspend fun track(id: String): Track?
    suspend fun album(id: String): Album?
    suspend fun artist(id: String): Artist?
    suspend fun playlist(id: String): Playlist?

    suspend fun putTracks(items: List<Track>)
    suspend fun putAlbums(items: List<Album>)
    suspend fun putArtists(items: List<Artist>)

    /** Upserts playlists without removing anything. */
    suspend fun putPlaylists(items: List<Playlist>)

    /** Upserts playlists and drops the ones the server no longer has. */
    suspend fun replacePlaylists(items: List<Playlist>)

    /** Replaces an artist's album run in one transaction. */
    suspend fun putArtistDetail(artistId: String, artist: Artist, albums: List<Album>)
    suspend fun setTrackRating(id: String, rating: Int)

    fun albumStore(): CollectionStore<Album>
    fun artistStore(): CollectionStore<Artist>

    /**
     * The cached rows ordered by [sortType]. This is the offline counterpart of
     * the server-side `_sort`, and covers every value of [SortType].
     */
    suspend fun sortedTracks(sortType: SortType, sortOrder: SortOrder, offset: Int, limit: Int): List<Track>
    suspend fun sortedAlbums(sortType: SortType, sortOrder: SortOrder, offset: Int, limit: Int): List<Album>
    suspend fun sortedArtists(sortType: SortType, sortOrder: SortOrder, offset: Int, limit: Int): List<Artist>

    fun observeTrackListMeta(scopeKey: String): Flow<Int?>
    fun observeTrackListEntries(scopeKey: String): Flow<List<TrackListEntry>>
    suspend fun trackIdAt(scopeKey: String, position: Int): String?

    /**
     * Persists one fetched page atomically: the rows themselves, their ordered
     * membership (replacing the tail when [replace]), and the scope's total.
     */
    suspend fun saveTrackListPage(
        scopeKey: String,
        offset: Int,
        tracks: List<Track>,
        serverTotal: Int?,
        replace: Boolean,
    )
}
