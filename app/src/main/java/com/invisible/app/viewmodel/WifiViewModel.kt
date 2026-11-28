package com.invisible.app.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.invisible.app.data.system.WiFiManager
import kotlinx.coroutines.launch

class WifiViewModel : ViewModel() {

    private var _wifiManager: WiFiManager? = null
    private val wifiManager: WiFiManager
        get() = _wifiManager ?: throw IllegalStateException("Context not set")

    fun init(context: Context) {
        _wifiManager = WiFiManager.getInstance(context.applicationContext)
    }

    fun isWifiEnabled(): Boolean = wifiManager.isWifiEnabled()

    fun getCurrentConnection() = wifiManager.getCurrentConnection()

    fun startScan(): Boolean = wifiManager.startScan()
}
