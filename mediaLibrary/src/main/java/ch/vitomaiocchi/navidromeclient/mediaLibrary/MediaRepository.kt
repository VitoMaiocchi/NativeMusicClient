package ch.vitomaiocchi.navidromeclient.mediaLibrary
import android.content.Context
import androidx.room.withTransaction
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
import ch.vitomaiocchi.navidromeclient.mediaLibrary.backend.BackendAPI
import ch.vitomaiocchi.navidromeclient.mediaLibrary.backend.DefaultBackendAPI
import ch.vitomaiocchi.navidromeclient.mediaLibrary.lazy.EagerLazyList
import ch.vitomaiocchi.navidromeclient.mediaLibrary.lazy.emptyLazyList
import ch.vitomaiocchi.navidromeclient.mediaLibrary.local.MusicDatabase
import ch.vitomaiocchi.navidromeclient.mediaLibrary.local.toDomain
import ch.vitomaiocchi.navidromeclient.mediaLibrary.local.toEntity
import ch.vitomaiocchi.navidromeclient.mediaLibrary.network.navidrome.Navidrome
import ch.vitomaiocchi.navidromeclient.mediaLibrary.network.subsonic.Subsonic
import ch.vitomaiocchi.navidromeclient.mediaLibrary.paging.AlbumListScope
import ch.vitomaiocchi.navidromeclient.mediaLibrary.paging.ArtistListScope
import ch.vitomaiocchi.navidromeclient.mediaLibrary.paging.PAGE_SIZE
import ch.vitomaiocchi.navidromeclient.mediaLibrary.paging.asLazyList
import ch.vitomaiocchi.navidromeclient.mediaLibrary.tracklist.TrackListLoader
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
import ch.vitomaiocchi.navidromeclient.mediaLibrary.local.ArtistAlbumEntryEntity

/**
 * The single implementation of [MediaLibrary].
 *
 * Every read is cache-first: the repository observes Room and, on flow start,
 * fires a background revalidation against the server. Room is therefore the
 * offline fallback; the live network result lands in the cache and the observer
 * re-emits.
 */
class MediaRepository(
    context: Context,
    credentials: BackendCredentials,
) : MediaLibrary {

    private val appContext = context.applicationContext
    private val db = MusicDatabase.build(appContext)
    private val workScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val subsonic = Subsonic(
        baseUrl = credentials.baseUrl,
        username = credentials.username,
        password = credentials.password,
        salt = SaltStore(appContext).get(),
    )
    private val navidrome = Navidrome(credentials.baseUrl, credentials.username, credentials.password)
    private val backend: BackendAPI = DefaultBackendAPI(subsonic, navidrome)
    private val loader = TrackListLoader(backend, db)

    // --- Tracklists (lazy track lists) ---

    override fun getTracks(trackList: TrackList): Flow<LazyList<Track>> {
        val source = loader.source(trackList) ?: return flowOf(emptyLazyList<Track>())
        return loader.observe(source)
            .onStart { workScope.launch { runCatching { loader.refresh(source) } } }
    }

    // --- Paged collections ---

    override fun getAlbums(sortType: SortType, sortOrder: SortOrder): Flow<LazyList<Album>> {
        val collection = AlbumListScope(backend, db, sortType, sortOrder)
        return collection.asLazyList { it.toDomain() }
            .onStart { workScope.launch { runCatching { collection.refresh() } } }
    }

    override fun getArtists(sortType: SortType, sortOrder: SortOrder): Flow<LazyList<Artist>> {
        val collection = ArtistListScope(backend, db, sortType, sortOrder)
        return collection.asLazyList { it.toDomain() }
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
            val page = backend.search(query, offset, PAGE_SIZE)
            results += page.tracks.map { SearchResult.TrackResult(it) }
            results += page.albums.map { SearchResult.AlbumResult(it) }
            results += page.artists.map { SearchResult.ArtistResult(it) }
            val exhausted = page.tracks.size < PAGE_SIZE &&
                page.albums.size < PAGE_SIZE &&
                page.artists.size < PAGE_SIZE
            if (exhausted) break
            offset += PAGE_SIZE
        }
        return results
    }

    // --- Whole lists ---

    override fun getPlaylists(): Flow<List<Playlist>> =
        db.playlistDao().observeAll()
            .map { list -> list.map { it.toDomain() } }
            .onStart { workScope.launch { runCatching { refreshPlaylists() } } }

    override fun artistAlbums(artistId: String): Flow<List<Album>> =
        db.artistAlbumDao().observe(artistId)
            .map { list -> list.map { it.toDomain() } }
            .onStart { workScope.launch { runCatching { refreshArtistAlbums(artistId) } } }

    // --- Single getters (auto-fetch into Room when absent) ---

    override fun track(id: String): Flow<Track?> =
        db.trackDao().observe(id)
            .onStart { workScope.launch { runCatching { ensureTrack(id) } } }
            .map { it?.toDomain() }

    override fun album(id: String): Flow<Album?> =
        db.albumDao().observe(id)
            .onStart { workScope.launch { runCatching { ensureAlbum(id) } } }
            .map { it?.toDomain() }

    override fun artist(id: String): Flow<Artist?> =
        db.artistDao().observe(id)
            .onStart { workScope.launch { runCatching { ensureArtist(id) } } }
            .map { it?.toDomain() }

    override fun playlist(id: String): Flow<Playlist?> =
        db.playlistDao().observe(id)
            .onStart { workScope.launch { runCatching { ensurePlaylist(id) } } }
            .map { it?.toDomain() }

    // --- Mutations ---

    override suspend fun setRating(trackId: String, rating: Int) {
        val previous = db.trackDao().get(trackId)?.userRating
        db.trackDao().updateRating(trackId, rating)
        try {
            backend.setRating(trackId, rating)
        } catch (e: Exception) {
            if (previous != null) db.trackDao().updateRating(trackId, previous)
            throw e
        }
    }

    override suspend fun setStarred(id: String, starred: Boolean) = backend.setStarred(id, starred)

    override suspend fun scrobble(trackId: String, timestamp: Duration) =
        backend.scrobble(trackId, timestamp.inWholeMilliseconds)

    // --- Refresh ---

    override suspend fun refresh(trackList: TrackList) {
        loader.source(trackList)?.let { loader.refresh(it) }
    }

    override suspend fun refreshAlbums(sortType: SortType, sortOrder: SortOrder) {
        AlbumListScope(backend, db, sortType, sortOrder).refresh()
    }

    override suspend fun refreshArtists(sortType: SortType, sortOrder: SortOrder) {
        ArtistListScope(backend, db, sortType, sortOrder).refresh()
    }

    override suspend fun refreshPlaylists() {
        val playlists = backend.playlists().map { it.toEntity() }
        db.playlistDao().upsert(playlists)
        if (playlists.isNotEmpty()) db.playlistDao().deleteMissing(playlists.map { it.id })
    }

    override suspend fun refreshArtistAlbums(artistId: String) {
        val detail = backend.artist(artistId)
        db.withTransaction {
            db.artistDao().upsert(listOf(detail.artist.toEntity()))
            db.albumDao().upsert(detail.albums.map { it.toEntity() })
            db.artistAlbumDao().clear(artistId)
            db.artistAlbumDao().upsert(
                detail.albums.mapIndexed { i, album -> ArtistAlbumEntryEntity(artistId, i, album.id) },
            )
        }
    }

    // --- URLs ---

    override fun getImageUrl(coverArtId: String, size: Int): String =
        subsonic.getCoverArtUrl(coverArtId, size)

    override fun getAudioStreamUrl(trackId: String): String = subsonic.getStreamUrl(trackId)

    // --- Helpers ---

    private suspend fun ensureTrack(id: String) {
        if (db.trackDao().get(id) == null) {
            backend.song(id)?.let { db.trackDao().upsert(listOf(it.toEntity())) }
        }
    }

    private suspend fun ensureAlbum(id: String) {
        if (db.albumDao().get(id) == null) {
            db.albumDao().upsert(listOf(backend.album(id).album.toEntity()))
        }
    }

    private suspend fun ensureArtist(id: String) {
        if (db.artistDao().get(id) == null) {
            db.artistDao().upsert(listOf(backend.artist(id).artist.toEntity()))
        }
    }

    private suspend fun ensurePlaylist(id: String) {
        if (db.playlistDao().get(id) == null) {
            db.playlistDao().upsert(listOf(backend.playlist(id).playlist.toEntity()))
        }
    }

    private companion object {
        const val MIN_SEARCH_LENGTH = 2
        const val MAX_SEARCH_RESULTS = 500
    }
}
