package ch.vitomaiocchi.navidromeclient

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import ch.vitomaiocchi.navidromeclient.ui.PlayerUI

class MainActivity : ComponentActivity() {
    /** The composition root held by the application. */
    private val backend get() = (application as NavidromeApplication).backend

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            PlayerUI(library = backend.mediaLibrary, player = backend.player)
        }
    }
}
