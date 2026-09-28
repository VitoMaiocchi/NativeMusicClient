package ch.vitomaiocchi.navidromeclient

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import ch.vitomaiocchi.navidromeclient.ui.AppNavigationViewModel
import ch.vitomaiocchi.navidromeclient.ui.HomeScreen
import ch.vitomaiocchi.navidromeclient.ui.theme.NavidromeClientTheme

class MainActivity : ComponentActivity() {
    private val nav: AppNavigationViewModel by viewModels()

    /** The real library when a server is configured, the fake one otherwise. */
    private val backend get() = (application as NavidromeApplication).backend

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            NavidromeClientTheme {
                HomeScreen(
                    nav = nav,
                    library = backend.mediaLibrary,
                    imageSource = backend.imageSource,
                    player = backend.player,
                )
            }
        }
    }
}
