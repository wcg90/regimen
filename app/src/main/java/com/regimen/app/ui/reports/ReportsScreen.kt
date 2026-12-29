package com.regimen.app.ui.reports

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.regimen.app.domain.ComplianceReport
import com.regimen.app.domain.ReportWindow
import com.regimen.app.export.GeminiShareLauncher
import com.regimen.app.ui.meds.MedFormatters
import kotlinx.coroutines.launch
import java.time.LocalDate

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReportsScreen(
    viewModel: ReportsViewModel,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    val exportCsvLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        if (uri != null) {
            viewModel.exportCsvToUri(context, uri)
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "Reports",
                        style = MaterialTheme.typography.titleLarge
                    )
                },
                actions = {
                    IconButton(onClick = onOpenSettings) {
                        Icon(
                            imageVector = Icons.Rounded.Settings,
                            contentDescription = "Settings"
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item(key = "compliance_dashboard") {
                ComplianceDashboardCard(
                    selectedWindow = state.selectedWindow,
                    report = state.complianceReport,
                    isBusy = state.isBusy,
                    statusMessage = state.statusMessage,
                    onSelectWindow = { viewModel.selectWindow(it) },
                    onAnalyzeInGemini = {
                        scope.launch {
                            val payload = viewModel.buildGeminiSharePayload()
                            GeminiShareLauncher.launchGemini(context, payload)
                        }
                    },
                    onGenericShare = {
                        scope.launch {
                            val payload = viewModel.buildGeminiSharePayload()
                            GeminiShareLauncher.launchGenericShare(context, payload)
                        }
                    },
                    onCopyForGemini = {
                        scope.launch {
                            val payload = viewModel.buildGeminiSharePayload()
                            GeminiShareLauncher.copyToClipboard(context, payload)
                            viewModel.showStatusMessage("Copied ${state.selectedWindow.label} Gemini report to clipboard.")
                        }
                    },
                    onExportCsv = {
                        exportCsvLauncher.launch("regimen-report-${LocalDate.now()}.csv")
                    }
                )
            }

            state.complianceReport?.let { report ->
                if (report.medSummaries.isNotEmpty() || report.totalPrnDoses > 0 || report.totalOffScheduleDoses > 0) {
                    item(key = "med_breakdown") {
                        MedBreakdownCard(report = report)
                    }
                }
                if (report.habitSummaries.isNotEmpty()) {
                    item(key = "habit_breakdown") {
                        HabitBreakdownCard(report = report)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun ComplianceDashboardCard(
    selectedWindow: ReportWindow,
    report: ComplianceReport?,
    isBusy: Boolean,
    statusMessage: String?,
    onSelectWindow: (ReportWindow) -> Unit,
    onAnalyzeInGemini: () -> Unit,
    onGenericShare: () -> Unit,
    onCopyForGemini: () -> Unit,
    onExportCsv: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Compliance Summary",
                    style = MaterialTheme.typography.titleMedium
                )
                if (report != null) {
                    Text(
                        text = "${report.startDate} – ${report.endDate}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                ReportWindow.entries.forEachIndexed { index, window ->
                    SegmentedButton(
                        selected = selectedWindow == window,
                        onClick = { onSelectWindow(window) },
                        shape = SegmentedButtonDefaults.itemShape(
                            index = index,
                            count = ReportWindow.entries.size
                        )
                    ) {
                        Text(window.label)
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                StatPill(
                    label = "Med Adherence",
                    value = report?.let { "${it.overallMedAdherencePercent}%" } ?: "—"
                )
                StatPill(
                    label = "Habit Completion",
                    value = report?.let { "${it.overallHabitCompletionPercent}%" } ?: "—"
                )
                StatPill(
                    label = "Streaks / Alerts",
                    value = report?.let { "${it.activeStreakCount} / ${it.lowSupplyMedCount}" } ?: "—"
                )
            }

            if (isBusy) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            Button(
                onClick = onAnalyzeInGemini,
                enabled = !isBusy,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Analyze in Gemini")
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilledTonalButton(
                    onClick = onGenericShare,
                    enabled = !isBusy
                ) {
                    Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Share")
                }
                FilledTonalButton(
                    onClick = onCopyForGemini,
                    enabled = !isBusy
                ) {
                    Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Copy")
                }
                OutlinedButton(
                    onClick = onExportCsv,
                    enabled = !isBusy
                ) {
                    Icon(Icons.Rounded.FileDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Export CSV")
                }
            }

            statusMessage?.let { msg ->
                Text(
                    text = msg,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}

@Composable
private fun MedBreakdownCard(report: ComplianceReport) {
    OutlinedCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Medications (${report.window.label})",
                    style = MaterialTheme.typography.titleMedium
                )
                val headerSummary = when {
                    report.totalPrnDoses > 0 && report.totalOffScheduleDoses > 0 ->
                        "PRN: ${report.totalPrnDoses} • Off-schedule: ${report.totalOffScheduleDoses}"
                    report.totalOffScheduleDoses > 0 ->
                        "Off-schedule: ${report.totalOffScheduleDoses}"
                    else ->
                        "PRN doses: ${report.totalPrnDoses}"
                }
                Text(
                    text = headerSummary,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            report.medSummaries.forEachIndexed { index, med ->
                if (index > 0) HorizontalDivider()
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (med.currentDosage.isNotEmpty()) {
                                "${med.name} • ${med.currentDosage}"
                            } else {
                                med.name
                            },
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = "${med.adherencePercent}%",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val medSummaryLine = buildString {
                            append("${med.takenCount}/${med.expectedCount} taken • ${med.skippedCount} skipped • ${med.missedCount} missed")
                            if (med.offScheduleCount > 0) {
                                append(" • +${med.offScheduleCount} off-schedule")
                            }
                        }
                        Text(
                            text = medSummaryLine,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (med.isLowSupply) {
                            Surface(
                                color = MaterialTheme.colorScheme.tertiaryContainer,
                                shape = MaterialTheme.shapes.small
                            ) {
                                Text(
                                    text = "Low: ${MedFormatters.formatQuantity(med.pillCount)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HabitBreakdownCard(report: ComplianceReport) {
    OutlinedCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Habits (${report.window.label})",
                style = MaterialTheme.typography.titleMedium
            )

            report.habitSummaries.forEachIndexed { index, habit ->
                if (index > 0) HorizontalDivider()
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = habit.name,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Medium
                            )
                            if (habit.isHealthConnectLinked) {
                                Surface(
                                    color = MaterialTheme.colorScheme.secondaryContainer,
                                    shape = MaterialTheme.shapes.small
                                ) {
                                    Text(
                                        text = "HC",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }
                        val summaryText = if (habit.skippedCount > 0) {
                            "${habit.completedCount}/${habit.targetCount} completed (${habit.completionPercent}%) • ${habit.skippedCount} skipped"
                        } else {
                            "${habit.completedCount}/${habit.targetCount} completed (${habit.completionPercent}%)"
                        }
                        Text(
                            text = summaryText,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (habit.currentStreak > 0) {
                        val suffix = if (habit.isWeeklyTarget) "w" else "d"
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            shape = MaterialTheme.shapes.small
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.LocalFireDepartment,
                                    contentDescription = null,
                                    modifier = Modifier.size(12.dp),
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                                Text(
                                    text = "${habit.currentStreak}$suffix",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatPill(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.primary
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
