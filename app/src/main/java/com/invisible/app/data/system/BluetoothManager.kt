package com.invisible.app.data.system

import android.app.Activity
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import androidx.core.app.ActivityCompat
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

data class BluetoothDeviceInfo(
    val name: String,
    val address: String?,
    val type: String,
    val rssi: Int,
    val distanceMeters: Double?
)

class BluetoothManager private constructor(context: Context) {

    private val bluetoothAdapter = BluetoothAdapter.getDefaultAdapter()
    private val scanner: BluetoothLeScanner? = bluetoothAdapter?.bluetoothLeScanner

    companion object {
        @Volatile private var instance: BluetoothManager? = null
        fun getInstance(context: Context): BluetoothManager {
            return instance ?: synchronized(this) {
                instance ?: BluetoothManager(context.applicationContext).also { instance = it }
            }
        }
    }

    fun isAvailable(): Boolean = bluetoothAdapter != null

    fun isEnabled(): Boolean = bluetoothAdapter?.isEnabled == true

    fun enableRequest(activity: Activity, requestCode: Int) {
        if (!isEnabled()) {
            val intent = Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE)
            ActivityCompat.startActivityForResult(activity, intent, requestCode, null)
        }
    }

    data class ClassicDevice(
        val name: String,
        val address: String,
        val bluetoothClass: BluetoothClass?,
        val bondState: Int
    )

    fun getPairedDevices(): List<ClassicDevice> {
        return bluetoothAdapter?.bondedDevices?.map { device ->
            ClassicDevice(
                name = device.name ?: "Скрытое устройство",
                address = device.address,
                bluetoothClass = device.bluetoothClass,
                bondState = device.bondState
            )
        } ?: emptyList()
    }

    fun typeString(deviceClass: BluetoothClass?): String {
        return if (deviceClass == null) "Неизвестный тип" else {
            when (deviceClass.majorDeviceClass) {
                BluetoothClass.Device.Major.AUDIO_VIDEO -> "Аудио/Видео"
                BluetoothClass.Device.Major.PHONE -> "Телефон"
                BluetoothClass.Device.Major.COMPUTER -> "Компьютер"
                BluetoothClass.Device.Major.PERIPHERAL -> "Периферия"
                else -> "Другое"
            }
        }
    }

    fun rssiToDistance(rssi: Int, txPower: Int = -59): Double {
        if (rssi == 0) return -1.0
        val ratio = rssi.toDouble() / txPower
        return if (ratio < 1.0) {
            Math.pow(ratio, 10.0)
        } else {
            Math.pow(10.0, (txPower - rssi) / 20.0)
        }
    }

    suspend fun scanBle(timeoutMs: Long = 5000): List<BluetoothDeviceInfo> {
        return withContext(kotlinx.coroutines.Dispatchers.IO) {
            val results = mutableListOf<BluetoothDeviceInfo>()
            val callback = object : ScanCallback() {
                override fun onScanResult(callbackType: Int, result: ScanResult) {
                    val device = result.device
                    val rssi = result.rssi
                    val name = device.name ?: "Скрытое устройство"
                    val type = typeString(device.bluetoothClass)
                    val distance = rssiToDistance(rssi)
                    results.add(BluetoothDeviceInfo(name, device.address, type, rssi, distance))
                }
            }
            val settings = ScanSettings.Builder()
                .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
                .build()
            scanner?.startScan(emptyList(), settings, callback)
            delay(timeoutMs)
            scanner?.stopScan(callback)
            results
        }
    }

    suspend fun scanClassic(timeoutMs: Long = 5000): List<BluetoothDeviceInfo> {
        return withContext(kotlinx.coroutines.Dispatchers.IO) {
            val paired = getPairedDevices()
            paired.map { device ->
                BluetoothDeviceInfo(
                    name = device.name,
                    address = device.address,
                    type = typeString(device.bluetoothClass),
                    rssi = -1,
                    distanceMeters = null
                )
            }
        }
    }
}
