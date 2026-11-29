package com.invisible.app.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.setValue
import com.invisible.app.ui.theme.NeonAmber
import androidx.compose.ui.platform.LocalContext
import com.invisible.app.data.model.DeviceInfo
import com.invisible.app.data.system.DeviceManager
import com.invisible.app.data.system.NetSpeed
import com.invisible.app.data.system.NetSpeedMonitor
import com.invisible.app.ui.components.HintText
import com.invisible.app.ui.components.InfoRow
import com.invisible.app.ui.components.NeonBar
import com.invisible.app.ui.components.NeonCard
import com.invisible.app.ui.components.ScreenScaffold
import com.invisible.app.ui.components.SectionTitle
import com.invisible.app.ui.theme.NeonCyan
import com.invisible.app.ui.theme.NeonGreen
import com.invisible.app.ui.theme.NeonMagenta
import com.invisible.app.ui.theme.NeonRed
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.util.Locale

private fun NeonSpeedText(bps: Double?): String = NetSpeedMonitor.format(bps)

private fun fmt1(v: Double): String = String.format(Locale.US, "%.1f", v)

@Composable
fun DeviceScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    var info by remember { mutableStateOf<DeviceInfo?>(null) }

    // Обновляем данные каждые 2 секунды, пока экран открыт
    LaunchedEffect(Unit) {
        while (true) {
            info = withContext(Dispatchers.Default) { DeviceManager.read(context) }
            delay(2000)
        }
    }

    var speed by remember { mutableStateOf<NetSpeed?>(null) }
    LaunchedEffect(Unit) {
        NetSpeedMonitor.flow(context).collect { speed = it }
    }

    ScreenScaffold(title = "Мой телефон", onBack = onBack, accent = NeonCyan) {
        val d = info
        if (d == null) {
            HintText("Загрузка…")
        } else {
            NeonCard(NeonCyan) {
                SectionTitle("Устройство")
                InfoRow("Имя устройства", d.deviceName)
                InfoRow(
                    "Модель",
                    if (d.modelFriendly != null) "${d.modelFriendly} (${d.modelCode})" else d.modelCode
                )
                InfoRow("Производитель", d.manufacturer)
                InfoRow("Процессор", d.processor)
                InfoRow("Ядер", d.coresCount.toString())
            }

            NeonCard(NeonMagenta) {
                SectionTitle("Оперативная память", NeonMagenta)
                val frac = if (d.ramTotalMb > 0) d.ramUsedMb.toFloat() / d.ramTotalMb else 0f
                NeonBar(frac, NeonMagenta)
                InfoRow("Занято", "${fmt1(d.ramUsedMb / 1024.0)} ГБ")
                InfoRow("Свободно", "${fmt1((d.ramTotalMb - d.ramUsedMb) / 1024.0)} ГБ")
                InfoRow("Всего", "${fmt1(d.ramTotalMb / 1024.0)} ГБ")
            }

            NeonCard(NeonGreen) {
                SectionTitle("Внутренняя память", NeonGreen)
                val frac = if (d.storageTotalGb > 0) (d.storageUsedGb / d.storageTotalGb).toFloat() else 0f
                NeonBar(frac, NeonGreen)
                InfoRow("Занято", "${fmt1(d.storageUsedGb)} ГБ")
                InfoRow("Свободно", "${fmt1(d.storageTotalGb - d.storageUsedGb)} ГБ")
                InfoRow("Всего", "${fmt1(d.storageTotalGb)} ГБ")
            }

            NeonCard(NeonCyan) {
                SectionTitle("Батарея и температура")
                NeonBar(d.batteryPercent / 100f, if (d.batteryPercent <= 20) NeonRed else NeonCyan)
                InfoRow(
                    "Заряд",
                    "${d.batteryPercent}%" + if (d.charging) " (заряжается)" else ""
                )
                InfoRow(
                    "Температура батареи",
                    d.batteryTempC?.let { "${fmt1(it.toDouble())} °C" } ?: "недоступно"
                )
                InfoRow(
                    "Температура процессора",
                    d.cpuTempC?.let { "${fmt1(it.toDouble())} °C" } ?: "недоступно"
                )
                InfoRow(
                    "Циклы зарядки",
                    d.batteryCycles?.toString() ?: "недоступно"
                )
                InfoRow(
                    "Сила тока",
                    d.currentMa?.let {
                        when {
                            it > 0 -> "+$it мА (зарядка)"
                            it < 0 -> "−${-it} мА (разряд)"
                            else -> "0 мА"
                        }
                    } ?: "недоступно",
                    when {
                        (d.currentMa ?: 0) > 0 -> NeonGreen
                        (d.currentMa ?: 0) < 0 -> NeonAmber
                        else -> Color.White
                    }
                )
                InfoRow("Текущая ёмкость", d.chargeNowMah?.let { "$it мАч" } ?: "недоступно")
                InfoRow(
                    "Полная ёмкость (расчёт)",
                    d.fullEstimateMah?.let { "≈ $it мАч" } ?: "недоступно"
                )
                InfoRow("Проектная ёмкость", d.designMah?.let { "$it мАч" } ?: "недоступно")
                if (d.fullEstimateMah != null && d.designMah != null && d.designMah > 0) {
                    val health = (d.fullEstimateMah * 100 / d.designMah).coerceIn(0, 100)
                    InfoRow("Состояние (оценка)", "≈ $health %")
                }
            }

            NeonCard(NeonGreen) {
                SectionTitle("Скорость интернета", NeonGreen)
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
                    NeonBar(frac, NeonGreen)
                    InfoRow("Загрузка ↓", NeonSpeedText(sp.downBps), NeonGreen)
                    InfoRow("Отдача ↑", NeonSpeedText(sp.upBps), NeonCyan)
                    InfoRow("Подключение", sp.transport)
                    InfoRow(
                        "Канал по оценке системы",
                        "↓ ${NetSpeedMonitor.formatKbps(sp.linkDownKbps)}  ↑ ${NetSpeedMonitor.formatKbps(sp.linkUpKbps)}"
                    )
                    HintText("Показан весь трафик телефона за последнюю секунду. Оценка канала приблизительная.")
                }
            }
        }
    }
}
