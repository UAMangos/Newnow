package com.invisible.app.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.VibrationEffect
import android.os.Vibrator
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.sin
import kotlin.math.PI

class AudioEngine(private val context: Context) {

    private val sampleRate = 44100
    private var track: AudioTrack? = null

    private fun ensureTrack() {
        if (track == null) {
            track = AudioTrack(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build(),
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
                    .setSampleRate(sampleRate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build(),
                sampleRate * 2,
                AudioTrack.MODE_STREAM,
                AudioManager.AUDIO_SESSION_ID_GENERATE
            )
            track?.play()
        }
    }

    private fun release() {
        track?.stop()
        track?.release()
        track = null
    }

    private fun writeTone(freq: Float, durationMs: Long, volume: Float) {
        ensureTrack() ?: return
        val frames = (sampleRate * durationMs / 1000).toInt()
        val buffer = FloatArray(frames)
        for (i in 0 until frames) {
            val t = i / sampleRate.toFloat()
            buffer[i] = volume * sin(2f * PI * freq * t).toFloat()
        }
        val byteBuffer = ByteBuffer.allocate(frames * 4).order(ByteOrder.LITTLE_ENDIAN)
        for (sample in buffer) byteBuffer.putFloat(sample)
        byteBuffer.flip()
        track?.let { it.write(byteBuffer, 0, frames * 4) }
    }

    fun playTone(freq: Float, durationMs: Long, volume: Float = 0.5f) {
        writeTone(freq, durationMs, volume)
    }

    fun playClick() {
        playTone(880f, 50, 0.3f)
    }

    fun playPing() {
        playTone(1200f, 150, 0.4f)
    }

    fun playHeartbeat() {
        playTone(150f, 120, 0.6f)
        try { Thread.sleep(120) } catch (_: InterruptedException) {}
        playTone(180f, 120, 0.4f)
    }

    fun stop() {
        release()
    }

    fun vibrateLight() {
        val vibrator = context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
        vibrator.vibrate(VibrationEffect.createOneShot(40, VibrationEffect.DEFAULT_AMPLITUDE))
    }
}
