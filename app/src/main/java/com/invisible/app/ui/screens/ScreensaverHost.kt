package com.invisible.app.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import com.invisible.app.audio.AudioEngine
import com.invisible.app.data.datastore.Screensavers
import com.invisible.app.ui.components.ExitOverlayCrack
import com.invisible.app.ui.components.ExitOverlayHyperjump
import com.invisible.app.ui.components.ExitOverlayParticles
import com.invisible.app.ui.components.ExitOverlayVortex

/**
 * Плазменный шар — отдельный экран со своей музыкой, он занимает экран целиком.
 * Остальные заставки рисуются поверх главного экрана: эффект «ломает» его, а тихий джаз продолжает играть.
 */
fun isFullScreenSaver(id: String): Boolean = id == Screensavers.PLASMA

/** Заставка-эффект поверх главного экрана. Повторяется, пока пользователь не коснётся экрана. */
@Composable
fun EffectScreensaver(id: String, onExit: () -> Unit) {
    // музыка главного экрана продолжает играть (повторный запуск безвреден)
    LaunchedEffect(id) { AudioEngine.playHomeMusic() }
    Box(Modifier.fillMaxSize()) {
        when (id) {
            Screensavers.VORTEX -> ExitOverlayVortex(onDone = {}, loop = true, onTap = onExit)
            Screensavers.PARTICLES -> ExitOverlayParticles(onDone = {}, loop = true, onTap = onExit)
            Screensavers.HYPERJUMP -> ExitOverlayHyperjump(onDone = {}, loop = true, onTap = onExit)
            Screensavers.CRACK -> ExitOverlayCrack(onDone = {}, loop = true, onTap = onExit)
            else -> Unit
        }
    }
}
