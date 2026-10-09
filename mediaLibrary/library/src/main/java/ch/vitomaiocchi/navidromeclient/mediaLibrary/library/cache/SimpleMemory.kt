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
 * [refresh] re-reads the value and only disturbs it when it changed.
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

    /**
     * Re-reads the whole value. A value that comes back unchanged is not written
     * back and not re-emitted, so re-entering a screen whose rows are already in
     * hand costs one call and leaves every reader exactly where it was.
     */
    suspend fun refresh() {
        val remoteItems = remote()
        val current = lock.withLock { cell.value }
        if (current != null && current.items == remoteItems) {
            lock.withLock { cell.value = current.copy(remote = true) }
            return
        }
        cell.value = Page(remoteItems, remote = true)
        runCatching { store(remoteItems) }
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
