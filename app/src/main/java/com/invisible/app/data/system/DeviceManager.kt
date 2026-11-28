package com.invisible.app.data.system

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.provider.Settings
import java.io.File
import com.invisible.app.data.model.CpuFreq
import com.invisible.app.data.model.DeviceInfo
import com.invisible.app.util.DeviceNameMapper

object DeviceManager {

    fun getDeviceInfo(context: Context): DeviceInfo {
        val model = Build.MODEL
        val friendlyName = DeviceNameMapper.getFriendlyName(model)
        val name = try {
            Settings.Global.getString(context.contentResolver, Settings.Global.DEVICE_NAME)
        } catch (_: Exception) {
            null
        }
        val deviceName = if (name.isNullOrEmpty()) friendlyName else name

        val cpuCores = Runtime.getRuntime().availableProcessors()
        val maxFreq = try {
            getMaxCpuFreq()
        } catch (_: Exception) {
            0L
        }

        val ramInfo = try {
            val stats = ActivityManager.MemoryInfo()
            (context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).apply { getMemoryInfo(stats) }
            stats
        } catch (_: Exception) {
            null
        }
        val ramTotal = ramInfo?.totalMem?.div(1024L * 1024L) ?: 0L
        val ramUsed = ramInfo?.let { (it.totalMem - it.availMem).div(1024L * 1024L) } ?: 0L

        val batteryPercent = try {
            val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
            if (level >= 0 && scale > 0) level * 100 / scale else 0
        } catch (_: Exception) {
            0
        }

        val batteryTemp = try {
            val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0
        } catch (_: Exception) {
            0
        } / 10f

        val cpuFreqs = try {
            readCpuFreqs()
        } catch (_: Exception) {
            emptyList()
        }

        return DeviceInfo(
            name = deviceName,
            model = model,
            cpuCores = cpuCores,
            maxCpuFreq = maxFreq,
            ramUsed = ramUsed,
            ramTotal = ramTotal,
            batteryLevel = batteryPercent,
            batteryTemp = batteryTemp,
            cpuFreqs = cpuFreqs,
            storageUsed = getStorageUsed(),
            storageTotal = getStorageTotal()
        )
    }

    private fun getMaxCpuFreq(): Long {
        val cpuDir = File("/sys/devices/system/cpu")
        val cores = cpuDir.listFiles { f ->
            f.name.startsWith("cpu") && f.name.substringAfter("cpu").toIntOrNull() != null
        } ?: return 0L
        var maxFreq = 0L
        for (core in cores) {
            val freqFile = File(core, "cpufreq/cpuinfo_max_freq")
            freqFile.bufferedReader().use { reader ->
                val line = reader.readLine()
                val f = line?.toLongOrNull() ?: 0L
                if (f > maxFreq) maxFreq = f / 1000
            }
        }
        return maxFreq
    }

    private fun readCpuFreqs(): List<CpuFreq> {
        val cpuDir = File("/sys/devices/system/cpu")
        val cores = cpuDir.listFiles { f ->
            f.name.startsWith("cpu") && f.name.substringAfter("cpu").toIntOrNull() != null
        } ?: return emptyList()
        return cores.sortedBy { it.name }.map { core ->
            val freqFile = File(core, "cpufreq/scaling_cur_freq")
            val freq = freqFile.bufferedReader().use { reader ->
                reader.readLine()?.toLongOrNull() ?: 0L
            } / 1000
            CpuFreq(core.name.removePrefix("cpu").toIntOrNull() ?: 0, freq)
        }
    }

    private fun getStorageUsed(): Long {
        val stat = android.os.StatFs(Environment.getDataDirectory().path)
        val blockSize = stat.blockSizeLong
        val totalBlocks = stat.blockCountLong
        val availBlocks = stat.availableBlocksLong
        return (totalBlocks - availBlocks) * blockSize / 1024L / 1024L / 1024L
    }

    private fun getStorageTotal(): Long {
        val stat = android.os.StatFs(Environment.getDataDirectory().path)
        val blockSize = stat.blockSizeLong
        val totalBlocks = stat.blockCountLong
        return totalBlocks * blockSize / 1024L / 1024L / 1024L
    }
}
