package com.regimen.app.alarms

import com.regimen.app.data.entity.Medication

data class RefillNotificationCopy(
    val title: String,
    val body: String
)

data class RefillAlertTransition(
    val updatedAlertedIds: Set<Long>,
    val newlyLowMedIds: Set<Long>,
    val totalLowSupplyCount: Int,
    val shouldNotify: Boolean,
    val shouldDismiss: Boolean
)

object RefillAlertHelper {

    fun computeTransition(
        activeMeds: List<Medication>,
        previouslyAlertedIds: Set<Long>,
        crossedLowSupplyMedIds: Set<Long>
    ): RefillAlertTransition {
        val activeLowIds = activeMeds
            .asSequence()
            .filter { it.isActive && it.isLowSupply() }
            .map { it.id }
            .toSet()

        // Retain only meds that are still active & low supply so refilling/deactivating re-arms them.
        val retainedAlerted = previouslyAlertedIds.intersect(activeLowIds)
        val newlyLow = crossedLowSupplyMedIds
            .asSequence()
            .filter { it in activeLowIds && it !in retainedAlerted }
            .toSet()
        val updatedAlerted = retainedAlerted + newlyLow
        val totalLowCount = activeLowIds.size

        return RefillAlertTransition(
            updatedAlertedIds = updatedAlerted,
            newlyLowMedIds = newlyLow,
            totalLowSupplyCount = totalLowCount,
            shouldNotify = totalLowCount > 0 && newlyLow.isNotEmpty(),
            shouldDismiss = totalLowCount == 0
        )
    }

    fun formatCopy(lowSupplyCount: Int): RefillNotificationCopy {
        val count = lowSupplyCount.coerceAtLeast(1)
        val body = if (count == 1) {
            "1 medication is at or below its refill threshold"
        } else {
            "$count medications are at or below their refill threshold"
        }
        return RefillNotificationCopy(
            title = "Low Medication Supply",
            body = body
        )
    }
}
