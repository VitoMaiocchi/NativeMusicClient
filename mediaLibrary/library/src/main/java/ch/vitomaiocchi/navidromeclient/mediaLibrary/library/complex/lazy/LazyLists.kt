package ch.vitomaiocchi.navidromeclient.mediaLibrary.library.complex.lazy

import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.Entry
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.LazyList
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/** A [LazyList] over a list that is already in memory. */
internal class EagerLazyList<T>(private val items: List<T>) : LazyList<T> {

    // Entries are handles, not values, and a caller may ask for the same row many
    // times: hand back the one it already has so a row's identity is stable.
    private val entries = HashMap<Int, Entry<T>>()

    override val size: Int get() = items.size

    override fun get(index: Int): Entry<T> {
        require(index in items.indices) { "index $index out of bounds (size ${items.size})" }
        entries[index]?.let { return it }
        val value = items[index]
        return object : Entry<T> {
            // The whole list is in memory, so the row is always already known.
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

/**
 * A [LazyList] of a known [size] whose rows are produced on demand. Only the
 * indices a caller actually asks for cost an [Entry], so a list that names a
 * hundred thousand rows stays free until something looks at one.
 */
internal class LambdaLazyList<T>(
    override val size: Int,
    private val entryAt: (Int) -> Entry<T>,
) : LazyList<T> {

    // Only the rows that have been asked for are held, so a list that names a
    // hundred thousand rows still costs the handful it has actually shown. The
    // same index hands back the same entry, which lets a caller remember on it.
    private val entries = HashMap<Int, Entry<T>>()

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
