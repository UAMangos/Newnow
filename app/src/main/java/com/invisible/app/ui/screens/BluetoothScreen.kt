package com.invisible.app.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.invisible.app.ui.theme.*
import com.invisible.app.viewmodel.BluetoothViewModel

@Composable
fun BluetoothScreen() {
    val viewModel: BluetoothViewModel = viewModel()

    Column(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp)
    ) {
        Text(text = "Bluetooth", style = DisplayStyle)

        if (!viewModel.isAvailable()) {
            Text(text = "Bluetooth не поддерживается", style = CaptionStyle, color = TextSecondary)
        } else if (!viewModel.isEnabled()) {
            Text(text = "Bluetooth выключен", style = CaptionStyle, color = TextSecondary)
            Button(onClick = { /* enable request needs activity */ }) {
                Text(text = "Включить Bluetooth", style = BodyStyle)
            }
        } else {
            Text(text = "Bluetooth включён", style = CaptionStyle, color = NeonGreen)
            val devices = viewModel.getPairedDevices()
            if (devices.isEmpty()) {
                Text(text = "Сопряжённые устройства не найдены", style = CaptionStyle, color = TextSecondary)
            } else {
                devices.forEach { device ->
                    Text(
                        text = "${device.name} (${device.address}) - ${viewModel.typeString(device.bluetoothClass)}",
                        style = BodyStyle
                    )
                }
            }
        }
    }
}
