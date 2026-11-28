package com.invisible.app.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.invisible.app.ui.theme.*

@Composable
fun PrivacyDialog(
    onAccept: () -> Unit,
    onDismiss: () -> Unit
) {
    val showApiKey = remember { mutableStateOf(false) }
    val apiKey = remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = "Конфиденциальность",
            style = TitleStyle,
            modifier = Modifier.padding(bottom = 12.dp)
        )
        Text(
            text = "Все данные анализируются локально на вашем устройстве. Ничего не передаётся по сети, " +
                "кроме опционального запроса к OpenCellID (только если вы введёте свой API-ключ).",
            style = BodyStyle,
            modifier = Modifier.padding(bottom = 16.dp)
        )

        if (showApiKey.value) {
            Text(
                text = "API-ключ OpenCellID (опционально)",
                style = CaptionStyle,
                modifier = Modifier.padding(bottom = 8.dp)
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            TextButton(onClick = onDismiss) {
                Text(text = "Отклонить", style = BodyStyle)
            }
            Button(
                onClick = onAccept,
                colors = ButtonDefaults.buttonColors(containerColor = NeonCyan, contentColor = BgVoid)
            ) {
                Text(text = "Понятно", style = BodyStyle)
            }
        }
    }
}
