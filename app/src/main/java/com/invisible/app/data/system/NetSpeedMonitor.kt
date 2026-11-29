package com.invisible.app.data.system

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.TrafficStats
import android.os.SystemClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import java.util.Locale

/** Мгновенная скорость интернета (бит/с) и оценка пропускной способности канала от системы. */
data class NetSpeed(
    val downBps: Double?,
    val upBps: Double?,
    val linkDownKbps: Int?,
    val linkUpKbps: Int?,
    val transport: String
)

object NetSpeedMonitor {

    /** Оценка канала по NetworkCapabilities активной сети. */
    private fun linkInfo(context: Context): Triple<Int?, Int?, String> {
        return try {
            val cm = context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val net = cm.activeNetwork ?: return Triple(null, null, "нет сети")
            val caps = cm.getNetworkCapabilities(net) ?: return Triple(null, null, "нет сети")
            val kind = when {
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "мобильная сеть"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> "VPN"
                else -> "другая"
            }
            val down = caps.linkDownstreamBandwidthKbps.takeIf { it > 0 }
            val up = caps.linkUpstreamBandwidthKbps.takeIf { it > 0 }
            Triple(down, up, kind)
        } catch (_: Exception) {
            Triple(null, null, "—")
        }
    }

    /**
     * Раз в интервал считает дельту байт TrafficStats (весь трафик телефона) и сглаживает.
     * Работает на Dispatchers.Default, UI не блокирует.
     */
    fun flow(context: Context, intervalMs: Long = 1000L): Flow<NetSpeed> = flow {
        var lastRx = TrafficStats.getTotalRxBytes()
        var lastTx = TrafficStats.getTotalTxBytes()
        var lastT = SystemClock.elapsedRealtime()
        var emaDown = 0.0
        var emaUp = 0.0
        var first = true
        while (true) {
            delay(intervalMs)
            val now = SystemClock.elapsedRealtime()
            val rx = TrafficStats.getTotalRxBytes()
            val tx = TrafficStats.getTotalTxBytes()
            val dt = (now - lastT) / 1000.0
            val supported = rx != TrafficStats.UNSUPPORTED.toLong() && tx != TrafficStats.UNSUPPORTED.toLong() &&
                lastRx != TrafficStats.UNSUPPORTED.toLong() && lastTx != TrafficStats.UNSUPPORTED.toLong()
            var down: Double? = null
            var up: Double? = null
            if (supported && dt > 0.0) {
                val d = ((rx - lastRx).coerceAtLeast(0L) * 8.0) / dt
                val u = ((tx - lastTx).coerceAtLeast(0L) * 8.0) / dt
                emaDown = if (first) d else emaDown * 0.4 + d * 0.6
                emaUp = if (first) u else emaUp * 0.4 + u * 0.6
                first = false
                down = emaDown
                up = emaUp
            }
            lastRx = rx
            lastTx = tx
            lastT = now
            val (ld, lu, kind) = linkInfo(context)
            emit(NetSpeed(down, up, ld, lu, kind))
        }
    }.flowOn(Dispatchers.Default)

    /** Бит/с -> «1.25 Мбит/с» или «340 Кбит/с». */
    fun format(bps: Double?): String {
        if (bps == null) return "недоступно"
        return if (bps >= 1_000_000.0) {
            String.format(Locale.US, "%.2f Мбит/с", bps / 1_000_000.0)
        } else {
            String.format(Locale.US, "%.0f Кбит/с", bps / 1000.0)
        }
    }

    fun formatKbps(kbps: Int?): String {
        if (kbps == null) return "—"
        return if (kbps >= 1000) String.format(Locale.US, "%.0f Мбит/с", kbps / 1000.0) else "$kbps Кбит/с"
    }
}
