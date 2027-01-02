package com.regimen.app

import com.regimen.app.data.entity.Glp1Shot
import com.regimen.app.data.entity.Glp1Vial
import com.regimen.app.data.model.Glp1Compound
import com.regimen.app.data.model.Glp1VialStatus
import com.regimen.app.domain.DailyWeightPoint
import com.regimen.app.domain.Glp1AnalyticsCalculator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class Glp1AnalyticsCalculatorTest {

    private val utc = ZoneId.of("UTC")

    @Test
    fun titrationPhasesGroupByCompoundAndDoseWithWeightStats() {
        val start = LocalDate.of(2026, 5, 3)
        val shots = listOf(
            Glp1Shot(1L, Glp1Compound.TIRZEPATIDE, null, 10.0, start.atTime(22, 0).atZone(utc).toInstant().toEpochMilli()),
            Glp1Shot(2L, Glp1Compound.TIRZEPATIDE, null, 10.0, start.plusDays(7).atTime(22, 0).atZone(utc).toInstant().toEpochMilli()),
            Glp1Shot(3L, Glp1Compound.TIRZEPATIDE, null, 12.5, start.plusDays(14).atTime(22, 0).atZone(utc).toInstant().toEpochMilli()),
            Glp1Shot(4L, Glp1Compound.TIRZEPATIDE, null, 12.5, start.plusDays(21).atTime(22, 0).atZone(utc).toInstant().toEpochMilli())
        )
        val weights = listOf(
            DailyWeightPoint(start.toEpochDay(), 235.0),
            DailyWeightPoint(start.plusDays(14).toEpochDay(), 231.0),
            DailyWeightPoint(start.plusDays(21).toEpochDay(), 229.0)
        )

        val phases = Glp1AnalyticsCalculator.calculateTitrationPhases(shots, weights, utc)
        assertEquals(2, phases.size)

        val phase1 = phases[0]
        assertEquals(10.0, phase1.doseMg, 0.01)
        assertEquals(2, phase1.shotCount)
        assertEquals(2.0, phase1.durationWeeks, 0.01)
        assertEquals(-4.0, phase1.weightChangeLb!!, 0.01)
        assertEquals(-2.0, phase1.avgLbPerWeek!!, 0.01)

        val phase2 = phases[1]
        assertEquals(12.5, phase2.doseMg, 0.01)
        assertEquals(-2.0, phase2.weightChangeLb!!, 0.01)
    }

    @Test
    fun stockpileClampsOverfillVialsAtZeroForActiveTotals() {
        val vials = listOf(
            Glp1Vial(1L, "#9", compound = Glp1Compound.TIRZEPATIDE, initialMg = 68.0, remainingMg = -3.1, status = Glp1VialStatus.OPEN, pharmacy = "BPI Labs", costAmount = 114.75),
            Glp1Vial(2L, "#11", compound = Glp1Compound.TIRZEPATIDE, initialMg = 68.0, remainingMg = 68.0, status = Glp1VialStatus.SEALED, pharmacy = "BPI Labs", costAmount = 114.75),
            Glp1Vial(3L, "#12", compound = Glp1Compound.TIRZEPATIDE, initialMg = 60.0, remainingMg = 60.0, status = Glp1VialStatus.SEALED, pharmacy = "Hallandale", costAmount = 141.50),
            Glp1Vial(4L, "#1", compound = Glp1Compound.TIRZEPATIDE, initialMg = 60.0, remainingMg = 0.0, status = Glp1VialStatus.EMPTY, pharmacy = "Beaker", costAmount = 399.50)
        )
        val summary = Glp1AnalyticsCalculator.calculateStockpileSummary(vials, currentDoseMg = 15.0, targetIntervalDays = 7)
        // #9 negative balance must NOT reduce sealed total (68 + 60 = 128 mg).
        assertEquals(128.0, summary.activeRemainingMg, 0.01)
        assertEquals(1, summary.openVialCount)
        assertEquals(2, summary.sealedVialCount)
        assertEquals(1, summary.emptyVialCount)
        assertEquals(128.0 / 15.0, summary.estimatedDosesRemaining!!, 0.01)
        assertEquals(770.50, summary.totalSpentAllTime, 0.01)
        assertTrue(summary.spendBySource.size == 3)
        assertEquals("Beaker", summary.spendBySource.first().label)
    }
}
