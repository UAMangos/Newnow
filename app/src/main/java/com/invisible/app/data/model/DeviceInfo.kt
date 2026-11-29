package com.invisible.app.data.model

data class DeviceInfo(
    val deviceName: String,
    val modelFriendly: String?,
    val modelCode: String,
    val manufacturer: String,
    val processor: String,
    val coresCount: Int,
    val ramUsedMb: Long,
    val ramTotalMb: Long,
    val storageUsedGb: Double,
    val storageTotalGb: Double,
    val cpuFreqsMhz: List<Long?>,
    val cpuTempC: Float?,
    val batteryTempC: Float?,
    val batteryPercent: Int,
    val charging: Boolean
)
