package com.invisible.app.data.system

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.NetworkInfo
import android.net.wifi.ScanResult
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class WifiConnection(
    val ssid: String?,
    val bssid: String?,
    val ipAddress: String?,
    val frequency: Int,
    val linkSpeedMbps: Int,
    val signalLevel: Int,
    val band: String
)

data class WifiNetwork(
    val ssid: String,
    val bssid: String?,
    val signalLevel: Int,
    val frequency: Int,
    val band: String,
    val capabilities: String
)

class WiFiManager private constructor(context: Context) {

    private val wifiManager = context.getSystemService(Context.WIFI_SERVICE) as WifiManager
    private val connectivityManager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

    companion object {
        @Volatile private var instance: WiFiManager? = null
        fun getInstance(context: Context): WiFiManager {
            return instance ?: synchronized(this) {
                instance ?: WiFiManager(context.applicationContext).also { instance = it }
            }
        }
    }

    fun isWifiEnabled(): Boolean = wifiManager.isWifiEnabled

    fun getCurrentConnection(): WifiConnection? {
        val wifiInfo = wifiManager.connectionInfo
        val ssid = wifiInfo.ssid?.removeSurrounding("\"")
        val bssid = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) null else wifiInfo.bssid
        val ip = intToIp(wifiInfo.ipAddress)
        val frequency = wifiInfo.frequency
        val band = when {
            frequency >= 2400 && frequency <= 2500 -> "2.4 ГГц"
            frequency >= 5150 && frequency <= 5850 -> "5 ГГц"
            frequency >= 5925 && frequency <= 7125 -> "6 ГГц"
            else -> "Неизвестно"
        }
        val linkSpeed = wifiInfo.linkSpeed // Mbps
        val signalLevel = wifiManager.calculateSignalLevel(wifiInfo.rssi)
        return WifiConnection(
            ssid = ssid,
            bssid = bssid,
            ipAddress = ip,
            frequency = frequency,
            linkSpeedMbps = linkSpeed,
            signalLevel = signalLevel,
            band = band
        )
    }

    private fun intToIp(ipInt: Int): String? {
        return if (ipInt == 0) null else "${ipInt and 0xFF}.${ipInt shr 8 and 0xFF}.${ipInt shr 16 and 0xFF}.${ipInt shr 24 and 0xFF}"
    }

    fun getLocalIpAddress(): String? {
        val network = connectivityManager.activeNetwork ?: return null
        val caps = connectivityManager.getNetworkCapabilities(network) ?: return null
        return null
    }

    suspend fun scanNetworks(): List<WifiNetwork> {
        return withContext(Dispatchers.IO) {
            val results = wifiManager.scanResults
            results.map { result ->
                WifiNetwork(
                    ssid = result.SSID,
                    bssid = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) null else result.BSSID,
                    signalLevel = wifiManager.calculateSignalLevel(result.level),
                    frequency = result.frequency,
                    band = when {
                        result.frequency >= 2400 && result.frequency <= 2500 -> "2.4 ГГц"
                        result.frequency >= 5150 && result.frequency <= 5850 -> "5 ГГц"
                        result.frequency >= 5925 && result.frequency <= 7125 -> "6 ГГц"
                        else -> "Неизвестно"
                    },
                    capabilities = result.capabilities
                )
            }
        }
    }

    fun startScan(): Boolean {
        return try {
            wifiManager.startScan()
        } catch (e: Exception) {
            false
        }
    }
}
