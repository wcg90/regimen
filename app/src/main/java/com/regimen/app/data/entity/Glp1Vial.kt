package com.regimen.app.data.entity

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.regimen.app.data.model.Glp1Compound
import com.regimen.app.data.model.Glp1SupplyType
import com.regimen.app.data.model.Glp1VialStatus

@Entity(tableName = "glp1_vials")
data class Glp1Vial(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val vialNumber: String,
    val supplyType: Glp1SupplyType = Glp1SupplyType.VIAL,
    val compound: Glp1Compound = Glp1Compound.TIRZEPATIDE,
    val customCompoundName: String? = null,
    val blend: String? = null,
    val concentrationMgPerMl: Double? = null,
    val initialMg: Double,
    val remainingMg: Double,
    val status: Glp1VialStatus = Glp1VialStatus.SEALED,
    val receivedEpochDay: Long? = null,
    val openedEpochDay: Long? = null,
    val budEpochDay: Long? = null,
    val provider: String? = null,
    val pharmacy: String? = null,
    val lotNumber: String? = null,
    val costAmount: Double? = null,
    val costCurrency: String = "USD",
    val notes: String? = null,
    val createdAt: Long = System.currentTimeMillis()
) {
    val estimatedRemainingMg: Double
        get() = remainingMg.coerceAtLeast(0.0)

    val overfillDrawnMg: Double
        get() = if (remainingMg < 0.0) -remainingMg else 0.0

    val costPerMg: Double?
        get() = if (costAmount != null && initialMg > 0.0) costAmount / initialMg else null

    val compoundDisplayName: String
        get() = customCompoundName?.trim()?.takeIf { it.isNotEmpty() } ?: compound.displayName
}
