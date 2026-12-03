package com.invisible.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.invisible.app.audio.AudioEngine
import com.invisible.app.data.datastore.ScreensaverInfo
import com.invisible.app.data.datastore.Screensavers
import com.invisible.app.data.datastore.SettingsRepository
import com.invisible.app.ui.components.HintText
import com.invisible.app.ui.components.NeonCard
import com.invisible.app.ui.components.ScreenScaffold
import com.invisible.app.ui.components.SectionTitle
import com.invisible.app.ui.theme.BodyStyle
import com.invisible.app.ui.theme.CaptionStyle
import com.invisible.app.ui.theme.NeonCyan
import com.invisible.app.ui.theme.NeonGreen
import kotlinx.coroutines.launch

/** Экран «Настройки». Сейчас в нём один раздел: «Заставка». */
@Composable
fun SettingsScreen(onBack: () -> Unit) {
    ScreenScaffold(title = "Настройки", onBack = onBack, accent = NeonCyan) {
        SectionTitle("Заставка")
        HintText(
            "Заставка включается, когда вы долго не касаетесь экрана. " +
                "Если выключить все заставки, она не появится совсем."
        )
        NeonCard(color = NeonCyan) {
            Screensavers.all.forEach { info ->
                ScreensaverRow(info)
            }
        }
    }
}

@Composable
private fun ScreensaverRow(info: ScreensaverInfo) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val flow = remember(info.id) { SettingsRepository.isScreensaverEnabled(context, info.id) }
    val enabled by flow.collectAsState(initial = info.enabledByDefault)

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = info.title,
                style = BodyStyle.copy(
                    color = Color.White,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold
                )
            )
            Text(text = info.description, style = CaptionStyle.copy(fontSize = 13.sp))
        }
        Spacer(Modifier.width(12.dp))
        Switch(
            checked = enabled,
            onCheckedChange = { value ->
                AudioEngine.click()
                scope.launch { SettingsRepository.setScreensaverEnabled(context, info.id, value) }
            },
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = NeonGreen,
                uncheckedThumbColor = Color(0xFFAAAAAA),
                uncheckedTrackColor = Color(0xFF2A2A36),
                uncheckedBorderColor = Color(0xFF555566)
            )
        )
    }
}
