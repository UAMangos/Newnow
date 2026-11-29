package com.invisible.app.ui.screens

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import android.location.LocationManager
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.invisible.app.audio.AudioEngine
import com.invisible.app.data.datastore.SettingsRepository
import com.invisible.app.data.system.CellSnapshot
import com.invisible.app.data.system.CellularTools
import com.invisible.app.ui.components.HintText
import com.invisible.app.ui.components.InfoRow
import com.invisible.app.ui.components.NeonButton
import com.invisible.app.ui.components.NeonCard
import com.invisible.app.ui.components.PermissionGate
import com.invisible.app.ui.components.ScreenScaffold
import com.invisible.app.ui.components.SectionTitle
import com.invisible.app.ui.components.TowerView
import com.invisible.app.ui.theme.BodyStyle
import com.invisible.app.ui.theme.NeonAmber
import com.invisible.app.ui.theme.NeonCyan
import com.invisible.app.ui.theme.NeonGreen
import com.invisible.app.ui.theme.NeonRed
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val CellAccent = NeonAmber

@Composable
fun CellularScreen(onBack: () -> Unit) {
    ScreenScaffold(
        title = "сотовая станция",
        onBack = onBack,
        accent = CellAccent,
        titleSize = 20.sp,
        titleGap = 48.dp
    ) {
        PermissionGate(
            permissions = listOf(
                android.Manifest.permission.READ_PHONE_STATE,
                android.Manifest.permission.ACCESS_FINE_LOCATION
            ),
            rationale = "Чтобы прочитать данные сотовой сети, Android требует доступ к состоянию телефона и геолокации. Данные никуда не отправляются.",
            accent = CellAccent
        ) {
            CellularContent()
        }
    }
}

@SuppressLint("MissingPermission")
@Composable
private fun CellularContent() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var snap by remember { mutableStateOf<CellSnapshot?>(null) }
    var savedKey by remember { mutableStateOf("") }
    var keyInput by remember { mutableStateOf("") }
    var towerText by remember { mutableStateOf<String?>(null) }
    var looking by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        val k = SettingsRepository.getOpenCellIdKey(context) ?: ""
        savedKey = k
        keyInput = k
    }

    // Обновляем данные вышки каждые 3 секунды
    LaunchedEffect(Unit) {
        while (true) {
            snap = withContext(Dispatchers.Default) { CellularTools.read(context) }
            delay(3000)
        }
    }

    val s = snap
    TowerView(
        level = s?.level ?: 0,
        color = CellAccent,
        modifier = Modifier.fillMaxWidth(),
        onPulse = { AudioEngine.dataTransfer() }
    )

    if (s == null) {
        HintText("Читаю данные сети…")
        return
    }

    if (!s.simReady) {
        HintText("SIM-карта не готова или нет сети. Данные вышки могут быть недоступны.")
    }

    NeonCard(CellAccent) {
        SectionTitle("Сеть", CellAccent)
        InfoRow("Оператор", s.operator)
        InfoRow("Тип сети", s.networkType)
        InfoRow("Технология вышки", s.tech)
        InfoRow("Cell ID", s.cellId)
        InfoRow(if (s.tech.startsWith("LTE") || s.tech.startsWith("5G")) "TAC" else "LAC", s.area)
        InfoRow("PCI", s.pci)
        InfoRow(
            "Сигнал",
            if (s.dbm != null) "${s.dbm} dBm (${s.level} из 4)" else "недоступно"
        )
        s.asu?.let { InfoRow("ASU", it.toString()) }
    }

    val est = CellularTools.estimateDistance(s)
    NeonCard(NeonCyan) {
        SectionTitle("Расстояние до вышки")
        if (est != null) {
            InfoRow("Примерно", CellularTools.formatDistance(est.first), NeonGreen)
            HintText("Метод: ${est.second}. Android не сообщает координаты вышки, поэтому это только оценка.")
        } else {
            HintText("Недостаточно данных для оценки. Попробуйте на открытом месте с сетью.")
        }
        towerText?.let { InfoRow("По базе OpenCellID", it, NeonGreen) }
    }

    // Ключ OpenCellID (необязательно)
    NeonCard(CellAccent) {
        SectionTitle("OpenCellID (необязательно)", CellAccent)
        HintText("Если вы введёте свой API-ключ OpenCellID, приложение запросит координаты вышки из их базы и посчитает реальное расстояние. Без ключа всё работает только на телефоне.")
        val shape = RoundedCornerShape(10.dp)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(Color(0x22FFFFFF))
                .border(1.dp, CellAccent.copy(alpha = 0.6f), shape)
                .padding(12.dp)
        ) {
            BasicTextField(
                value = keyInput,
                onValueChange = { keyInput = it },
                singleLine = true,
                textStyle = BodyStyle.copy(color = Color.White, fontSize = 15.sp),
                cursorBrush = SolidColor(CellAccent),
                modifier = Modifier.fillMaxWidth()
            )
            if (keyInput.isEmpty()) {
                HintText("Вставьте API-ключ")
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            NeonButton("Сохранить ключ", CellAccent) {
                scope.launch {
                    SettingsRepository.saveOpenCellIdKey(context, keyInput)
                    savedKey = keyInput.trim()
                    AudioEngine.click()
                }
            }
            if (savedKey.isNotBlank()) {
                NeonButton(if (looking) "Ищу…" else "Уточнить по базе", NeonCyan) {
                    if (!looking) {
                        scope.launch {
                            looking = true
                            towerText = null
                            try {
                                val pos = CellularTools.fetchTowerPosition(savedKey, s)
                                if (pos == null) {
                                    towerText = "вышка не найдена в базе (или нет интернета)"
                                } else {
                                    val me = lastKnown(context)
                                    if (me == null) {
                                        towerText = "вышка найдена, но нет координат телефона"
                                    } else {
                                        val out = FloatArray(1)
                                        Location.distanceBetween(
                                            me.latitude, me.longitude, pos.first, pos.second, out
                                        )
                                        towerText = CellularTools.formatDistance(out[0].toDouble())
                                    }
                                }
                            } finally {
                                looking = false
                            }
                        }
                    }
                }
            }
        }
    }
}

@SuppressLint("MissingPermission")
private fun lastKnown(context: Context): Location? =
    try {
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        lm.getLastKnownLocation(LocationManager.GPS_PROVIDER)
            ?: lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
            ?: lm.getLastKnownLocation(LocationManager.PASSIVE_PROVIDER)
    } catch (_: Exception) {
        null
    }
