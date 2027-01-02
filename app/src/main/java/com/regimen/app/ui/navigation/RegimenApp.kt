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
import com.regimen.app.data.Glp1Settings
import com.regimen.app.ui.glp1.Glp1Screen
import com.regimen.app.ui.glp1.Glp1ViewModel
import com.regimen.app.ui.glp1.LogGlp1ShotSheet
import com.regimen.app.ui.habits.HabitsScreen
import com.regimen.app.ui.habits.HabitsViewModel
import com.regimen.app.ui.meds.MedsScreen
import com.regimen.app.ui.meds.MedsViewModel
import com.regimen.app.ui.meds.ScheduledDoseItem
import com.regimen.app.ui.reports.ReportsScreen
import com.regimen.app.ui.reports.ReportsViewModel
import com.regimen.app.ui.settings.SettingsScreen

private const val SETTINGS_ROUTE = "settings"

@Composable
fun RegimenApp(
    container: AppContainer,
    medsViewModel: MedsViewModel,
    glp1ViewModel: Glp1ViewModel,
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
    var linkedGlp1DoseToLog by remember { mutableStateOf<ScheduledDoseItem?>(null) }
    val reminderSettings by container.reminderPreferences.settingsFlow.collectAsStateWithLifecycle(
        initialValue = ReminderSettings()
    )
    val glp1Settings by container.glp1Preferences.settingsFlow.collectAsStateWithLifecycle(
        initialValue = Glp1Settings()
    )
    val glp1State by glp1ViewModel.uiState.collectAsStateWithLifecycle()

    val visibleDestinations = remember(glp1Settings.glp1TabEnabled) {
        RegimenDestination.entries.filter {
            it != RegimenDestination.GLP1 || glp1Settings.glp1TabEnabled
        }
    }

    LaunchedEffect(glp1Settings.glp1TabEnabled, currentDestination?.route) {
        if (!glp1Settings.glp1TabEnabled && currentDestination?.route == RegimenDestination.GLP1.route) {
            navController.navigate(RegimenDestination.MEDS.route) {
                popUpTo(navController.graph.findStartDestination().id) {
                    inclusive = false
                }
                launchSingleTop = true
            }
        }
    }

    LaunchedEffect(launchRequest) {
        val request = launchRequest ?: return@LaunchedEffect
        val targetRoute = request.destinationRoute
        if (targetRoute != null && visibleDestinations.any { it.route == targetRoute }) {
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
                    visibleDestinations.forEach { destination ->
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
                    glp1LinkedMedicationId = if (glp1Settings.glp1TabEnabled) glp1Settings.linkedMedicationId else null,
                    onLogLinkedGlp1Dose = { dose -> linkedGlp1DoseToLog = dose },
                    hasNotificationPermission = hasNotificationPermission,
                    onRequestNotificationPermission = onRequestNotificationPermission,
                    onRequestExactAlarmPermission = onRequestExactAlarmPermission,
                    onOpenSettings = openSettings
                )
            }
            composable(RegimenDestination.GLP1.route) {
                Glp1Screen(
                    viewModel = glp1ViewModel,
                    onRequestHealthConnectPermissions = onRequestHealthConnectPermissions,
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
                    glp1ViewModel = glp1ViewModel,
                    hasNotificationPermission = hasNotificationPermission,
                    onRequestNotificationPermission = onRequestNotificationPermission,
                    onRequestExactAlarmPermission = onRequestExactAlarmPermission,
                    onRequestHealthConnectPermissions = onRequestHealthConnectPermissions,
                    onNavigateBack = { navController.popBackStack() }
                )
            }
        }
    }

    linkedGlp1DoseToLog?.let { dose ->
        LogGlp1ShotSheet(
            defaultCompound = glp1State.selectedCompound,
            defaultDoseMg = dose.medication.currentDosage.toDoubleOrNull() ?: glp1State.currentDoseMg ?: 15.0,
            defaultTimestampMillis = System.currentTimeMillis(),
            linkedMedicationId = dose.medication.id,
            linkedMedicationName = dose.medication.name,
            allVials = glp1State.allVials,
            rotationSites = glp1State.settings.rotationSites,
            siteRecommendation = glp1State.siteRecommendation,
            onDismiss = { linkedGlp1DoseToLog = null },
            onSave = { shot, allocations, markEmpty, syncLinked ->
                glp1ViewModel.saveShot(shot, allocations, markEmpty, syncLinked)
                linkedGlp1DoseToLog = null
            }
        )
    }
}
