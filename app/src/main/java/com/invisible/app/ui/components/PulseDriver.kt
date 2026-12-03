package com.invisible.app.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.platform.LocalContext
import com.invisible.app.audio.MusicPulse

/**
 * Пока [active] = true, каждый кадр обновляет [MusicPulse.pulse] и (пере)подключает анализатор ритма.
 * Когда становится false или уходит из композиции, анализатор отключается, пульс обнуляется.
 */
@Composable
fun PulseDriver(active: Boolean) {
    val context = LocalContext.current
    DisposableEffect(active) {
        onDispose { MusicPulse.release() }
    }
    LaunchedEffect(active) {
        if (!active) return@LaunchedEffect
        var lastTry = 0L
        while (true) {
            withFrameNanos { now ->
                if (!MusicPulse.isLive && now - lastTry > 1_000_000_000L) {
                    lastTry = now
                    MusicPulse.tryAttach(context)
                }
                MusicPulse.tick()
            }
        }
    }
}
