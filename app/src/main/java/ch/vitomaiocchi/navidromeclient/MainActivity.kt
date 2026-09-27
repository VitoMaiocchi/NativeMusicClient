package ch.vitomaiocchi.navidromeclient

import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import ch.vitomaiocchi.navidromeclient.ui.AppNavigationViewModel
import ch.vitomaiocchi.navidromeclient.ui.HomeScreen
import ch.vitomaiocchi.navidromeclient.ui.theme.NavidromeClientTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val TAG = "ApiSmokeTest"

class MainActivity : ComponentActivity() {
    private val nav: AppNavigationViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            NavidromeClientTheme {
                LaunchedEffect(Unit) {
                    val out = withContext(Dispatchers.IO) { runApiSmokeTest(applicationContext) }
                    out.lineSequence().forEach { Log.d(TAG, it) }
                }
                HomeScreen(nav)
            }
        }
    }
}
