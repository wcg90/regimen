package com.regimen.app.data.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "medications")
data class Medication(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val name: String,
    val currentDosage: String,
    val unit: String,
    val isPrn: Boolean = false,
    val pillCount: Double = 0.0,
    val refillThreshold: Double = 7.0,
    val isActive: Boolean = true,
    val createdAt: Long = System.currentTimeMillis()
) {
    fun formattedDosage(): String = listOf(currentDosage.trim(), unit.trim())
        .filter { it.isNotEmpty() }
        .joinToString(" ")

    fun isLowSupply(): Boolean = pillCount <= refillThreshold
}
