package ch.vitomaiocchi.navidromeclient

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import ch.vitomaiocchi.navidromeclient.ui.theme.NavidromeClientTheme
import com.example.navidromeclient.HomeScreen
import com.example.navidromeclient.PlayerState

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            NavidromeClientTheme {
                // Stand-in for your app navigation state.
                var playerState by remember { mutableStateOf(PlayerState.Collapsed) }

                HomeScreen(
                    requestedState = playerState,
                    onPlayerStateSettled = { playerState = it },
                )
            }
        }
    }
}