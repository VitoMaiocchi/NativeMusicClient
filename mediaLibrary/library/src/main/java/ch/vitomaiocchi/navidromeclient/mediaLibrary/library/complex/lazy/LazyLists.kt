/*
Type III File
This file is completly AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
LazyList implementations over lists that are already resident in memory.
*/

package ch.vitomaiocchi.navidromeclient.mediaLibrary.library.complex.lazy

import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.Entry
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.LazyList
import kotlinx.coroutines.flow.Flow
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.flow.flowOf

internal class EagerLazyList<T>(private val items: List<T>) : LazyList<T> {

    private val entries = ConcurrentHashMap<Int, Entry<T>>()

    override val size: Int get() = items.size

    override fun get(index: Int): Entry<T> {
        require(index in items.indices) { "index $index out of bounds (size ${items.size})" }
        entries[index]?.let { return it }
        val value = items[index]
        return object : Entry<T> {
            override fun peek(): T = value
            override fun observe(): Flow<T?> = flowOf(value)
        }.also { entries[index] = it }
    }

    override fun slice(from: Int, count: Int): LazyList<T> {
        val start = from.coerceIn(0, items.size)
        val end = (start + count.coerceAtLeast(0)).coerceIn(start, items.size)
        return EagerLazyList(items.subList(start, end))
    }
}

internal fun <T> emptyLazyList(): LazyList<T> = EagerLazyList(emptyList())

internal class LambdaLazyList<T>(
    override val size: Int,
    private val entryAt: (Int) -> Entry<T>,
) : LazyList<T> {

    private val entries = ConcurrentHashMap<Int, Entry<T>>()

    override fun get(index: Int): Entry<T> {
        require(index in 0 until size) { "index $index out of bounds (size $size)" }
        entries[index]?.let { return it }
        return entryAt(index).also { entries[index] = it }
    }

    override fun slice(from: Int, count: Int): LazyList<T> {
        val start = from.coerceIn(0, size)
        val length = count.coerceAtLeast(0).coerceAtMost(size - start)
        if (start == 0 && length == size) return this
        return LambdaLazyList(length) { entryAt(start + it) }
    }
}
