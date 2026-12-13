package com.regimen.app.backup

import com.regimen.app.data.entity.Habit
import com.regimen.app.data.entity.HabitLog
import com.regimen.app.data.entity.MedLog
import com.regimen.app.data.entity.MedSchedule
import com.regimen.app.data.entity.Medication
import com.regimen.app.data.model.DaysOfWeekMask
import com.regimen.app.data.model.HabitComparisonMode
import com.regimen.app.data.model.HabitFrequencyType
import com.regimen.app.data.model.HabitLogSource
import com.regimen.app.data.model.HabitType
import com.regimen.app.data.model.HealthConnectMetric
import com.regimen.app.data.model.MedLogStatus
import com.regimen.app.data.model.NutritionSubtype
import com.regimen.app.data.model.TimeBlock
import com.regimen.app.data.model.WorkoutSubtype
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupPayloadTest {

    @Test
    fun roundTripV2PreservesAllTablesIncludingHabitsAndHabitLogs() {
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
                    dosageSnapshot = "10 mg",
                    quantityTaken = 1.0
                ),
                MedLog(
                    id = 101L,
                    medId = 2L,
                    scheduleId = null,
                    scheduledFor = 1_797_050_000_000L,
                    loggedAt = 1_797_050_000_000L,
                    status = MedLogStatus.TAKEN,
                    dosageSnapshot = "400 mg",
                    quantityTaken = 1.5
                )
            ),
            habits = listOf(
                Habit(
                    id = 5L,
                    name = "Walk 30 min",
                    type = HabitType.NUMERIC,
                    targetValue = 30.0,
                    unit = "min",
                    frequencyType = HabitFrequencyType.X_PER_WEEK,
                    frequencyTarget = 4,
                    healthConnectMetric = HealthConnectMetric.WALK_SESSION,
                    sortOrder = 0,
                    isArchived = false,
                    createdAt = 1_796_000_000_000L,
                    reminderTimeMinutes = 1020
                )
            ),
            habitLogs = listOf(
                HabitLog(
                    id = 50L,
                    habitId = 5L,
                    dateEpochDay = 20_800L,
                    value = 35.0,
                    completed = true,
                    skipped = false,
                    source = HabitLogSource.HEALTH_CONNECT,
                    updatedAt = 1_797_080_000_000L
                ),
                HabitLog(
                    id = 51L,
                    habitId = 5L,
                    dateEpochDay = 20_801L,
                    value = 0.0,
                    completed = false,
                    skipped = true,
                    source = HabitLogSource.MANUAL,
                    updatedAt = 1_797_090_000_000L
                )
            )
        )

        val json = BackupPayload.toJson(original)
        val parsed = BackupPayload.fromJson(json)
        assertEquals(original, parsed)
    }

    @Test
    fun fromJsonSupportsSchemaVersion1BackupsWithEmptyHabitLists() {
        val v1Json = """
            {
              "schemaVersion": 1,
              "exportedAt": 1797000000000,
              "medications": [
                {
                  "id": 1,
                  "name": "Vitamin D",
                  "currentDosage": "2000",
                  "unit": "IU",
                  "isPrn": false,
                  "pillCount": 30.0,
                  "refillThreshold": 7.0,
                  "isActive": true
                }
              ],
              "schedules": [],
              "logs": []
            }
        """.trimIndent()

        val parsed = BackupPayload.fromJson(v1Json)
        assertEquals(1, parsed.schemaVersion)
        assertEquals(1, parsed.medications.size)
        assertTrue(parsed.habits.isEmpty())
        assertTrue(parsed.habitLogs.isEmpty())
    }

    @Test
    fun fromJsonSupportsSchemaVersion2BackupsWithoutHabitReminderTime() {
        val v2Json = """
            {
              "schemaVersion": 2,
              "exportedAt": 1797000000000,
              "medications": [],
              "schedules": [],
              "logs": [],
              "habits": [
                {
                  "id": 1,
                  "name": "Stretch",
                  "type": "YES_NO",
                  "targetValue": null,
                  "unit": null,
                  "frequencyType": "WEEKDAYS",
                  "frequencyTarget": 1,
                  "healthConnectMetric": "NONE",
                  "sortOrder": 0,
                  "isArchived": false,
                  "createdAt": 1796000000000
                }
              ],
              "habitLogs": []
            }
        """.trimIndent()

        val parsed = BackupPayload.fromJson(v2Json)
        assertEquals(2, parsed.schemaVersion)
        assertEquals(1, parsed.habits.size)
        assertEquals(null, parsed.habits.single().reminderTimeMinutes)
    }

    @Test
    fun fromJsonSupportsSchemaVersion3BackupsWithoutHabitLogSkippedFlag() {
        val v3Json = """
            {
              "schemaVersion": 3,
              "exportedAt": 1797000000000,
              "medications": [],
              "schedules": [],
              "logs": [],
              "habits": [
                {
                  "id": 1,
                  "name": "Stretch",
                  "type": "YES_NO",
                  "targetValue": null,
                  "unit": null,
                  "frequencyType": "DAILY",
                  "frequencyTarget": 1,
                  "healthConnectMetric": "NONE",
                  "sortOrder": 0,
                  "isArchived": false,
                  "createdAt": 1796000000000,
                  "reminderTimeMinutes": 540
                }
              ],
              "habitLogs": [
                {
                  "id": 10,
                  "habitId": 1,
                  "dateEpochDay": 20800,
                  "value": 1.0,
                  "completed": true,
                  "source": "MANUAL",
                  "updatedAt": 1797000000000
                }
              ]
            }
        """.trimIndent()

        val parsed = BackupPayload.fromJson(v3Json)
        assertEquals(3, parsed.schemaVersion)
        assertEquals(1, parsed.habitLogs.size)
        assertEquals(false, parsed.habitLogs.single().skipped)
    }

    @Test
    fun fromJsonSupportsSchemaVersion4BackupsWithDefaultComparisonModeAndNullSubtype() {
        val v4Json = """
            {
              "schemaVersion": 4,
              "exportedAt": 1797000000000,
              "medications": [],
              "schedules": [],
              "logs": [],
              "habits": [
                {
                  "id": 1,
                  "name": "Steps",
                  "type": "NUMERIC",
                  "targetValue": 8000.0,
                  "unit": "steps",
                  "frequencyType": "DAILY",
                  "frequencyTarget": 1,
                  "healthConnectMetric": "STEPS",
                  "sortOrder": 0,
                  "isArchived": false,
                  "createdAt": 1796000000000,
                  "reminderTimeMinutes": 540
                }
              ],
              "habitLogs": [
                {
                  "id": 10,
                  "habitId": 1,
                  "dateEpochDay": 20800,
                  "value": 8500.0,
                  "completed": true,
                  "skipped": false,
                  "source": "HEALTH_CONNECT",
                  "updatedAt": 1797000000000
                }
              ]
            }
        """.trimIndent()

        val parsed = BackupPayload.fromJson(v4Json)
        assertEquals(4, parsed.schemaVersion)
        assertEquals(1, parsed.habits.size)
        assertEquals(null, parsed.habits.single().healthConnectSubtype)
        assertEquals(HabitComparisonMode.AT_LEAST, parsed.habits.single().comparisonMode)
    }

    @Test
    fun roundTripV5PreservesSubtypesComparisonModeAndNewHealthConnectMetrics() {
        val original = BackupData(
            schemaVersion = 5,
            exportedAt = 1_797_200_000_000L,
            medications = emptyList(),
            schedules = emptyList(),
            logs = emptyList(),
            habits = listOf(
                Habit(
                    id = 1L,
                    name = "Meditate",
                    type = HabitType.YES_NO,
                    healthConnectMetric = HealthConnectMetric.MINDFULNESS,
                    createdAt = 1_796_000_000_000L
                ),
                Habit(
                    id = 2L,
                    name = "Yoga",
                    type = HabitType.NUMERIC,
                    targetValue = 30.0,
                    unit = "min",
                    healthConnectMetric = HealthConnectMetric.WORKOUT,
                    healthConnectSubtype = WorkoutSubtype.YOGA.name,
                    createdAt = 1_796_000_000_000L
                ),
                Habit(
                    id = 3L,
                    name = "Calorie Budget",
                    type = HabitType.NUMERIC,
                    targetValue = 2200.0,
                    unit = "kcal",
                    healthConnectMetric = HealthConnectMetric.NUTRITION,
                    healthConnectSubtype = NutritionSubtype.CALORIES_KCAL.name,
                    comparisonMode = HabitComparisonMode.AT_MOST,
                    createdAt = 1_796_000_000_000L
                )
            ),
            habitLogs = emptyList()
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
              "schemaVersion": 2,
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
              ],
              "habits": [],
              "habitLogs": []
            }
        """.trimIndent()
        BackupPayload.fromJson(json)
    }

    @Test(expected = IllegalArgumentException::class)
    fun fromJsonRejectsOrphanedHabitLogReference() {
        val json = """
            {
              "schemaVersion": 2,
              "exportedAt": 123,
              "medications": [],
              "schedules": [],
              "logs": [],
              "habits": [],
              "habitLogs": [
                {
                  "id": 1,
                  "habitId": 42,
                  "dateEpochDay": 20800,
                  "value": 1.0,
                  "completed": true,
                  "source": "MANUAL",
                  "updatedAt": 100
                }
              ]
            }
        """.trimIndent()
        BackupPayload.fromJson(json)
    }
}
