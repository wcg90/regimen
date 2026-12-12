package com.regimen.app.data.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.regimen.app.data.model.MedLogStatus

@Entity(
    tableName = "med_logs",
    foreignKeys = [
        ForeignKey(
            entity = Medication::class,
            parentColumns = ["id"],
            childColumns = ["medId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = MedSchedule::class,
            parentColumns = ["id"],
            childColumns = ["scheduleId"],
            onDelete = ForeignKey.SET_NULL
        )
    ],
    indices = [
        Index("medId"),
        Index("scheduleId"),
        Index("scheduledFor")
    ]
)
data class MedLog(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val medId: Long,
    val scheduleId: Long?,
    val scheduledFor: Long,
    val loggedAt: Long,
    val status: MedLogStatus,
    val dosageSnapshot: String,
    val quantityTaken: Double = 1.0
)
