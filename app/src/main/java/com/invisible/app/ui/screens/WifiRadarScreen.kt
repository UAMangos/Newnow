package com.invisible.app.ui.screens

import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.location.LocationManagerCompat
import com.invisible.app.audio.AudioEngine
import com.invisible.app.data.system.LanHost
import com.invisible.app.data.system.WifiNet
import com.invisible.app.data.system.WifiState
import com.invisible.app.data.system.WifiTools
import com.invisible.app.ui.components.HintText
import com.invisible.app.ui.components.InfoRow
import com.invisible.app.ui.components.NeonButton
import com.invisible.app.ui.components.NeonCard
import com.invisible.app.ui.components.PermissionGate
import com.invisible.app.ui.components.RadarView
import com.invisible.app.ui.components.ScreenScaffold
import com.invisible.app.ui.components.SectionTitle
import com.invisible.app.ui.components.hasPermission
import com.invisible.app.ui.components.openAppSettings
import com.invisible.app.ui.theme.NeonAmber
import com.invisible.app.ui.theme.NeonCyan
import com.invisible.app.ui.theme.NeonGreen
import com.invisible.app.ui.theme.NeonMagenta
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs

private const val LOCAL_NET_PERMISSION = "android.permission.ACCESS_LOCAL_NETWORK"

private fun hasLocalNet(context: Context): Boolean =
    Build.VERSION.SDK_INT < 37 || hasPermission(context, LOCAL_NET_PERMISSION)

private fun wifiPermissions(): List<String> {
    val list = mutableListOf(android.Manifest.permission.ACCESS_FINE_LOCATION)
    if (Build.VERSION.SDK_INT >= 33) list.add("android.permission.NEARBY_WIFI_DEVICES")
    return list
}

private fun barsText(bars: Int): String = "▮".repeat(bars) + "▯".repeat(4 - bars)

@Composable
fun WifiRadarScreen(onBack: () -> Unit) {
    ScreenScaffold(title = "Wi-Fi", onBack = onBack, accent = NeonMagenta) {
        PermissionGate(
            permissions = wifiPermissions(),
            rationale = "Чтобы показать имя сети и список ближайших сетей, Android требует разрешение на геолокацию. Данные никуда не отправляются.",
            accent = NeonMagenta
        ) {
            WifiContent()
        }
    }
}

@Composable
private fun WifiContent() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var state by remember { mutableStateOf<WifiState?>(null) }
    var nets by remember { mutableStateOf<List<WifiNet>>(emptyList()) }
    var scanning by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf<String?>(null) }
    var locationOn by remember { mutableStateOf(true) }

    val hosts = remember { mutableStateListOf<LanHost>() }
    var hostScanning by remember { mutableStateOf(false) }
    var hostProgress by remember { mutableIntStateOf(0) }
    var hostDone by remember { mutableStateOf(false) }
    var localNetDenied by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        nets = withContext(Dispatchers.IO) { WifiTools.scanResults(context) }
        while (true) {
            state = withContext(Dispatchers.IO) { WifiTools.current(context) }
            locationOn = try {
                val lm = context.getSystemService(Context.LOCATION_SERVICE) as android.location.LocationManager
                LocationManagerCompat.isLocationEnabled(lm)
            } catch (_: Exception) {
                true
            }
            delay(3000)
        }
    }

    val startHostScan: () -> Unit = {
        if (!hostScanning) {
            hosts.clear()
            hostProgress = 0
            hostDone = false
            hostScanning = true
            AudioEngine.click()
            scope.launch {
                try {
                    WifiTools.discoverHosts(
                        context,
                        onProgress = { p -> withContext(Dispatchers.Main) { hostProgress = p } },
                        onFound = { h ->
                            withContext(Dispatchers.Main) {
                                hosts.add(h)
                                hosts.sortBy { it.ip.substringAfterLast('.').toIntOrNull() ?: 0 }
                            }
                        }
                    )
                } catch (_: Exception) {
                } finally {
                    hostScanning = false
                    hostDone = true
                }
            }
        }
    }

    val localNetLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { ok ->
        localNetDenied = !ok
        if (ok) startHostScan()
    }

    // Текущая сеть
    NeonCard(NeonMagenta) {
        SectionTitle("Текущая сеть", NeonMagenta)
        val s = state
        if (s == null || !s.connected) {
            HintText("Wi-Fi выключен или нет подключения к сети.")
        } else {
            InfoRow("Название", s.ssid ?: "скрыто")
            InfoRow("IP-адрес", s.ip ?: "—")
            InfoRow("Сигнал", "${s.rssi} dBm  ${barsText(s.bars)}")
            InfoRow("Частота", "${s.frequencyMhz} МГц")
            InfoRow("Скорость", "${s.speedMbps} Мбит/с")
            if (s.ssid == null) {
                HintText(
                    if (!locationOn) "Название сети скрыто: Android отдаёт его только при включённой геолокации. Включите «Локация» в шторке телефона."
                    else "Название сети скрыто: Android отдаёт его только при выданном разрешении на геолокацию."
                )
            }
        }
    }

    // Радар и сканирование сетей
    val blips = nets.map { n ->
        val angle = (abs(n.bssid.hashCode()) % 360).toFloat()
        val frac = ((-n.rssi - 35) / 65f).coerceIn(0.12f, 0.95f)
        Pair(angle, frac)
    }
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        RadarView(
            active = scanning || hostScanning,
            blips = blips,
            color = NeonMagenta,
            modifier = Modifier.fillMaxWidth(0.8f)
        )
    }

    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        NeonButton(if (scanning) "Идёт поиск…" else "Сканировать сети", NeonMagenta) {
            if (!scanning) {
                scope.launch {
                    scanning = true
                    notice = null
                    AudioEngine.click()
                    try {
                        val started = withContext(Dispatchers.IO) { WifiTools.startScan(context) }
                        if (!started) {
                            notice = "Android ограничил сканирование: не более 4 раз за 2 минуты. Показаны последние найденные сети."
                        }
                        delay(if (started) 4000 else 1500)
                        nets = withContext(Dispatchers.IO) { WifiTools.scanResults(context) }
                        if (nets.isEmpty() && notice == null) {
                            notice = "Сети не найдены. Проверьте, что геолокация включена."
                        }
                    } finally {
                        scanning = false
                    }
                }
            }
        }
    }
    notice?.let { HintText(it) }

    if (nets.isNotEmpty()) {
        NeonCard(NeonMagenta) {
            SectionTitle("Ближайшие сети: ${nets.size}", NeonMagenta)
            nets.forEach { n ->
                InfoRow(
                    label = if (n.ssid.isBlank()) "Скрытая сеть" else n.ssid,
                    value = "${n.rssi} dBm  ${barsText(n.bars)}\n${n.security} · ${n.band}"
                )
            }
        }
    }

    // Кто в сети
    NeonCard(NeonCyan) {
        SectionTitle("Кто в сети")
        HintText("Проверяются адреса вашей подсети. Имена устройств определяются не всегда. Сканируйте только свою сеть.")
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            NeonButton(if (hostScanning) "Сканирую $hostProgress/254" else "Найти устройства", NeonCyan) {
                if (hasLocalNet(context)) startHostScan() else localNetLauncher.launch(LOCAL_NET_PERMISSION)
            }
        }
        if (localNetDenied && !hasLocalNet(context)) {
            HintText("Для поиска устройств Android 17 требует разрешение «Локальная сеть» (ACCESS_LOCAL_NETWORK). Без него сканирование сети невозможно. Приложение ничего не отправляет наружу.")
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                NeonButton("Запросить снова", NeonCyan) { localNetLauncher.launch(LOCAL_NET_PERMISSION) }
                NeonButton("Открыть настройки", NeonAmber) { openAppSettings(context) }
            }
        }
        if (hosts.isNotEmpty()) {
            hosts.forEach { h ->
                val title = when {
                    h.isSelf -> "${h.ip} (этот телефон)"
                    else -> h.ip
                }
                InfoRow(title, h.name ?: "имя не определено", NeonGreen)
            }
        } else if (hostDone && !hostScanning) {
            HintText("Отвечающих устройств не найдено. Убедитесь, что вы подключены к Wi-Fi.")
        }
    }
}
