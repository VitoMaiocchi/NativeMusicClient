package ch.vitomaiocchi.navidromeclient

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.lifecycle.lifecycleScope
import ch.vitomaiocchi.navidromeclient.dummy.DummyBackend
import ch.vitomaiocchi.navidromeclient.ui.AppNavigationViewModel
import ch.vitomaiocchi.navidromeclient.ui.HomeScreen
import ch.vitomaiocchi.navidromeclient.ui.theme.NavidromeClientTheme

class MainActivity : ComponentActivity() {
    private val nav: AppNavigationViewModel by viewModels()

    /**
     * There is no server to talk to yet, so the ui runs on the fake one. Built
     * here because :app is the only module that can see every implementation.
     */
    private val backend by lazy { DummyBackend(lifecycleScope) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            NavidromeClientTheme {
                HomeScreen(nav, backend.mediaLibrary, backend.player)
            }
        }
    }
}
