package com.regimen.app.ui.navigation

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.regimen.app.AppContainer
import com.regimen.app.alarms.ReminderSettings
import com.regimen.app.ui.habits.HabitsScreen
import com.regimen.app.ui.habits.HabitsViewModel
import com.regimen.app.ui.meds.MedsScreen
import com.regimen.app.ui.meds.MedsViewModel
import com.regimen.app.ui.reports.ReportsScreen
import com.regimen.app.ui.reports.ReportsViewModel
import com.regimen.app.ui.settings.SettingsScreen

private const val SETTINGS_ROUTE = "settings"

@Composable
fun RegimenApp(
    container: AppContainer,
    medsViewModel: MedsViewModel,
    habitsViewModel: HabitsViewModel,
    reportsViewModel: ReportsViewModel,
    launchRequest: AppLaunchRequest? = null,
    onConsumeLaunchRequest: () -> Unit = {},
    hasNotificationPermission: Boolean,
    onRequestNotificationPermission: () -> Unit,
    onRequestExactAlarmPermission: () -> Unit,
    onRequestHealthConnectPermissions: () -> Unit
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination
    val isSettingsRoute = currentDestination?.route == SETTINGS_ROUTE
    var pendingNumericHabitId by remember { mutableStateOf<Long?>(null) }
    val reminderSettings by container.reminderPreferences.settingsFlow.collectAsStateWithLifecycle(
        initialValue = ReminderSettings()
    )

    LaunchedEffect(launchRequest) {
        val request = launchRequest ?: return@LaunchedEffect
        val targetRoute = request.destinationRoute
        if (targetRoute != null && RegimenDestination.entries.any { it.route == targetRoute }) {
            navController.navigate(targetRoute) {
                popUpTo(navController.graph.findStartDestination().id) {
                    saveState = true
                }
                launchSingleTop = true
                restoreState = true
            }
        }
        if (request.openNumericHabitId != null) {
            pendingNumericHabitId = request.openNumericHabitId
        }
        onConsumeLaunchRequest()
    }

    val openSettings = {
        navController.navigate(SETTINGS_ROUTE) {
            launchSingleTop = true
        }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        bottomBar = {
            if (!isSettingsRoute) {
                NavigationBar {
                    RegimenDestination.entries.forEach { destination ->
                        val selected = currentDestination?.hierarchy?.any {
                            it.route == destination.route
                        } == true
                        NavigationBarItem(
                            selected = selected,
                            onClick = {
                                navController.navigate(destination.route) {
                                    popUpTo(navController.graph.findStartDestination().id) {
                                        saveState = true
                                    }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = {
                                Icon(
                                    imageVector = if (selected) destination.selectedIcon else destination.unselectedIcon,
                                    contentDescription = destination.label
                                )
                            },
                            label = { Text(destination.label) }
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = RegimenDestination.MEDS.route,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            composable(RegimenDestination.MEDS.route) {
                MedsScreen(
                    viewModel = medsViewModel,
                    reminderSettings = reminderSettings,
                    hasNotificationPermission = hasNotificationPermission,
                    onRequestNotificationPermission = onRequestNotificationPermission,
                    onRequestExactAlarmPermission = onRequestExactAlarmPermission,
                    onOpenSettings = openSettings
                )
            }
            composable(RegimenDestination.HABITS.route) {
                HabitsScreen(
                    viewModel = habitsViewModel,
                    reminderSettings = reminderSettings,
                    pendingNumericHabitId = pendingNumericHabitId,
                    onConsumePendingNumericHabit = { pendingNumericHabitId = null },
                    onRequestHealthConnectPermissions = onRequestHealthConnectPermissions,
                    onOpenSettings = openSettings
                )
            }
            composable(RegimenDestination.REPORTS.route) {
                ReportsScreen(
                    viewModel = reportsViewModel,
                    onOpenSettings = openSettings
                )
            }
            composable(SETTINGS_ROUTE) {
                SettingsScreen(
                    viewModel = reportsViewModel,
                    hasNotificationPermission = hasNotificationPermission,
                    onRequestNotificationPermission = onRequestNotificationPermission,
                    onRequestExactAlarmPermission = onRequestExactAlarmPermission,
                    onRequestHealthConnectPermissions = onRequestHealthConnectPermissions,
                    onNavigateBack = { navController.popBackStack() }
                )
            }
        }
    }
}
