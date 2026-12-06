/*
Type II File
Both humans and (AI/autonomous agents) may modify this file.
However, all AI changes must be kept to an absolute minimum.
AI agents may not write or modify any comments. Any AI code
must be written in a way where it is understandable without comments.
*/

package ch.vitomaiocchi.navidromeclient

import android.Manifest
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import ch.vitomaiocchi.navidromeclient.ui.PlayerUI

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 0)
        enableEdgeToEdge()
        val app = application as NavidromeApplication
        setContent {
            PlayerUI(library = app.mediaLibrary, player = app.player)
        }
    }
}
