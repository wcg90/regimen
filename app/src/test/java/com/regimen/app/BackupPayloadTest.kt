package com.regimen.app.backup

import com.regimen.app.data.entity.MedLog
import com.regimen.app.data.entity.MedSchedule
import com.regimen.app.data.entity.Medication
import com.regimen.app.data.model.DaysOfWeekMask
import com.regimen.app.data.model.MedLogStatus
import com.regimen.app.data.model.TimeBlock
import org.junit.Assert.assertEquals
import org.junit.Test

class BackupPayloadTest {

    @Test
    fun roundTripPreservesAllTablesAndHistoricalSnapshots() {
        val original = BackupData(
            schemaVersion = BackupPayload.CURRENT_SCHEMA_VERSION,
            exportedAt = 1_797_100_000_000L,
            medications = listOf(
                Medication(
                    id = 1L,
                    name = "Lisinopril",
                    currentDosage = "20",
                    unit = "mg",
                    isPrn = false,
                    pillCount = 24.0,
                    refillThreshold = 7.0,
                    isActive = true
                ),
                Medication(
                    id = 2L,
                    name = "Ibuprofen",
                    currentDosage = "400",
                    unit = "mg",
                    isPrn = true,
                    pillCount = 12.0,
                    refillThreshold = 5.0,
                    isActive = true
                )
            ),
            schedules = listOf(
                MedSchedule(
                    id = 10L,
                    medId = 1L,
                    timeBlock = TimeBlock.MORNING,
                    timeMinutes = 480,
                    daysOfWeekMask = DaysOfWeekMask.ALL_DAYS,
                    nagIntervalMinutes = 10
                )
            ),
            logs = listOf(
                MedLog(
                    id = 100L,
                    medId = 1L,
                    scheduleId = 10L,
                    scheduledFor = 1_797_000_000_000L,
                    loggedAt = 1_797_000_060_000L,
                    status = MedLogStatus.TAKEN,
                    dosageSnapshot = "10 mg", // Historical snapshot before dosage increased to 20 mg
                    quantityTaken = 1.0
                ),
                MedLog(
                    id = 101L,
                    medId = 2L,
                    scheduleId = null, // PRN log
                    scheduledFor = 1_797_050_000_000L,
                    loggedAt = 1_797_050_000_000L,
                    status = MedLogStatus.TAKEN,
                    dosageSnapshot = "400 mg",
                    quantityTaken = 1.5
                )
            )
        )

        val json = BackupPayload.toJson(original)
        val parsed = BackupPayload.fromJson(json)
        assertEquals(original, parsed)
    }

    @Test(expected = IllegalArgumentException::class)
    fun fromJsonRejectsUnsupportedSchemaVersion() {
        val json = """
            {
              "schemaVersion": 99,
              "exportedAt": 123,
              "medications": [],
              "schedules": [],
              "logs": []
            }
        """.trimIndent()
        BackupPayload.fromJson(json)
    }

    @Test(expected = IllegalArgumentException::class)
    fun fromJsonRejectsOrphanedLogReference() {
        val json = """
            {
              "schemaVersion": 1,
              "exportedAt": 123,
              "medications": [],
              "schedules": [],
              "logs": [
                {
                  "id": 1,
                  "medId": 999,
                  "scheduleId": null,
                  "scheduledFor": 100,
                  "loggedAt": 100,
                  "status": "TAKEN",
                  "dosageSnapshot": "10 mg",
                  "quantityTaken": 1.0
                }
              ]
            }
        """.trimIndent()
        BackupPayload.fromJson(json)
    }
}
