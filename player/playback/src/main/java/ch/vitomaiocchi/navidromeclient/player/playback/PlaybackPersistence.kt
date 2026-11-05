/*
Type III File
This file is completly AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
Serialises queue snapshots and playback state separately onto a background dispatcher, debouncing queue edits and conflating state writes.
*/

package ch.vitomaiocchi.navidromeclient.player.playback

import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.TrackList
import ch.vitomaiocchi.navidromeclient.player.interfaces.PlaybackStore
import kotlin.time.Duration
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal class PlaybackPersistence(
    scope: CoroutineScope,
    dispatcher: CoroutineDispatcher,
    private val store: PlaybackStore,
) {

    private val workerScope = CoroutineScope(
        scope.coroutineContext + SupervisorJob(scope.coroutineContext[Job]) + dispatcher,
    )

    private val states = Channel<StateTask>(Channel.CONFLATED)

    private val lock = Any()

    private var pendingQueue: QueueTask? = null

    private var debounceJob: Job? = null

    init {
        workerScope.launch {
            for (task in states) {
                try {
                    store.saveState(task.position, task.playWhenReady)
                } catch (e: Exception) {
                    Unit
                }
            }
        }
    }

    fun submitQueue(queue: StoredQueue, trackList: TrackList, flush: Boolean = false) {
        synchronized(lock) {
            pendingQueue = QueueTask(queue, trackList)
            if (flush) {
                flushQueue()
            } else if (debounceJob == null) {
                debounceJob = workerScope.launch {
                    delay(QUEUE_DEBOUNCE_MS)
                    synchronized(lock) { flushQueue() }
                }
            }
        }
    }

    fun submitState(position: Duration, playWhenReady: Boolean) {
        states.trySend(StateTask(position, playWhenReady))
    }

    fun close() {
        synchronized(lock) { flushQueue() }
        states.close()
    }

    private fun flushQueue() {
        val task = pendingQueue ?: return
        pendingQueue = null
        debounceJob?.cancel()
        debounceJob = null
        workerScope.launch {
            try {
                store.saveQueue(QueueCodec.encode(task.queue), task.trackList)
            } catch (e: Exception) {
                Unit
            }
        }
    }

    private data class QueueTask(
        val queue: StoredQueue,
        val trackList: TrackList,
    )

    private data class StateTask(
        val position: Duration,
        val playWhenReady: Boolean,
    )

    private companion object {
        const val QUEUE_DEBOUNCE_MS = 500L
    }
}

