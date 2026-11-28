package com.invisible.app.data.model

data class DeviceInfo(
    val name: String,
    val model: String,
    val cpuCores: Int,
    val maxCpuFreq: Long,
    val ramUsed: Long,
    val ramTotal: Long,
    val batteryLevel: Int,
    val batteryTemp: Float,
    val cpuFreqs: List<CpuFreq> = emptyList(),
    val storageUsed: Long = 0,
    val storageTotal: Long = 0
)

data class CpuFreq(val core: Int, val freqMhz: Long)
