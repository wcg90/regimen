package com.regimen.app.data.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.regimen.app.data.model.Glp1Compound
import com.regimen.app.data.model.InjectionPain
import com.regimen.app.data.model.InjectionSite

@Entity(
    tableName = "glp1_shots",
    foreignKeys = [
        ForeignKey(
            entity = Medication::class,
            parentColumns = ["id"],
            childColumns = ["linkedMedicationId"],
            onDelete = ForeignKey.SET_NULL
        ),
        ForeignKey(
            entity = MedLog::class,
            parentColumns = ["id"],
            childColumns = ["linkedMedLogId"],
            onDelete = ForeignKey.SET_NULL
        )
    ],
    indices = [
        Index("loggedAt"),
        Index("compound"),
        Index("linkedMedicationId"),
        Index("linkedMedLogId")
    ]
)
data class Glp1Shot(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val compound: Glp1Compound = Glp1Compound.TIRZEPATIDE,
    val customCompoundName: String? = null,
    val doseMg: Double,
    val loggedAt: Long,
    val site: InjectionSite? = null,
    val pain: InjectionPain? = null,
    val notes: String? = null,
    val linkedMedicationId: Long? = null,
    val linkedMedLogId: Long? = null
) {
    val compoundDisplayName: String
        get() = customCompoundName?.trim()?.takeIf { it.isNotEmpty() } ?: compound.displayName

    val isIncomplete: Boolean
        get() = site == null && linkedMedLogId != null
}
