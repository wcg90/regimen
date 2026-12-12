package com.regimen.app.ui.meds

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.regimen.app.data.entity.Medication

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RefillDialog(
    medication: Medication,
    onDismiss: () -> Unit,
    onConfirm: (addedQuantity: Double) -> Unit
) {
    var addAmountText by remember { mutableStateOf("30") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Refill ${medication.name}") },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Current supply: ${MedFormatters.formatQuantity(medication.pillCount)} • Low threshold: ${MedFormatters.formatQuantity(medication.refillThreshold)}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                OutlinedTextField(
                    value = addAmountText,
                    onValueChange = { addAmountText = it },
                    label = { Text("Quantity to add") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf("15", "30", "60", "90").forEach { preset ->
                        FilterChip(
                            selected = addAmountText == preset,
                            onClick = { addAmountText = preset },
                            label = { Text("+$preset") }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val qty = addAmountText.toDoubleOrNull() ?: 0.0
                    if (qty > 0.0) {
                        onConfirm(qty)
                    } else {
                        onDismiss()
                    }
                }
            ) {
                Text("Add Supply")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
