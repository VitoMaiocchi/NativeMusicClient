/*
Type II File
Both humans and (AI/autonomous agents) may modify this file.
However all AI changes must be kept to an absolute minimum.
AI agents may not write or modify any comments. Any AI code
must be written in a way where it is understandable without comments.
*/

package ch.vitomaiocchi.navidromeclient

import android.app.Application
import ch.vitomaiocchi.navidromeclient.player.PlayerSessionService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

class NavidromeApplication : Application() {

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    val backend: AppBackend by lazy { AppBackend(this, appScope) }

    override fun onCreate() {
        super.onCreate()
        backend
        if (!BuildConfig.DUMMY_BACKEND) PlayerSessionService.start(this)
    }
}
