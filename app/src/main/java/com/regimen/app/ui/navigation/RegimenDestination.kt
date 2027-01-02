package com.regimen.app.ui.navigation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Assessment
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Medication
import androidx.compose.material.icons.outlined.Vaccines
import androidx.compose.material.icons.rounded.Assessment
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Medication
import androidx.compose.material.icons.rounded.Vaccines
import androidx.compose.ui.graphics.vector.ImageVector

enum class RegimenDestination(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    MEDS(
        route = "meds",
        label = "Meds",
        selectedIcon = Icons.Rounded.Medication,
        unselectedIcon = Icons.Outlined.Medication
    ),
    GLP1(
        route = "glp1",
        label = "GLP-1",
        selectedIcon = Icons.Rounded.Vaccines,
        unselectedIcon = Icons.Outlined.Vaccines
    ),
    HABITS(
        route = "habits",
        label = "Habits",
        selectedIcon = Icons.Rounded.CheckCircle,
        unselectedIcon = Icons.Outlined.CheckCircle
    ),
    REPORTS(
        route = "reports",
        label = "Reports",
        selectedIcon = Icons.Rounded.Assessment,
        unselectedIcon = Icons.Outlined.Assessment
    )
}
