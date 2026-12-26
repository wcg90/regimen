package com.regimen.app.alarms

import com.regimen.app.data.entity.Medication
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RefillAlertHelperTest {

    @Test
    fun transitionAlertsOnceOnCrossingAndRearmsAfterRefill() {
        val lowMed = Medication(
            id = 1L,
            name = "Lisinopril",
            currentDosage = "10",
            unit = "mg",
            pillCount = 7.0,
            refillThreshold = 7.0,
            isActive = true
        )

        // Crossing threshold triggers alert once
        val first = RefillAlertHelper.computeTransition(
            activeMeds = listOf(lowMed),
            previouslyAlertedIds = emptySet(),
            crossedLowSupplyMedIds = setOf(1L)
        )
        assertTrue(first.shouldNotify)
        assertFalse(first.shouldDismiss)
        assertEquals(setOf(1L), first.updatedAlertedIds)
        assertEquals(1, first.totalLowSupplyCount)

        // Subsequent dose while already alerted does not re-alert
        val second = RefillAlertHelper.computeTransition(
            activeMeds = listOf(lowMed.copy(pillCount = 6.0)),
            previouslyAlertedIds = first.updatedAlertedIds,
            crossedLowSupplyMedIds = emptySet()
        )
        assertFalse(second.shouldNotify)
        assertFalse(second.shouldDismiss)
        assertEquals(setOf(1L), second.updatedAlertedIds)

        // Refilling above threshold dismisses notification and clears alerted ID (re-arming it)
        val refilled = RefillAlertHelper.computeTransition(
            activeMeds = listOf(lowMed.copy(pillCount = 30.0)),
            previouslyAlertedIds = second.updatedAlertedIds,
            crossedLowSupplyMedIds = emptySet()
        )
        assertFalse(refilled.shouldNotify)
        assertTrue(refilled.shouldDismiss)
        assertTrue(refilled.updatedAlertedIds.isEmpty())

        // Crossing again after refill alerts again
        val reCrossed = RefillAlertHelper.computeTransition(
            activeMeds = listOf(lowMed.copy(pillCount = 7.0)),
            previouslyAlertedIds = refilled.updatedAlertedIds,
            crossedLowSupplyMedIds = setOf(1L)
        )
        assertTrue(reCrossed.shouldNotify)
        assertEquals(setOf(1L), reCrossed.newlyLowMedIds)
    }

    @Test
    fun copyIsPrivacySafeAndHandlesSingularAndPlural() {
        val single = RefillAlertHelper.formatCopy(1)
        assertEquals("Low Medication Supply", single.title)
        assertEquals("1 medication is at or below its refill threshold", single.body)

        val multiple = RefillAlertHelper.formatCopy(3)
        assertEquals("Low Medication Supply", multiple.title)
        assertEquals("3 medications are at or below their refill threshold", multiple.body)
    }
}
