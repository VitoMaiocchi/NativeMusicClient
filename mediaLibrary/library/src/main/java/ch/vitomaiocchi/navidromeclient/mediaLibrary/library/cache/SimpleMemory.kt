package ch.vitomaiocchi.navidromeclient.mediaLibrary.library.cache

import ch.vitomaiocchi.navidromeclient.mediaLibrary.library.util.Page
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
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
 *
 * A single detail call often carries more than the row it names - an album its
 * tracklist, an artist its albums. [onRemote] runs whenever the wire answered,
 * whether or not that row changed, so the rest of the detail reaches disk even
 * when the row an earlier list screen cached still agrees with the server.
 */
internal class SimpleMemory<T : Any>(
    private val scope: CoroutineScope,
    private val local: suspend () -> List<T>,
    private val remote: suspend () -> List<T>,
    private val onRemote: suspend () -> Unit = {},
    private val store: suspend (List<T>) -> Unit,
) {

    private val lock = Mutex()
    private val cell = MutableStateFlow<Page<T>?>(null)

    /** The one fill this request runs, so a second reader joins it, not repeats it. */
    private var fillJob: Deferred<*>? = null

    /** What the wire answered, or null while it has not answered at all. */
    private var answer: List<T>? = null

    fun flow(): Flow<List<T>> = flow {
        fill()
        emitAll(cell.filterNotNull().map { it.items }.distinctUntilChanged())
    }

    /**
     * The rows the wire answers this request with, or null when it could not
     * answer. A caller that must know *which* request the wire owns - the kind of
     * an id no table holds - waits here rather than reading the page, which the
     * disk fills first and would pass off as the wire's answer.
     */
    suspend fun wire(): List<T>? {
        fill().await()
        return lock.withLock { answer }
    }

    /**
     * Re-reads the whole value. A value that comes back unchanged is not written
     * back and not re-emitted, so re-entering a screen whose rows are already in
     * hand costs one call and leaves every reader exactly where it was.
     */
    suspend fun refresh() {
        // A refresh is often fired while offline; a call the server could not
        // answer is a non-event, never an exception the caller must guard. The
        // value already held stands.
        val remoteItems = runCatching { remote() }.getOrNull() ?: return
        val changed = lock.withLock {
            answer = remoteItems
            val current = cell.value
            if (current != null && current.items == remoteItems) {
                cell.value = current.copy(remote = true)
                false
            } else {
                cell.value = Page(remoteItems, remote = true)
                true
            }
        }
        if (changed) runCatching { store(remoteItems) }
        // The row may be unchanged while the rest of the detail is not; the wire
        // answered, so its whole payload reaches disk either way.
        runCatching { onRemote() }
    }

    /** Starts the fill unless one is running already; a later reader joins that one. */
    private suspend fun fill(): Deferred<*> = lock.withLock {
        fillJob ?: scope.async { runCatching { runFill() } }.also { fillJob = it }
    }

    private suspend fun CoroutineScope.runFill() {
        val fromLocal = async { runCatching { local() } }
        val fromRemote = async { runCatching { remote() } }

        val localItems = fromLocal.await()
        lock.withLock {
            if (cell.value == null) {
                cell.value = Page(localItems.getOrDefault(emptyList()), local = localItems.isSuccess)
            }
        }

        fromRemote.await().getOrNull()?.let { remoteItems ->
            lock.withLock { answer = remoteItems }
            val current = cell.value
            if (current == null || current.items != remoteItems) {
                cell.value = Page(remoteItems, remote = true)
                runCatching { store(remoteItems) }
            } else {
                cell.value = current.copy(remote = true)
            }
            runCatching { onRemote() }
        }
    }
}
