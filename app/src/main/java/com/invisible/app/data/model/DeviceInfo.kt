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
    val cpuTempC: Float?,
    val batteryTempC: Float?,
    val batteryPercent: Int,
    val charging: Boolean,
    val batteryCycles: Int?,
    /** Ток батареи в мА: «+» идёт зарядка, «−» идёт разряд. null, если система не отдаёт. */
    val currentMa: Int? = null,
    /** Текущий накопленный заряд (CHARGE_COUNTER), мАч. */
    val chargeNowMah: Int? = null,
    /** Расчётная полная ёмкость по уровню заряда, мАч. */
    val fullEstimateMah: Int? = null,
    /** Проектная ёмкость из PowerProfile, мАч. */
    val designMah: Int? = null
)
