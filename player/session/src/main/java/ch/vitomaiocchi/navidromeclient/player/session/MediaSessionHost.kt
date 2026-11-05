/*
Type III File
This file is completly AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
Binds a Player to one MediaSession and keeps the session timeline in sync with playback state, queue, position and cover art.
*/

package ch.vitomaiocchi.navidromeclient.player.session

import android.app.PendingIntent
import android.content.Context
import android.os.Looper
import androidx.media3.session.MediaSession
import ch.vitomaiocchi.navidromeclient.interfaces.MediaLibrary
import ch.vitomaiocchi.navidromeclient.interfaces.Player
import ch.vitomaiocchi.navidromeclient.interfaces.types.Track
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.Queue
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.PlayerState
import ch.vitomaiocchi.navidromeclient.player.PlayerSessionService
import ch.vitomaiocchi.navidromeclient.player.interfaces.SessionHost
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

class MediaSessionHost(
    context: Context,
    private val scope: CoroutineScope,
    private val library: MediaLibrary,
) : SessionHost {

    private val appContext = context.applicationContext

    private val artwork = ArtworkMetadata(library, scope)

    private var mediaSession: MediaSession? = null

    private var syncJob: Job? = null

    private var serviceStarted = false

    override fun attach(player: Player) {
        detach(stopService = false)
        val sessionPlayer = QueueSessionPlayer(Looper.getMainLooper(), player, artwork::metadataFor)
        val session = MediaSession.Builder(appContext, sessionPlayer)
            .setId(SESSION_ID)
            .apply { sessionActivity()?.let { setSessionActivity(it) } }
            .build()
        artwork.onLoaded = { sessionPlayer.refreshTimeline() }
        mediaSession = session
        SessionRegistry.publish(session)
        syncJob = scope.launch(Dispatchers.Main.immediate) {
            launch {
                combine(
                    player.state,
                    player.currentTrack,
                    player.duration,
                    player.queue,
                    ::Snapshot,
                ).distinctUntilChanged().collect { snapshot ->
                    sessionPlayer.update(
                        snapshot.state,
                        snapshot.current,
                        snapshot.duration,
                        snapshot.queue,
                    )
                    if (snapshot.state == PlayerState.PLAYING && !serviceStarted) {
                        serviceStarted = true
                        PlayerSessionService.start(appContext)
                    }
                    if (snapshot.state == PlayerState.STOPPED) serviceStarted = false
                }
            }
            launch {
                player.position
                    .map { it.inWholeSeconds }
                    .distinctUntilChanged()
                    .collect { sessionPlayer.updatePosition(it.seconds) }
            }
        }
        scope.launch(Dispatchers.Default) { PlayerSessionService.start(appContext) }
    }

    override fun release() {
        detach(stopService = true)
    }

    private fun detach(stopService: Boolean) {
        val wasAttached = mediaSession != null
        syncJob?.cancel()
        syncJob = null
        artwork.onLoaded = null
        mediaSession?.let { session ->
            SessionRegistry.clear(session)
            session.release()
        }
        mediaSession = null
        serviceStarted = false
        if (stopService && wasAttached) PlayerSessionService.stop(appContext)
    }

    private fun sessionActivity(): PendingIntent? =
        appContext.packageManager.getLaunchIntentForPackage(appContext.packageName)?.let {
            PendingIntent.getActivity(
                appContext,
                0,
                it,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
        }

    private data class Snapshot(
        val state: PlayerState,
        val current: Track?,
        val duration: Duration,
        val queue: Queue,
    )

    private companion object {
        const val SESSION_ID = "navidrome"
    }
}
