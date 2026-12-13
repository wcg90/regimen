package com.regimen.app.healthconnect

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.health.connect.HealthConnectManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.regimen.app.data.model.HealthConnectMetric

object HealthConnectPermissions {
    const val READ_WEIGHT = "android.permission.health.READ_WEIGHT"
    const val READ_STEPS = "android.permission.health.READ_STEPS"
    const val READ_EXERCISE = "android.permission.health.READ_EXERCISE"
    const val READ_BLOOD_PRESSURE = "android.permission.health.READ_BLOOD_PRESSURE"
    const val READ_HEALTH_DATA_IN_BACKGROUND =
        "android.permission.health.READ_HEALTH_DATA_IN_BACKGROUND"
    const val READ_HEALTH_DATA_HISTORY =
        "android.permission.health.READ_HEALTH_DATA_HISTORY"

    const val ACTION_HEALTH_HOME_SETTINGS = "android.health.connect.action.HEALTH_HOME_SETTINGS"

    val allPermissions: Array<String> = arrayOf(
        READ_WEIGHT,
        READ_STEPS,
        READ_EXERCISE,
        READ_BLOOD_PRESSURE,
        READ_HEALTH_DATA_IN_BACKGROUND,
        READ_HEALTH_DATA_HISTORY
    )

    val coreMetricPermissions: Array<String> = arrayOf(
        READ_WEIGHT,
        READ_STEPS,
        READ_EXERCISE,
        READ_BLOOD_PRESSURE
    )

    fun isSupported(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return false
        return context.getSystemService(HealthConnectManager::class.java) != null
    }

    fun hasPermission(context: Context, permission: String): Boolean {
        if (!isSupported(context)) return false
        return ContextCompat.checkSelfPermission(context, permission) ==
            PackageManager.PERMISSION_GRANTED
    }

    fun hasAnyCorePermission(context: Context): Boolean {
        return coreMetricPermissions.any { hasPermission(context, it) }
    }

    fun hasAllCorePermissions(context: Context): Boolean {
        return coreMetricPermissions.all { hasPermission(context, it) }
    }

    fun hasBackgroundReadPermission(context: Context): Boolean {
        return hasPermission(context, READ_HEALTH_DATA_IN_BACKGROUND)
    }

    fun hasHistoryReadPermission(context: Context): Boolean {
        return hasPermission(context, READ_HEALTH_DATA_HISTORY)
    }

    fun hasPermissionForMetric(context: Context, metric: HealthConnectMetric): Boolean {
        return when (metric) {
            HealthConnectMetric.NONE -> true
            HealthConnectMetric.WEIGHT -> hasPermission(context, READ_WEIGHT)
            HealthConnectMetric.STEPS -> hasPermission(context, READ_STEPS)
            HealthConnectMetric.WALK_SESSION -> hasPermission(context, READ_EXERCISE)
            HealthConnectMetric.BLOOD_PRESSURE -> hasPermission(context, READ_BLOOD_PRESSURE)
        }
    }

    fun createManagePermissionsIntent(context: Context): Intent? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return null
        return Intent(HealthConnectManager.ACTION_MANAGE_HEALTH_PERMISSIONS).apply {
            putExtra(Intent.EXTRA_PACKAGE_NAME, context.packageName)
        }
    }

    fun createHealthHomeSettingsIntent(): Intent = Intent(ACTION_HEALTH_HOME_SETTINGS)

    fun openManagePermissions(context: Context): Boolean {
        val manageIntent = createManagePermissionsIntent(context)?.apply {
            if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (manageIntent != null) {
            try {
                context.startActivity(manageIntent)
                return true
            } catch (_: ActivityNotFoundException) {
            } catch (_: SecurityException) {
            }
        }
        val homeIntent = createHealthHomeSettingsIntent().apply {
            if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            context.startActivity(homeIntent)
            true
        } catch (_: ActivityNotFoundException) {
            false
        } catch (_: SecurityException) {
            false
        }
    }
}
