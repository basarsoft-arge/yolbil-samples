package com.basarsoft.connectedyolbil.core.location

// Android izin kontrolü ve izin isteme akışlarında kullanılan yardımcı işlevleri içerir.

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.app.ActivityCompat

class PermissionUtils {

    companion object {
        private const val PERMISSION_RESULT_CODE = 22112
        private var PERMISSIONS: Array<String>? = null
        var isFirstShow = false;




        fun checkRequiredPermissions(activity: Activity): Boolean {
            var result = true

            PERMISSIONS = when {
                android.os.Build.VERSION.SDK_INT >= 32 -> arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION,
                    Manifest.permission.POST_NOTIFICATIONS

                )

                android.os.Build.VERSION.SDK_INT in 29..31 -> arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION)

                else -> arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                )
            }

            result = hasPermissions(activity, PERMISSIONS!!)
            if (!result) {
                val prefs = activity.getSharedPreferences("permission_prefs", Context.MODE_PRIVATE)
                val deniedCount = prefs.getInt("permission_denied_count", 0)

                if (deniedCount < 2) {
                    ActivityCompat.requestPermissions(activity, PERMISSIONS!!, PERMISSION_RESULT_CODE)
                    prefs.edit().putInt("permission_denied_count", deniedCount + 1).apply()
                }
            }

            if (result) {
                activity.getSharedPreferences("permission_prefs", Context.MODE_PRIVATE)
                    .edit().putInt("permission_denied_count", 0).apply()
            }

            return result
        }

        fun hasCameraPermission(context: Context): Boolean {
            return ActivityCompat.checkSelfPermission(
                context, Manifest.permission.CAMERA
            ) == PackageManager.PERMISSION_GRANTED
        }

        fun requestCameraPermission(activity: Activity) {
            val permissions = arrayOf(Manifest.permission.CAMERA)
            val prefs = activity.getSharedPreferences("permission_prefs", Context.MODE_PRIVATE)
            val deniedCount = prefs.getInt("camera_permission_denied_count", 0)
            if (deniedCount < 2) {
                ActivityCompat.requestPermissions(activity, permissions, PERMISSION_RESULT_CODE)
                prefs.edit().putInt("camera_permission_denied_count", deniedCount + 1).apply()
            }
        }

        private fun hasPermissions(context: Context?, permissions: Array<String>): Boolean {
            if (context != null && permissions.isNotEmpty()) {
                for (permission in permissions) {
                    if (ActivityCompat.checkSelfPermission(
                            context,
                            permission
                        ) != PackageManager.PERMISSION_GRANTED
                    ) {
                        return false
                    }
                }
            }
            return true
        }

    }
}

