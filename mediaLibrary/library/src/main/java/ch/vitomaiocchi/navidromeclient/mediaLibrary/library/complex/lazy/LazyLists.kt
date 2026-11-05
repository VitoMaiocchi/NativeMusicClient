/*
Type III File
This file is completly AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
LazyList implementations over lists that are already resident in memory, each keeping only a bounded cache of resolved rows and exposing slices as views.
*/

package ch.vitomaiocchi.navidromeclient.mediaLibrary.library.complex.lazy

import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.Entry
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.LazyList
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf

internal class EntryCache<V>(private val capacity: Int = DEFAULT_ENTRY_CACHE) {

    private val lock = Any()

    private val entries = object : LinkedHashMap<Int, V>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Int, V>?): Boolean =
            size > capacity
    }

    fun get(index: Int, create: () -> V): V = synchronized(lock) {
        entries[index] ?: create().also { entries[index] = it }
    }
}

internal class EagerLazyList<T>(private val items: List<T>) : LazyList<T> {

    private val entries = EntryCache<Entry<T>>()

    override val size: Int get() = items.size

    override fun get(index: Int): Entry<T> {
        require(index in items.indices) { "index $index out of bounds (size ${items.size})" }
        val value = items[index]
        return entries.get(index) {
            object : Entry<T> {
                override fun peek(): T = value
                override fun observe(): Flow<T?> = flowOf(value)
            }
        }
    }

    override fun slice(from: Int, count: Int): LazyList<T> {
        val start = from.coerceIn(0, items.size)
        val end = (start + count.coerceAtLeast(0)).coerceIn(start, items.size)
        return EagerLazyList(items.subList(start, end))
    }
}

internal class MappedLazyList<S, T>(
    private val rows: List<S>,
    private val map: (S) -> T,
) : LazyList<T> {

    private val entries = EntryCache<Entry<T>>()

    override val size: Int get() = rows.size

    override fun get(index: Int): Entry<T> {
        require(index in rows.indices) { "index $index out of bounds (size ${rows.size})" }
        val row = rows[index]
        return entries.get(index) { MappedEntry(row, map) }
    }

    override fun slice(from: Int, count: Int): LazyList<T> {
        val start = from.coerceIn(0, rows.size)
        val end = (start + count.coerceAtLeast(0)).coerceIn(start, rows.size)
        return MappedLazyList(rows.subList(start, end), map)
    }
}

internal fun <T> emptyLazyList(): LazyList<T> = EagerLazyList(emptyList())

internal class LambdaLazyList<T>(
    override val size: Int,
    private val entryAt: (Int) -> Entry<T>,
) : LazyList<T> {

    private val entries = EntryCache<Entry<T>>()

    override fun get(index: Int): Entry<T> {
        require(index in 0 until size) { "index $index out of bounds (size $size)" }
        return entries.get(index) { entryAt(index) }
    }

    override fun slice(from: Int, count: Int): LazyList<T> {
        val start = from.coerceIn(0, size)
        val length = count.coerceAtLeast(0).coerceAtMost(size - start)
        if (start == 0 && length == size) return this
        return LambdaLazyList(length) { entryAt(start + it) }
    }
}

private class MappedEntry<S, T>(private val row: S, private val map: (S) -> T) : Entry<T> {

    @Volatile
    private var value: T? = null

    override fun peek(): T? {
        value?.let { return it }
        return map(row).also { value = it }
    }

    override fun observe(): Flow<T?> = flow { emit(peek()) }
}

private const val DEFAULT_ENTRY_CACHE = 512
