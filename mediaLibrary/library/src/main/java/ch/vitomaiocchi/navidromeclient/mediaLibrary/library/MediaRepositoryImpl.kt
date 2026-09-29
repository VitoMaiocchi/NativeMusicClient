package ch.vitomaiocchi.navidromeclient.mediaLibrary.library

import ch.vitomaiocchi.navidromeclient.interfaces.MediaLibrary
import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Album as ApiAlbum
import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Artist as ApiArtist
import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Playlist as ApiPlaylist
import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Track as ApiTrack
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.LazyList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SearchResult
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortOrder
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortType
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.TrackList
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.LocalLibrary
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.RemoteLibrary
import ch.vitomaiocchi.navidromeclient.mediaLibrary.library.lazy.EagerLazyList
import ch.vitomaiocchi.navidromeclient.mediaLibrary.library.lazy.emptyLazyList
import ch.vitomaiocchi.navidromeclient.mediaLibrary.library.paging.PAGE_SIZE
import ch.vitomaiocchi.navidromeclient.mediaLibrary.library.paging.ScopedCollection
import ch.vitomaiocchi.navidromeclient.mediaLibrary.library.paging.asLazyList
import ch.vitomaiocchi.navidromeclient.mediaLibrary.library.tracklist.TrackListLoader
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch
import kotlin.time.Duration

/**
 * The single implementation of the public [MediaLibrary].
 *
 * It knows only the two seams: it reads and writes through [LocalLibrary] and
 * revalidates through [RemoteLibrary], without ever naming a table, a DAO or a
 * wire protocol.
 *
 * The cache is a read-through fallback, not the source of truth. Every read
 * answers from the cache first - that is the fast first paint and the offline
 * answer - then revalidates against the server, writing what it learns back into
 * the cache. Search is the one exception the other way round: it is always a
 * server call, and the cache only answers when that call fails.
 */
class MediaRepositoryImpl(
    private val remote: RemoteLibrary,
    private val local: LocalLibrary,
) : MediaLibrary {

    private val workScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val loader = TrackListLoader(remote, local)

    // --- Tracklists (lazy track lists) ---

    override fun getTracks(trackList: TrackList): Flow<LazyList<ApiTrack>> {
        val collection = loader.collection(trackList) ?: return flowOf(emptyLazyList())
        return collection.asLazyList { track -> track.toApi() }
            .onStart { workScope.launch { runCatching { collection.refresh() } } }
    }

    // --- Paged collections ---

    override fun getAlbums(sortType: SortType, sortOrder: SortOrder): Flow<LazyList<ApiAlbum>> {
        val collection = albums(sortType, sortOrder)
        return collection.asLazyList { album -> album.toApi() }
            .onStart { workScope.launch { runCatching { collection.refresh() } } }
    }

    override fun getArtists(sortType: SortType, sortOrder: SortOrder): Flow<LazyList<ApiArtist>> {
        val collection = artists(sortType, sortOrder)
        return collection.asLazyList { artist -> artist.toApi() }
            .onStart { workScope.launch { runCatching { collection.refresh() } } }
    }

    // --- Search: server first, cache only as the offline fallback ---

    override fun search(query: String): Flow<LazyList<SearchResult>> = flow {
        val trimmed = query.trim()
        if (trimmed.length < MIN_SEARCH_LENGTH) {
            emit(emptyLazyList())
            return@flow
        }
        val results = runCatching { searchRemote(trimmed) }.getOrElse { searchLocal(trimmed) }
        emit(EagerLazyList(results))
    }

    private suspend fun searchRemote(query: String): List<SearchResult> {
        val results = ArrayList<SearchResult>()
        var offset = 0
        while (offset <= MAX_SEARCH_RESULTS) {
            val page = remote.search(query, offset, PAGE_SIZE)
            results += page.tracks.map { SearchResult.TrackResult(it.toApi()) }
            results += page.albums.map { SearchResult.AlbumResult(it.toApi()) }
            results += page.artists.map { SearchResult.ArtistResult(it.toApi()) }
            // Whatever the server returned is worth keeping: the cache answers
            // this same query offline, out of whatever it happens to hold.
            onCache {
                local.updateTracks(page.tracks)
                local.updateAlbums(page.albums)
                local.updateArtists(page.artists)
            }
            val exhausted = page.tracks.size < PAGE_SIZE &&
                page.albums.size < PAGE_SIZE &&
                page.artists.size < PAGE_SIZE
            if (exhausted) break
            offset += PAGE_SIZE
        }
        return results
    }

    private suspend fun searchLocal(query: String): List<SearchResult> =
        onCache { local.search(query) }.map { it.toApi() }

    // --- Whole lists ---

    override fun getPlaylists(): Flow<List<ApiPlaylist>> = cacheFirst(
        read = { onCache { local.getPlaylists() }.map { it.toApi() } },
        refresh = { refreshPlaylists() },
    )

    override fun artistAlbums(artistId: String): Flow<List<ApiAlbum>> = cacheFirst(
        read = { onCache { local.artistAlbums(artistId) }.map { it.toApi() } },
        refresh = { refreshArtistAlbums(artistId) },
    )

    // --- Single getters (fetch into the cache only when it is missing) ---

    override fun track(id: String): Flow<ApiTrack?> = cacheFirst(
        read = { onCache { local.track(id) }?.toApi() },
        refresh = { ensureTrack(id) },
    )

    override fun album(id: String): Flow<ApiAlbum?> = cacheFirst(
        read = { onCache { local.album(id) }?.toApi() },
        refresh = { ensureAlbum(id) },
    )

    override fun artist(id: String): Flow<ApiArtist?> = cacheFirst(
        read = { onCache { local.artist(id) }?.toApi() },
        refresh = { ensureArtist(id) },
    )

    override fun playlist(id: String): Flow<ApiPlaylist?> = cacheFirst(
        read = { onCache { local.playlist(id) }?.toApi() },
        refresh = { ensurePlaylist(id) },
    )

    // --- Mutations ---

    override suspend fun setRating(trackId: String, rating: Int) {
        // Reflect the change locally so a TOP_RATED list moves at once, and put
        // it back if the server refuses it.
        val previous = onCache { local.track(trackId) }
        if (previous != null) onCache { local.updateTrack(previous.copy(userRating = rating)) }
        try {
            remote.setRating(trackId, rating)
        } catch (e: Exception) {
            if (previous != null) onCache { local.updateTrack(previous) }
            throw e
        }
    }

    override suspend fun setStarred(id: String, starred: Boolean) {
        remote.setStarred(id, starred)
        val track = onCache { local.track(id) } ?: return
        val at = if (starred) System.currentTimeMillis() else null
        onCache { local.updateTrack(track.copy(starredAt = at)) }
    }

    override suspend fun scrobble(trackId: String, timestamp: Duration) =
        remote.scrobble(trackId, timestamp.inWholeMilliseconds)

    // --- Refresh ---

    override suspend fun refresh(trackList: TrackList) {
        loader.collection(trackList)?.refresh()
    }

    override suspend fun refreshAlbums(sortType: SortType, sortOrder: SortOrder) {
        albums(sortType, sortOrder).refresh()
    }

    override suspend fun refreshArtists(sortType: SortType, sortOrder: SortOrder) {
        artists(sortType, sortOrder).refresh()
    }

    override suspend fun refreshPlaylists() {
        val playlists = remote.playlists()
        onCache { local.updatePlaylists(playlists) }
    }

    override suspend fun refreshArtistAlbums(artistId: String) {
        val detail = remote.artist(artistId)
        onCache {
            local.updateArtist(detail.artist)
            local.updateAlbums(detail.albums)
        }
    }

    // --- URLs ---

    override fun getImageUrl(coverArtId: String, size: Int): String =
        remote.coverArtUrl(coverArtId, size)

    override fun getAudioStreamUrl(trackId: String): String = remote.streamUrl(trackId)

    // --- Helpers ---

    private fun albums(sortType: SortType, sortOrder: SortOrder) = ScopedCollection(
        key = "albums:$sortType:$sortOrder",
        fetchPage = { offset, size -> remote.albumsPage(sortType, sortOrder, offset, size) },
        storePage = { page -> onCache { local.updateAlbums(page.items) } },
        read = { onCache { local.getAlbums(sortType, sortOrder) } },
    )

    private fun artists(sortType: SortType, sortOrder: SortOrder) = ScopedCollection(
        key = "artists:$sortType:$sortOrder",
        fetchPage = { offset, size -> remote.artistsPage(sortType, sortOrder, offset, size) },
        storePage = { page -> onCache { local.updateArtists(page.items) } },
        read = { onCache { local.getArtists(sortType, sortOrder) } },
    )

    private suspend fun ensureTrack(id: String) {
        if (onCache { local.track(id) } != null) return
        remote.track(id)?.let { track -> onCache { local.updateTrack(track) } }
    }

    private suspend fun ensureAlbum(id: String) {
        if (onCache { local.album(id) } != null) return
        val detail = remote.album(id)
        onCache {
            local.updateAlbum(detail.album)
            local.updateTracks(detail.tracks)
        }
    }

    private suspend fun ensureArtist(id: String) {
        if (onCache { local.artist(id) } != null) return
        val detail = remote.artist(id)
        onCache {
            local.updateArtist(detail.artist)
            local.updateAlbums(detail.albums)
        }
    }

    private suspend fun ensurePlaylist(id: String) {
        if (onCache { local.playlist(id) } != null) return
        val detail = remote.playlist(id)
        onCache { local.updatePlaylistContent(detail.playlist, detail.tracks) }
    }

    /**
     * The cache-first pattern for a whole list or a single row: answer from the
     * cache, revalidate, then answer again. Revalidation failure is silent - the
     * cache already answered, which is the point of it.
     */
    private fun <T> cacheFirst(read: suspend () -> T, refresh: suspend () -> Unit): Flow<T> = flow {
        emit(read())
        runCatching { refresh() }
        emit(read())
    }.distinctUntilChanged()

    private companion object {
        const val MIN_SEARCH_LENGTH = 2
        const val MAX_SEARCH_RESULTS = 500
    }
}
