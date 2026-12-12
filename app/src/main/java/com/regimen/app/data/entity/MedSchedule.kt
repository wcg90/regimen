package com.regimen.app.data.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.regimen.app.data.model.DaysOfWeekMask
import com.regimen.app.data.model.TimeBlock

@Entity(
    tableName = "med_schedules",
    foreignKeys = [
        ForeignKey(
            entity = Medication::class,
            parentColumns = ["id"],
            childColumns = ["medId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("medId")]
)
data class MedSchedule(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val medId: Long,
    val timeBlock: TimeBlock,
    val timeMinutes: Int,
    val daysOfWeekMask: Int = DaysOfWeekMask.ALL_DAYS,
    val nagIntervalMinutes: Int = 10
)
