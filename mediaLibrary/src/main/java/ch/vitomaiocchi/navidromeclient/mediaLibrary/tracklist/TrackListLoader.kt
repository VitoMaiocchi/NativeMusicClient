package ch.vitomaiocchi.navidromeclient.mediaLibrary.tracklist
import androidx.room.withTransaction
import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Track
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.LazyList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.TrackList
import ch.vitomaiocchi.navidromeclient.mediaLibrary.lazy.LambdaLazyList
import ch.vitomaiocchi.navidromeclient.mediaLibrary.local.MusicDatabase
import ch.vitomaiocchi.navidromeclient.mediaLibrary.local.TrackListEntryEntity
import ch.vitomaiocchi.navidromeclient.mediaLibrary.local.TrackListMetaEntity
import ch.vitomaiocchi.navidromeclient.mediaLibrary.local.toEntity
import ch.vitomaiocchi.navidromeclient.mediaLibrary.paging.PAGE_SIZE
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Owns the tracklist read model: a `scope -> ordered membership` map in Room,
 * plus lazy page loading for the library list.
 *
 * The lazy page load is part of a read: a row calls [ensurePage] from the
 * collector it is rendered in, so a failure there (an offline device, a server
 * that dropped) must leave the row unresolved, never throw at the caller.
 * Explicit [refresh] is the opposite - it is a user action and propagates.
 */
internal class TrackListLoader(
    private val backend: ch.vitomaiocchi.navidromeclient.mediaLibrary.backend.BackendAPI,
    private val db: MusicDatabase,
) {
    private val mutex = Mutex()

    /** Pages a read already tried and could not fetch, so scrolling does not retry. */
    private val failedPages = ConcurrentHashMap.newKeySet<PageRef>()

    fun source(trackList: TrackList): TrackListSource? = when (trackList) {
        is TrackList.Album -> AlbumTrackListSource(backend, trackList.albumId)
        is TrackList.Playlist -> PlaylistTrackListSource(backend, trackList.playlistId)
        is TrackList.Library -> LibraryTrackListSource(backend, trackList.sortType, trackList.sortOrder)
        TrackList.Empty -> null
    }

    fun observe(source: TrackListSource): Flow<LazyList<Track>> {
        val dao = db.trackListDao()
        val loader = this
        return combine(dao.observeMeta(source.key), dao.observeEntries(source.key)) { meta, entries ->
            val byPosition = entries.associate { it.position to it.trackId }
            val size = maxOf(meta?.total ?: 0, (byPosition.keys.maxOrNull() ?: -1) + 1)
            LambdaLazyList(size) { position ->
                TrackEntryImpl(position, byPosition[position], source, loader, db)
            }
        }
    }

    suspend fun refresh(source: TrackListSource) = mutex.withLock {
        load(source, page = 0, replace = true)
        // A refresh that got through means the device is back online: let the
        // pages that failed while it was away be tried again.
        failedPages.clear()
    }

    suspend fun ensurePage(source: TrackListSource, page: Int) {
        val ref = PageRef(source.key, page)
        if (ref in failedPages) return
        try {
            mutex.withLock {
                if (pageLoaded(source.key, page) || ref in failedPages) return@withLock
                load(source, page, replace = false)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Offline fallback: the page stays uncached and the row stays blank.
            failedPages += ref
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

    private data class PageRef(val scopeKey: String, val page: Int)
}
