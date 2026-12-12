package com.regimen.app.ui.navigation

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.regimen.app.AppContainer
import com.regimen.app.ui.habits.HabitsScreen
import com.regimen.app.ui.habits.HabitsViewModel
import com.regimen.app.ui.meds.MedsScreen
import com.regimen.app.ui.meds.MedsViewModel
import com.regimen.app.ui.reports.ReportsScreen
import com.regimen.app.ui.reports.ReportsViewModel

@Composable
fun RegimenApp(
    container: AppContainer,
    medsViewModel: MedsViewModel,
    habitsViewModel: HabitsViewModel,
    reportsViewModel: ReportsViewModel,
    hasNotificationPermission: Boolean,
    onRequestNotificationPermission: () -> Unit,
    onRequestExactAlarmPermission: () -> Unit,
    onRequestHealthConnectPermissions: () -> Unit
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        bottomBar = {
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
                    hasNotificationPermission = hasNotificationPermission,
                    onRequestNotificationPermission = onRequestNotificationPermission,
                    onRequestExactAlarmPermission = onRequestExactAlarmPermission
                )
            }
            composable(RegimenDestination.HABITS.route) {
                HabitsScreen(
                    viewModel = habitsViewModel,
                    onRequestHealthConnectPermissions = onRequestHealthConnectPermissions
                )
            }
            composable(RegimenDestination.REPORTS.route) {
                ReportsScreen(
                    viewModel = reportsViewModel,
                    hasNotificationPermission = hasNotificationPermission,
                    onRequestNotificationPermission = onRequestNotificationPermission,
                    onRequestExactAlarmPermission = onRequestExactAlarmPermission,
                    onRequestHealthConnectPermissions = onRequestHealthConnectPermissions
                )
            }
        }
    }
}
