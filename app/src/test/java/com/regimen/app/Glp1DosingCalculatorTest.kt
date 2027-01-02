package com.regimen.app

import com.regimen.app.data.entity.Glp1Vial
import com.regimen.app.data.model.Glp1Compound
import com.regimen.app.data.model.Glp1VialStatus
import com.regimen.app.domain.Glp1DosingCalculator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Glp1DosingCalculatorTest {

    @Test
    fun syringeUnitAndReverseConversionsMatchConcentration() {
        // 15 mg @ 17 mg/mL = 88.24 units (0.88 mL)
        val units15 = Glp1DosingCalculator.u100Units(15.0, 17.0)!!
        assertEquals(88.235, units15, 0.01)
        assertEquals("0.88", Glp1DosingCalculator.formatMl(Glp1DosingCalculator.volumeMl(15.0, 17.0)!!))

        // 11.9 mg @ 17 mg/mL = 70.0 units exactly
        val units119 = Glp1DosingCalculator.u100Units(11.9, 17.0)!!
        assertEquals(70.0, units119, 0.01)
        assertEquals("70", Glp1DosingCalculator.formatUnits(units119))

        // Reverse: 74 units @ 17 mg/mL = 12.58 mg (overfill draw!)
        val mgOverfill = Glp1DosingCalculator.mgFromU100Units(74.0, 17.0)!!
        assertEquals(12.58, mgOverfill, 0.01)
    }

    @Test
    fun planSplitDrawSplitsPrimaryAndSecondaryVials() {
        val vial9 = Glp1Vial(
            id = 9L,
            vialNumber = "#9",
            compound = Glp1Compound.TIRZEPATIDE,
            concentrationMgPerMl = 17.0,
            initialMg = 68.0,
            remainingMg = 11.9,
            status = Glp1VialStatus.OPEN
        )
        val vial11 = Glp1Vial(
            id = 11L,
            vialNumber = "#11",
            compound = Glp1Compound.TIRZEPATIDE,
            concentrationMgPerMl = 17.0,
            initialMg = 68.0,
            remainingMg = 68.0,
            status = Glp1VialStatus.SEALED
        )
        val plan = Glp1DosingCalculator.planSplitDraw(15.0, vial9, vial11)
        assertTrue(plan.needsSplit)
        assertFalse(plan.primaryIsDepletedOrOverfill)
        assertEquals(11.9, plan.primaryMg, 0.01)
        assertEquals(70.0, plan.primaryUnits!!, 0.01)
        assertEquals(3.1, plan.secondaryMg, 0.01)
        assertEquals(18.24, plan.secondaryUnits!!, 0.05)
    }

    @Test
    fun planSplitDrawHandlesOverfillNegativeBalance() {
        val depletedOpenVial = Glp1Vial(
            id = 9L,
            vialNumber = "#9",
            compound = Glp1Compound.TIRZEPATIDE,
            concentrationMgPerMl = 17.0,
            initialMg = 68.0,
            remainingMg = -2.1,
            status = Glp1VialStatus.OPEN
        )
        assertEquals(0.0, depletedOpenVial.estimatedRemainingMg, 1e-6)
        assertEquals(2.1, depletedOpenVial.overfillDrawnMg, 1e-6)

        val plan = Glp1DosingCalculator.planSplitDraw(15.0, depletedOpenVial, null)
        assertTrue(plan.primaryIsDepletedOrOverfill)
        assertFalse(plan.needsSplit)
    }

    @Test
    fun formattersStripTrailingZerosCleanly() {
        assertEquals("15", Glp1DosingCalculator.formatDoseMg(15.0))
        assertEquals("11.9", Glp1DosingCalculator.formatDoseMg(11.9))
        assertEquals("2.65", Glp1DosingCalculator.formatDoseMg(2.65))
        assertEquals("$114.75", Glp1DosingCalculator.formatCurrency(114.75, "USD"))
    }
}
