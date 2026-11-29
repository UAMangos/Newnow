package com.invisible.app.ui.screens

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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.invisible.app.audio.AudioEngine
import com.invisible.app.data.system.NetKind
import com.invisible.app.data.system.WifiNet
import com.invisible.app.data.system.WifiTools
import com.invisible.app.ui.components.DeviceIcon
import com.invisible.app.ui.components.HintText
import com.invisible.app.ui.components.NeonButton
import com.invisible.app.ui.components.NeonCard
import com.invisible.app.ui.components.PermissionGate
import com.invisible.app.ui.components.RadioWaveSource
import com.invisible.app.ui.components.ScreenScaffold
import com.invisible.app.ui.components.SectionTitle
import com.invisible.app.ui.components.SignalBars
import com.invisible.app.ui.components.signalColor
import com.invisible.app.ui.theme.BodyStyle
import com.invisible.app.ui.theme.CaptionStyle
import com.invisible.app.ui.theme.NeonMagenta
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Экран 1: сети появляются только после запуска сканирования (кнопка на главном экране Wi-Fi). */
@Composable
fun WifiScanScreen(onBack: () -> Unit) {
    ScreenScaffold(
        title = "Сканирование Wi-Fi",
        onBack = onBack,
        accent = NeonMagenta,
        titleSize = 20.sp,
        titleGap = 16.dp
    ) {
        PermissionGate(
            permissions = WifiTools.requiredPermissions(),
            rationale = "Чтобы найти ближайшие сети, Android требует разрешение на геолокацию (и «Устройства поблизости» на Android 13+). Данные никуда не отправляются.",
            accent = NeonMagenta
        ) {
            ScanContent()
        }
    }
}

@Composable
private fun ScanContent() {
    val context = LocalContext.current
    var nets by remember { mutableStateOf<List<WifiNet>>(emptyList()) }
    var scanning by remember { mutableStateOf(true) }
    var notice by remember { mutableStateOf<String?>(null) }
    var scanKey by remember { mutableIntStateOf(0) }

    // сканирование стартует при открытии экрана (пользователь только что нажал кнопку) и по кнопке «ещё раз»
    LaunchedEffect(scanKey) {
        scanning = true
        notice = null
        nets = emptyList()
        try {
            val started = withContext(Dispatchers.IO) { WifiTools.startScan(context) }
            if (!started) {
                notice = "Android ограничил сканирование: не более 4 раз за 2 минуты. Показаны последние найденные сети."
            }
            delay(if (started) 3500L else 1200L)
            nets = withContext(Dispatchers.IO) { WifiTools.scanResults(context) }
            if (nets.isEmpty() && notice == null) {
                notice = "Сети не найдены. Проверьте, что Wi-Fi и геолокация включены."
            }
        } finally {
            scanning = false
        }
    }

    // стилизованное распространение радиоволн от источника
    RadioWaveSource(active = true, color = NeonMagenta)

    NeonButton(if (scanning) "Идёт поиск…" else "Сканировать ещё раз", NeonMagenta, Modifier.fillMaxWidth()) {
        if (!scanning) {
            AudioEngine.click()
            scanKey++
        }
    }
    notice?.let { HintText(it) }

    if (nets.isNotEmpty()) {
        NeonCard(NeonMagenta) {
            SectionTitle("Найдено сетей: ${nets.size}", NeonMagenta)
            HintText("Отсортировано по уровню сигнала. Расстояние и тип устройства: оценка.")
            nets.forEach { n -> NetRow(n) }
        }
    }
}

@Composable
private fun NetRow(n: WifiNet) {
    val color = signalColor(n.rssi)
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        DeviceIcon(n.kind, color)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = if (n.ssid.isBlank()) "Скрытая сеть" else n.ssid,
                style = BodyStyle.copy(color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            )
            Text(
                text = "${n.security} · ${n.band}" + (n.channel?.let { " · канал $it" } ?: ""),
                style = CaptionStyle.copy(fontSize = 12.sp)
            )
            Text(
                text = "${WifiTools.formatDistance(n.distanceM)} · ${kindText(n)}",
                style = CaptionStyle.copy(color = Color.White.copy(alpha = 0.75f), fontSize = 12.sp)
            )
            Text(text = n.bssid, style = CaptionStyle.copy(fontSize = 11.sp))
        }
        Spacer(Modifier.width(8.dp))
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = "${n.rssi} dBm",
                style = BodyStyle.copy(color = color, fontWeight = FontWeight.SemiBold, fontSize = 14.sp),
                textAlign = TextAlign.End
            )
            SignalBars(n.rssi)
        }
    }
}

private fun kindText(n: WifiNet): String {
    val base = if (n.kind == NetKind.Unknown) "устройство" else n.kind.label.lowercase()
    return "вероятно: $base" + (n.vendor?.let { " ($it)" } ?: "")
}
