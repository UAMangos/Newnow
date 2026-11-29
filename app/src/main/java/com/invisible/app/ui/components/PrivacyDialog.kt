package com.invisible.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.invisible.app.ui.theme.BodyStyle
import com.invisible.app.ui.theme.NeonCyan

/** Окно приватности на первом запуске. */
@Composable
fun PrivacyDialog(onAccept: () -> Unit) {
    Box(Modifier.fillMaxSize()) {
    NeonBackground()
    Box(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        NeonCard(color = NeonCyan) {
            SectionTitle("Конфиденциальность")
            Text(
                text = "Все данные обрабатываются только на вашем телефоне и никуда не отправляются.",
                style = BodyStyle.copy(fontSize = 15.sp)
            )
            Text(
                text = "Исключения: экран «Погода» отправляет примерные координаты в сервисы Open-Meteo и OpenStreetMap, " +
                    "чтобы узнать погоду и название места, а необязательный запрос к OpenCellID выполняется " +
                    "только если вы сами введёте свой API-ключ на экране «Сотовая вышка».",
                style = BodyStyle.copy(fontSize = 15.sp)
            )
            Spacer(Modifier.height(6.dp))
            NeonButton("Понятно", NeonCyan, onClick = onAccept)
        }
    }
}
}
