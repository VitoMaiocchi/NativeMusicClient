/*
Type III File
This file is completly AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
A registry of in-memory caches keyed by request. It hands out paged or simple caches so repeated reads of the same request share state.
*/

package ch.vitomaiocchi.navidromeclient.mediaLibrary.library.cache

import ch.vitomaiocchi.navidromeclient.mediaLibrary.library.util.RemotePage
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

internal class MemoryCache(
    val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) {

    private val paged = ConcurrentHashMap<String, PagedMemory<*>>()
    private val simple = ConcurrentHashMap<String, SimpleMemory<*>>()

    @Suppress("UNCHECKED_CAST")
    fun <T : Any> paged(
        key: String,
        localPage: suspend (offset: Int, size: Int) -> List<T>,
        localSize: suspend () -> Int,
        remotePage: suspend (offset: Int, size: Int) -> RemotePage<T>?,
        storeLocal: suspend (List<T>) -> Unit,
        detail: Boolean = false,
        onRemote: suspend () -> Unit = {},
    ): PagedMemory<T> = paged.getOrPut(key) {
        PagedMemory(key, scope, localPage, localSize, remotePage, storeLocal, detail, onRemote)
    } as PagedMemory<T>

    @Suppress("UNCHECKED_CAST")
    fun <T : Any> simple(
        key: String,
        local: suspend () -> List<T>,
        remote: suspend () -> List<T>,
        onRemote: suspend () -> Unit = {},
        store: suspend (List<T>) -> Unit,
    ): SimpleMemory<T> = simple.getOrPut(key) {
        SimpleMemory(scope, local, remote, onRemote, store)
    } as SimpleMemory<T>
}
