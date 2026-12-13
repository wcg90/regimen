package com.regimen.app.healthconnect

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.regimen.app.RegimenApplication
import com.regimen.app.ui.theme.RegimenTheme

class PermissionsRationaleActivity : ComponentActivity() {

    @OptIn(ExperimentalMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val themeSettings = (application as RegimenApplication)
            .container.themePreferences.settings.value

        setContent {
            RegimenTheme(
                themeMode = themeSettings.themeMode,
                dynamicColor = themeSettings.dynamicColor
            ) {
                Scaffold(
                    topBar = {
                        TopAppBar(
                            title = { Text("Health Connect Privacy") }
                        )
                    }
                ) { innerPadding ->
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "How Regimen uses Health Connect",
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Text(
                                    text = "Regimen reads only the Health Connect categories you connect to your active habits—such as Mindfulness, Workouts, Sleep, Nutrition, Hydration, Steps, Distance, Active Calories, Floors Climbed, Weight, Body Fat, Resting Heart Rate, Blood Pressure, and Blood Glucose (plus optional background & history access)—locally on your device to automatically complete linked habits and keep your streak accurate.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = "All data stays offline in Regimen's local Room database (and your personal Google Drive/local JSON backups if you enable backup). Regimen never uploads health data to external servers.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                        Button(
                            onClick = { finish() },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Done")
                        }
                    }
                }
            }
        }
    }
}
