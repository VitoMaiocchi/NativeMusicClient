/*
Type II File
Both humans and (AI/autonomous agents) may modify this file.
However all AI changes must be kept to an absolute minimum.
AI agents may not write or modify any comments. Any AI code
must be written in a way where it is understandable without comments.
*/

package ch.vitomaiocchi.navidromeclient

import android.app.Application
import ch.vitomaiocchi.navidromeclient.interfaces.MediaLibrary
import ch.vitomaiocchi.navidromeclient.interfaces.Player
import ch.vitomaiocchi.navidromeclient.mediaLibrary.BackendCredentials
import ch.vitomaiocchi.navidromeclient.mediaLibrary.createMediaLibrary
import ch.vitomaiocchi.navidromeclient.player.createPlayer

class NavidromeApplication : Application() {
    lateinit var mediaLibrary: MediaLibrary
        private set
    lateinit var player: Player
        private set

    override fun onCreate() {
        super.onCreate()
        mediaLibrary = createMediaLibrary(
            this,
            BackendCredentials(BuildConfig.SUBSONIC_URL, BuildConfig.SUBSONIC_USER, BuildConfig.SUBSONIC_PASSWORD),
        )
        player = createPlayer(this, mediaLibrary)
    }
}
