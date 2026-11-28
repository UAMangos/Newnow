package com.invisible.app.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.invisible.app.ui.theme.*
import com.invisible.app.viewmodel.WifiViewModel

@Composable
fun WifiRadarScreen() {
    val viewModel: WifiViewModel = viewModel()

    Column(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp)
    ) {
        Text(text = "Wi-Fi Радар", style = DisplayStyle)

        val connection = viewModel.getCurrentConnection()
        if (connection != null) {
            Text(text = "SSID: ${connection.ssid ?: "Неизвестно"}", style = TitleStyle)
            Text(text = "IP: ${connection.ipAddress ?: "—"}", style = BodyStyle)
            Text(text = "Диапазон: ${connection.band}", style = BodyStyle)
            Text(text = "Скорость: ${connection.linkSpeedMbps} Мбит/с", style = BodyStyle)
            Text(text = "Сигнал: ${connection.signalLevel}/5", style = BodyStyle)
        } else {
            Text(text = "Wi-Fi подключение не активно", style = CaptionStyle, color = TextSecondary)
        }

        Button(onClick = { viewModel.startScan() }) {
            Text(text = "Сканировать сети", style = BodyStyle)
        }

        Text(text = "Кто в этой сети (требует ACCESS_LOCAL_NETWORK)", style = CaptionStyle, color = TextSecondary)
        Text(text = "Сканируйте только свою сеть", style = CaptionStyle, color = TextSecondary)
    }
}
