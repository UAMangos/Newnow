package com.invisible.app.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import androidx.lifecycle.viewModelScope
import com.invisible.app.data.model.DeviceInfo
import com.invisible.app.data.system.DeviceManager
import kotlinx.coroutines.launch

class DeviceViewModel : ViewModel() {

    private val _deviceInfo = MutableStateFlow<DeviceInfo?>(null)
    val deviceInfo: StateFlow<DeviceInfo?> = _deviceInfo

    fun loadDeviceInfo(context: Context) {
        viewModelScope.launch {
            _deviceInfo.value = DeviceManager.getDeviceInfo(context)
        }
    }
}
