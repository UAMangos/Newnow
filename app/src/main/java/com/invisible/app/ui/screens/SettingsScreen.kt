package com.invisible.app.ui.screens

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import com.invisible.app.ui.components.Neon3DButton
import com.invisible.app.ui.components.Neon3DTextButton
import com.invisible.app.ui.components.NeonButton
import com.invisible.app.ui.components.NeonCard
import com.invisible.app.ui.components.ScreenScaffold
import com.invisible.app.ui.components.SectionTitle
import com.invisible.app.ui.theme.BodyStyle
import com.invisible.app.ui.theme.CaptionStyle
import com.invisible.app.ui.theme.NeonCyan
import com.invisible.app.ui.theme.NeonGreen
import kotlinx.coroutines.launch

/** Экран «Настройки»: раздел «Заставка» и тумблер пульса под музыку. */
@Composable
fun SettingsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val enabledFlow = remember { SettingsRepository.enabledScreensavers(context) }
    val enabledIds by enabledFlow.collectAsState(initial = listOf(Screensavers.PLASMA))

    ScreenScaffold(title = "Настройки", onBack = onBack, accent = NeonCyan) {
        SectionTitle("Заставка")
        HintText(
            "Заставка включается сама, если долго не касаться экрана. Кнопка ▶ у названия запускает её " +
                "сразу, чтобы посмотреть. Если выключить все заставки, сама она не появится."
        )
        NeonCard(color = NeonCyan) {
            Screensavers.all.forEach { info ->
                ScreensaverRow(info) {
                    AudioEngine.click()
                    ScreensaverLauncher.request.value = info.id
                }
            }
            NeonButton(text = "▶ Запустить выбранные", color = NeonGreen) {
                val next = Screensavers.pickNext(context, enabledIds)
                if (next != null) {
                    AudioEngine.click()
                    ScreensaverLauncher.request.value = next
                }
            }
            if (enabledIds.isEmpty()) {
                HintText("Сейчас выбрано ноль заставок: включите хотя бы одну тумблером.")
            } else {
                HintText("Если выбрано несколько, каждое нажатие показывает следующую по кругу.")
            }
        }
        PulseCard()
        SoundCard()
    }
}

/** Маленькая объёмная кнопка «запустить сейчас». */
@Composable
private fun PlayChip(onClick: () -> Unit) {
    Neon3DButton(
        color = NeonCyan,
        onClick = onClick,
        depth = 4.dp,
        cornerRadius = 10.dp,
        horizontalPadding = 12.dp,
        verticalPadding = 5.dp
    ) {
        Text(text = "▶", style = BodyStyle.copy(color = Color.White, fontSize = 14.sp))
    }
}

@Composable
private fun ScreensaverRow(info: ScreensaverInfo, onPlay: () -> Unit) {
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
        Spacer(Modifier.width(8.dp))
        PlayChip(onPlay)
        Spacer(Modifier.width(8.dp))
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
                    text = "заставка «танцует» под музыку: на каждом сильном ударе (бочка, бас) картинка " +
                        "подпрыгивает и вспыхивает. У разбитого экрана пульса нет",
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

/** Раздел «Звук»: общий выключатель звука (раньше был на главном экране) и музыка экрана запуска. */
@Composable
private fun SoundCard() {
    var soundOn by remember { mutableStateOf(AudioEngine.enabled) }
    var splashMusic by remember { mutableStateOf(AudioEngine.isSplashMusicEnabled()) }

    SectionTitle("Звук")
    NeonCard(color = NeonCyan) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = "Звук приложения",
                    style = BodyStyle.copy(color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                )
                Text(
                    text = "включает и выключает всю музыку и звуки кнопок",
                    style = CaptionStyle.copy(fontSize = 13.sp)
                )
            }
            Spacer(Modifier.width(12.dp))
            Neon3DTextButton(
                text = if (soundOn) "Звук: ВКЛ" else "Звук: ВЫКЛ",
                color = if (soundOn) NeonGreen else NeonCyan,
                onClick = {
                    soundOn = !soundOn
                    AudioEngine.enabled = soundOn
                    if (soundOn) {
                        AudioEngine.click()
                        // на главном экране музыка вернётся сама при следующем входе; здесь только щелчок
                    }
                }
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = "Музыка при запуске",
                    style = BodyStyle.copy(color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                )
                Text(
                    text = "ритмичная музыка с саксофоном звучит только на экране запуска приложения. " +
                        "Когда заставка включается сама от бездействия, играет музыка главного экрана",
                    style = CaptionStyle.copy(fontSize = 13.sp)
                )
            }
            Spacer(Modifier.width(12.dp))
            Switch(
                checked = splashMusic,
                onCheckedChange = { value ->
                    AudioEngine.click()
                    splashMusic = value
                    AudioEngine.setSplashMusicEnabled(value)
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
}
