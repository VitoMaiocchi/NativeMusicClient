/*
Type III File
This file is completely AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
Small thread-safe access-order LRU map used for item and list state caches.
*/

package ch.vitomaiocchi.navidromeclient.mediaLibrary.library

internal class LruCacheMap<K : Any, V : Any>(private val maxSize: Int) {
    private val lock = Any()
    private val map = object : LinkedHashMap<K, V>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<K, V>?): Boolean =
            size > maxSize
    }

    fun get(key: K): V? = synchronized(lock) { map[key] }

    fun putIfChanged(key: K, value: V): V = synchronized(lock) {
        val old = map[key]
        if (old != null && old == value) {
            old
        } else {
            map[key] = value
            value
        }
    }

    fun getOrPut(key: K, factory: () -> V): V = synchronized(lock) {
        map[key] ?: factory().also { map[key] = it }
    }

    fun values(): List<V> = synchronized(lock) { map.values.toList() }
}
