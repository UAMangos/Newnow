package com.invisible.app.ui.screens

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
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
import com.invisible.app.audio.MusicPulse
import com.invisible.app.data.datastore.ScreensaverInfo
import com.invisible.app.data.datastore.Screensavers
import com.invisible.app.data.datastore.SettingsRepository
import com.invisible.app.ui.components.HintText
import com.invisible.app.ui.components.NeonButton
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
        PulseCard()
    }
}

/** Тумблер «Пульс в такт музыке» и запрос доступа к звуку для анализатора ритма. */
@Composable
private fun PulseCard() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val flow = remember { SettingsRepository.isPulseEnabled(context) }
    val enabled by flow.collectAsState(initial = true)
    var granted by remember { mutableStateOf(MusicPulse.hasPermission(context)) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        granted = ok
    }

    SectionTitle("Пульс")
    NeonCard(color = NeonGreen) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = "Пульс в такт музыке",
                    style = BodyStyle.copy(
                        color = Color.White,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                )
                Text(
                    text = "элементы заставки подпрыгивают на ударах баса (у разбитого экрана пульса нет)",
                    style = CaptionStyle.copy(fontSize = 13.sp)
                )
            }
            Spacer(Modifier.width(12.dp))
            Switch(
                checked = enabled,
                onCheckedChange = { value ->
                    AudioEngine.click()
                    scope.launch { SettingsRepository.setPulseEnabled(context, value) }
                    if (value && !granted) launcher.launch(Manifest.permission.RECORD_AUDIO)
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
        if (enabled) {
            HintText(
                if (granted) "Работает по реальному звуку музыки."
                else "Доступ к звуку не выдан, поэтому пульс идёт ровным «дыханием», без привязки к ритму. " +
                    "Приложению нужен доступ только для чтения уровня своей музыки, микрофон не записывается."
            )
            if (!granted) {
                NeonButton(text = "Выдать доступ", color = NeonGreen) {
                    launcher.launch(Manifest.permission.RECORD_AUDIO)
                }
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
