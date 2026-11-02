/*
Type III File
This file is completly AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
Adapts a PagedMemory into a LazyList whose length is known immediately and whose rows are resolved on first access.
*/

package ch.vitomaiocchi.navidromeclient.mediaLibrary.library.complex.paging

import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.Entry
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.LazyList
import ch.vitomaiocchi.navidromeclient.mediaLibrary.library.cache.PagedMemory
import ch.vitomaiocchi.navidromeclient.mediaLibrary.library.complex.lazy.LambdaLazyList
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow

internal fun <T : Any, R : Any> PagedMemory<T>.asLazyList(map: (T) -> R): Flow<LazyList<R>> = flow {
    val seen = version.value
    emit(lazyListOf(map))
    version.collect { current ->
        if (current != seen) emit(lazyListOf(map))
    }
}

private suspend fun <T : Any, R : Any> PagedMemory<T>.lazyListOf(map: (T) -> R): LazyList<R> =
    LambdaLazyList(total()) { index ->
        object : Entry<R> {
            @Volatile
            private var cached: R? = null

            override fun peek(): R? = cached

            override fun observe(): Flow<R?> = flow {
                emit(cached)
                if (cached == null) {
                    cached = runCatching { read(index, 1) }.getOrNull()?.firstOrNull()?.let(map)
                    emit(cached)
                }
            }.distinctUntilChanged()
        }
    }
