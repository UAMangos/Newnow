package com.invisible.app.ui.screens

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.invisible.app.data.model.DeviceInfo
import com.invisible.app.data.system.DeviceManager
import com.invisible.app.data.system.NetSpeed
import com.invisible.app.data.system.NetSpeedMonitor
import com.invisible.app.ui.components.HintText
import com.invisible.app.ui.components.ScreenScaffold
import com.invisible.app.ui.theme.NeonCyan
import com.invisible.app.ui.theme.NeonGreen
import com.invisible.app.ui.theme.NeonMagenta
import com.invisible.app.ui.theme.NeonRed
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

private fun NeonSpeedText(bps: Double?): String = NetSpeedMonitor.format(bps)

private fun fmt1(v: Double): String = String.format(Locale.US, "%.1f", v)

private const val CYCLES_HIDDEN = "Скрыто системой"

/**
 * Циклы заряда батареи. Проверяем по порядку:
 *  1) Intent.EXTRA_CYCLE_COUNT из ACTION_BATTERY_CHANGED (Android 14+);
 *  2) BatteryManager.BATTERY_PROPERTY_CYCLE_COUNT (константа берётся через рефлексию —
 *     в публичном SDK её может не быть, тогда шаг тихо пропускается);
 *  3) файлы ядра cycle_count (battery, bms, max170xx_battery).
 * Значения <= 0 считаем «не отдаётся»: многие прошивки пишут 0 или -1 как заглушку.
 * Если все пути закрыты системой — null (экран покажет «Скрыто системой»).
 */
private fun readCycleCount(context: Context): Int? {
    // 1) Intent (Android 14+)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
        val intent = runCatching {
            context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        }.getOrNull()
        val c = intent?.getIntExtra(BatteryManager.EXTRA_CYCLE_COUNT, -1) ?: -1
        if (c > 0) return c
    }

    // 2) BatteryManager.getIntProperty(BATTERY_PROPERTY_CYCLE_COUNT) через рефлексию
    val prop = runCatching {
        val bm = context.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
        val id = BatteryManager::class.java.getField("BATTERY_PROPERTY_CYCLE_COUNT").getInt(null)
        bm.getIntProperty(id)
    }.getOrNull()
    if (prop != null && prop > 0 && prop != Int.MIN_VALUE) return prop

    // 3) файлы ядра
    val paths = listOf(
        "/sys/class/power_supply/battery/cycle_count",
        "/sys/class/power_supply/bms/cycle_count",
        "/sys/class/power_supply/max170xx_battery/cycle_count"
    )
    for (p in paths) {
        val v = runCatching { File(p).readText().trim().toInt() }.getOrNull()
        if (v != null && v > 0) return v
    }
    return null
}

// ---------- компактные элементы оформления (меньше отступов и шрифты) ----------

@Composable
private fun CCard(
    accent: Color,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(12.dp)
    Column(
        modifier = modifier
            .clip(shape)
            .background(accent.copy(alpha = 0.06f))
            .border(1.dp, accent.copy(alpha = 0.55f), shape)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
        content = content
    )
}

@Composable
private fun CTitle(text: String, color: Color = NeonCyan) {
    BasicText(
        text,
        style = TextStyle(color = color, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.6.sp)
    )
}

@Composable
private fun CRow(label: String, value: String, valueColor: Color = Color.White) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        BasicText(
            label,
            style = TextStyle(color = Color.White.copy(alpha = 0.65f), fontSize = 12.sp)
        )
        BasicText(
            value,
            style = TextStyle(color = valueColor, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        )
    }
}

@Composable
private fun CBar(fraction: Float, color: Color) {
    val shape = RoundedCornerShape(50)
    Box(
        Modifier
            .fillMaxWidth()
            .height(6.dp)
            .clip(shape)
            .background(Color.White.copy(alpha = 0.08f))
    ) {
        Box(
            Modifier
                .fillMaxWidth(fraction.coerceIn(0f, 1f))
                .height(6.dp)
                .clip(shape)
                .background(color)
        )
    }
}

@Composable
fun DeviceScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    var info by remember { mutableStateOf<DeviceInfo?>(null) }
    var cycleText by remember { mutableStateOf(CYCLES_HIDDEN) }

    // Обновляем данные каждые 2 секунды, пока экран открыт
    LaunchedEffect(Unit) {
        while (true) {
            val (read, cycles) = withContext(Dispatchers.Default) {
                DeviceManager.read(context) to readCycleCount(context)
            }
            info = read
            cycleText = cycles?.toString() ?: CYCLES_HIDDEN
            delay(2000)
        }
    }

    var speed by remember { mutableStateOf<NetSpeed?>(null) }
    LaunchedEffect(Unit) {
        NetSpeedMonitor.flow(context).collect { speed = it }
    }

    // Заголовок внутри экрана убран (пустой title), все 5 виджетов идут одним столбцом
    val scrollState = rememberScrollState()
    ScreenScaffold(title = "", onBack = onBack, accent = NeonCyan) {
        val d = info
        if (d == null) {
            HintText("Загрузка…")
        } else {
            // Прокрутка включается только если высота ограничена: вложенный scroll внутри
            // уже прокручиваемого контейнера иначе роняет приложение
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val scrollModifier = if (constraints.hasBoundedHeight) {
                    Modifier.verticalScroll(scrollState)
                } else {
                    Modifier
                }
                Column(
                    Modifier
                        .fillMaxWidth()
                        .then(scrollModifier),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    // 1. Устройство
                    CCard(NeonCyan, Modifier.fillMaxWidth()) {
                        CTitle("Устройство")
                        CRow("Имя устройства", d.deviceName)
                        CRow(
                            "Модель",
                            if (d.modelFriendly != null) "${d.modelFriendly} (${d.modelCode})" else d.modelCode
                        )
                        CRow("Производитель", d.manufacturer)
                        CRow("Процессор", d.processor)
                    }

                    // 2. Оперативная память
                    CCard(NeonMagenta, Modifier.fillMaxWidth()) {
                        CTitle("Оперативная память", NeonMagenta)
                        val frac = if (d.ramTotalMb > 0) d.ramUsedMb.toFloat() / d.ramTotalMb else 0f
                        CBar(frac, NeonMagenta)
                        CRow("Всего", "${fmt1(d.ramTotalMb / 1024.0)} ГБ")
                        CRow("Занято", "${fmt1(d.ramUsedMb / 1024.0)} ГБ")
                        CRow("Свободно", "${fmt1((d.ramTotalMb - d.ramUsedMb) / 1024.0)} ГБ")
                    }

                    // 3. Внутренняя память
                    CCard(NeonGreen, Modifier.fillMaxWidth()) {
                        CTitle("Внутренняя память", NeonGreen)
                        val frac = if (d.storageTotalGb > 0) (d.storageUsedGb / d.storageTotalGb).toFloat() else 0f
                        CBar(frac, NeonGreen)
                        CRow("Всего", "${fmt1(d.storageTotalGb)} ГБ")
                        CRow("Занято", "${fmt1(d.storageUsedGb)} ГБ")
                        CRow("Свободно", "${fmt1(d.storageTotalGb - d.storageUsedGb)} ГБ")
                    }

                    // 4. Батарея
                    CCard(NeonCyan, Modifier.fillMaxWidth()) {
                        CTitle("Батарея")
                        CBar(d.batteryPercent / 100f, if (d.batteryPercent <= 20) NeonRed else NeonCyan)
                        CRow(
                            "Заряд",
                            "${d.batteryPercent}%" + if (d.charging) " (заряжается)" else ""
                        )
                        CRow(
                            "Нагрев",
                            d.batteryTempC?.let { "${fmt1(it.toDouble())} °C" } ?: "недоступно"
                        )
                        CRow("Циклы заряда", cycleText)
                        val fullMah = d.fullEstimateMah
                        val designMah = d.designMah
                        if (fullMah != null && designMah != null && designMah > 0) {
                            val health = (fullMah * 100 / designMah).toInt().coerceIn(0, 100)
                            CRow("Состояние (оценка)", "≈ $health %")
                        }
                    }

                    // 5. Скорость интернета, «Подключение» первой строкой
                    CCard(NeonGreen, Modifier.fillMaxWidth()) {
                        CTitle("Скорость интернета", NeonGreen)
                        val sp = speed
                        if (sp == null) {
                            HintText("Измеряю…")
                        } else {
                            val linkDown = sp.linkDownKbps
                            val frac = if (sp.downBps != null && linkDown != null && linkDown > 0) {
                                (sp.downBps / 1000.0 / linkDown).toFloat()
                            } else {
                                0f
                            }
                            CBar(frac, NeonGreen)
                            CRow("Подключение", sp.transport)
                            CRow("Загрузка ↓", NeonSpeedText(sp.downBps), NeonGreen)
                            CRow("Отдача ↑", NeonSpeedText(sp.upBps), NeonCyan)
                        }
                    }
                }
            }
        }
    }
}
