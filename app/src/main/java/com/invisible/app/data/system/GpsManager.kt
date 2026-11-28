package com.invisible.app.data.system

import android.content.Context
import android.location.Address
import android.location.Geocoder
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Looper
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class GpsLocation(
    val latitude: Double,
    val longitude: Double,
    val accuracy: Float,
    val altitude: Double,
    val provider: String,
    val address: String
)

class GpsManager private constructor(private val context: Context) {

    private val locationManager: LocationManager = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager

    companion object {
        @Volatile private var instance: GpsManager? = null
        fun getInstance(context: Context): GpsManager {
            return instance ?: synchronized(this) {
                instance ?: GpsManager(context.applicationContext).also { instance = it }
            }
        }
    }

    fun isGpsEnabled(): Boolean {
        return locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER) ||
            locationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
    }

    fun requestLocationUpdates(listener: LocationListener, minTime: Long = 5000, minDistance: Float = 5f) {
        try {
            val fineGranted = ContextCompat.checkSelfPermission(
                context,
                android.Manifest.permission.ACCESS_FINE_LOCATION
            ) == android.content.pm.PackageManager.PERMISSION_GRANTED
            val coarseGranted = ContextCompat.checkSelfPermission(
                context,
                android.Manifest.permission.ACCESS_COARSE_LOCATION
            ) == android.content.pm.PackageManager.PERMISSION_GRANTED
            if (fineGranted || coarseGranted) {
                locationManager.requestLocationUpdates(LocationManager.GPS_PROVIDER, minTime, minDistance, listener, Looper.getMainLooper())
                locationManager.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, minTime, minDistance, listener, Looper.getMainLooper())
            }
        } catch (e: Exception) {
            // Ignore permission/security exceptions
        }
    }

    fun removeLocationUpdates(listener: LocationListener) {
        try {
            locationManager.removeUpdates(listener)
        } catch (e: Exception) {
            // Ignore
        }
    }

    fun getLastKnownLocation(): Location? {
        var lastLocation: Location? = null
        try {
            val fineGranted = ContextCompat.checkSelfPermission(
                context,
                android.Manifest.permission.ACCESS_FINE_LOCATION
            ) == android.content.pm.PackageManager.PERMISSION_GRANTED
            val coarseGranted = ContextCompat.checkSelfPermission(
                context,
                android.Manifest.permission.ACCESS_COARSE_LOCATION
            ) == android.content.pm.PackageManager.PERMISSION_GRANTED
            if (fineGranted || coarseGranted) {
                val gpsLoc = locationManager.getLastKnownLocation(LocationManager.GPS_PROVIDER)
                val networkLoc = locationManager.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
                if (gpsLoc != null && networkLoc != null) {
                    lastLocation = if (gpsLoc.time > networkLoc.time) gpsLoc else networkLoc
                } else {
                    lastLocation = gpsLoc ?: networkLoc
                }
            }
        } catch (e: Exception) {
            // Ignore
        }
        return lastLocation
    }

    suspend fun getCurrentLocation(): GpsLocation? {
        return withContext(Dispatchers.IO) {
            val location = getLastKnownLocation() ?: return@withContext null
            val rawAddress: String = try {
                val geocoder = Geocoder(context)
                val addresses = geocoder.getFromLocation(location.latitude, location.longitude, 1)
                addresses?.firstOrNull()?.let { addr ->
                    val lines = mutableListOf<String>()
                    val maxLines = addr.maxAddressLineIndex
                    for (i in 0 until maxLines) {
                        val line = addr.getAddressLine(i)
                        if (line != null) lines.add(line)
                    }
                    lines.joinToString(", ")
                } ?: ""
            } catch (e: Exception) {
                ""
            }
            GpsLocation(
                latitude = location.latitude,
                longitude = location.longitude,
                accuracy = location.accuracy,
                altitude = location.altitude,
                provider = location.provider ?: "",
                address = rawAddress
            )
        }
    }

    suspend fun getAddress(latitude: Double, longitude: Double): String? {
        return withContext(Dispatchers.IO) {
            try {
                val geocoder = Geocoder(context)
                val addresses = geocoder.getFromLocation(latitude, longitude, 1)
                addresses?.firstOrNull()?.let { addr ->
                    val lines = mutableListOf<String>()
                    for (i in 0 until addr.maxAddressLineIndex) {
                        lines.add(addr.getAddressLine(i))
                    }
                    lines.joinToString(", ")
                }
            } catch (e: Exception) {
                null
            }
        }
    }
}
