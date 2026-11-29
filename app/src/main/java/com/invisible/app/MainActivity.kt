package com.invisible.app

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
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
import com.invisible.app.data.datastore.SettingsRepository
import com.invisible.app.ui.components.PrivacyDialog
import com.invisible.app.ui.navigation.AppNavGraph
import com.invisible.app.ui.theme.BgVoid
import com.invisible.app.ui.theme.InvisibleTheme
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            InvisibleTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = BgVoid
                ) {
                    AppContent()
                }
            }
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
