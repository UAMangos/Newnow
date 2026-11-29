package com.invisible.app

import android.content.Context
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.invisible.app.audio.AudioEngine
import com.invisible.app.data.datastore.SettingsRepository
import com.invisible.app.ui.components.PrivacyDialog
import com.invisible.app.ui.navigation.AppNavGraph
import com.invisible.app.ui.screens.SplashScreen
import com.invisible.app.ui.theme.BgVoid
import com.invisible.app.ui.theme.InvisibleTheme
import kotlinx.coroutines.launch

/** Единственная Activity: заставка, окно приватности и навигация между экранами. */
class MainActivity : ComponentActivity() {

    private val handler = Handler(Looper.getMainLooper())
    private val releaseScreen = Runnable {
        // минута без касаний: дальше экран гаснет как обычно, по настройкам телефона
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    /** Держит экран включённым и заново отсчитывает минуту бездействия. */
    private fun keepAwake() {
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        handler.removeCallbacks(releaseScreen)
        handler.postDelayed(releaseScreen, 60_000L)
    }

    override fun onUserInteraction() {
        super.onUserInteraction()
        keepAwake()
    }

    override fun onResume() {
        super.onResume()
        keepAwake()
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(releaseScreen)
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        AudioEngine.init(this)
        AudioEngine.warmUp()

        setContent {
            InvisibleTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = BgVoid
                ) {
                    AppRoot()
                }
            }
        }
    }
}

private enum class Stage { Splash, Main }

@Composable
fun AppRoot() {
    var stage by remember { mutableStateOf(Stage.Splash) }
    // плавный переход заставки в приложение
    Crossfade(targetState = stage, animationSpec = tween(900), label = "stage") { s ->
        when (s) {
            Stage.Splash -> SplashScreen(onFinished = { stage = Stage.Main })
            Stage.Main -> AppContent()
        }
    }
}

@Composable
fun AppContent() {
    val context: Context = LocalContext.current
    val scope = rememberCoroutineScope()
    val flow = remember { SettingsRepository.isFirstLaunch(context) }
    // null = ещё читаем настройки (чтобы окно приватности не мигало при каждом запуске)
    val firstLaunch by flow.collectAsState(initial = null)
    var accepted by remember { mutableStateOf(false) }

    when {
        firstLaunch == null -> Box(Modifier.fillMaxSize().background(BgVoid))
        firstLaunch == true && !accepted -> PrivacyDialog(
            onAccept = {
                accepted = true
                scope.launch { SettingsRepository.markFirstLaunchCompleted(context) }
            }
        )
        else -> AppNavGraph()
    }
}
