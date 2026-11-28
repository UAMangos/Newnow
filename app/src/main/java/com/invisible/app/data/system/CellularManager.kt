package com.invisible.app.data.system

import android.content.Context
import android.telephony.CellInfo
import android.telephony.CellInfoCdma
import android.telephony.CellInfoGsm
import android.telephony.CellInfoLte
import android.telephony.CellInfoNr
import android.telephony.CellInfoWcdma
import android.telephony.CellSignalStrengthCdma
import android.telephony.CellSignalStrengthGsm
import android.telephony.CellSignalStrengthLte
import android.telephony.CellSignalStrengthNr
import android.telephony.CellSignalStrengthWcdma
import android.telephony.CellIdentityCdma
import android.telephony.CellIdentityGsm
import android.telephony.CellIdentityLte
import android.telephony.CellIdentityNr
import android.telephony.CellIdentityWcdma
import android.telephony.TelephonyManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class CellTowerInfo(
    val operatorName: String,
    val networkType: String,
    val networkTypeInt: Int,
    val cellId: Int?,
    val lac: Int?,
    val tac: Int?,
    val pci: Int?,
    val dbm: Int?,
    val asu: Int?,
    val timingAdvance: Int?,
    val estimatedDistanceMeters: Double?
)

class CellularManager private constructor(context: Context) {

    private val telephonyManager = context.getSystemService(Context.TELEPHONY_SERVICE) as TelephonyManager

    companion object {
        @Volatile private var instance: CellularManager? = null
        fun getInstance(context: Context): CellularManager {
            return instance ?: synchronized(this) {
                instance ?: CellularManager(context.applicationContext).also { instance = it }
            }
        }

        fun estimateDistanceFromSignal(dbm: Int): Double {
            val absDbm = Math.abs(dbm.toDouble())
            return when {
                absDbm <= 70 -> 10.0
                absDbm <= 80 -> 50.0
                absDbm <= 90 -> 200.0
                absDbm <= 100 -> 500.0
                else -> 1000.0
            }
        }
    }

    fun getOperatorName(): String {
        return telephonyManager.networkOperatorName
    }

    suspend fun getAllCellInfo(): List<CellTowerInfo> {
        return withContext(Dispatchers.IO) {
            val allCellInfo = telephonyManager.allCellInfo
            val result = mutableListOf<CellTowerInfo>()
            allCellInfo?.forEach { cellInfo ->
                when (cellInfo) {
                    is CellInfoLte -> {
                        val identity = cellInfo.cellIdentity as? CellIdentityLte ?: return@forEach
                        val strength = cellInfo.cellSignalStrength as? CellSignalStrengthLte ?: return@forEach
                        result.add(CellTowerInfo(
                            operatorName = telephonyManager.networkOperatorName,
                            networkType = "LTE",
                            networkTypeInt = TelephonyManager.NETWORK_TYPE_LTE,
                            cellId = identity.ci,
                            lac = identity.tac,
                            tac = identity.tac,
                            pci = identity.pci,
                            dbm = strength.dbm,
                            asu = strength.asuLevel,
                            timingAdvance = strength.timingAdvance,
                            estimatedDistanceMeters = if (strength.timingAdvance > 0) strength.timingAdvance * 78.0 else null
                        ))
                    }
                    is CellInfoNr -> {
                        val identity = cellInfo.cellIdentity as? CellIdentityNr ?: return@forEach
                        val strength = cellInfo.cellSignalStrength as? CellSignalStrengthNr ?: return@forEach
                        result.add(CellTowerInfo(
                            operatorName = telephonyManager.networkOperatorName,
                            networkType = "5G NR",
                            networkTypeInt = TelephonyManager.NETWORK_TYPE_NR,
                            cellId = identity.nci.toInt(),
                            lac = null,
                            tac = identity.tac,
                            pci = identity.pci,
                            dbm = strength.dbm,
                            asu = strength.asuLevel,
                            timingAdvance = null,
                            estimatedDistanceMeters = null
                        ))
                    }
                    is CellInfoWcdma -> {
                        val identity = cellInfo.cellIdentity as? CellIdentityWcdma ?: return@forEach
                        val strength = cellInfo.cellSignalStrength as? CellSignalStrengthWcdma ?: return@forEach
                        result.add(CellTowerInfo(
                            operatorName = telephonyManager.networkOperatorName,
                            networkType = "WCDMA",
                            networkTypeInt = TelephonyManager.NETWORK_TYPE_UMTS,
                            cellId = identity.cid,
                            lac = identity.lac,
                            tac = null,
                            pci = identity.psc,
                            dbm = strength.dbm,
                            asu = strength.asuLevel,
                            timingAdvance = null,
                            estimatedDistanceMeters = null
                        ))
                    }
                    is CellInfoGsm -> {
                        val identity = cellInfo.cellIdentity as? CellIdentityGsm ?: return@forEach
                        val strength = cellInfo.cellSignalStrength as? CellSignalStrengthGsm ?: return@forEach
                        result.add(CellTowerInfo(
                            operatorName = telephonyManager.networkOperatorName,
                            networkType = "GSM",
                            networkTypeInt = TelephonyManager.NETWORK_TYPE_GSM,
                            cellId = identity.cid,
                            lac = identity.lac,
                            tac = null,
                            pci = null,
                            dbm = strength.dbm,
                            asu = strength.asuLevel,
                            timingAdvance = null,
                            estimatedDistanceMeters = null
                        ))
                    }
                    is CellInfoCdma -> {
                        val identity = cellInfo.cellIdentity as? CellIdentityCdma ?: return@forEach
                        val strength = cellInfo.cellSignalStrength as? CellSignalStrengthCdma ?: return@forEach
                        result.add(CellTowerInfo(
                            operatorName = telephonyManager.networkOperatorName,
                            networkType = "CDMA",
                            networkTypeInt = TelephonyManager.NETWORK_TYPE_CDMA,
                            cellId = identity.basestationId,
                            lac = identity.networkId,
                            tac = null,
                            pci = null,
                            dbm = strength.dbm,
                            asu = strength.asuLevel,
                            timingAdvance = null,
                            estimatedDistanceMeters = null
                        ))
                    }
                }
            }
            result
        }
    }
}
