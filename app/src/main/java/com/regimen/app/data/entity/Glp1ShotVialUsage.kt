package com.regimen.app.data.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "glp1_shot_vial_usages",
    foreignKeys = [
        ForeignKey(
            entity = Glp1Shot::class,
            parentColumns = ["id"],
            childColumns = ["shotId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = Glp1Vial::class,
            parentColumns = ["id"],
            childColumns = ["vialId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index("shotId"),
        Index("vialId")
    ]
)
data class Glp1ShotVialUsage(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val shotId: Long,
    val vialId: Long,
    val amountMg: Double,
    val unitsDrawn: Double? = null
)
