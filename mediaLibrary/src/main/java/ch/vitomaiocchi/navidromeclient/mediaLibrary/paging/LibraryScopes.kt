package ch.vitomaiocchi.navidromeclient.mediaLibrary.paging

import androidx.room.withTransaction
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.Entry
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.LazyList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortOrder
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortType
import ch.vitomaiocchi.navidromeclient.mediaLibrary.backend.BackendAPI
import ch.vitomaiocchi.navidromeclient.mediaLibrary.backend.Page
import ch.vitomaiocchi.navidromeclient.mediaLibrary.lazy.LambdaLazyList
import ch.vitomaiocchi.navidromeclient.mediaLibrary.local.AlbumEntity
import ch.vitomaiocchi.navidromeclient.mediaLibrary.local.AlbumListEntryEntity
import ch.vitomaiocchi.navidromeclient.mediaLibrary.local.AlbumListMetaEntity
import ch.vitomaiocchi.navidromeclient.mediaLibrary.local.ArtistEntity
import ch.vitomaiocchi.navidromeclient.mediaLibrary.local.ArtistListEntryEntity
import ch.vitomaiocchi.navidromeclient.mediaLibrary.local.ArtistListMetaEntity
import ch.vitomaiocchi.navidromeclient.mediaLibrary.local.MusicDatabase
import ch.vitomaiocchi.navidromeclient.mediaLibrary.local.toEntity
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal const val PAGE_SIZE = 50

/**
 * A server-sorted collection mirrored into Room.
 *
 * Reads are cache-first per page: [window] only talks to the server for the
 * page-aligned slices it does not already hold, so a read stays offline-safe and
 * a page that is already cached never costs a request.
 *
 * [total] is the server's own count for the scope. It is cached beside the rows
 * because the paging source needs the collection's length before it has every
 * page: that is what lets the grid scroll into albums that are still on the way
 * instead of stopping at the last fetched page.
 */
internal interface PagedCollection<T : Any> {
    val key: String

    /** Advances after [refresh] rewrote the cached order, so a live source re-reads. */
    val version: StateFlow<Long>

    /** Server-side length of the scope, or 0 while it has never been seen. */
    suspend fun total(): Int

    /** Cache-first slice [offset, offset + size), fetching the pages it is missing. */
    suspend fun window(offset: Int, size: Int): List<T>

    /** Re-reads offset 0 and replaces the cached order. Errors propagate. */
    suspend fun refresh()
}

/**
 * Per-scope state that outlives a single collection instance. A collected paging
 * source and a later `refreshAlbums` call build *different* instances, so the
 * signal that tells a source its cache changed has to live outside both. The
 * lock keeps a background refresh from interleaving its writes with a page fetch
 * of the same scope.
 */
internal object ScopeSignals {
    private val versions = ConcurrentHashMap<String, MutableStateFlow<Long>>()
    private val locks = ConcurrentHashMap<String, Mutex>()

    /**
     * The scope's current version, starting at 0. A refresh advances it, and
     * because it is a state rather than an event, a collector that subscribes
     * after the refresh still sees the advance instead of missing it.
     */
    fun version(key: String): StateFlow<Long> = mutableVersion(key)

    fun bump(key: String) {
        mutableVersion(key).update { it + 1 }
    }

    private fun mutableVersion(key: String): MutableStateFlow<Long> =
        versions.getOrPut(key) { MutableStateFlow(0L) }

    fun lock(key: String): Mutex = locks.getOrPut(key) { Mutex() }
}

/**
 * How a concrete collection moves between the wire and Room. Implemented
 * per entity type; [ScopedCollection] owns the paging policy.
 */
internal interface PageStore<T : Any> {
    suspend fun slice(scopeKey: String, offset: Int, size: Int): List<T>
    suspend fun cachedCount(scopeKey: String, from: Int, to: Int): Int
    suspend fun total(scopeKey: String): Int?
    suspend fun setTotal(scopeKey: String, total: Int)

    /** Writes a fetched page at [offset] without touching the rest of the scope. */
    suspend fun write(scopeKey: String, offset: Int, items: List<T>)

    /** Rewrites the scope's head at offset 0 and drops everything after it. */
    suspend fun replace(scopeKey: String, items: List<T>)
}

internal class ScopedCollection<T : Any>(
    override val key: String,
    private val fetchPage: suspend (offset: Int, size: Int) -> Page<T>,
    private val store: PageStore<T>,
) : PagedCollection<T> {

    override val version: StateFlow<Long> = ScopeSignals.version(key)
    private val mutex = ScopeSignals.lock(key)

    override suspend fun total(): Int = store.total(key) ?: 0

    override suspend fun window(offset: Int, size: Int): List<T> {
        if (offset < 0 || size <= 0) return emptyList()
        var failure: Throwable? = null
        val slice = mutex.withLock {
            val known = store.total(key)
            val end = if (known != null) minOf(offset + size, known) else offset + size
            if (end <= offset) return@withLock emptyList()
            failure = fetchMissing(offset, end)
            store.slice(key, offset, end - offset)
        }
        // A page that could not be fetched is only an error when there was
        // nothing cached to fall back on; otherwise the cached part is served.
        if (slice.isEmpty() && failure != null) throw failure!!
        return slice
    }

    override suspend fun refresh() {
        mutex.withLock {
            val page = fetchPage(0, PAGE_SIZE)
            store.replace(key, page.items)
            val total = page.total ?: store.total(key) ?: if (page.items.size < PAGE_SIZE) page.items.size else null
            if (total != null) store.setTotal(key, total)
        }
        ScopeSignals.bump(key)
    }

    /**
     * Fetches the page-aligned slices of [offset, end) that are not cached yet.
     * Returns the first failure, or null when the range is covered (or the
     * server's data ended before it).
     */
    private suspend fun fetchMissing(offset: Int, end: Int): Throwable? {
        var start = (offset / PAGE_SIZE) * PAGE_SIZE
        while (start < end) {
            val known = store.total(key)
            if (known != null && start >= known) return null
            val stop = minOf(start + PAGE_SIZE, end, known ?: Int.MAX_VALUE)
            if (store.cachedCount(key, start, stop) < stop - start) {
                val fetched = try {
                    fetchPage(start, PAGE_SIZE)
                } catch (e: Exception) {
                    return e
                }
                if (fetched.items.isEmpty()) return null
                store.write(key, start, fetched.items)
                fetched.total?.let { store.setTotal(key, it) }
                if (fetched.items.size < PAGE_SIZE) return null
            }
            start += PAGE_SIZE
        }
        return null
    }
}

internal class AlbumListScope(
    backend: BackendAPI,
    db: MusicDatabase,
    sortType: SortType,
    sortOrder: SortOrder,
) : PagedCollection<AlbumEntity> by ScopedCollection(
    key = "albums:$sortType:$sortOrder",
    fetchPage = { offset, size ->
        backend.albumsPage(sortType, sortOrder, offset, size)
            .let { Page(it.items.map { album -> album.toEntity() }, it.total) }
    },
    store = AlbumPageStore(db),
)

internal class ArtistListScope(
    backend: BackendAPI,
    db: MusicDatabase,
    sortType: SortType,
    sortOrder: SortOrder,
) : PagedCollection<ArtistEntity> by ScopedCollection(
    key = "artists:$sortType:$sortOrder",
    fetchPage = { offset, size ->
        backend.artistsPage(sortType, sortOrder, offset, size)
            .let { Page(it.items.map { artist -> artist.toEntity() }, it.total) }
    },
    store = ArtistPageStore(db),
)

private class AlbumPageStore(private val db: MusicDatabase) : PageStore<AlbumEntity> {
    override suspend fun slice(scopeKey: String, offset: Int, size: Int): List<AlbumEntity> =
        db.albumDao().slice(scopeKey, offset, size)

    override suspend fun cachedCount(scopeKey: String, from: Int, to: Int): Int =
        db.albumDao().countEntriesIn(scopeKey, from, to)

    override suspend fun total(scopeKey: String): Int? = db.albumListDao().total(scopeKey)

    override suspend fun setTotal(scopeKey: String, total: Int) =
        db.albumListDao().setTotal(AlbumListMetaEntity(scopeKey, total))

    override suspend fun write(scopeKey: String, offset: Int, items: List<AlbumEntity>) = db.withTransaction {
        db.albumDao().upsert(items)
        db.albumListDao().upsert(items.mapIndexed { i, album -> AlbumListEntryEntity(scopeKey, offset + i, album.id) })
    }

    override suspend fun replace(scopeKey: String, items: List<AlbumEntity>) = db.withTransaction {
        if (items.isNotEmpty()) db.albumDao().upsert(items)
        db.albumListDao().deleteFrom(scopeKey, items.size)
        db.albumListDao().upsert(items.mapIndexed { i, album -> AlbumListEntryEntity(scopeKey, i, album.id) })
    }
}

private class ArtistPageStore(private val db: MusicDatabase) : PageStore<ArtistEntity> {
    override suspend fun slice(scopeKey: String, offset: Int, size: Int): List<ArtistEntity> =
        db.artistDao().slice(scopeKey, offset, size)

    override suspend fun cachedCount(scopeKey: String, from: Int, to: Int): Int =
        db.artistDao().countEntriesIn(scopeKey, from, to)

    override suspend fun total(scopeKey: String): Int? = db.artistListDao().total(scopeKey)

    override suspend fun setTotal(scopeKey: String, total: Int) =
        db.artistListDao().setTotal(ArtistListMetaEntity(scopeKey, total))

    override suspend fun write(scopeKey: String, offset: Int, items: List<ArtistEntity>) = db.withTransaction {
        db.artistDao().upsert(items)
        db.artistListDao().upsert(items.mapIndexed { i, artist -> ArtistListEntryEntity(scopeKey, offset + i, artist.id) })
    }

    override suspend fun replace(scopeKey: String, items: List<ArtistEntity>) = db.withTransaction {
        if (items.isNotEmpty()) db.artistDao().upsert(items)
        db.artistListDao().deleteFrom(scopeKey, items.size)
        db.artistListDao().upsert(items.mapIndexed { i, artist -> ArtistListEntryEntity(scopeKey, i, artist.id) })
    }
}

/**
 * The collection as a [LazyList]: the length the server reported, and a row that
 * reads its page the first time something looks at it. A refresh rewrites the
 * cached order and the flow re-emits, so the length and the rows follow it.
 */
internal fun <T : Any, R : Any> PagedCollection<T>.asLazyList(map: (T) -> R): Flow<LazyList<R>> = flow {
    // Read the version before the list, so a refresh that lands while the first
    // list is being built is seen here rather than lost between the two.
    val seen = version.value
    emit(lazyListOf(map))
    version.collect { current ->
        if (current != seen) emit(lazyListOf(map))
    }
}

private suspend fun <T : Any, R : Any> PagedCollection<T>.lazyListOf(map: (T) -> R): LazyList<R> =
    LambdaLazyList(total()) { index ->
        object : Entry<R> {
            // The row, once its page has been read. Held here so [peek] can hand
            // it back without another read, and so a row is mapped exactly once.
            @Volatile
            private var cached: R? = null

            override fun peek(): R? = cached

            override fun observe(): Flow<R?> = flow {
                // Nothing read yet: emit the placeholder until the page lands.
                emit(cached)
                if (cached == null) {
                    cached = runCatching { window(index, 1) }.getOrNull()?.firstOrNull()?.let(map)
                    emit(cached)
                }
            }.distinctUntilChanged()
        }
    }
