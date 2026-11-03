/*
Type III File
This file is completly AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
Process-wide holder for the player and the library it is built from, so playback can outlive the screen.
*/

package ch.vitomaiocchi.navidromeclient.player

import android.content.Context
import ch.vitomaiocchi.navidromeclient.interfaces.MediaLibrary
import kotlinx.coroutines.CoroutineScope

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

    fun install(context: Context, library: MediaLibrary, scope: CoroutineScope) {
        val application = context.applicationContext
        val replaced = synchronized(lock) {
            val sameApplication = this.context === application
            val previous = player
            val stale = previous != null && (!sameApplication || this.library !== library)
            if (stale) player = null
            this.context = application
            this.library = library
            this.scope = scope
            previous.takeIf { stale && sameApplication }
        }
        replaced?.release()
    }

    fun playerOrCreate(): PlayerController? = synchronized(lock) {
        player?.let { return it }
        val context = context ?: return null
        val library = library ?: return null
        val scope = scope ?: return null
        return PlayerController(context, library, scope).also { player = it }
    }

    fun current(): PlayerController? = player
}
