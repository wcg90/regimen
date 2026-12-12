package com.regimen.app

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.regimen.app.alarms.NotificationHelper
import com.regimen.app.healthconnect.HealthConnectPermissions
import com.regimen.app.ui.habits.HabitsViewModel
import com.regimen.app.ui.meds.MedsViewModel
import com.regimen.app.ui.navigation.RegimenApp
import com.regimen.app.ui.reports.ReportsViewModel
import com.regimen.app.ui.theme.RegimenTheme

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val container = (application as RegimenApplication).container

        setContent {
            val themeSettings by container.themePreferences.settings.collectAsStateWithLifecycle()
            val medsViewModel: MedsViewModel = viewModel(factory = MedsViewModel.factory(container))
            val habitsViewModel: HabitsViewModel = viewModel(
                factory = HabitsViewModel.factory(applicationContext, container)
            )
            val reportsViewModel: ReportsViewModel = viewModel(
                factory = ReportsViewModel.factory(applicationContext, container)
            )

            var hasNotificationPermission by remember {
                mutableStateOf(NotificationHelper.hasNotificationPermission(this))
            }

            val notificationLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestPermission()
            ) { granted ->
                hasNotificationPermission =
                    granted || NotificationHelper.hasNotificationPermission(this)
            }

            val healthPermissionsLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestMultiplePermissions()
            ) {
                habitsViewModel.refreshHealthConnectStatus()
                reportsViewModel.refreshPermissions()
                habitsViewModel.syncNow()
            }

            LaunchedEffect(Unit) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    !NotificationHelper.hasNotificationPermission(this@MainActivity)
                ) {
                    notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }

            val lifecycleOwner = LocalLifecycleOwner.current
            DisposableEffect(lifecycleOwner) {
                val observer = LifecycleEventObserver { _, event ->
                    if (event == Lifecycle.Event.ON_RESUME) {
                        hasNotificationPermission =
                            NotificationHelper.hasNotificationPermission(this@MainActivity)
                        medsViewModel.refreshPermissionStatus()
                        habitsViewModel.refreshHealthConnectStatus()
                        reportsViewModel.refreshPermissions()
                    }
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose {
                    lifecycleOwner.lifecycle.removeObserver(observer)
                }
            }

            RegimenTheme(
                themeMode = themeSettings.themeMode,
                dynamicColor = themeSettings.dynamicColor
            ) {
                RegimenApp(
                    container = container,
                    medsViewModel = medsViewModel,
                    habitsViewModel = habitsViewModel,
                    reportsViewModel = reportsViewModel,
                    hasNotificationPermission = hasNotificationPermission,
                    onRequestNotificationPermission = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    },
                    onRequestExactAlarmPermission = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            val intent = Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
                                data = Uri.parse("package:$packageName")
                            }
                            startActivity(intent)
                        }
                    },
                    onRequestHealthConnectPermissions = {
                        if (HealthConnectPermissions.hasAnyCorePermission(this@MainActivity)) {
                            HealthConnectPermissions.createManagePermissionsIntent(this@MainActivity)
                                ?.let { intent ->
                                    runCatching { startActivity(intent) }
                                }
                        } else if (HealthConnectPermissions.isSupported(this@MainActivity)) {
                            healthPermissionsLauncher.launch(HealthConnectPermissions.allPermissions)
                        }
                    }
                )
            }
        }
    }
}
