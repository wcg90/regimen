package com.regimen.app.ui.navigation

import android.content.Intent
import com.regimen.app.alarms.AlarmConstants

data class AppLaunchRequest(
    val destinationRoute: String?,
    val openNumericHabitId: Long? = null,
    val nonce: Long = System.nanoTime()
)

fun Intent.toAppLaunchRequest(): AppLaunchRequest? {
    val destination = getStringExtra(AlarmConstants.EXTRA_NAV_DESTINATION)
        ?.takeIf { route -> RegimenDestination.entries.any { it.route == route } }
    val numericHabitId = getLongExtra(AlarmConstants.EXTRA_OPEN_NUMERIC_HABIT_ID, -1L)
        .takeIf { it > 0L }
    if (destination == null && numericHabitId == null) {
        return null
    }
    return AppLaunchRequest(
        destinationRoute = destination,
        openNumericHabitId = numericHabitId
    )
}
