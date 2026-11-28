package com.invisible.app.permission

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat

object PermissionHandler {

    fun hasPermission(context: Context, permission: String): Boolean =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    fun requestPermission(activity: Activity, permission: String, requestCode: Int) {
        ActivityCompat.requestPermissions(activity, arrayOf(permission), requestCode)
    }

    fun shouldShowRationale(activity: Activity, permission: String): Boolean =
        ActivityCompat.shouldShowRequestPermissionRationale(activity, permission)

    fun openAppSettings(activity: Activity) {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
            .setData(android.net.Uri.parse("package:${activity.packageName}"))
        activity.startActivity(intent)
    }

    // ACCESS_LOCAL_NETWORK must be requested as raw string on SDK >= 37
    fun getAccessLocalNetworkPermission(): String =
        if (Build.VERSION.SDK_INT >= 37) "android.permission.ACCESS_LOCAL_NETWORK"
        else "android.permission.ACCESS_LOCAL_NETWORK"
}
