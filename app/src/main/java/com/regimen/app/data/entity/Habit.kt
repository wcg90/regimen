package com.regimen.app.data.entity

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.regimen.app.data.model.HabitComparisonMode
import com.regimen.app.data.model.HabitFrequencyType
import com.regimen.app.data.model.HabitType
import com.regimen.app.data.model.HealthConnectMetric

@Entity(tableName = "habits")
data class Habit(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val name: String,
    val type: HabitType = HabitType.YES_NO,
    val targetValue: Double? = null,
    val unit: String? = null,
    val frequencyType: HabitFrequencyType = HabitFrequencyType.DAILY,
    val frequencyTarget: Int = 1,
    val healthConnectMetric: HealthConnectMetric = HealthConnectMetric.NONE,
    val sortOrder: Int = 0,
    val isArchived: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val reminderTimeMinutes: Int? = null,
    val healthConnectSubtype: String? = null,
    val comparisonMode: HabitComparisonMode = HabitComparisonMode.AT_LEAST,
    val healthConnectSourcePackage: String? = null
)
