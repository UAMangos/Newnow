package com.invisible.app.data.system

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.telephony.CellInfo
import android.telephony.CellInfoGsm
import android.telephony.CellInfoLte
import android.telephony.CellInfoNr
import android.telephony.CellInfoWcdma
import android.telephony.CellIdentityNr
import android.telephony.CellSignalStrengthNr
import android.telephony.TelephonyManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.pow

data class CellSnapshot(
    val operator: String,
    val networkType: String,
    val tech: String,
    val cellId: String,
    val area: String,
    val pci: String,
    val dbm: Int?,
    val level: Int,
    val asu: Int?,
    val timingAdvance: Int?,
    val mcc: String?,
    val mnc: String?,
    val cidNum: Long?,
    val areaNum: Int?,
    val simReady: Boolean
)

object CellularTools {

    private fun networkTypeName(t: Int): String = when (t) {
        TelephonyManager.NETWORK_TYPE_NR -> "5G (NR)"
        TelephonyManager.NETWORK_TYPE_LTE -> "4G (LTE)"
        TelephonyManager.NETWORK_TYPE_HSPAP,
        TelephonyManager.NETWORK_TYPE_HSPA,
        TelephonyManager.NETWORK_TYPE_HSDPA,
        TelephonyManager.NETWORK_TYPE_HSUPA,
        TelephonyManager.NETWORK_TYPE_UMTS -> "3G"
        TelephonyManager.NETWORK_TYPE_EDGE,
        TelephonyManager.NETWORK_TYPE_GPRS,
        TelephonyManager.NETWORK_TYPE_GSM -> "2G"
        else -> "Неизвестно"
    }

    private fun valid(v: Int): Int? = if (v == Int.MAX_VALUE || v < 0) null else v

    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    fun read(context: Context): CellSnapshot {
        val tm = context.applicationContext.getSystemService(Context.TELEPHONY_SERVICE) as TelephonyManager
        val op = tm.networkOperatorName?.takeIf { it.isNotBlank() } ?: "—"
        val simReady = tm.simState == TelephonyManager.SIM_STATE_READY
        val typeCode = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) tm.dataNetworkType else tm.networkType
        } catch (_: Exception) {
            TelephonyManager.NETWORK_TYPE_UNKNOWN
        }
        val netType = networkTypeName(typeCode)

        val cells: List<CellInfo> = try {
            tm.allCellInfo ?: emptyList()
        } catch (_: Exception) {
            emptyList()
        }
        val c = cells.firstOrNull { it.isRegistered } ?: cells.firstOrNull()

        var tech = "—"
        var cellId = "—"
        var area = "—"
        var pci = "—"
        var dbm: Int? = null
        var level = 0
        var asu: Int? = null
        var ta: Int? = null
        var mcc: String? = null
        var mnc: String? = null
        var cidNum: Long? = null
        var areaNum: Int? = null

        try {
            if (c is CellInfoLte) {
                val id = c.cellIdentity
                val ss = c.cellSignalStrength
                tech = "LTE"
                valid(id.ci)?.let { cellId = it.toString(); cidNum = it.toLong() }
                valid(id.tac)?.let { area = it.toString(); areaNum = it }
                valid(id.pci)?.let { pci = it.toString() }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    mcc = id.mccString
                    mnc = id.mncString
                }
                dbm = ss.dbm.takeIf { it != Int.MAX_VALUE && it < 0 }
                level = ss.level
                asu = ss.asuLevel
                ta = ss.timingAdvance.takeIf { it != Int.MAX_VALUE && it >= 0 }
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && c is CellInfoNr) {
                val id = c.cellIdentity as CellIdentityNr
                val ss = c.cellSignalStrength as CellSignalStrengthNr
                tech = "5G NR"
                if (id.nci != Long.MAX_VALUE) {
                    cellId = id.nci.toString()
                    cidNum = id.nci
                }
                valid(id.tac)?.let { area = it.toString(); areaNum = it }
                valid(id.pci)?.let { pci = it.toString() }
                mcc = id.mccString
                mnc = id.mncString
                dbm = ss.dbm.takeIf { it != Int.MAX_VALUE && it < 0 }
                level = ss.level
                asu = ss.asuLevel
            } else if (c is CellInfoGsm) {
                val id = c.cellIdentity
                val ss = c.cellSignalStrength
                tech = "GSM"
                valid(id.cid)?.let { cellId = it.toString(); cidNum = it.toLong() }
                valid(id.lac)?.let { area = it.toString(); areaNum = it }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    mcc = id.mccString
                    mnc = id.mncString
                }
                dbm = ss.dbm.takeIf { it != Int.MAX_VALUE && it < 0 }
                level = ss.level
                asu = ss.asuLevel
            } else if (c is CellInfoWcdma) {
                val id = c.cellIdentity
                val ss = c.cellSignalStrength
                tech = "3G WCDMA"
                valid(id.cid)?.let { cellId = it.toString(); cidNum = it.toLong() }
                valid(id.lac)?.let { area = it.toString(); areaNum = it }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    mcc = id.mccString
                    mnc = id.mncString
                }
                dbm = ss.dbm.takeIf { it != Int.MAX_VALUE && it < 0 }
                level = ss.level
                asu = ss.asuLevel
            }
        } catch (_: Exception) {
            // часть полей может быть недоступна, показываем что есть
        }

        return CellSnapshot(
            operator = op,
            networkType = netType,
            tech = tech,
            cellId = cellId,
            area = area,
            pci = pci,
            dbm = dbm,
            level = level,
            asu = asu,
            timingAdvance = ta,
            mcc = mcc,
            mnc = mnc,
            cidNum = cidNum,
            areaNum = areaNum,
            simReady = simReady
        )
    }

    /** Оценка расстояния до вышки в метрах и пояснение. Всегда приблизительная. */
    fun estimateDistance(s: CellSnapshot): Pair<Double, String>? {
        s.timingAdvance?.let {
            if (it in 0..1282) return Pair(it * 78.12, "по Timing Advance, примерно")
        }
        s.dbm?.let {
            val d = 100.0 * 10.0.pow((-65.0 - it) / 30.0)
            return Pair(d.coerceIn(50.0, 20000.0), "по уровню сигнала, примерно")
        }
        return null
    }

    fun formatDistance(m: Double): String =
        if (m >= 1000.0) String.format(java.util.Locale.US, "%.1f км", m / 1000.0)
        else String.format(java.util.Locale.US, "%.0f м", m)

    /** Координаты вышки из базы OpenCellID (нужен ключ пользователя). */
    suspend fun fetchTowerPosition(key: String, s: CellSnapshot): Pair<Double, Double>? =
        withContext(Dispatchers.IO) { fetchBlocking(key, s) }

    private fun fetchBlocking(key: String, s: CellSnapshot): Pair<Double, Double>? {
        val mcc = s.mcc ?: return null
        val mnc = s.mnc ?: return null
        val lac = s.areaNum ?: return null
        val cid = s.cidNum ?: return null
        var conn: HttpURLConnection? = null
        return try {
            val url = URL(
                "https://opencellid.org/cell/get?key=$key&mcc=$mcc&mnc=$mnc&lac=$lac&cellid=$cid&format=json"
            )
            conn = url.openConnection() as HttpURLConnection
            conn.connectTimeout = 7000
            conn.readTimeout = 7000
            if (conn.responseCode != 200) return null
            val json = JSONObject(conn.inputStream.bufferedReader().readText())
            if (json.has("lat") && json.has("lon")) Pair(json.getDouble("lat"), json.getDouble("lon")) else null
        } catch (_: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }
}
