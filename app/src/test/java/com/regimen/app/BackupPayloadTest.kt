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
import com.regimen.app.healthconnect.DailyNutritionTotals
import com.regimen.app.healthconnect.ExerciseSessionSample
import com.regimen.app.healthconnect.HealthConnectDailyData
import com.regimen.app.healthconnect.HealthConnectEvaluator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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
                    isActive = true,
                    createdAt = 1_796_900_000_000L
                ),
                Medication(
                    id = 2L,
                    name = "Ibuprofen",
                    currentDosage = "400",
                    unit = "mg",
                    isPrn = true,
                    pillCount = 12.0,
                    refillThreshold = 5.0,
                    isActive = true,
                    createdAt = 1_796_950_000_000L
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
        assertEquals(1_797_000_000_000L, parsed.medications.single().createdAt)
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

    @Test
    fun v1ThroughV6BackupFixturesRoundTripThroughCurrentVersionWithoutDataLoss() {
        val fixtures = listOf(
            // v1: medications, schedules, and med logs only
            """
                {
                  "schemaVersion": 1,
                  "exportedAt": 1796500000000,
                  "medications": [
                    {
                      "id": 1,
                      "name": "Lisinopril",
                      "currentDosage": "10",
                      "unit": "mg",
                      "isPrn": false,
                      "pillCount": 28.0,
                      "refillThreshold": 7.0,
                      "isActive": true
                    }
                  ],
                  "schedules": [
                    {
                      "id": 11,
                      "medId": 1,
                      "timeBlock": "MORNING",
                      "timeMinutes": 480,
                      "daysOfWeekMask": 127,
                      "nagIntervalMinutes": 15
                    }
                  ],
                  "logs": [
                    {
                      "id": 101,
                      "medId": 1,
                      "scheduleId": 11,
                      "scheduledFor": 1796400000000,
                      "loggedAt": 1796400060000,
                      "status": "TAKEN",
                      "dosageSnapshot": "10 mg",
                      "quantityTaken": 1.0
                    }
                  ]
                }
            """.trimIndent(),
            // v2: adds habits and habitLogs without reminderTimeMinutes, skipped, subtype, comparisonMode
            """
                {
                  "schemaVersion": 2,
                  "exportedAt": 1796600000000,
                  "medications": [
                    {
                      "id": 1,
                      "name": "Vitamin D",
                      "currentDosage": "2000",
                      "unit": "IU",
                      "isPrn": false,
                      "pillCount": 60.0,
                      "refillThreshold": 10.0,
                      "isActive": true
                    }
                  ],
                  "schedules": [],
                  "logs": [],
                  "habits": [
                    {
                      "id": 21,
                      "name": "Daily Steps",
                      "type": "NUMERIC",
                      "targetValue": 8000.0,
                      "unit": "steps",
                      "frequencyType": "DAILY",
                      "frequencyTarget": 1,
                      "healthConnectMetric": "STEPS",
                      "sortOrder": 0,
                      "isArchived": false,
                      "createdAt": 1796000000000
                    }
                  ],
                  "habitLogs": [
                    {
                      "id": 201,
                      "habitId": 21,
                      "dateEpochDay": 20795,
                      "value": 8500.0,
                      "completed": true,
                      "source": "HEALTH_CONNECT",
                      "updatedAt": 1796590000000
                    }
                  ]
                }
            """.trimIndent(),
            // v3: adds reminderTimeMinutes, still lacks skipped, subtype, comparisonMode
            """
                {
                  "schemaVersion": 3,
                  "exportedAt": 1796700000000,
                  "medications": [],
                  "schedules": [],
                  "logs": [],
                  "habits": [
                    {
                      "id": 31,
                      "name": "Evening Walk",
                      "type": "NUMERIC",
                      "targetValue": 30.0,
                      "unit": "min",
                      "frequencyType": "WEEKDAYS",
                      "frequencyTarget": 1,
                      "healthConnectMetric": "WALK_SESSION",
                      "sortOrder": 1,
                      "isArchived": false,
                      "createdAt": 1796100000000,
                      "reminderTimeMinutes": 1080
                    }
                  ],
                  "habitLogs": [
                    {
                      "id": 301,
                      "habitId": 31,
                      "dateEpochDay": 20796,
                      "value": 35.0,
                      "completed": true,
                      "source": "HEALTH_CONNECT",
                      "updatedAt": 1796690000000
                    }
                  ]
                }
            """.trimIndent(),
            // v4: adds skipped flag on habitLogs, still lacks subtype and comparisonMode
            """
                {
                  "schemaVersion": 4,
                  "exportedAt": 1796800000000,
                  "medications": [],
                  "schedules": [],
                  "logs": [],
                  "habits": [
                    {
                      "id": 41,
                      "name": "Weigh In",
                      "type": "NUMERIC",
                      "targetValue": 180.0,
                      "unit": "lb",
                      "frequencyType": "X_PER_WEEK",
                      "frequencyTarget": 3,
                      "healthConnectMetric": "WEIGHT",
                      "sortOrder": 2,
                      "isArchived": false,
                      "createdAt": 1796200000000,
                      "reminderTimeMinutes": 450
                    }
                  ],
                  "habitLogs": [
                    {
                      "id": 401,
                      "habitId": 41,
                      "dateEpochDay": 20797,
                      "value": 178.4,
                      "completed": false,
                      "skipped": true,
                      "source": "MANUAL",
                      "updatedAt": 1796790000000
                    }
                  ]
                }
            """.trimIndent(),
            // v5: adds healthConnectSubtype and comparisonMode, still lacks createdAt on medications and healthConnectSourcePackage on habits
            """
                {
                  "schemaVersion": 5,
                  "exportedAt": 1796900000000,
                  "medications": [
                    {
                      "id": 51,
                      "name": "Lisinopril",
                      "currentDosage": "20",
                      "unit": "mg",
                      "isPrn": false,
                      "pillCount": 5.0,
                      "refillThreshold": 7.0,
                      "isActive": true
                    },
                    {
                      "id": 52,
                      "name": "Ibuprofen",
                      "currentDosage": "400",
                      "unit": "mg",
                      "isPrn": true,
                      "pillCount": 14.0,
                      "refillThreshold": 4.0,
                      "isActive": true
                    }
                  ],
                  "schedules": [
                    {
                      "id": 511,
                      "medId": 51,
                      "timeBlock": "MORNING",
                      "timeMinutes": 510,
                      "daysOfWeekMask": 127,
                      "nagIntervalMinutes": 15
                    }
                  ],
                  "logs": [
                    {
                      "id": 5001,
                      "medId": 51,
                      "scheduleId": 511,
                      "scheduledFor": 1796810000000,
                      "loggedAt": 1796810060000,
                      "status": "TAKEN",
                      "dosageSnapshot": "20 mg",
                      "quantityTaken": 1.0
                    },
                    {
                      "id": 5002,
                      "medId": 52,
                      "scheduleId": null,
                      "scheduledFor": 1796820000000,
                      "loggedAt": 1796820000000,
                      "status": "TAKEN",
                      "dosageSnapshot": "400 mg",
                      "quantityTaken": 1.0
                    }
                  ],
                  "habits": [
                    {
                      "id": 51,
                      "name": "Yoga",
                      "type": "NUMERIC",
                      "targetValue": 30.0,
                      "unit": "min",
                      "frequencyType": "DAILY",
                      "frequencyTarget": 1,
                      "healthConnectMetric": "WORKOUT",
                      "sortOrder": 0,
                      "isArchived": false,
                      "createdAt": 1796300000000,
                      "reminderTimeMinutes": 510,
                      "healthConnectSubtype": "YOGA",
                      "comparisonMode": "AT_LEAST"
                    },
                    {
                      "id": 52,
                      "name": "Calorie Budget",
                      "type": "NUMERIC",
                      "targetValue": 2100.0,
                      "unit": "kcal",
                      "frequencyType": "DAILY",
                      "frequencyTarget": 1,
                      "healthConnectMetric": "NUTRITION",
                      "sortOrder": 1,
                      "isArchived": false,
                      "createdAt": 1796310000000,
                      "reminderTimeMinutes": null,
                      "healthConnectSubtype": "CALORIES_KCAL",
                      "comparisonMode": "AT_MOST"
                    }
                  ],
                  "habitLogs": [
                    {
                      "id": 501,
                      "habitId": 51,
                      "dateEpochDay": 20798,
                      "value": 35.0,
                      "completed": true,
                      "skipped": false,
                      "source": "HEALTH_CONNECT",
                      "updatedAt": 1796890000000
                    },
                    {
                      "id": 502,
                      "habitId": 52,
                      "dateEpochDay": 20798,
                      "value": 0.0,
                      "completed": false,
                      "skipped": true,
                      "source": "MANUAL",
                      "updatedAt": 1796895000000
                    }
                  ]
                }
            """.trimIndent(),
            // v6: adds createdAt on medications, still lacks healthConnectSourcePackage on habits
            """
                {
                  "schemaVersion": 6,
                  "exportedAt": 1797000000000,
                  "medications": [
                    {
                      "id": 61,
                      "name": "Metformin",
                      "currentDosage": "500",
                      "unit": "mg",
                      "isPrn": false,
                      "pillCount": 20.0,
                      "refillThreshold": 7.0,
                      "isActive": true,
                      "createdAt": 1796750000000
                    },
                    {
                      "id": 62,
                      "name": "Melatonin",
                      "currentDosage": "3",
                      "unit": "mg",
                      "isPrn": true,
                      "pillCount": 30.0,
                      "refillThreshold": 5.0,
                      "isActive": true,
                      "createdAt": null
                    }
                  ],
                  "schedules": [
                    {
                      "id": 611,
                      "medId": 61,
                      "timeBlock": "EVENING",
                      "timeMinutes": 1080,
                      "daysOfWeekMask": 127,
                      "nagIntervalMinutes": 10
                    }
                  ],
                  "logs": [
                    {
                      "id": 6001,
                      "medId": 61,
                      "scheduleId": 611,
                      "scheduledFor": 1796910000000,
                      "loggedAt": 1796910030000,
                      "status": "TAKEN",
                      "dosageSnapshot": "500 mg",
                      "quantityTaken": 1.0
                    }
                  ],
                  "habits": [
                    {
                      "id": 61,
                      "name": "Morning Run",
                      "type": "NUMERIC",
                      "targetValue": 25.0,
                      "unit": "min",
                      "frequencyType": "X_PER_WEEK",
                      "frequencyTarget": 3,
                      "healthConnectMetric": "WORKOUT",
                      "sortOrder": 0,
                      "isArchived": false,
                      "createdAt": 1796400000000,
                      "reminderTimeMinutes": 510,
                      "healthConnectSubtype": "RUNNING",
                      "comparisonMode": "AT_LEAST"
                    }
                  ],
                  "habitLogs": [
                    {
                      "id": 601,
                      "habitId": 61,
                      "dateEpochDay": 20799,
                      "value": 30.0,
                      "completed": true,
                      "skipped": false,
                      "source": "HEALTH_CONNECT",
                      "updatedAt": 1796990000000
                    }
                  ]
                }
            """.trimIndent()
        )

        fixtures.forEachIndexed { index, fixtureJson ->
            val expectedVersion = index + 1
            val parsed = BackupPayload.fromJson(fixtureJson)
            assertEquals(expectedVersion, parsed.schemaVersion)
            parsed.habits.forEach { habit ->
                assertNull(habit.healthConnectSourcePackage)
                if (expectedVersion <= 4) {
                    assertEquals(HabitComparisonMode.AT_LEAST, habit.comparisonMode)
                    assertNull(habit.healthConnectSubtype)
                }
            }
            if (expectedVersion <= 3) {
                parsed.habitLogs.forEach { log ->
                    assertEquals(false, log.skipped)
                }
            }
            if (expectedVersion == 4) {
                assertTrue(parsed.habitLogs.single().skipped)
            }
            if (expectedVersion == 5) {
                assertEquals(1_796_810_000_000L, parsed.medications[0].createdAt)
                assertEquals(1_796_820_000_000L, parsed.medications[1].createdAt)
                assertEquals(510, parsed.habits[0].reminderTimeMinutes)
                assertEquals("YOGA", parsed.habits[0].healthConnectSubtype)
                assertEquals(HabitComparisonMode.AT_LEAST, parsed.habits[0].comparisonMode)
                assertNull(parsed.habits[1].reminderTimeMinutes)
                assertEquals("CALORIES_KCAL", parsed.habits[1].healthConnectSubtype)
                assertEquals(HabitComparisonMode.AT_MOST, parsed.habits[1].comparisonMode)
                assertEquals(false, parsed.habitLogs[0].skipped)
                assertEquals(true, parsed.habitLogs[1].skipped)
            }
            if (expectedVersion == 6) {
                assertEquals(1_796_750_000_000L, parsed.medications[0].createdAt)
                assertEquals(1_797_000_000_000L, parsed.medications[1].createdAt)
                assertEquals(510, parsed.habits[0].reminderTimeMinutes)
                assertEquals("RUNNING", parsed.habits[0].healthConnectSubtype)
                assertEquals(HabitComparisonMode.AT_LEAST, parsed.habits[0].comparisonMode)
                assertEquals(false, parsed.habitLogs.single().skipped)
            }

            if (expectedVersion == 1) {
                assertEquals(1_796_400_000_000L, parsed.medications.single().createdAt)
            }
            if (expectedVersion == 2) {
                assertEquals(1_796_600_000_000L, parsed.medications.single().createdAt)
            }
            val upgraded = parsed.copy(schemaVersion = BackupPayload.CURRENT_SCHEMA_VERSION)
            val reSerialized = BackupPayload.toJson(upgraded)
            val roundTripped = BackupPayload.fromJson(reSerialized)
            assertEquals(upgraded, roundTripped)
        }
    }

    @Test
    fun preV5BackupHabitsWithMissingNullOrBlankRuleFieldsEvaluateInV5RuleEngine() {
        val preV5Json = """
            {
              "schemaVersion": 4,
              "exportedAt": 1797000000000,
              "medications": [],
              "schedules": [],
              "logs": [],
              "habits": [
                {
                  "id": 1,
                  "name": "Steps (omitted fields)",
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
                },
                {
                  "id": 2,
                  "name": "Weight (null fields)",
                  "type": "NUMERIC",
                  "targetValue": 175.0,
                  "unit": "lb",
                  "frequencyType": "DAILY",
                  "frequencyTarget": 1,
                  "healthConnectMetric": "WEIGHT",
                  "sortOrder": 1,
                  "isArchived": false,
                  "createdAt": 1796000000000,
                  "reminderTimeMinutes": null,
                  "healthConnectSubtype": null,
                  "comparisonMode": null
                },
                {
                  "id": 3,
                  "name": "Walk (blank fields)",
                  "type": "NUMERIC",
                  "targetValue": 20.0,
                  "unit": "min",
                  "frequencyType": "DAILY",
                  "frequencyTarget": 1,
                  "healthConnectMetric": "WALK_SESSION",
                  "sortOrder": 2,
                  "isArchived": false,
                  "createdAt": 1796000000000,
                  "healthConnectSubtype": "   ",
                  "comparisonMode": ""
                },
                {
                  "id": 4,
                  "name": "Workout (default ANY)",
                  "type": "NUMERIC",
                  "targetValue": 30.0,
                  "unit": "min",
                  "frequencyType": "DAILY",
                  "frequencyTarget": 1,
                  "healthConnectMetric": "WORKOUT",
                  "sortOrder": 3,
                  "isArchived": false,
                  "createdAt": 1796000000000
                },
                {
                  "id": 5,
                  "name": "Nutrition (default ANY_LOG)",
                  "type": "NUMERIC",
                  "targetValue": 2.0,
                  "unit": "meals",
                  "frequencyType": "DAILY",
                  "frequencyTarget": 1,
                  "healthConnectMetric": "NUTRITION",
                  "sortOrder": 4,
                  "isArchived": false,
                  "createdAt": 1796000000000,
                  "healthConnectSubtype": "",
                  "comparisonMode": "  "
                }
              ],
              "habitLogs": []
            }
        """.trimIndent()

        val parsed = BackupPayload.fromJson(preV5Json)
        assertEquals(5, parsed.habits.size)
        parsed.habits.forEach { habit ->
            assertEquals(HabitComparisonMode.AT_LEAST, habit.comparisonMode)
            assertNull(habit.healthConnectSubtype)
        }

        assertEquals(WorkoutSubtype.ANY, WorkoutSubtype.fromRaw(parsed.habits[3].healthConnectSubtype))
        assertEquals(NutritionSubtype.ANY_LOG, NutritionSubtype.fromRaw(parsed.habits[4].healthConnectSubtype))

        val epochDay = 20_800L
        val dailyData = HealthConnectDailyData(
            stepsByDate = mapOf(epochDay to 9_200L),
            weightSamplesByDate = mapOf(epochDay to listOf(1_000L to 80_000.0)),
            exerciseSessionsByDate = mapOf(
                epochDay to listOf(
                    ExerciseSessionSample(
                        subtypes = setOf(WorkoutSubtype.WALKING),
                        durationMinutes = 35.0
                    )
                )
            ),
            nutritionLogCountByDate = mapOf(epochDay to 3),
            nutritionTotalsByDate = mapOf(epochDay to DailyNutritionTotals(caloriesKcal = 2000.0))
        )

        parsed.habits.forEach { habit ->
            val evaluation = HealthConnectEvaluator.evaluate(habit, epochDay, dailyData)
            assertNotNull("Expected evaluation for habit ${habit.name}", evaluation)
            assertTrue("Expected habit ${habit.name} to complete", evaluation!!.completed)
        }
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

    @Test
    fun roundTripV7PreservesHealthConnectSourcePackage() {
        val original = BackupData(
            schemaVersion = BackupPayload.CURRENT_SCHEMA_VERSION,
            exportedAt = 1_798_000_000_000L,
            medications = emptyList(),
            schedules = emptyList(),
            logs = emptyList(),
            habits = listOf(
                Habit(
                    id = 7L,
                    name = "Weigh in",
                    type = HabitType.YES_NO,
                    healthConnectMetric = HealthConnectMetric.WEIGHT,
                    healthConnectSourcePackage = "com.fitbit.FitbitMobile",
                    createdAt = 1_796_000_000_000L
                ),
                Habit(
                    id = 8L,
                    name = "Steps",
                    type = HabitType.NUMERIC,
                    targetValue = 8000.0,
                    unit = "steps",
                    healthConnectMetric = HealthConnectMetric.STEPS,
                    healthConnectSourcePackage = null,
                    createdAt = 1_796_000_000_000L
                )
            ),
            habitLogs = listOf(
                HabitLog(
                    id = 70L,
                    habitId = 7L,
                    dateEpochDay = 20_800L,
                    value = 1.0,
                    completed = true,
                    skipped = false,
                    source = HabitLogSource.HEALTH_CONNECT,
                    updatedAt = 1_797_900_000_000L
                )
            )
        )

        assertEquals(8, BackupPayload.CURRENT_SCHEMA_VERSION)
        val json = BackupPayload.toJson(original)
        val parsed = BackupPayload.fromJson(json)
        assertEquals(original, parsed)
        assertEquals("com.fitbit.FitbitMobile", parsed.habits[0].healthConnectSourcePackage)
        assertNull(parsed.habits[1].healthConnectSourcePackage)
    }

    @Test
    fun fromJsonSupportsPreV7BackupsAndNormalizesBlankOrOrphanSourcePackages() {
        val v6Json = """
            {
              "schemaVersion": 6,
              "exportedAt": 1798000000000,
              "medications": [],
              "schedules": [],
              "logs": [],
              "habits": [
                {
                  "id": 7,
                  "name": "Weigh in (omitted)",
                  "type": "YES_NO",
                  "targetValue": null,
                  "unit": null,
                  "frequencyType": "DAILY",
                  "frequencyTarget": 1,
                  "healthConnectMetric": "WEIGHT",
                  "sortOrder": 0,
                  "isArchived": false,
                  "createdAt": 1796000000000,
                  "reminderTimeMinutes": 480,
                  "healthConnectSubtype": null,
                  "comparisonMode": "AT_LEAST"
                },
                {
                  "id": 8,
                  "name": "Weigh in (blank)",
                  "type": "YES_NO",
                  "targetValue": null,
                  "unit": null,
                  "frequencyType": "DAILY",
                  "frequencyTarget": 1,
                  "healthConnectMetric": "WEIGHT",
                  "sortOrder": 1,
                  "isArchived": false,
                  "createdAt": 1796000000000,
                  "healthConnectSourcePackage": "   "
                },
                {
                  "id": 9,
                  "name": "Read (orphan source)",
                  "type": "YES_NO",
                  "targetValue": null,
                  "unit": null,
                  "frequencyType": "DAILY",
                  "frequencyTarget": 1,
                  "healthConnectMetric": "NONE",
                  "sortOrder": 2,
                  "isArchived": false,
                  "createdAt": 1796000000000,
                  "healthConnectSourcePackage": "com.fitbit.FitbitMobile"
                },
                {
                  "id": 10,
                  "name": "Weigh in (trimmed)",
                  "type": "YES_NO",
                  "targetValue": null,
                  "unit": null,
                  "frequencyType": "DAILY",
                  "frequencyTarget": 1,
                  "healthConnectMetric": "WEIGHT",
                  "sortOrder": 3,
                  "isArchived": false,
                  "createdAt": 1796000000000,
                  "healthConnectSourcePackage": " com.withings.wiscale2 "
                }
              ],
              "habitLogs": []
            }
        """.trimIndent()

        val parsed = BackupPayload.fromJson(v6Json)
        assertEquals(6, parsed.schemaVersion)
        assertNull(parsed.habits[0].healthConnectSourcePackage)
        assertNull(parsed.habits[1].healthConnectSourcePackage)
        assertNull(parsed.habits[2].healthConnectSourcePackage)
        assertEquals("com.withings.wiscale2", parsed.habits[3].healthConnectSourcePackage)
    }

    @Test
    fun roundTripsActiveHoursHabitAndSubtype() {
        val habit = Habit(
            id = 42L,
            name = "Move Hourly",
            type = HabitType.NUMERIC,
            targetValue = 8.0,
            unit = "hrs",
            healthConnectMetric = HealthConnectMetric.ACTIVE_HOURS,
            healthConnectSubtype = "STEPS_200",
            healthConnectSourcePackage = "com.fitbit.FitbitMobile"
        )
        val payload = BackupData(
            exportedAt = 1796700000000L,
            medications = emptyList(),
            schedules = emptyList(),
            logs = emptyList(),
            habits = listOf(habit),
            habitLogs = emptyList()
        )
        val json = BackupPayload.toJson(payload)
        val parsed = BackupPayload.fromJson(json)
        assertEquals(1, parsed.habits.size)
        val out = parsed.habits[0]
        assertEquals(HealthConnectMetric.ACTIVE_HOURS, out.healthConnectMetric)
        assertEquals("STEPS_200", out.healthConnectSubtype)
        assertEquals("com.fitbit.FitbitMobile", out.healthConnectSourcePackage)
    }

    @Test
    fun roundTripV8PreservesGlp1VialsShotsAndSplitUsages() {
        val vial9 = com.regimen.app.data.entity.Glp1Vial(
            id = 9L,
            vialNumber = "#9",
            supplyType = com.regimen.app.data.model.Glp1SupplyType.VIAL,
            compound = com.regimen.app.data.model.Glp1Compound.TIRZEPATIDE,
            blend = "Tirzepatide and Vitamin B6",
            concentrationMgPerMl = 17.0,
            initialMg = 68.0,
            remainingMg = -1.2,
            status = com.regimen.app.data.model.Glp1VialStatus.OPEN,
            receivedEpochDay = 20_642L,
            openedEpochDay = 20_793L,
            budEpochDay = 20_730L,
            provider = "Pomegranate",
            pharmacy = "BPI Labs",
            lotNumber = "I860I001A1",
            costAmount = 114.75,
            costCurrency = "USD",
            notes = "Red cap",
            createdAt = 1_797_000_000_000L
        )
        val shot = com.regimen.app.data.entity.Glp1Shot(
            id = 1L,
            compound = com.regimen.app.data.model.Glp1Compound.TIRZEPATIDE,
            doseMg = 15.0,
            loggedAt = 1_797_100_000_000L,
            site = com.regimen.app.data.model.InjectionSite.ABDOMEN_LOWER_LEFT,
            pain = com.regimen.app.data.model.InjectionPain.MILD,
            notes = "Easy draw"
        )
        val usage = com.regimen.app.data.entity.Glp1ShotVialUsage(
            id = 1L,
            shotId = 1L,
            vialId = 9L,
            amountMg = 15.0,
            unitsDrawn = 88.24
        )
        val payload = BackupData(
            schemaVersion = BackupPayload.CURRENT_SCHEMA_VERSION,
            exportedAt = 1_797_200_000_000L,
            medications = emptyList(),
            schedules = emptyList(),
            logs = emptyList(),
            glp1Vials = listOf(vial9),
            glp1Shots = listOf(shot),
            glp1ShotVialUsages = listOf(usage)
        )
        val json = BackupPayload.toJson(payload)
        val parsed = BackupPayload.fromJson(json)
        assertEquals(payload, parsed)
    }

    @Test
    fun fromJsonSupportsSchemaVersion7BackupsWithEmptyGlp1Lists() {
        val v7Json = """
            {
              "schemaVersion": 7,
              "exportedAt": 1797200000000,
              "medications": [],
              "schedules": [],
              "logs": [],
              "habits": [],
              "habitLogs": []
            }
        """.trimIndent()
        val parsed = BackupPayload.fromJson(v7Json)
        assertEquals(7, parsed.schemaVersion)
        assertTrue(parsed.glp1Vials.isEmpty())
        assertTrue(parsed.glp1Shots.isEmpty())
        assertTrue(parsed.glp1ShotVialUsages.isEmpty())
    }
}
