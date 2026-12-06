/*
Type III File
This file is completly AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
Adapts a PagedMemory into a LazyList whose length is known immediately, whose rows are resolved on first collection and whose peek never loads anything.
*/

package ch.vitomaiocchi.navidromeclient.mediaLibrary.library.complex.paging

import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.Entry
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.LazyList
import ch.vitomaiocchi.navidromeclient.mediaLibrary.library.cache.PagedMemory
import ch.vitomaiocchi.navidromeclient.mediaLibrary.library.complex.lazy.LambdaLazyList
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch

internal fun <T : Any, R : Any> PagedMemory<T>.asLazyList(
    map: (T) -> R,
    refreshOnCollect: suspend () -> Unit = {},
): Flow<LazyList<R>> = channelFlow {
    var seen = version.value
    send(build(map))
    launch {
        try {
            refreshOnCollect()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
        }
    }
    version.collect { current ->
        if (current == seen) return@collect
        seen = current
        send(build(map))
    }
}.flowOn(Dispatchers.IO)

private suspend fun <T : Any, R : Any> PagedMemory<T>.build(map: (T) -> R): LazyList<R> {
    val size = knownTotal() ?: total()
    return LambdaLazyList(size) { index -> PagedEntry(index, map, this) }
}

private class PagedEntry<T : Any, R : Any>(
    private val index: Int,
    private val map: (T) -> R,
    private val memory: PagedMemory<T>,
) : Entry<R> {

    @Volatile
    private var value: R? = null

    override fun peek(): R? {
        value?.let { return it }
        val row = memory.peek(index) ?: return null
        return map(row).also { value = it }
    }

    override fun observe(): Flow<R?> {
        peek()?.let { return flowOf(it) }
        return flow {
            emit(null)
            val row = memory.itemAt(index) ?: return@flow
            val mapped = map(row)
            value = mapped
            emit(mapped)
        }.distinctUntilChanged().flowOn(Dispatchers.IO)
    }
}
