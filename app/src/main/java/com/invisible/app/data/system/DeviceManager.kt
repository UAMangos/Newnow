package com.invisible.app.data.system

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.Settings
import com.invisible.app.data.model.DeviceInfo
import com.invisible.app.util.DeviceNameMapper
import kotlin.math.abs
import kotlin.math.roundToInt

object DeviceManager {

    fun read(context: Context): DeviceInfo {
        val code = Build.MODEL ?: "unknown"
        val friendly = DeviceNameMapper.friendlyModel(code)
        val manufacturer = (Build.MANUFACTURER ?: "").replaceFirstChar { it.uppercase() }

        val cr = context.contentResolver
        val userName = runCatching { Settings.Global.getString(cr, "device_name") }.getOrNull()
            ?: runCatching { Settings.Secure.getString(cr, "bluetooth_name") }.getOrNull()
        val deviceName = if (userName.isNullOrBlank()) (friendly ?: code) else userName

        // Процессор
        var soc = ""
        var socMaker = ""
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            soc = Build.SOC_MODEL ?: ""
            socMaker = Build.SOC_MANUFACTURER ?: ""
        }
        val processor = run {
            val nice = DeviceNameMapper.friendlyChip(soc)
            when {
                nice != null -> "$nice ($soc)"
                soc.isNotBlank() && !soc.equals("unknown", true) -> "$socMaker $soc".trim()
                else -> Build.HARDWARE ?: "—"
            }
        }

        val cores = Runtime.getRuntime().availableProcessors()

        // Оперативная память
        val mi = ActivityManager.MemoryInfo()
        runCatching {
            (context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(mi)
        }
        val ramTotal = mi.totalMem / (1024L * 1024L)
        val ramUsed = (mi.totalMem - mi.availMem) / (1024L * 1024L)

        // Внутренняя память
        var stTotal = 0.0
        var stUsed = 0.0
        runCatching {
            val stat = StatFs(Environment.getDataDirectory().path)
            val total = stat.blockCountLong * stat.blockSizeLong
            val free = stat.availableBlocksLong * stat.blockSizeLong
            val gb = 1024.0 * 1024.0 * 1024.0
            stTotal = total / gb
            stUsed = (total - free) / gb
        }

        // Батарея
        val bat = runCatching {
            context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        }.getOrNull()
        val level = bat?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = bat?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        val percent = if (level >= 0 && scale > 0) level * 100 / scale else 0
        val tempRaw = bat?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE) ?: Int.MIN_VALUE
        val batteryTemp = if (tempRaw == Int.MIN_VALUE) null else tempRaw / 10f
        val status = bat?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL

        val full = status == BatteryManager.BATTERY_STATUS_FULL
        val metrics = readBatteryMetrics(context, percent, charging, full)

        return DeviceInfo(
            deviceName = deviceName,
            modelFriendly = friendly,
            modelCode = code,
            manufacturer = manufacturer,
            processor = processor,
            coresCount = cores,
            ramUsedMb = ramUsed,
            ramTotalMb = ramTotal,
            storageUsedGb = stUsed,
            storageTotalGb = stTotal,
            batteryTempC = batteryTemp,
            batteryPercent = percent,
            charging = charging,
            currentMa = metrics.currentMa,
            chargeNowMah = metrics.chargeNowMah,
            fullEstimateMah = metrics.fullEstimateMah,
            designMah = metrics.designMah
        )
    }

    /** Проектная ёмкость не меняется, поэтому скрытый PowerProfile читаем один раз. */
    @Volatile
    private var designMahCache: Int? = null

    @Volatile
    private var designMahRead = false

    private fun designCapacityMah(context: Context): Int? {
        if (designMahRead) return designMahCache
        val v = runCatching {
            val cls = Class.forName("com.android.internal.os.PowerProfile")
            val obj = cls.getConstructor(Context::class.java).newInstance(context.applicationContext)
            val cap = cls.getMethod("getBatteryCapacity").invoke(obj) as Double
            if (cap > 100.0) cap.roundToInt() else null
        }.getOrNull()
        designMahCache = v
        designMahRead = true
        return v
    }

    private class BatteryMetrics(
        val currentMa: Int?,
        val chargeNowMah: Int?,
        val fullEstimateMah: Int?,
        val designMah: Int?
    )

    /**
     * Ток и ёмкость через BatteryManager.
     *  - CURRENT_NOW у разных производителей приходит в мкА или в мА, а знак у части телефонов
     *    инвертирован. Единицы определяем по величине (десятки тысяч и больше: мкА), а знак
     *    берём из состояния зарядки: идёт зарядка — «+», иначе «−».
     *  - CHARGE_COUNTER обычно в мкАч (иногда в мАч).
     *  - Проектную ёмкость отдаёт скрытый PowerProfile (через рефлексию, может быть недоступен).
     */
    private fun readBatteryMetrics(context: Context, percent: Int, charging: Boolean, full: Boolean): BatteryMetrics {
        val bm = runCatching { context.getSystemService(Context.BATTERY_SERVICE) as BatteryManager }.getOrNull()

        val currentMa = runCatching {
            val raw = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW) ?: Int.MIN_VALUE
            if (raw == Int.MIN_VALUE) {
                null
            } else {
                val mag = abs(raw.toLong())
                val ma = (if (mag >= 10_000L) mag / 1000L else mag).toInt()
                if (ma == 0) 0 else if (charging || full) ma else -ma
            }
        }.getOrNull()

        val chargeNowMah = runCatching {
            val raw = bm?.getLongProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER) ?: Long.MIN_VALUE
            if (raw == Long.MIN_VALUE || raw <= 0L) null
            else (if (raw >= 20_000L) raw / 1000L else raw).toInt()
        }.getOrNull()

        val designMah = designCapacityMah(context)

        val fullEstimate = if (chargeNowMah != null && percent in 5..100) {
            (chargeNowMah * 100.0 / percent).roundToInt()
        } else {
            null
        }

        return BatteryMetrics(currentMa, chargeNowMah, fullEstimate, designMah)
    }
}
