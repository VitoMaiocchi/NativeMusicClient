package ch.vitomaiocchi.navidromeclient.interfaces.types.opaque

import kotlinx.coroutines.flow.Flow

/** Cheap, ephemeral handle to one row. Create it on demand, don't store it. A loaded value never changes. */
interface Entry<out T> {
    /** Cached value if already known, else null. Never blocks, never loads. */
    fun peek(): T?
    /** Emits the value immediately if already loaded, else null (show a placeholder) then the value. */
    fun observe(): Flow<T?>
}

/**
 * Immutable snapshot of a lazily loaded, possibly huge list.
 * Deliberately no iterator, toList(), contains() or indexOf(): each is a silent O(n).
 */
interface LazyList<out T> {
    val size: Int
    operator fun get(index: Int): Entry<T>

    /** O(1) view, e.g. "tracks 5..20 of this album". */
    fun slice(from: Int, count: Int): LazyList<T>
}