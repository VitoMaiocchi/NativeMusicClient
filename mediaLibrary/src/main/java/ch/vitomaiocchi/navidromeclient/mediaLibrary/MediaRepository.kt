package ch.vitomaiocchi.navidromeclient.mediaLibrary
import android.content.Context
import androidx.paging.ExperimentalPagingApi
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.cachedIn
import androidx.paging.map
import androidx.room.withTransaction
import ch.vitomaiocchi.navidromeclient.interfaces.MediaLibrary
import ch.vitomaiocchi.navidromeclient.interfaces.types.Album
import ch.vitomaiocchi.navidromeclient.interfaces.types.Artist
import ch.vitomaiocchi.navidromeclient.interfaces.types.Playlist
import ch.vitomaiocchi.navidromeclient.interfaces.types.SearchResult
import ch.vitomaiocchi.navidromeclient.interfaces.types.SortOrder
import ch.vitomaiocchi.navidromeclient.interfaces.types.SortType
import ch.vitomaiocchi.navidromeclient.interfaces.types.Track
import ch.vitomaiocchi.navidromeclient.interfaces.types.TrackList
import ch.vitomaiocchi.navidromeclient.interfaces.types.TrackListItem
import ch.vitomaiocchi.navidromeclient.mediaLibrary.backend.BackendAPI
import ch.vitomaiocchi.navidromeclient.mediaLibrary.backend.DefaultBackendAPI
import ch.vitomaiocchi.navidromeclient.mediaLibrary.local.MusicDatabase
import ch.vitomaiocchi.navidromeclient.mediaLibrary.local.toDomain
import ch.vitomaiocchi.navidromeclient.mediaLibrary.local.toEntity
import ch.vitomaiocchi.navidromeclient.mediaLibrary.network.navidrome.Navidrome
import ch.vitomaiocchi.navidromeclient.mediaLibrary.network.subsonic.Subsonic
import ch.vitomaiocchi.navidromeclient.mediaLibrary.paging.AlbumListScope
import ch.vitomaiocchi.navidromeclient.mediaLibrary.paging.ArtistListScope
import ch.vitomaiocchi.navidromeclient.mediaLibrary.paging.PAGE_SIZE
import ch.vitomaiocchi.navidromeclient.mediaLibrary.paging.ScopedRemoteMediator
import ch.vitomaiocchi.navidromeclient.mediaLibrary.paging.SearchPagingSource
import ch.vitomaiocchi.navidromeclient.mediaLibrary.tracklist.TrackListLoader
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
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
@OptIn(ExperimentalPagingApi::class)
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

    // --- Tracklists (TrackListItem lists) ---

    override fun getTracks(trackList: TrackList): Flow<List<TrackListItem>> {
        val source = loader.source(trackList) ?: return flowOf(emptyList())
        return loader.observe(source)
            .onStart { workScope.launch { runCatching { loader.refresh(source) } } }
    }

    // --- Paged collections ---

    override fun getAlbums(sortType: SortType, sortOrder: SortOrder): Flow<PagingData<Album>> {
        val collection = AlbumListScope(backend, db, sortType, sortOrder)
        return pager(collection::pagingSource, ScopedRemoteMediator(collection))
            .onStart { workScope.launch { runCatching { collection.refresh() } } }
            .map { data -> data.map { it.toDomain() } }
            .cachedIn(workScope)
    }

    override fun getArtists(sortType: SortType, sortOrder: SortOrder): Flow<PagingData<Artist>> {
        val collection = ArtistListScope(backend, db, sortType, sortOrder)
        return pager(collection::pagingSource, ScopedRemoteMediator(collection))
            .onStart { workScope.launch { runCatching { collection.refresh() } } }
            .map { data -> data.map { it.toDomain() } }
            .cachedIn(workScope)
    }

    override fun search(query: String): Flow<PagingData<SearchResult>> {
        val trimmed = query.trim()
        if (trimmed.length < MIN_SEARCH_LENGTH) return flowOf(PagingData.empty())
        return pager({ SearchPagingSource(backend, trimmed) }, remoteMediator = null).cachedIn(workScope)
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

    /**
     * [pagingSourceFactory] is called once per generation - on start, and again
     * whenever the previous source is invalidated (a Room write, a refresh).
     * It must build a *new* source each time: returning a captured instance is
     * rejected by Pager ("was re-used when Pager expected to create a new
     * instance") and kills the process on the first invalidation, which is what
     * a cache-first read provokes within seconds of launch.
     */
    private fun <T : Any> pager(
        pagingSourceFactory: () -> androidx.paging.PagingSource<Int, T>,
        remoteMediator: androidx.paging.RemoteMediator<Int, T>?,
    ): Flow<PagingData<T>> = Pager(
        config = PagingConfig(
            pageSize = PAGE_SIZE,
            initialLoadSize = PAGE_SIZE,
            enablePlaceholders = false,
        ),
        remoteMediator = remoteMediator,
        pagingSourceFactory = pagingSourceFactory,
    ).flow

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
    }
}
