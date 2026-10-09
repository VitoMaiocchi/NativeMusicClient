package ch.vitomaiocchi.navidromeclient.mediaLibrary.library.complex.paging

import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.Entry
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.LazyList
import ch.vitomaiocchi.navidromeclient.mediaLibrary.library.cache.PagedMemory
import ch.vitomaiocchi.navidromeclient.mediaLibrary.library.complex.lazy.LambdaLazyList
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow

/**
 * The request as a [LazyList]: its length straight away, and a row that reads the
 * page it sits in the first time something looks at it. A refresh rewrites the
 * cached pages and the flow re-emits, so the length and the rows follow it.
 */
internal fun <T : Any, R : Any> PagedMemory<T>.asLazyList(map: (T) -> R): Flow<LazyList<R>> = flow {
    // Read the version before the list, so a refresh that lands while the first
    // list is being built is seen here rather than lost between the two.
    val seen = version.value
    emit(lazyListOf(map))
    version.collect { current ->
        if (current != seen) emit(lazyListOf(map))
    }
}

private suspend fun <T : Any, R : Any> PagedMemory<T>.lazyListOf(map: (T) -> R): LazyList<R> =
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
                    cached = runCatching { read(index, 1) }.getOrNull()?.firstOrNull()?.let(map)
                    emit(cached)
                }
            }.distinctUntilChanged()
        }
    }
