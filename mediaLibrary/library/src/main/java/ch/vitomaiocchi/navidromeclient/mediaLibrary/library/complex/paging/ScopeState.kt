package ch.vitomaiocchi.navidromeclient.mediaLibrary.library.complex.paging

import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex

/**
 * Per-scope state that outlives a single collection instance. A collected list
 * and a later refresh call build *different* instances, so the paging bookkeeping
 * (the server total, the pages held, the version signal) has to live outside
 * both. One lock per scope keeps a background refresh from interleaving its
 * writes with a page fetch of the same scope.
 */
internal class ScopeState {
    val version = MutableStateFlow(0L)
    val lock = Mutex()

    @Volatile
    var total: Int? = null

    /**
     * The pages the server handed over, keyed by page number and held in the
     * order it sent them. A page that is absent was never fetched - or was
     * dropped by a refresh - and is the only case a read has to consult the
     * cache on its own. Untyped because one scope only ever holds one row type.
     */
    val pages = HashMap<Int, List<*>>()

    /** Pages a read already tried and could not fetch, so scrolling does not retry. */
    val failedPages = HashSet<Int>()
}

/**
 * The [ScopeState] of every scope, so the bookkeeping survives the collection
 * instances a caller builds per read.
 */
internal object ScopeSignals {
    private val states = ConcurrentHashMap<String, ScopeState>()

    fun of(key: String): ScopeState = states.getOrPut(key) { ScopeState() }

    fun bump(key: String) {
        of(key).version.update { it + 1 }
    }
}
