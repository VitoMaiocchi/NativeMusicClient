/*
Type III File
This file is completly AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
The in-memory cache for a whole-list or single-row request. It emits local data first and replaces it when the remote answer arrives.
*/

package ch.vitomaiocchi.navidromeclient.mediaLibrary.library.cache

import ch.vitomaiocchi.navidromeclient.mediaLibrary.library.util.Page
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal class SimpleMemory<T : Any>(
    private val scope: CoroutineScope,
    private val local: suspend () -> List<T>,
    private val remote: suspend () -> List<T>,
    private val onRemote: suspend () -> Unit = {},
    private val store: suspend (List<T>) -> Unit,
) {

    private val lock = Mutex()
    private val cell = MutableStateFlow<Page<T>?>(null)

    private var fillJob: Deferred<*>? = null

    private var answer: List<T>? = null

    private var epoch = 0L

    fun flow(): Flow<List<T>> = flow {
        fill()
        emitAll(cell.filterNotNull().map { it.items }.distinctUntilChanged())
    }

    suspend fun wire(): List<T>? {
        fill().await()
        return lock.withLock { answer }
    }

    suspend fun refresh() {
        val remoteItems = attempt { remote() }.getOrNull() ?: return
        val changed = lock.withLock {
            epoch++
            answer = remoteItems
            val current = cell.value
            if (current != null && current.items == remoteItems) {
                cell.value = current.copy(remote = true)
                false
            } else {
                cell.value = Page(remoteItems, remote = true)
                true
            }
        }
        if (changed) attempt { store(remoteItems) }
        attempt { onRemote() }
    }

    private suspend fun fill(): Deferred<*> = lock.withLock {
        val running = fillJob
        if (running != null && (answer != null || !running.isCompleted)) return@withLock running
        scope.async { attempt { runFill() } }.also { fillJob = it }
    }

    private suspend fun <R> attempt(block: suspend () -> R): Result<R> = try {
        Result.success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }

    private suspend fun CoroutineScope.runFill() {
        val started = lock.withLock { epoch }
        val fromLocal = async { attempt { local() } }
        val fromRemote = async { attempt { remote() } }

        val localItems = fromLocal.await()
        lock.withLock {
            if (epoch == started && cell.value == null) {
                cell.value = Page(localItems.getOrDefault(emptyList()), local = localItems.isSuccess)
            }
        }

        fromRemote.await().getOrNull()?.let { remoteItems ->
            var changed = false
            val accepted = lock.withLock {
                if (epoch != started) return@withLock false
                answer = remoteItems
                val current = cell.value
                if (current != null && current.items == remoteItems) {
                    cell.value = current.copy(remote = true)
                } else {
                    cell.value = Page(remoteItems, remote = true)
                    changed = true
                }
                true
            }
            if (accepted) {
                if (changed) runCatching { store(remoteItems) }
                runCatching { onRemote() }
            }
        }
    }
}
