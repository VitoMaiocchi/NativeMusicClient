package ch.vitomaiocchi.navidromeclient.dummy

import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.Entry
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.LazyList
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/**
 * A [LazyList] over fixed in-memory values: the whole list is known, so a row is
 * its value and nothing has to be read for it. Entries are handed back per index
 * so the same row keeps the same handle.
 */
internal class DummyLazyList<T>(private val items: List<T>) : LazyList<T> {

    private val entries = HashMap<Int, Entry<T>>()

    override val size: Int get() = items.size

    override fun get(index: Int): Entry<T> {
        require(index in items.indices) { "index $index out of bounds (size ${items.size})" }
        return entries.getOrPut(index) { valueOf(items[index]) }
    }

    override fun slice(from: Int, count: Int): LazyList<T> {
        val start = from.coerceIn(0, items.size)
        val end = (start + count.coerceAtLeast(0)).coerceIn(start, items.size)
        return DummyLazyList(items.subList(start, end))
    }
}

internal fun <T> dummyLazyList(items: List<T>): LazyList<T> = DummyLazyList(items)

internal fun <T> valueOf(value: T): Entry<T> = object : Entry<T> {
    // Dummy data is all in memory, so the row is always already known.
    override fun peek(): T = value
    override fun observe(): Flow<T?> = flowOf(value)
}
