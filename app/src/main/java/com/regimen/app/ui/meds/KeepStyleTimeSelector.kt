package com.regimen.app.ui.meds

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.regimen.app.alarms.ReminderSettings
import com.regimen.app.data.model.TimeBlock

@Composable
fun KeepStyleTimeSelector(
    selectedLabel: String,
    reminderSettings: ReminderSettings,
    allowAnytime: Boolean,
    onSelectAnytime: (() -> Unit)? = null,
    onSelectBlockPreset: (TimeBlock, Int) -> Unit,
    onPickCustomTime: () -> Unit,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }

    Box(modifier = modifier) {
        OutlinedButton(
            onClick = { expanded = true },
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Rounded.Schedule, contentDescription = null)
            Spacer(Modifier.width(6.dp))
            Text(
                text = selectedLabel,
                modifier = Modifier.weight(1f, fill = false)
            )
            Spacer(Modifier.width(4.dp))
            Icon(Icons.Rounded.ArrowDropDown, contentDescription = null)
        }

        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false }
        ) {
            if (allowAnytime && onSelectAnytime != null) {
                DropdownMenuItem(
                    text = { Text("Anytime (No reminder)") },
                    onClick = {
                        expanded = false
                        onSelectAnytime()
                    }
                )
                HorizontalDivider()
            }

            TimeBlock.entries.forEach { block ->
                val defaultMinutes = reminderSettings.defaultMinutesFor(block)
                DropdownMenuItem(
                    text = { Text(block.displayName) },
                    trailingIcon = {
                        Text(
                            text = MedFormatters.formatMinutesOfDay(defaultMinutes),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    },
                    onClick = {
                        expanded = false
                        onSelectBlockPreset(block, defaultMinutes)
                    }
                )
            }

            HorizontalDivider()

            DropdownMenuItem(
                text = { Text("Pick a time...") },
                leadingIcon = {
                    Icon(Icons.Rounded.Schedule, contentDescription = null)
                },
                onClick = {
                    expanded = false
                    onPickCustomTime()
                }
            )
        }
    }
}
