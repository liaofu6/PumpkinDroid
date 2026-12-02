package app.pumpkindroid

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.pumpkindroid.ui.App
import app.pumpkindroid.ui.PumpkinTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as PumpkinApp
        setContent {
            val appearance by app.appearance.state.collectAsStateWithLifecycle()
            PumpkinTheme(appearance) {
                App()
            }
        }
    }
}
