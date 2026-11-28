package com.invisible.app.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.invisible.app.data.model.DeviceInfo
import com.invisible.app.ui.theme.*
import com.invisible.app.util.DeviceNameMapper
import com.invisible.app.viewmodel.DeviceViewModel

@Composable
fun DeviceScreen() {
    val viewModel: DeviceViewModel = viewModel()
    val context = LocalContext.current
    val deviceInfo = viewModel.deviceInfo.collectAsState(initial = null as DeviceInfo?).value

    LaunchedEffect(Unit) {
        viewModel.loadDeviceInfo(context)
    }

    Column(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp)
    ) {
        Text(text = "Мой телефон", style = DisplayStyle)

        if (deviceInfo == null) {
            Text(text = "Загрузка...", style = BodyStyle)
        } else {
            infoRow("Имя устройства", deviceInfo.name)
            infoRow("Модель", deviceInfo.model)
            infoRow("Производитель", "${DeviceNameMapper.getManufacturer(deviceInfo.model)}")
            infoRow("Ядра процессора", "${deviceInfo.cpuCores}")
            infoRow("Макс. частота CPU", "${deviceInfo.maxCpuFreq} МГц")
            infoRow("RAM", "${deviceInfo.ramUsed} ГБ / ${deviceInfo.ramTotal} ГБ")
            infoRow("Батарея", "${deviceInfo.batteryLevel}%")
            infoRow("Температура", "${deviceInfo.batteryTemp.toInt()}°С")
            infoRow("Занято памяти", "${deviceInfo.storageUsed} ГБ / ${deviceInfo.storageTotal} ГБ")

            Text(text = "Частоты ядер", style = TitleStyle)
            LazyColumn {
                items(deviceInfo.cpuFreqs) { freq ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(text = "Ядро ${freq.core}", style = BodyStyle, modifier = Modifier.width(60.dp))
                        Text(text = "${freq.freqMhz} МГц", style = BodyStyle)
                    }
                }
            }
        }
    }
}

@Composable
private fun infoRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text = label, style = BodyStyle, modifier = Modifier.weight(1f))
        Text(text = value, style = CaptionStyle, color = TextSecondary)
    }
}
