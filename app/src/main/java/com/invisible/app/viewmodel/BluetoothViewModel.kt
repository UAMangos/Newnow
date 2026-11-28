package com.invisible.app.viewmodel

import android.app.Activity
import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.invisible.app.data.system.BluetoothManager
import kotlinx.coroutines.launch

class BluetoothViewModel : ViewModel() {

    private var _bluetoothManager: BluetoothManager? = null
    private val bluetoothManager: BluetoothManager
        get() = _bluetoothManager ?: throw IllegalStateException("Context not set")

    fun init(context: Context) {
        _bluetoothManager = BluetoothManager.getInstance(context.applicationContext)
    }

    fun isAvailable(): Boolean = bluetoothManager.isAvailable()
    fun isEnabled(): Boolean = bluetoothManager.isEnabled()

    fun enableRequest(activity: Activity, requestCode: Int) {
        bluetoothManager.enableRequest(activity, requestCode)
    }

    fun getPairedDevices() = bluetoothManager.getPairedDevices()
    fun typeString(deviceClass: android.bluetooth.BluetoothClass?) = bluetoothManager.typeString(deviceClass)
    fun rssiToDistance(rssi: Int) = bluetoothManager.rssiToDistance(rssi)
}
