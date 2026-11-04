/*
Type III File
This file is completly AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
Serialises queue snapshots onto a background dispatcher, conflating saves and reusing the encoded queue until its revision changes.
*/

package ch.vitomaiocchi.navidromeclient.player.playback

import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.TrackList
import ch.vitomaiocchi.navidromeclient.player.interfaces.PlaybackStore
import ch.vitomaiocchi.navidromeclient.player.interfaces.types.StoredPlayback
import kotlin.time.Duration
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch

internal class PlaybackPersistence(
    scope: CoroutineScope,
    dispatcher: CoroutineDispatcher,
    private val store: PlaybackStore,
) {

    private val channel = Channel<SaveTask>(Channel.CONFLATED)

    private val job: Job = CoroutineScope(
        scope.coroutineContext + SupervisorJob(scope.coroutineContext[Job]) + dispatcher,
    ).launch {
        var encodedRevision = -1L
        var encoded = ""
        for (task in channel) {
            val text = if (task.revision == encodedRevision) {
                encoded
            } else {
                QueueCodec.encode(task.queue).also {
                    encoded = it
                    encodedRevision = task.revision
                }
            }
            try {
                store.save(
                    StoredPlayback(
                        queue = text,
                        trackList = task.trackList,
                        position = task.position,
                        playWhenReady = task.playWhenReady,
                    ),
                )
            } catch (e: Exception) {
                Unit
            }
        }
    }

    fun submit(
        revision: Long,
        queue: StoredQueue,
        trackList: TrackList,
        position: Duration,
        playWhenReady: Boolean,
    ) {
        channel.trySend(SaveTask(revision, queue, trackList, position, playWhenReady))
    }

    fun close() {
        channel.close()
    }

    private data class SaveTask(
        val revision: Long,
        val queue: StoredQueue,
        val trackList: TrackList,
        val position: Duration,
        val playWhenReady: Boolean,
    )
}
