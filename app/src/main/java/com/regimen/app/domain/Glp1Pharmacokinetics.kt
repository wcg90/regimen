package com.regimen.app.domain

import com.regimen.app.data.entity.Glp1Shot
import com.regimen.app.data.model.Glp1Compound
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln

data class PkCurvePoint(
    val timestampMillis: Long,
    val levelMg: Double
)

data class Glp1PkCurve(
    val historicalPoints: List<PkCurvePoint>,
    val projectedPoints: List<PkCurvePoint>,
    val maxLevelMg: Double
)

data class Glp1CycleSummary(
    val compound: Glp1Compound,
    val currentLevelMg: Double,
    val lastShot: Glp1Shot?,
    val daysSinceLastShot: Double?,
    val nextShotDueMillis: Long?,
    val cyclePeakMg: Double?,
    val cyclePeakAtMillis: Long?,
    val projectedTroughMg: Double?
)

object Glp1Pharmacokinetics {

    const val MILLIS_PER_HOUR = 3_600_000L
    const val MILLIS_PER_DAY = 86_400_000L
    private const val LN2 = 0.6931471805599453

    /**
     * One-compartment extravascular Bateman model with linear superposition:
     * A(t) = sum_i D_i * (ka / (ka - ke)) * (exp(-ke * dt_i) - exp(-ka * dt_i))
     * Cutoff at 8 * elimination half-life (< 0.4% remaining) for performance.
     */
    fun estimateLevelMg(
        shots: List<Glp1Shot>,
        compound: Glp1Compound,
        atMillis: Long
    ): Double {
        val ke = ln(2.0) / compound.halfLifeDays
        val ka = ln(2.0) / compound.absorptionHalfLifeDays
        val cutoffMillis = (compound.halfLifeDays * 8.0 * MILLIS_PER_DAY).toLong()
        val denominator = ka - ke

        var total = 0.0
        for (shot in shots) {
            if (shot.compound != compound || shot.doseMg <= 0.0) continue
            val elapsedMillis = atMillis - shot.loggedAt
            if (elapsedMillis <= 0L || elapsedMillis > cutoffMillis) continue
            val dtDays = elapsedMillis.toDouble() / MILLIS_PER_DAY.toDouble()
            val contribution = if (abs(denominator) < 1e-6) {
                shot.doseMg * ke * dtDays * exp(-ke * dtDays)
            } else {
                shot.doseMg * (ka / denominator) * (exp(-ke * dtDays) - exp(-ka * dtDays))
            }
            if (contribution > 0.0 && contribution.isFinite()) {
                total += contribution
            }
        }
        return total
    }

    fun buildCurve(
        shots: List<Glp1Shot>,
        compound: Glp1Compound,
        startMillis: Long,
        endMillis: Long,
        projectionEndMillis: Long = endMillis + 7L * MILLIS_PER_DAY,
        stepHours: Int = 6
    ): Glp1PkCurve {
        val compoundShots = shots
            .filter { it.compound == compound && it.doseMg > 0.0 }
            .sortedBy { it.loggedAt }
        if (compoundShots.isEmpty() || endMillis <= startMillis) {
            return Glp1PkCurve(
                historicalPoints = emptyList(),
                projectedPoints = emptyList(),
                maxLevelMg = 0.0
            )
        }

        val stepMillis = (stepHours.coerceAtLeast(1)) * MILLIS_PER_HOUR
        val historicalTimestamps = buildSampleTimestamps(
            startMillis = startMillis,
            endMillis = endMillis,
            stepMillis = stepMillis,
            extraEventMillis = compoundShots.flatMap { shot ->
                listOf(shot.loggedAt, shot.loggedAt + 12L * MILLIS_PER_HOUR, shot.loggedAt + 24L * MILLIS_PER_HOUR)
            }
        )
        val historical = historicalTimestamps.map { ts ->
            PkCurvePoint(
                timestampMillis = ts,
                levelMg = estimateLevelMg(compoundShots, compound, ts)
            )
        }

        val projected = if (projectionEndMillis > endMillis) {
            val projectedTimestamps = buildSampleTimestamps(
                startMillis = endMillis,
                endMillis = projectionEndMillis,
                stepMillis = stepMillis,
                extraEventMillis = emptyList()
            )
            projectedTimestamps.map { ts ->
                PkCurvePoint(
                    timestampMillis = ts,
                    levelMg = estimateLevelMg(compoundShots, compound, ts)
                )
            }
        } else {
            emptyList()
        }

        val maxLevel = maxOf(
            historical.maxOfOrNull { it.levelMg } ?: 0.0,
            projected.maxOfOrNull { it.levelMg } ?: 0.0
        )

        return Glp1PkCurve(
            historicalPoints = historical,
            projectedPoints = projected,
            maxLevelMg = maxLevel
        )
    }

    fun summarizeCurrentCycle(
        shots: List<Glp1Shot>,
        compound: Glp1Compound,
        nowMillis: Long,
        targetIntervalDays: Int = 7
    ): Glp1CycleSummary {
        val safeInterval = targetIntervalDays.coerceIn(1, 30)
        val compoundShots = shots
            .filter { it.compound == compound && it.doseMg > 0.0 && it.loggedAt <= nowMillis }
            .sortedBy { it.loggedAt }
        val currentLevel = estimateLevelMg(compoundShots, compound, nowMillis)
        val lastShot = compoundShots.lastOrNull()
            ?: return Glp1CycleSummary(
                compound = compound,
                currentLevelMg = 0.0,
                lastShot = null,
                daysSinceLastShot = null,
                nextShotDueMillis = null,
                cyclePeakMg = null,
                cyclePeakAtMillis = null,
                projectedTroughMg = null
            )

        val daysSince = (nowMillis - lastShot.loggedAt).toDouble() / MILLIS_PER_DAY.toDouble()
        val nextDueMillis = lastShot.loggedAt + safeInterval.toLong() * MILLIS_PER_DAY
        val searchEnd = maxOf(nextDueMillis, lastShot.loggedAt + 5L * MILLIS_PER_DAY)

        var peakMg = 0.0
        var peakAt = lastShot.loggedAt
        var ts = lastShot.loggedAt
        val step = 2L * MILLIS_PER_HOUR
        while (ts <= searchEnd) {
            val lvl = estimateLevelMg(compoundShots, compound, ts)
            if (lvl >= peakMg) {
                peakMg = lvl
                peakAt = ts
            }
            ts += step
        }

        val troughAt = if (nextDueMillis >= nowMillis) nextDueMillis else nowMillis
        val troughMg = estimateLevelMg(compoundShots, compound, troughAt)

        return Glp1CycleSummary(
            compound = compound,
            currentLevelMg = currentLevel,
            lastShot = lastShot,
            daysSinceLastShot = daysSince,
            nextShotDueMillis = nextDueMillis,
            cyclePeakMg = peakMg,
            cyclePeakAtMillis = peakAt,
            projectedTroughMg = troughMg
        )
    }

    /** Exact analytical tmax in days for a single dose, useful for tests. */
    fun singleDoseTmaxDays(compound: Glp1Compound): Double {
        val ke = LN2 / compound.halfLifeDays
        val ka = LN2 / compound.absorptionHalfLifeDays
        return if (abs(ka - ke) < 1e-6) {
            1.0 / ke
        } else {
            ln(ka / ke) / (ka - ke)
        }
    }

    private fun buildSampleTimestamps(
        startMillis: Long,
        endMillis: Long,
        stepMillis: Long,
        extraEventMillis: List<Long>
    ): List<Long> {
        val points = ArrayList<Long>()
        points.add(startMillis)
        var t = startMillis + stepMillis
        while (t < endMillis) {
            points.add(t)
            t += stepMillis
        }
        points.add(endMillis)
        for (extra in extraEventMillis) {
            if (extra in startMillis..endMillis) {
                points.add(extra)
            }
        }
        return points.distinct().sorted()
    }
}
