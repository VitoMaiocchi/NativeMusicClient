package ch.vitomaiocchi.navidromeclient.mediaLibrary.library.complex.paging

import kotlinx.coroutines.flow.StateFlow

internal const val PAGE_SIZE = 50

/**
 * A server-sorted collection mirrored into the cache.
 *
 * Reads are cache-first per page: [window] only calls the server for the
 * page-aligned slices it does not already hold, so a read stays offline-safe and
 * a page that is already cached never costs a request.
 */
internal interface PagedCollection<T : Any> {
    val key: String

    /** Advances after [refresh] rewrote the cached order, so a live source re-reads. */
    val version: StateFlow<Long>

    /** The list's length: the server's count once known, the cached count until then. */
    suspend fun total(): Int

    /** Cache-first slice [offset, offset + size), fetching the pages it is missing. */
    suspend fun window(offset: Int, size: Int): List<T>

    /** Re-reads offset 0 and replaces the cached head. Errors propagate. */
    suspend fun refresh()
}
