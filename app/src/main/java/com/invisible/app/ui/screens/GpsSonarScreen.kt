package com.invisible.app.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.invisible.app.ui.theme.*
import com.invisible.app.viewmodel.GpsViewModel

@Composable
fun GpsSonarScreen() {
    val viewModel: GpsViewModel = viewModel()
    val sonarOn = remember { mutableStateOf(false) }

    Column(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp)
    ) {
        Text(text = "GPS Сонар", style = DisplayStyle)

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Switch(checked = sonarOn.value, onCheckedChange = { sonarOn.value = it })
            Text(text = if (sonarOn.value) "Сонар включён" else "Сонар выключен", style = BodyStyle)
        }

        if (!viewModel.isGpsEnabled()) {
            Text(text = "GPS не включён", style = CaptionStyle, color = TextSecondary)
        }

        val location = viewModel.getLastKnownLocation()
        if (location != null) {
            Text(text = "Широта: ${location.latitude}", style = TitleStyle)
            Text(text = "Долгота: ${location.longitude}", style = TitleStyle)
            Text(text = "Точность: ${location.accuracy} м", style = BodyStyle)
            Text(text = "Высота: ${location.altitude} м", style = BodyStyle)
        } else {
            Text(text = "Местоположение не определено", style = CaptionStyle, color = TextSecondary)
        }
    }
}
