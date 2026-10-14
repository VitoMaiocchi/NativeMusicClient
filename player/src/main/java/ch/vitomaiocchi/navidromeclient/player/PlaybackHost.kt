package ch.vitomaiocchi.navidromeclient.player

import android.content.Context
import ch.vitomaiocchi.navidromeclient.interfaces.MediaLibrary
import kotlinx.coroutines.CoroutineScope

/**
 * The one player for the process, and the library it is built over.
 *
 * Playback has to outlive the screen: the app is backgrounded, the activity is
 * stopped or killed, and the music is supposed to keep going. The thing that
 * keeps it alive is [PlayerSessionService] - a foreground service the platform
 * will not freeze - so building and hosting playback belongs on the service side,
 * not on the screen.
 *
 * The catch is that this app is single-process and its *custom* queue
 * (`play(trackList, index)`, `queueAdd`, `queueMove`, ...) is not something a
 * `MediaController` can carry, so the ui cannot be handed the player through a
 * binder; it has to drive the same in-process object. This holder is therefore
 * where the two meet: [:app] [install]s the real `MediaLibrary` it composed and
 * the application scope, then starts the service, and both the service (which
 * builds and hosts it) and the ui (which drives it) reach it here. Build-once
 * means whoever asks first creates it and everyone sees one player.
 *
 * Must be called on the main thread: creating it builds an ExoPlayer.
 */
object PlaybackHost {

    private val lock = Any()

    @Volatile
    private var context: Context? = null

    @Volatile
    private var library: MediaLibrary? = null

    @Volatile
    private var scope: CoroutineScope? = null

    @Volatile
    private var player: PlayerController? = null

    /**
     * Hands the host the library and scope the player is built from. `:app` calls
     * this once, from its composition root.
     */
    fun install(context: Context, library: MediaLibrary, scope: CoroutineScope) {
        synchronized(lock) {
            // A different library means a different composition root (tests build
            // several), so the player is rebuilt against it.
            if (this.library !== library) player = null
            this.context = context.applicationContext
            this.library = library
            this.scope = scope
        }
    }

    /**
     * The process's player, built on first use. Null only until [install] has run
     * (for instance a service the system started before the app composed one).
     */
    fun playerOrCreate(): PlayerController? = synchronized(lock) {
        player?.let { return it }
        val context = context ?: return null
        val library = library ?: return null
        val scope = scope ?: return null
        return PlayerController(context, library, scope).also { player = it }
    }

    /** The player already built, or null. */
    fun current(): PlayerController? = player
}
