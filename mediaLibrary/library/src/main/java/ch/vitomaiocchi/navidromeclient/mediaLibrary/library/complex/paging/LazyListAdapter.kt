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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn

internal fun <T : Any, R : Any> PagedMemory<T>.asLazyList(map: (T) -> R): Flow<LazyList<R>> = flow {
    var seen = version.value
    emit(build(map))
    version.collect { current ->
        if (current == seen) return@collect
        seen = current
        emit(build(map))
    }
}

private suspend fun <T : Any, R : Any> PagedMemory<T>.build(map: (T) -> R): LazyList<R> =
    LambdaLazyList(total()) { index -> PagedEntry(index, map, this) }

private class PagedEntry<T : Any, R : Any>(
    private val index: Int,
    private val map: (T) -> R,
    private val memory: PagedMemory<T>,
) : Entry<R> {

    @Volatile
    private var value: R? = null

    override fun peek(): R? = value

    override fun observe(): Flow<R?> = flow {
        emit(value)
        if (value == null) {
            value = runCatching { memory.read(index, 1).firstOrNull()?.let(map) }.getOrNull()
            emit(value)
        }
    }.distinctUntilChanged().flowOn(Dispatchers.IO)
}
