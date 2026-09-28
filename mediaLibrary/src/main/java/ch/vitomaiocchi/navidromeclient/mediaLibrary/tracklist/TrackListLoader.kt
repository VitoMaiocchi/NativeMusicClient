package ch.vitomaiocchi.navidromeclient.mediaLibrary.tracklist
import androidx.room.withTransaction
import ch.vitomaiocchi.navidromeclient.interfaces.types.SortOrder
import ch.vitomaiocchi.navidromeclient.interfaces.types.SortType
import ch.vitomaiocchi.navidromeclient.interfaces.types.TrackList
import ch.vitomaiocchi.navidromeclient.interfaces.types.TrackListItem
import ch.vitomaiocchi.navidromeclient.mediaLibrary.local.MusicDatabase
import ch.vitomaiocchi.navidromeclient.mediaLibrary.local.TrackListEntryEntity
import ch.vitomaiocchi.navidromeclient.mediaLibrary.local.TrackListMetaEntity
import ch.vitomaiocchi.navidromeclient.mediaLibrary.local.toEntity
import ch.vitomaiocchi.navidromeclient.mediaLibrary.paging.PAGE_SIZE
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Owns the tracklist read model: a `scope -> ordered membership` map in Room,
 * plus lazy page loading for the library list.
 */
internal class TrackListLoader(
    private val backend: ch.vitomaiocchi.navidromeclient.mediaLibrary.backend.BackendAPI,
    private val db: MusicDatabase,
) {
    private val mutex = Mutex()

    fun source(trackList: TrackList): TrackListSource? = when (trackList) {
        is TrackList.Album -> AlbumTrackListSource(backend, trackList.albumId)
        is TrackList.Playlist -> PlaylistTrackListSource(backend, trackList.playlistId)
        is TrackList.Library -> LibraryTrackListSource(backend, trackList.sortType, trackList.sortOrder)
        // The starred list is the library's STARRED_DATE collection, newest first.
        TrackList.Starred -> LibraryTrackListSource(backend, SortType.STARRED_DATE, SortOrder.DESCENDING)
        TrackList.Empty -> null
    }

    fun observe(source: TrackListSource): Flow<List<TrackListItem>> {
        val dao = db.trackListDao()
        return combine(dao.observeMeta(source.key), dao.observeEntries(source.key)) { meta, entries ->
            val byPosition = entries.associate { it.position to it.trackId }
            val size = maxOf(meta?.total ?: 0, (byPosition.keys.maxOrNull() ?: -1) + 1)
            List(size) { position ->
                TrackListItemImpl(position, byPosition[position], source, this, db)
            }
        }
    }

    suspend fun refresh(source: TrackListSource) = mutex.withLock {
        load(source, page = 0, replace = true)
    }

    suspend fun ensurePage(source: TrackListSource, page: Int) {
        if (pageLoaded(source.key, page)) return
        mutex.withLock {
            if (pageLoaded(source.key, page)) return@withLock
            load(source, page, replace = false)
        }
    }

    private suspend fun pageLoaded(scopeKey: String, page: Int): Boolean =
        db.trackListDao().trackIdAt(scopeKey, page * PAGE_SIZE) != null

    private suspend fun load(source: TrackListSource, page: Int, replace: Boolean) {
        val offset = page * PAGE_SIZE
        val result = source.page(offset, PAGE_SIZE)
        db.withTransaction {
            if (result.items.isNotEmpty()) db.trackDao().upsert(result.items.map { it.toEntity() })
            if (replace) db.trackListDao().deleteEntriesFrom(source.key, offset + result.items.size)
            if (result.items.isNotEmpty()) {
                db.trackListDao().upsertEntries(
                    result.items.mapIndexed { i, track -> TrackListEntryEntity(source.key, offset + i, track.id) },
                )
            }
            val total = result.total ?: maxOf(
                db.trackListDao().meta(source.key)?.total ?: 0,
                offset + result.items.size,
            )
            db.trackListDao().setMeta(TrackListMetaEntity(source.key, total))
        }
    }
}
