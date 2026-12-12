package app.pumpkindroid

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.pumpkindroid.ui.App
import app.pumpkindroid.ui.PumpkinTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as PumpkinApp
        setContent {
            val appearance by app.appearance.state.collectAsStateWithLifecycle()
            val language by app.language.lang.collectAsStateWithLifecycle()
            // 切换语言时整棵界面重组，文案表在 LanguageManager 里已同步更新
            key(language) {
                PumpkinTheme(appearance) {
                    App()
                }
            }
        }
    }
}
