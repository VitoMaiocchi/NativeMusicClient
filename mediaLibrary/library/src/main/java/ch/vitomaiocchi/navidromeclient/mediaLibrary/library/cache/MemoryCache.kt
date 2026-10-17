package ch.vitomaiocchi.navidromeclient.mediaLibrary.library.cache

import ch.vitomaiocchi.navidromeclient.mediaLibrary.library.util.RemotePage
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/**
 * One cache per possible request. A paginated request keeps a [PagedMemory]; a
 * whole list or a single row keeps a [SimpleMemory]. Keying by the request means
 * the state outlives the per-read objects built to name it, and two readers of
 * the same request share one dispatch.
 *
 * The cache owns the scope the two sources are dispatched on, so a fill outlives
 * the reader that asked for it and a page is fetched exactly once.
 */
internal class MemoryCache(
    val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) {

    private val paged = ConcurrentHashMap<String, PagedMemory<*>>()
    private val simple = ConcurrentHashMap<String, SimpleMemory<*>>()

    @Suppress("UNCHECKED_CAST")
    fun <T : Any> paged(
        key: String,
        localPage: suspend (offset: Int, size: Int) -> List<T>,
        localSize: suspend () -> Int,
        remotePage: suspend (offset: Int, size: Int) -> RemotePage<T>?,
        storeLocal: suspend (List<T>) -> Unit,
        detail: Boolean = false,
        onRemote: suspend () -> Unit = {},
    ): PagedMemory<T> = paged.getOrPut(key) {
        PagedMemory(key, scope, localPage, localSize, remotePage, storeLocal, detail, onRemote)
    } as PagedMemory<T>

    @Suppress("UNCHECKED_CAST")
    fun <T : Any> simple(
        key: String,
        local: suspend () -> List<T>,
        remote: suspend () -> List<T>,
        onRemote: suspend () -> Unit = {},
        store: suspend (List<T>) -> Unit,
    ): SimpleMemory<T> = simple.getOrPut(key) {
        SimpleMemory(scope, local, remote, onRemote, store)
    } as SimpleMemory<T>
}
