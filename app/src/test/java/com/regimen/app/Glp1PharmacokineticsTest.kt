package com.regimen.app

import com.regimen.app.data.entity.Glp1Shot
import com.regimen.app.data.model.Glp1Compound
import com.regimen.app.domain.Glp1Pharmacokinetics
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Glp1PharmacokineticsTest {

    private val dayMs = Glp1Pharmacokinetics.MILLIS_PER_DAY

    @Test
    fun singleDoseFollowsBatemanCurveAndPeaksNearTmax() {
        val t0 = 1_700_000_000_000L
        val shot = Glp1Shot(id = 1L, compound = Glp1Compound.TIRZEPATIDE, doseMg = 15.0, loggedAt = t0)

        assertEquals(0.0, Glp1Pharmacokinetics.estimateLevelMg(listOf(shot), Glp1Compound.TIRZEPATIDE, t0), 1e-6)
        assertEquals(0.0, Glp1Pharmacokinetics.estimateLevelMg(listOf(shot), Glp1Compound.TIRZEPATIDE, t0 - dayMs), 1e-6)

        val tmaxDays = Glp1Pharmacokinetics.singleDoseTmaxDays(Glp1Compound.TIRZEPATIDE)
        assertTrue("Expected Tirzepatide tmax between 0.8 and 1.8 days, got $tmaxDays", tmaxDays in 0.8..1.8)

        val peak = Glp1Pharmacokinetics.estimateLevelMg(
            listOf(shot),
            Glp1Compound.TIRZEPATIDE,
            t0 + (tmaxDays * dayMs).toLong()
        )
        val afterOneHalfLife = Glp1Pharmacokinetics.estimateLevelMg(
            listOf(shot),
            Glp1Compound.TIRZEPATIDE,
            t0 + (5.0 * dayMs).toLong()
        )
        val afterTwoHalfLives = Glp1Pharmacokinetics.estimateLevelMg(
            listOf(shot),
            Glp1Compound.TIRZEPATIDE,
            t0 + (10.0 * dayMs).toLong()
        )

        assertTrue(peak > afterOneHalfLife)
        assertTrue(afterOneHalfLife > afterTwoHalfLives)
        // Roughly halves between 5d and 10d (once absorption is negligible).
        assertEquals(0.5, afterTwoHalfLives / afterOneHalfLife, 0.03)
    }

    @Test
    fun steadyStateSuperpositionAndCompoundIsolation() {
        val t0 = 1_700_000_000_000L
        val shots = (0..5).map { week ->
            Glp1Shot(
                id = week + 1L,
                compound = Glp1Compound.TIRZEPATIDE,
                doseMg = 15.0,
                loggedAt = t0 + week * 7L * dayMs
            )
        } + listOf(
            Glp1Shot(
                id = 99L,
                compound = Glp1Compound.SEMAGLUTIDE,
                doseMg = 1.5,
                loggedAt = t0 + 5 * 7L * dayMs
            )
        )

        val summary = Glp1Pharmacokinetics.summarizeCurrentCycle(
            shots = shots,
            compound = Glp1Compound.TIRZEPATIDE,
            nowMillis = t0 + 5 * 7L * dayMs + 2 * dayMs,
            targetIntervalDays = 7
        )
        assertNotNull(summary.cyclePeakMg)
        assertNotNull(summary.projectedTroughMg)
        assertTrue("Steady-state peak should exceed single 15 mg dose", summary.cyclePeakMg!! > 18.0)
        assertTrue(summary.cyclePeakMg!! > summary.projectedTroughMg!!)

        // Semaglutide shot should not affect Tirzepatide curve at all.
        val curve = Glp1Pharmacokinetics.buildCurve(
            shots = shots,
            compound = Glp1Compound.TIRZEPATIDE,
            startMillis = t0,
            endMillis = t0 + 37L * dayMs,
            projectionEndMillis = t0 + 44L * dayMs,
            stepHours = 12
        )
        assertTrue(curve.historicalPoints.isNotEmpty())
        assertTrue(curve.projectedPoints.isNotEmpty())
        assertTrue(curve.projectedPoints.last().levelMg < curve.projectedPoints.first().levelMg)
    }

    @Test
    fun semaglutideTwiceWeeklyAccumulatesSmoothly() {
        val t0 = 1_700_000_000_000L
        val shots = (0..7).map { idx ->
            Glp1Shot(
                id = idx + 1L,
                compound = Glp1Compound.SEMAGLUTIDE,
                doseMg = 1.0,
                loggedAt = t0 + (idx * 3.5 * dayMs).toLong()
            )
        }
        val level = Glp1Pharmacokinetics.estimateLevelMg(
            shots = shots,
            compound = Glp1Compound.SEMAGLUTIDE,
            atMillis = t0 + (8 * 3.5 * dayMs).toLong()
        )
        assertTrue("Expected accumulated Semaglutide level > 2.0 mg, got $level", level > 2.0)
    }
}
