package ch.vitomaiocchi.navidromeclient

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import ch.vitomaiocchi.navidromeclient.ui.theme.NavidromeClientTheme

class MainActivity : ComponentActivity() {
    private val nav: AppNavigationViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            NavidromeClientTheme { HomeScreen(nav) }
        }
    }
}