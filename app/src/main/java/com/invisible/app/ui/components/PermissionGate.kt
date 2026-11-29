package com.invisible.app.ui.components

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import androidx.compose.foundation.layout.fillMaxWidth
import com.invisible.app.ui.theme.NeonAmber
import com.invisible.app.ui.theme.NeonCyan

fun hasPermission(context: Context, permission: String): Boolean =
    ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

fun openAppSettings(context: Context) {
    try {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
            .setData(Uri.parse("package:" + context.packageName))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    } catch (_: Exception) {
    }
}

/**
 * Запрашивает разрешения в момент открытия экрана.
 * При отказе показывает понятное сообщение и кнопку «Открыть настройки».
 * Приложение при отказе не падает.
 */
@Composable
fun PermissionGate(
    permissions: List<String>,
    rationale: String,
    accent: Color = NeonCyan,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    var granted by remember { mutableStateOf(permissions.all { hasPermission(context, it) }) }
    var asked by remember { mutableStateOf(false) }

    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        asked = true
        granted = permissions.all { result[it] == true || hasPermission(context, it) }
    }

    LaunchedEffect(Unit) {
        if (!granted && permissions.isNotEmpty()) {
            launcher.launch(permissions.toTypedArray())
        }
    }

    // После возврата из настроек проверяем разрешения заново
    val owner = context as? LifecycleOwner
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                granted = permissions.all { hasPermission(context, it) }
            }
        }
        owner?.lifecycle?.addObserver(observer)
        onDispose { owner?.lifecycle?.removeObserver(observer) }
    }

    if (granted) {
        content()
    } else {
        NeonCard(color = NeonAmber) {
            SectionTitle("Нужно разрешение", NeonAmber)
            HintText(rationale)
            if (asked) {
                HintText("Разрешение не выдано. Без него этот экран работает ограниченно. Вы можете выдать его в настройках приложения.")
            }
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    NeonButton("Запросить снова", accent) { launcher.launch(permissions.toTypedArray()) }
                }
                NeonButton("Открыть настройки", NeonAmber) { openAppSettings(context) }
            }
        }
    }
}
