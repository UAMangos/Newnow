package com.invisible.app.data.system

import android.annotation.SuppressLint
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.ConnectException
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.atomic.AtomicInteger

data class WifiState(
    val connected: Boolean,
    val ssid: String?,
    val ip: String?,
    val rssi: Int,
    val bars: Int,
    val frequencyMhz: Int,
    val speedMbps: Int
)

data class WifiNet(
    val ssid: String,
    val bssid: String,
    val rssi: Int,
    val bars: Int,
    val security: String,
    val band: String
)

data class LanHost(val ip: String, val name: String?, val isSelf: Boolean)

object WifiTools {

    fun barsFromRssi(rssi: Int): Int = when {
        rssi >= -55 -> 4
        rssi >= -65 -> 3
        rssi >= -75 -> 2
        rssi >= -85 -> 1
        else -> 0
    }

    fun bandOf(freq: Int): String = when {
        freq in 2400..2500 -> "2.4 ГГц"
        freq in 4900..5900 -> "5 ГГц"
        freq in 5925..7125 -> "6 ГГц"
        else -> "—"
    }

    private fun wifiManager(context: Context): WifiManager =
        context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager

    /** Локальный IPv4-адрес в Wi-Fi сети и длина префикса. */
    fun localIpv4(context: Context): Pair<String, Int>? {
        return try {
            val cm = context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            @Suppress("DEPRECATION")
            val net = cm.allNetworks.firstOrNull {
                cm.getNetworkCapabilities(it)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
            } ?: return null
            val addr = cm.getLinkProperties(net)?.linkAddresses
                ?.firstOrNull { it.address is Inet4Address && !it.address.isLoopbackAddress }
                ?: return null
            Pair(addr.address.hostAddress ?: return null, addr.prefixLength)
        } catch (_: Exception) {
            null
        }
    }

    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    fun current(context: Context): WifiState? {
        return try {
            val wm = wifiManager(context)
            if (!wm.isWifiEnabled) return null
            val info = wm.connectionInfo ?: return null
            val raw = info.ssid
            val unknown = raw == null || raw == WifiManager.UNKNOWN_SSID || raw == "<unknown ssid>"
            val ssid = if (unknown) null else raw.removeSurrounding("\"")
            val ip = localIpv4(context)?.first
            val connected = ip != null || info.networkId != -1
            WifiState(
                connected = connected,
                ssid = ssid,
                ip = ip,
                rssi = info.rssi,
                bars = barsFromRssi(info.rssi),
                frequencyMhz = info.frequency,
                speedMbps = info.linkSpeed
            )
        } catch (_: Exception) {
            null
        }
    }

    @Suppress("DEPRECATION")
    fun startScan(context: Context): Boolean =
        try {
            wifiManager(context).startScan()
        } catch (_: Exception) {
            false
        }

    @SuppressLint("MissingPermission")
    fun scanResults(context: Context): List<WifiNet> {
        return try {
            wifiManager(context).scanResults.map { r ->
                val caps = r.capabilities ?: ""
                val security = when {
                    caps.contains("WPA3") || caps.contains("SAE") -> "WPA3"
                    caps.contains("WPA2") -> "WPA2"
                    caps.contains("WPA") -> "WPA"
                    caps.contains("WEP") -> "WEP"
                    else -> "Открытая"
                }
                @Suppress("DEPRECATION")
                val name = r.SSID ?: ""
                WifiNet(
                    ssid = name,
                    bssid = r.BSSID ?: "",
                    rssi = r.level,
                    bars = barsFromRssi(r.level),
                    security = security,
                    band = bandOf(r.frequency)
                )
            }.sortedByDescending { it.rssi }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun isAlive(host: String): Boolean {
        try {
            val addr = InetAddress.getByName(host)
            if (addr.isReachable(300)) return true
            for (port in intArrayOf(80, 443, 445)) {
                try {
                    Socket().use { s ->
                        s.connect(InetSocketAddress(addr, port), 200)
                        return true
                    }
                } catch (e: ConnectException) {
                    // "refused" означает, что устройство существует, но порт закрыт
                    if (e.message?.contains("refused", ignoreCase = true) == true) return true
                } catch (_: IOException) {
                }
            }
        } catch (_: Exception) {
        }
        return false
    }

    private fun resolveName(host: String): String? =
        try {
            InetAddress.getByName(host).canonicalHostName.takeIf { it != host }
        } catch (_: Exception) {
            null
        }

    /**
     * Сканирует подсеть /24 вокруг адреса телефона.
     * Работает в фоне и не блокирует интерфейс.
     */
    suspend fun discoverHosts(
        context: Context,
        onProgress: suspend (Int) -> Unit,
        onFound: suspend (LanHost) -> Unit
    ) {
        withContext(Dispatchers.IO) {
            val local = localIpv4(context) ?: return@withContext
            val own = local.first
            val parts = own.split(".")
            if (parts.size != 4) return@withContext
            val base = parts.take(3).joinToString(".")
            val sem = Semaphore(48)
            val done = AtomicInteger(0)
            coroutineScope {
                (1..254).map { n ->
                    async {
                        sem.withPermit {
                            val host = "$base.$n"
                            if (isAlive(host)) {
                                onFound(LanHost(host, resolveName(host), host == own))
                            }
                            onProgress(done.incrementAndGet())
                        }
                    }
                }.awaitAll()
            }
        }
    }
}
