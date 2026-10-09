package ch.vitomaiocchi.navidromeclient.mediaLibrary.library.cache

import ch.vitomaiocchi.navidromeclient.mediaLibrary.library.util.Page
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * The memory cache of one whole-list or single-row request: a single [Page]. A
 * list request holds every row; a single-row request holds one row or none.
 *
 * A miss dispatches disk and wire at once and a flag keeps a second reader from
 * dispatching again. The disk answer lands first and fills the slot; the server's
 * answer then replaces it only when it differs and is written through to disk.
 * [refresh] empties the slot.
 */
internal class SimpleMemory<T : Any>(
    private val scope: CoroutineScope,
    private val local: suspend () -> List<T>,
    private val remote: suspend () -> List<T>,
    private val store: suspend (List<T>) -> Unit,
) {

    private val lock = Mutex()
    private val cell = MutableStateFlow<Page<T>?>(null)
    private var filling = false

    fun flow(): Flow<List<T>> = flow {
        fill()
        emitAll(cell.filterNotNull().map { it.items }.distinctUntilChanged())
    }

    suspend fun refresh() {
        lock.withLock {
            cell.value = null
            filling = false
        }
        val remoteItems = remote()
        cell.value = Page(remoteItems, remote = true)
        store(remoteItems)
    }

    private fun fill() {
        if (cell.value != null) return
        scope.launch {
            val start = lock.withLock {
                if (cell.value != null || filling) false else { filling = true; true }
            }
            if (!start) return@launch
            try {
                val fromLocal = async { runCatching { local() } }
                val fromRemote = async { runCatching { remote() } }

                val localItems = fromLocal.await()
                lock.withLock {
                    if (cell.value == null) {
                        cell.value = Page(localItems.getOrDefault(emptyList()), local = localItems.isSuccess)
                    }
                }

                fromRemote.await().getOrNull()?.let { remoteItems ->
                    val current = cell.value
                    if (current == null || current.items != remoteItems) {
                        cell.value = Page(remoteItems, remote = true)
                        runCatching { store(remoteItems) }
                    } else {
                        cell.value = current.copy(remote = true)
                    }
                }
            } finally {
                lock.withLock { filling = false }
            }
        }
    }
}
