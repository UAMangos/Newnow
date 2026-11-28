package com.invisible.app

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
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
import androidx.compose.ui.unit.dp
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
                    AppContent(activity = this@MainActivity)
                }
            }
        }
    }
}

@Composable
fun AppContent(activity: MainActivity) {
    val context: Context = LocalContext.current
    val isFirstLaunchFlow = SettingsRepository.isFirstLaunch(context)
    val isFirstLaunch by isFirstLaunchFlow.collectAsState(initial = true)
    var privacyAccepted by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    if (isFirstLaunch && !privacyAccepted) {
        PrivacyDialog(
            onAccept = {
                privacyAccepted = true
                scope.launch {
                    SettingsRepository.markFirstLaunchCompleted(context)
                }
            },
            onDismiss = {
                privacyAccepted = true
                scope.launch {
                    SettingsRepository.markFirstLaunchCompleted(context)
                }
            }
        )
    } else {
        AppNavGraph()
    }
}
