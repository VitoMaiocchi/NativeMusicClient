package ch.vitomaiocchi.navidromeclient.mediaLibrary.library

import ch.vitomaiocchi.navidromeclient.interfaces.MediaLibrary
import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Album as ApiAlbum
import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Artist as ApiArtist
import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Playlist as ApiPlaylist
import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Track as ApiTrack
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.Entry
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.LazyList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SearchResult
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortOrder
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortType
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.TrackList
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.LocalLibrary
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.RemoteLibrary
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibAlbum as DomainAlbum
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibArtist as DomainArtist
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibPlaylist as DomainPlaylist
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibTrack as DomainTrack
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
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch
import kotlin.time.Duration

/**
 * The single implementation of the public [MediaLibrary].
 *
 * It knows only the two seams: it reads and writes through [LocalLibrary] and
 * revalidates through [RemoteLibrary], without ever naming a table, a DAO or a
 * wire protocol. Every read is cache-first: it observes the cache and, on flow
 * start, fires a background revalidation; the live result lands in the cache and
 * the observer re-emits. The cache is therefore the offline fallback.
 */
class MediaRepositoryImpl(
    private val remote: RemoteLibrary,
    private val local: LocalLibrary,
) : MediaLibrary {

    private val workScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val loader = TrackListLoader(remote, local)

    // --- Tracklists (lazy track lists) ---

    override fun getTracks(trackList: TrackList): Flow<LazyList<ApiTrack>> {
        val source = loader.source(trackList) ?: return flowOf(emptyLazyList())
        return loader.observe(source)
            .map { it.mapRows(DomainTrack::toApi) }
            .onStart { workScope.launch { runCatching { loader.refresh(source) } } }
    }

    // --- Paged collections ---

    override fun getAlbums(sortType: SortType, sortOrder: SortOrder): Flow<LazyList<ApiAlbum>> {
        val collection = albumCollection(sortType, sortOrder)
        return collection.asLazyList(DomainAlbum::toApi)
            .onStart { workScope.launch { runCatching { collection.refresh() } } }
    }

    override fun getArtists(sortType: SortType, sortOrder: SortOrder): Flow<LazyList<ApiArtist>> {
        val collection = artistCollection(sortType, sortOrder)
        return collection.asLazyList(DomainArtist::toApi)
            .onStart { workScope.launch { runCatching { collection.refresh() } } }
    }

    override fun search(query: String): Flow<LazyList<SearchResult>> = flow {
        val trimmed = query.trim()
        if (trimmed.length < MIN_SEARCH_LENGTH) {
            emit(emptyLazyList<SearchResult>())
            return@flow
        }
        emit(EagerLazyList(searchAll(trimmed)))
    }

    private suspend fun searchAll(query: String): List<SearchResult> {
        val results = mutableListOf<SearchResult>()
        var offset = 0
        while (offset <= MAX_SEARCH_RESULTS) {
            val page = remote.search(query, offset, PAGE_SIZE)
            results += page.tracks.map { SearchResult.TrackResult(it.toApi()) }
            results += page.albums.map { SearchResult.AlbumResult(it.toApi()) }
            results += page.artists.map { SearchResult.ArtistResult(it.toApi()) }
            val exhausted = page.tracks.size < PAGE_SIZE &&
                page.albums.size < PAGE_SIZE &&
                page.artists.size < PAGE_SIZE
            if (exhausted) break
            offset += PAGE_SIZE
        }
        return results
    }

    // --- Whole lists ---

    override fun getPlaylists(): Flow<List<ApiPlaylist>> =
        local.observePlaylists()
            .map { list -> list.map(DomainPlaylist::toApi) }
            .onStart { workScope.launch { runCatching { refreshPlaylists() } } }

    override fun artistAlbums(artistId: String): Flow<List<ApiAlbum>> =
        local.observeArtistAlbums(artistId)
            .map { list -> list.map(DomainAlbum::toApi) }
            .onStart { workScope.launch { runCatching { refreshArtistAlbums(artistId) } } }

    // --- Single getters (auto-fetch into the cache when absent) ---

    override fun track(id: String): Flow<ApiTrack?> =
        local.observeTrack(id)
            .onStart { workScope.launch { runCatching { ensureTrack(id) } } }
            .map { it?.toApi() }

    override fun album(id: String): Flow<ApiAlbum?> =
        local.observeAlbum(id)
            .onStart { workScope.launch { runCatching { ensureAlbum(id) } } }
            .map { it?.toApi() }

    override fun artist(id: String): Flow<ApiArtist?> =
        local.observeArtist(id)
            .onStart { workScope.launch { runCatching { ensureArtist(id) } } }
            .map { it?.toApi() }

    override fun playlist(id: String): Flow<ApiPlaylist?> =
        local.observePlaylist(id)
            .onStart { workScope.launch { runCatching { ensurePlaylist(id) } } }
            .map { it?.toApi() }

    // --- Mutations ---

    override suspend fun setRating(trackId: String, rating: Int) {
        val previous = local.track(trackId)?.userRating
        local.setTrackRating(trackId, rating)
        try {
            remote.setRating(trackId, rating)
        } catch (e: Exception) {
            if (previous != null) local.setTrackRating(trackId, previous)
            throw e
        }
    }

    override suspend fun setStarred(id: String, starred: Boolean) = remote.setStarred(id, starred)

    override suspend fun scrobble(trackId: String, timestamp: Duration) =
        remote.scrobble(trackId, timestamp.inWholeMilliseconds)

    // --- Refresh ---

    override suspend fun refresh(trackList: TrackList) {
        loader.source(trackList)?.let { loader.refresh(it) }
    }

    override suspend fun refreshAlbums(sortType: SortType, sortOrder: SortOrder) {
        albumCollection(sortType, sortOrder).refresh()
    }

    override suspend fun refreshArtists(sortType: SortType, sortOrder: SortOrder) {
        artistCollection(sortType, sortOrder).refresh()
    }

    override suspend fun refreshPlaylists() {
        local.replacePlaylists(remote.playlists())
    }

    override suspend fun refreshArtistAlbums(artistId: String) {
        val detail = remote.artist(artistId)
        local.putArtistDetail(artistId, detail.artist, detail.albums)
    }

    // --- URLs ---

    override fun getImageUrl(coverArtId: String, size: Int): String =
        remote.coverArtUrl(coverArtId, size)

    override fun getAudioStreamUrl(trackId: String): String = remote.streamUrl(trackId)

    // --- Helpers ---

    private fun albumCollection(sortType: SortType, sortOrder: SortOrder) = ScopedCollection(
        key = "albums:$sortType:$sortOrder",
        fetchPage = { offset, size -> remote.albumsPage(sortType, sortOrder, offset, size) },
        store = local.albumStore(),
    )

    private fun artistCollection(sortType: SortType, sortOrder: SortOrder) = ScopedCollection(
        key = "artists:$sortType:$sortOrder",
        fetchPage = { offset, size -> remote.artistsPage(sortType, sortOrder, offset, size) },
        store = local.artistStore(),
    )

    private suspend fun ensureTrack(id: String) {
        if (local.track(id) == null) remote.track(id)?.let { local.putTracks(listOf(it)) }
    }

    private suspend fun ensureAlbum(id: String) {
        if (local.album(id) == null) local.putAlbums(listOf(remote.album(id).album))
    }

    private suspend fun ensureArtist(id: String) {
        if (local.artist(id) == null) local.putArtists(listOf(remote.artist(id).artist))
    }

    private suspend fun ensurePlaylist(id: String) {
        if (local.playlist(id) == null) local.putPlaylists(listOf(remote.playlist(id).playlist))
    }

    private companion object {
        const val MIN_SEARCH_LENGTH = 2
        const val MAX_SEARCH_RESULTS = 500
    }
}

// --- Domain -> public contract mapping. The public rows are the smaller,
// app-facing shape; the domain rows stay inside this tree. ---

private fun DomainTrack.toApi(): ApiTrack = ApiTrack(
    id = id,
    title = title,
    artist = artist,
    coverArt = coverArt,
    artistId = artistId,
    albumId = albumId,
    userRating = userRating,
    duration = duration,
)

private fun DomainAlbum.toApi(): ApiAlbum = ApiAlbum(
    id = id,
    name = name,
    artist = artist,
    coverArt = coverArt,
    artistId = artistId,
    userRating = userRating,
)

private fun DomainArtist.toApi(): ApiArtist = ApiArtist(
    id = id,
    name = name,
    coverArt = coverArt,
)

private fun DomainPlaylist.toApi(): ApiPlaylist = ApiPlaylist(
    id = id,
    name = name,
    coverArt = coverArt,
    songCount = songCount,
    duration = duration,
)

/**
 * Lifts a [LazyList] of domain rows to a [LazyList] of public rows without
 * giving up its laziness: the transform runs inside each row's `observe`, and
 * `peek` transforms whatever the inner row already knows.
 */
private fun <T : Any, R : Any> LazyList<T>.mapRows(transform: (T) -> R): LazyList<R> {
    val source = this
    return object : LazyList<R> {
        override val size: Int get() = source.size

        override fun get(index: Int): Entry<R> {
            val entry = source[index]
            return object : Entry<R> {
                override fun peek(): R? = entry.peek()?.let(transform)
                override fun observe(): Flow<R?> = entry.observe().map { it?.let(transform) }
            }
        }

        override fun slice(from: Int, count: Int): LazyList<R> =
            source.slice(from, count).mapRows(transform)
    }
}
