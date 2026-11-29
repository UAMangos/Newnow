package com.invisible.app.ui.screens

import android.content.Context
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
import androidx.core.location.LocationManagerCompat
import com.invisible.app.audio.AudioEngine
import com.invisible.app.data.system.WifiState
import com.invisible.app.data.system.WifiTools
import com.invisible.app.ui.components.HintText
import com.invisible.app.ui.components.InfoRow
import com.invisible.app.ui.components.NeonButton
import com.invisible.app.ui.components.NeonCard
import com.invisible.app.ui.components.PermissionGate
import com.invisible.app.ui.components.ScreenScaffold
import com.invisible.app.ui.components.SectionTitle
import com.invisible.app.ui.components.SignalBars
import com.invisible.app.ui.components.WifiWavesView
import com.invisible.app.ui.components.signalColor
import com.invisible.app.ui.theme.BodyStyle
import com.invisible.app.ui.theme.CaptionStyle
import com.invisible.app.ui.theme.NeonCyan
import com.invisible.app.ui.theme.NeonMagenta
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Главный экран Wi-Fi: подробности текущего подключения и переходы на два вложенных экрана. */
@Composable
fun WifiRadarScreen(onBack: () -> Unit, onScan: () -> Unit, onLan: () -> Unit) {
    ScreenScaffold(title = "Wi-Fi", onBack = onBack, accent = NeonMagenta) {
        PermissionGate(
            permissions = WifiTools.requiredPermissions(),
            rationale = "Чтобы показать имя и параметры сети, Android требует разрешение на геолокацию (и «Устройства поблизости» на Android 13+). Данные никуда не отправляются.",
            accent = NeonMagenta
        ) {
            WifiMain(onScan, onLan)
        }
    }
}

@Composable
private fun WifiMain(onScan: () -> Unit, onLan: () -> Unit) {
    val context = LocalContext.current
    var state by remember { mutableStateOf<WifiState?>(null) }
    var loaded by remember { mutableStateOf(false) }
    var locationOn by remember { mutableStateOf(true) }

    LaunchedEffect(Unit) {
        while (true) {
            state = withContext(Dispatchers.IO) { WifiTools.current(context) }
            loaded = true
            locationOn = try {
                val lm = context.getSystemService(Context.LOCATION_SERVICE) as android.location.LocationManager
                LocationManagerCompat.isLocationEnabled(lm)
            } catch (_: Exception) {
                true
            }
            delay(2000)
        }
    }

    val s = state
    val accent = if (s != null && s.connected) signalColor(s.rssi) else NeonMagenta

    // центральная анимация: от значка Wi-Fi расходятся радиоволны
    WifiWavesView(color = accent)

    NeonCard(NeonMagenta) {
        SectionTitle("Текущее подключение", NeonMagenta)
        if (!loaded) {
            HintText("Читаю данные сети…")
        } else if (s == null || !s.connected) {
            HintText("Wi-Fi выключен или нет подключения к сети.")
        } else {
            InfoRow("Название (SSID)", s.ssid ?: "скрыто")
            InfoRow("BSSID", s.bssid ?: "скрыт системой")
            SignalRow(s.rssi)
            InfoRow(
                "Частота",
                if (s.frequencyMhz > 0) "${s.band} (${s.frequencyMhz} МГц)" else "—"
            )
            InfoRow("Канал", s.channel?.toString() ?: "—")
            InfoRow("Скорость линка", if (s.speedMbps > 0) "${s.speedMbps} Мбит/с" else "—")
            InfoRow("Локальный IP", s.ip ?: "—")
            InfoRow("Шлюз", s.gateway ?: "—")
            InfoRow("Маска подсети", s.mask ?: "—")
            InfoRow("Шифрование", s.security)
            if (s.ssid == null || s.bssid == null) {
                HintText(
                    if (!locationOn) "Название сети скрыто: Android отдаёт его только при включённой геолокации. Включите «Локация» в шторке телефона."
                    else "Название сети скрыто: Android отдаёт его только при выданном разрешении на геолокацию."
                )
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        NeonButton("Сканирование сети Wi-Fi", NeonMagenta, Modifier.fillMaxWidth()) {
            AudioEngine.click()
            onScan()
        }
        NeonButton("Кто в моей сети", NeonCyan, Modifier.fillMaxWidth()) {
            AudioEngine.click()
            onLan()
        }
    }
}

/** Строка «Сигнал»: значение в dBm и цветные полоски (зелёный / оранжевый / красный). */
@Composable
private fun SignalRow(rssi: Int) {
    val color = signalColor(rssi)
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "Уровень сигнала",
            style = CaptionStyle.copy(fontSize = 14.sp),
            modifier = Modifier.weight(1f)
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = "$rssi dBm",
            style = BodyStyle.copy(color = color, fontWeight = FontWeight.SemiBold),
            textAlign = TextAlign.End
        )
        Spacer(Modifier.width(10.dp))
        SignalBars(rssi)
    }
}
