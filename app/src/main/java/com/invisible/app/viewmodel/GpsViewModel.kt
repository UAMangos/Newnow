package com.invisible.app.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.invisible.app.data.system.GpsManager
import kotlinx.coroutines.launch

class GpsViewModel : ViewModel() {

    private var _gpsManager: GpsManager? = null
    private val gpsManager: GpsManager
        get() = _gpsManager ?: throw IllegalStateException("Context not set")

    fun init(context: Context) {
        _gpsManager = GpsManager.getInstance(context.applicationContext)
    }

    fun isGpsEnabled(): Boolean = gpsManager.isGpsEnabled()

    fun getLastKnownLocation() = gpsManager.getLastKnownLocation()

    fun requestLocationUpdates(listener: android.location.LocationListener) {
        gpsManager.requestLocationUpdates(listener)
    }

    fun removeLocationUpdates(listener: android.location.LocationListener) {
        gpsManager.removeLocationUpdates(listener)
    }
}
