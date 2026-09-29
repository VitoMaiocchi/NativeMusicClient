package ch.vitomaiocchi.navidromeclient.mediaLibrary.library.tracklist

import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.LazyList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.TrackList
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.LocalLibrary
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.RemoteLibrary
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibTrack
import ch.vitomaiocchi.navidromeclient.mediaLibrary.library.lazy.LambdaLazyList
import ch.vitomaiocchi.navidromeclient.mediaLibrary.library.paging.PAGE_SIZE
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Owns the tracklist read model: a `scope -> ordered membership` map in the
 * cache, plus lazy page loading for the library list.
 *
 * The lazy page load is part of a read: a row calls [ensurePage] from the
 * collector it is rendered in, so a failure there (an offline device, a server
 * that dropped) must leave the row unresolved, never throw at the caller.
 * Explicit [refresh] is the opposite - it is a user action and propagates.
 */
class TrackListLoader(
    private val remote: RemoteLibrary,
    private val local: LocalLibrary,
) {
    private val mutex = Mutex()

    /** Pages a read already tried and could not fetch, so scrolling does not retry. */
    private val failedPages = ConcurrentHashMap.newKeySet<PageRef>()

    fun source(trackList: TrackList): TrackListSource? = when (trackList) {
        is TrackList.Album -> AlbumTrackListSource(remote, trackList.albumId)
        is TrackList.Playlist -> PlaylistTrackListSource(remote, trackList.playlistId)
        is TrackList.Library -> LibraryTrackListSource(remote, trackList.sortType, trackList.sortOrder)
        TrackList.Empty -> null
    }

    fun observe(source: TrackListSource): Flow<LazyList<LibTrack>> {
        val loader = this
        return combine(
            local.observeTrackListMeta(source.key),
            local.observeTrackListEntries(source.key),
        ) { meta, entries ->
            val byPosition = entries.associate { it.position to it.trackId }
            val size = maxOf(meta ?: 0, (byPosition.keys.maxOrNull() ?: -1) + 1)
            LambdaLazyList(size) { position ->
                TrackEntryImpl(position, byPosition[position], source, loader, local)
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
        local.trackIdAt(scopeKey, page * PAGE_SIZE) != null

    private suspend fun load(source: TrackListSource, page: Int, replace: Boolean) {
        val offset = page * PAGE_SIZE
        val result = source.page(offset, PAGE_SIZE)
        local.saveTrackListPage(source.key, offset, result.items, result.total, replace)
    }

    private data class PageRef(val scopeKey: String, val page: Int)
}
