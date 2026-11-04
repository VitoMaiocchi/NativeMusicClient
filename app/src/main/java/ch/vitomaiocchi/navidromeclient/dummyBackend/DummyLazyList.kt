/*
Type III File
This file is completly AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
In-memory LazyList and Entry for the dummy backend. Every row is already known, so nothing is ever loaded.
*/

package ch.vitomaiocchi.navidromeclient.dummyBackend

import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.Entry
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.LazyList
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

internal class DummyLazyList<T>(private val items: List<T>) : LazyList<T> {

    override val size: Int get() = items.size

    override fun get(index: Int): Entry<T> = DummyEntry(items[index])

    override fun slice(from: Int, count: Int): LazyList<T> {
        val start = from.coerceIn(0, items.size)
        val end = (start + count.coerceAtLeast(0)).coerceAtMost(items.size)
        return DummyLazyList(items.subList(start, end))
    }
}

internal class DummyEntry<T>(private val value: T) : Entry<T> {

    override fun peek(): T = value

    override fun observe(): Flow<T> = flowOf(value)
}
