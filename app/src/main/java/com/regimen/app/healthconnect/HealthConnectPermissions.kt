package com.regimen.app.healthconnect

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.health.connect.HealthConnectManager
import android.os.Build
import android.os.ext.SdkExtensions
import androidx.core.content.ContextCompat
import com.regimen.app.data.entity.Habit
import com.regimen.app.data.model.HealthConnectMetric

object HealthConnectPermissions {
    const val READ_WEIGHT = "android.permission.health.READ_WEIGHT"
    const val READ_STEPS = "android.permission.health.READ_STEPS"
    const val READ_EXERCISE = "android.permission.health.READ_EXERCISE"
    const val READ_BLOOD_PRESSURE = "android.permission.health.READ_BLOOD_PRESSURE"
    const val READ_MINDFULNESS = "android.permission.health.READ_MINDFULNESS"
    const val READ_SLEEP = "android.permission.health.READ_SLEEP"
    const val READ_NUTRITION = "android.permission.health.READ_NUTRITION"
    const val READ_HYDRATION = "android.permission.health.READ_HYDRATION"
    const val READ_DISTANCE = "android.permission.health.READ_DISTANCE"
    const val READ_ACTIVE_CALORIES_BURNED = "android.permission.health.READ_ACTIVE_CALORIES_BURNED"
    const val READ_FLOORS_CLIMBED = "android.permission.health.READ_FLOORS_CLIMBED"
    const val READ_BODY_FAT = "android.permission.health.READ_BODY_FAT"
    const val READ_RESTING_HEART_RATE = "android.permission.health.READ_RESTING_HEART_RATE"
    const val READ_BLOOD_GLUCOSE = "android.permission.health.READ_BLOOD_GLUCOSE"
    const val READ_HEALTH_DATA_IN_BACKGROUND =
        "android.permission.health.READ_HEALTH_DATA_IN_BACKGROUND"
    const val READ_HEALTH_DATA_HISTORY =
        "android.permission.health.READ_HEALTH_DATA_HISTORY"

    const val ACTION_HEALTH_HOME_SETTINGS = "android.health.connect.action.HEALTH_HOME_SETTINGS"

    val coreMetricPermissions: Array<String> = arrayOf(
        READ_WEIGHT,
        READ_STEPS,
        READ_EXERCISE,
        READ_BLOOD_PRESSURE,
        READ_MINDFULNESS,
        READ_SLEEP,
        READ_NUTRITION,
        READ_HYDRATION,
        READ_DISTANCE,
        READ_ACTIVE_CALORIES_BURNED,
        READ_FLOORS_CLIMBED,
        READ_BODY_FAT,
        READ_RESTING_HEART_RATE,
        READ_BLOOD_GLUCOSE
    )

    val allPermissions: Array<String> = coreMetricPermissions + arrayOf(
        READ_HEALTH_DATA_IN_BACKGROUND,
        READ_HEALTH_DATA_HISTORY
    )

    fun isSupported(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return false
        return context.getSystemService(HealthConnectManager::class.java) != null
    }

    fun isMindfulnessSupported(): Boolean {
        if (Build.VERSION.SDK_INT >= 36) return true
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return false
        return SdkExtensions.getExtensionVersion(Build.VERSION_CODES.UPSIDE_DOWN_CAKE) >= 15
    }

    fun requestablePermissions(): Array<String> {
        val mindfulnessAvailable = isMindfulnessSupported()
        return allPermissions
            .filter { perm -> mindfulnessAvailable || perm != READ_MINDFULNESS }
            .toTypedArray()
    }

    fun permissionForMetric(metric: HealthConnectMetric): String? = when (metric) {
        HealthConnectMetric.NONE -> null
        HealthConnectMetric.WEIGHT -> READ_WEIGHT
        HealthConnectMetric.STEPS, HealthConnectMetric.ACTIVE_HOURS -> READ_STEPS
        HealthConnectMetric.WALK_SESSION, HealthConnectMetric.WORKOUT -> READ_EXERCISE
        HealthConnectMetric.BLOOD_PRESSURE -> READ_BLOOD_PRESSURE
        HealthConnectMetric.MINDFULNESS -> READ_MINDFULNESS
        HealthConnectMetric.SLEEP -> READ_SLEEP
        HealthConnectMetric.NUTRITION -> READ_NUTRITION
        HealthConnectMetric.HYDRATION -> READ_HYDRATION
        HealthConnectMetric.DISTANCE -> READ_DISTANCE
        HealthConnectMetric.ACTIVE_CALORIES -> READ_ACTIVE_CALORIES_BURNED
        HealthConnectMetric.FLOORS_CLIMBED -> READ_FLOORS_CLIMBED
        HealthConnectMetric.BODY_FAT -> READ_BODY_FAT
        HealthConnectMetric.RESTING_HEART_RATE -> READ_RESTING_HEART_RATE
        HealthConnectMetric.BLOOD_GLUCOSE -> READ_BLOOD_GLUCOSE
    }

    fun hasPermission(context: Context, permission: String): Boolean {
        if (!isSupported(context)) return false
        if (permission == READ_MINDFULNESS && !isMindfulnessSupported()) return false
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
        val permission = permissionForMetric(metric) ?: return true
        return hasPermission(context, permission)
    }

    fun missingMetricsForHabits(
        context: Context,
        habits: List<Habit>
    ): List<HealthConnectMetric> {
        return habits
            .asSequence()
            .filter { !it.isArchived && it.healthConnectMetric != HealthConnectMetric.NONE }
            .map { it.healthConnectMetric }
            .distinct()
            .filter { !hasPermissionForMetric(context, it) }
            .toList()
    }

    fun missingPermissionsForHabits(
        context: Context,
        habits: List<Habit>
    ): List<String> {
        return missingMetricsForHabits(context, habits)
            .mapNotNull { permissionForMetric(it) }
            .distinct()
    }

    fun hasAnyPermissionForHabits(
        context: Context,
        habits: List<Habit>
    ): Boolean {
        val linkedMetrics = habits
            .asSequence()
            .filter { !it.isArchived && it.healthConnectMetric != HealthConnectMetric.NONE }
            .map { it.healthConnectMetric }
            .distinct()
            .toList()
        if (linkedMetrics.isEmpty()) {
            return hasAnyCorePermission(context)
        }
        return linkedMetrics.any { hasPermissionForMetric(context, it) }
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
