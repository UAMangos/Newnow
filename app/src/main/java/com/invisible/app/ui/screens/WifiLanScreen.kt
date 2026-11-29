package com.invisible.app.ui.screens

import android.content.Context
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.invisible.app.audio.AudioEngine
import com.invisible.app.data.system.LanHost
import com.invisible.app.data.system.WifiTools
import com.invisible.app.ui.components.DeviceIcon
import com.invisible.app.ui.components.HintText
import com.invisible.app.ui.components.LanPulseView
import com.invisible.app.ui.components.NeonButton
import com.invisible.app.ui.components.NeonCard
import com.invisible.app.ui.components.PermissionGate
import com.invisible.app.ui.components.ScreenScaffold
import com.invisible.app.ui.components.SectionTitle
import com.invisible.app.ui.components.hasPermission
import com.invisible.app.ui.components.openAppSettings
import com.invisible.app.ui.theme.BodyStyle
import com.invisible.app.ui.theme.CaptionStyle
import com.invisible.app.ui.theme.NeonAmber
import com.invisible.app.ui.theme.NeonCyan
import com.invisible.app.ui.theme.NeonGreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs

private const val LOCAL_NET_PERMISSION = "android.permission.ACCESS_LOCAL_NETWORK"

private fun hasLocalNet(context: Context): Boolean =
    Build.VERSION.SDK_INT < 37 || hasPermission(context, LOCAL_NET_PERMISSION)

/** Экран 2: «Кто в моей сети». Сканирует свою подсеть, сканируйте только свою сеть. */
@Composable
fun WifiLanScreen(onBack: () -> Unit) {
    ScreenScaffold(
        title = "Кто в моей сети",
        onBack = onBack,
        accent = NeonCyan,
        titleSize = 22.sp,
        titleGap = 16.dp
    ) {
        PermissionGate(
            permissions = WifiTools.requiredPermissions(),
            rationale = "Для работы с сетью Android требует разрешение на геолокацию (и «Устройства поблизости» на Android 13+). Данные никуда не отправляются.",
            accent = NeonCyan
        ) {
            LanContent()
        }
    }
}

@Composable
private fun LanContent() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val hosts = remember { mutableStateMapOf<String, LanHost>() }
    var scanning by remember { mutableStateOf(false) }
    var done by remember { mutableIntStateOf(0) }
    var total by remember { mutableIntStateOf(254) }
    var finished by remember { mutableStateOf(false) }
    var localNetDenied by remember { mutableStateOf(false) }

    val start: () -> Unit = {
        if (!scanning) {
            hosts.clear()
            done = 0
            finished = false
            scanning = true
            scope.launch {
                try {
                    WifiTools.scanLan(
                        context,
                        onProgress = { d, t ->
                            withContext(Dispatchers.Main) {
                                done = d
                                total = t
                            }
                        },
                        onHost = { h -> withContext(Dispatchers.Main) { hosts[h.ip] = h } }
                    )
                } catch (_: Exception) {
                } finally {
                    scanning = false
                    finished = true
                }
            }
        }
    }

    val localNetLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { ok ->
        localNetDenied = !ok
        if (ok) start()
    }

    // автозапуск при открытии экрана
    LaunchedEffect(Unit) {
        if (hasLocalNet(context)) start() else localNetLauncher.launch(LOCAL_NET_PERMISSION)
    }

    // найденные узлы вспыхивают точками вокруг телефона
    val nodes = hosts.values.filter { !it.isSelf }.map { h ->
        val angle = (abs(h.ip.hashCode()) % 360).toFloat()
        val last = h.ip.substringAfterLast('.').toIntOrNull() ?: 0
        Pair(angle, 0.35f + (last % 5) * 0.12f)
    }
    LanPulseView(active = scanning, nodes = nodes, color = NeonCyan)

    NeonButton(
        if (scanning) "Сканирую $done/$total" else "Сканировать ещё раз",
        NeonCyan,
        Modifier.fillMaxWidth()
    ) {
        if (!scanning) {
            AudioEngine.click()
            if (hasLocalNet(context)) start() else localNetLauncher.launch(LOCAL_NET_PERMISSION)
        }
    }

    if (localNetDenied && !hasLocalNet(context)) {
        NeonCard(NeonAmber) {
            SectionTitle("Нужно разрешение", NeonAmber)
            HintText("Для поиска устройств Android 17 требует разрешение «Локальная сеть» (ACCESS_LOCAL_NETWORK). Без него сканирование сети невозможно. Приложение ничего не отправляет наружу.")
            NeonButton("Открыть настройки", NeonAmber) { openAppSettings(context) }
        }
    }

    val list = hosts.values.sortedBy { it.ip.substringAfterLast('.').toIntOrNull() ?: 0 }
    if (list.isNotEmpty()) {
        NeonCard(NeonCyan) {
            SectionTitle("Найдено устройств: ${list.size}", NeonCyan)
            list.forEach { h -> HostRow(h) }
        }
    } else if (finished && !scanning) {
        HintText("Отвечающих устройств не найдено. Убедитесь, что вы подключены к Wi-Fi.")
    }
    HintText("Имена определяются через mDNS, NetBIOS и обратный DNS, поэтому не у всех устройств. Сканируйте только свою сеть.")
}

@Composable
private fun HostRow(h: LanHost) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        DeviceIcon(h.kind, if (h.isSelf) NeonGreen else NeonCyan)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = (h.name ?: "Имя не определено") + if (h.isSelf) " (этот телефон)" else "",
                style = BodyStyle.copy(color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            )
            Text(
                text = h.ip + if (h.isGateway) " · шлюз" else "",
                style = CaptionStyle.copy(color = Color.White.copy(alpha = 0.8f), fontSize = 13.sp)
            )
            Text(
                text = if (h.mac != null) "MAC: ${h.mac}" + (h.vendor?.let { " ($it)" } ?: "") else "MAC скрыт системой Android",
                style = CaptionStyle.copy(fontSize = 12.sp)
            )
            Text(
                text = h.kind.label,
                style = CaptionStyle.copy(color = NeonGreen, fontSize = 12.sp)
            )
        }
    }
}
