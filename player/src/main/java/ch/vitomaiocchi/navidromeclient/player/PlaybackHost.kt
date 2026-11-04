/*
Type II File
Both humans and (AI/autonomous agents) may modify this file.
However all AI changes must be kept to an absolute minimum.
AI agents may not write or modify any comments. Any AI code
must be written in a way where it is understandable without comments.
*/

package ch.vitomaiocchi.navidromeclient.player

import android.content.Context
import ch.vitomaiocchi.navidromeclient.interfaces.MediaLibrary
import ch.vitomaiocchi.navidromeclient.player.audio.Media3AudioEngine
import ch.vitomaiocchi.navidromeclient.player.interfaces.SessionHost
import ch.vitomaiocchi.navidromeclient.player.playback.PlaybackController
import ch.vitomaiocchi.navidromeclient.player.session.MediaSessionHost
import ch.vitomaiocchi.navidromeclient.player.session.SessionRegistry
import ch.vitomaiocchi.navidromeclient.player.store.SharedPreferencesPlaybackStore
import kotlinx.coroutines.CoroutineScope

object PlaybackHost {

    init {
        SessionRegistry.recover = { playerOrCreate() }
    }

    private val lock = Any()

    @Volatile
    private var context: Context? = null

    @Volatile
    private var library: MediaLibrary? = null

    @Volatile
    private var scope: CoroutineScope? = null

    @Volatile
    private var player: PlayerController? = null

    @Volatile
    private var session: SessionHost? = null

    fun install(context: Context, library: MediaLibrary, scope: CoroutineScope) {
        val application = context.applicationContext
        val replaced = synchronized(lock) {
            val sameApplication = this.context === application
            val previous = player
            val stale = previous != null && (!sameApplication || this.library !== library || this.scope !== scope)
            val previousSession = session.takeIf { stale }
            if (stale) {
                player = null
                session = null
            }
            this.context = application
            this.library = library
            this.scope = scope
            previous.takeIf { stale && sameApplication } to previousSession
        }
        replaced.second?.release()
        replaced.first?.release()
    }

    fun playerOrCreate(): PlayerController? = synchronized(lock) {
        player?.let { return it }
        val context = context ?: return null
        val library = library ?: return null
        val scope = scope ?: return null
        return create(context, library, scope).also { player = it }
    }

    fun current(): PlayerController? = player

    private fun create(context: Context, library: MediaLibrary, scope: CoroutineScope): PlayerController {
        val controller = PlayerController(
            library = library,
            engine = Media3AudioEngine(context),
            store = SharedPreferencesPlaybackStore(context),
            scope = scope,
        )
        val host = MediaSessionHost(context, scope, library)
        try {
            host.attach(controller)
            session = host
        } catch (e: RuntimeException) {
            host.release()
        }
        return controller
    }
}
