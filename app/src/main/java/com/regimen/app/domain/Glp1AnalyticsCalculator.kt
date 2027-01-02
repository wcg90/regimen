package com.regimen.app.domain

import com.regimen.app.data.entity.Glp1Shot
import com.regimen.app.data.entity.Glp1Vial
import com.regimen.app.data.model.Glp1Compound
import com.regimen.app.data.model.Glp1VialStatus
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlin.math.abs

data class DailyWeightPoint(
    val dateEpochDay: Long,
    val weightLb: Double
)

data class TitrationPhaseSummary(
    val compound: Glp1Compound,
    val doseMg: Double,
    val startDate: LocalDate,
    val endDate: LocalDate,
    val shotCount: Int,
    val durationWeeks: Double,
    val avgIntervalDays: Double?,
    val startWeightLb: Double?,
    val endWeightLb: Double?,
    val weightChangeLb: Double?,
    val avgLbPerWeek: Double?
)

data class PharmacySpendSummary(
    val label: String,
    val vialCount: Int,
    val totalMg: Double,
    val totalCost: Double,
    val costPerMg: Double
)

data class Glp1StockpileSummary(
    val activeRemainingMg: Double,
    val openVialCount: Int,
    val sealedVialCount: Int,
    val emptyVialCount: Int,
    val estimatedDosesRemaining: Double?,
    val estimatedWeeksRemaining: Double?,
    val activeStockpileValue: Double,
    val activeAvgCostPerMg: Double?,
    val activeAvgCostPerDose: Double?,
    val totalSpentAllTime: Double,
    val totalPurchasedMg: Double,
    val overallCostPerMg: Double?,
    val estimatedMonthlyCost: Double?,
    val spendBySource: List<PharmacySpendSummary>
)

object Glp1AnalyticsCalculator {

    private const val WEIGHT_MATCH_WINDOW_DAYS = 5L
    private const val DAYS_PER_MONTH = 30.4375

    fun calculateTitrationPhases(
        shots: List<Glp1Shot>,
        weightPoints: List<DailyWeightPoint>,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): List<TitrationPhaseSummary> {
        val sortedShots = shots
            .filter { it.doseMg > 0.0 }
            .sortedBy { it.loggedAt }
        if (sortedShots.isEmpty()) return emptyList()

        val groups = mutableListOf<MutableList<Glp1Shot>>()
        for (shot in sortedShots) {
            val current = groups.lastOrNull()
            if (current != null &&
                current.first().compound == shot.compound &&
                abs(current.first().doseMg - shot.doseMg) < 0.01
            ) {
                current.add(shot)
            } else {
                groups.add(mutableListOf(shot))
            }
        }

        val sortedWeights = weightPoints.sortedBy { it.dateEpochDay }

        return groups.mapIndexed { index, phaseShots ->
            val firstShot = phaseShots.first()
            val lastShot = phaseShots.last()
            val startDate = Instant.ofEpochMilli(firstShot.loggedAt).atZone(zoneId).toLocalDate()
            val lastShotDate = Instant.ofEpochMilli(lastShot.loggedAt).atZone(zoneId).toLocalDate()
            val nextPhaseStartDate = groups.getOrNull(index + 1)?.firstOrNull()?.let { next ->
                Instant.ofEpochMilli(next.loggedAt).atZone(zoneId).toLocalDate()
            }
            val endDate = if (nextPhaseStartDate != null && !nextPhaseStartDate.isBefore(lastShotDate)) {
                nextPhaseStartDate
            } else {
                lastShotDate
            }

            val durationDays = ChronoUnit.DAYS.between(startDate, endDate).coerceAtLeast(0L)
            val avgInterval = if (phaseShots.size >= 2) {
                val spanMillis = (lastShot.loggedAt - firstShot.loggedAt).coerceAtLeast(0L)
                (spanMillis.toDouble() / Glp1Pharmacokinetics.MILLIS_PER_DAY.toDouble()) /
                    (phaseShots.size - 1).toDouble()
            } else {
                null
            }
            val effectiveDurationDays = if (durationDays > 0L) {
                durationDays.toDouble()
            } else {
                avgInterval ?: 7.0
            }
            val durationWeeks = effectiveDurationDays / 7.0

            val startWeight = findClosestWeight(sortedWeights, startDate.toEpochDay(), WEIGHT_MATCH_WINDOW_DAYS)
            val endWeight = findClosestWeight(sortedWeights, endDate.toEpochDay(), WEIGHT_MATCH_WINDOW_DAYS)
            val hasMeaningfulSpan = startWeight != null && endWeight != null &&
                startWeight.dateEpochDay != endWeight.dateEpochDay &&
                endWeight.dateEpochDay > startWeight.dateEpochDay
            val weightChange = if (hasMeaningfulSpan) {
                endWeight.weightLb - startWeight.weightLb
            } else {
                null
            }
            val avgLbPerWeek = if (weightChange != null && hasMeaningfulSpan) {
                val weightWeeks = (endWeight.dateEpochDay - startWeight.dateEpochDay).toDouble() / 7.0
                if (weightWeeks >= 1.0) weightChange / weightWeeks else null
            } else {
                null
            }

            TitrationPhaseSummary(
                compound = firstShot.compound,
                doseMg = firstShot.doseMg,
                startDate = startDate,
                endDate = endDate,
                shotCount = phaseShots.size,
                durationWeeks = durationWeeks,
                avgIntervalDays = avgInterval,
                startWeightLb = startWeight?.weightLb,
                endWeightLb = endWeight?.weightLb,
                weightChangeLb = weightChange,
                avgLbPerWeek = avgLbPerWeek
            )
        }
    }

    fun calculateStockpileSummary(
        vials: List<Glp1Vial>,
        currentDoseMg: Double?,
        targetIntervalDays: Int = 7
    ): Glp1StockpileSummary {
        val activeVials = vials.filter { it.status != Glp1VialStatus.EMPTY }
        val openCount = vials.count { it.status == Glp1VialStatus.OPEN }
        val sealedCount = vials.count { it.status == Glp1VialStatus.SEALED }
        val emptyCount = vials.count { it.status == Glp1VialStatus.EMPTY }

        // Clamp negative overfill vials at 0 so overfill never subtracts from sealed vials.
        val activeRemainingMg = activeVials.sumOf { it.estimatedRemainingMg }

        var activePricedValue = 0.0
        var activePricedMg = 0.0
        for (vial in activeVials) {
            val rem = vial.estimatedRemainingMg
            val cpm = vial.costPerMg
            if (cpm != null && rem > 0.0) {
                activePricedValue += rem * cpm
                activePricedMg += rem
            }
        }
        val activeAvgCostPerMg = if (activePricedMg > 0.0) activePricedValue / activePricedMg else null

        val allPricedVials = vials.filter { it.costAmount != null && it.costAmount >= 0.0 }
        val totalSpentAllTime = allPricedVials.sumOf { it.costAmount ?: 0.0 }
        val totalPurchasedMgWithCost = allPricedVials.sumOf { it.initialMg.coerceAtLeast(0.0) }
        val totalPurchasedMg = vials.sumOf { it.initialMg.coerceAtLeast(0.0) }
        val overallCostPerMg = if (totalPurchasedMgWithCost > 0.0) {
            totalSpentAllTime / totalPurchasedMgWithCost
        } else {
            null
        }

        val effectiveDose = currentDoseMg?.takeIf { it > 0.0 }
        val safeInterval = targetIntervalDays.coerceIn(1, 30)
        val estimatedDoses = effectiveDose?.let { activeRemainingMg / it }
        val estimatedWeeks = estimatedDoses?.let { it * (safeInterval / 7.0) }

        val effectiveCpm = activeAvgCostPerMg ?: overallCostPerMg
        val activeAvgCostPerDose = if (effectiveDose != null && effectiveCpm != null) {
            effectiveCpm * effectiveDose
        } else {
            null
        }
        val estimatedMonthlyCost = if (activeAvgCostPerDose != null) {
            activeAvgCostPerDose * (DAYS_PER_MONTH / safeInterval.toDouble())
        } else {
            null
        }

        val spendBySource = allPricedVials
            .groupBy { vial ->
                val pharmacy = vial.pharmacy?.trim()?.takeIf { it.isNotEmpty() }
                val provider = vial.provider?.trim()?.takeIf { it.isNotEmpty() }
                when {
                    pharmacy != null && provider != null -> "$pharmacy ($provider)"
                    pharmacy != null -> pharmacy
                    provider != null -> provider
                    else -> "Unspecified"
                }
            }
            .map { (label, group) ->
                val cost = group.sumOf { it.costAmount ?: 0.0 }
                val mg = group.sumOf { it.initialMg.coerceAtLeast(0.0) }
                PharmacySpendSummary(
                    label = label,
                    vialCount = group.size,
                    totalMg = mg,
                    totalCost = cost,
                    costPerMg = if (mg > 0.0) cost / mg else 0.0
                )
            }
            .sortedByDescending { it.totalCost }

        return Glp1StockpileSummary(
            activeRemainingMg = activeRemainingMg,
            openVialCount = openCount,
            sealedVialCount = sealedCount,
            emptyVialCount = emptyCount,
            estimatedDosesRemaining = estimatedDoses,
            estimatedWeeksRemaining = estimatedWeeks,
            activeStockpileValue = activePricedValue,
            activeAvgCostPerMg = activeAvgCostPerMg,
            activeAvgCostPerDose = activeAvgCostPerDose,
            totalSpentAllTime = totalSpentAllTime,
            totalPurchasedMg = totalPurchasedMg,
            overallCostPerMg = overallCostPerMg,
            estimatedMonthlyCost = estimatedMonthlyCost,
            spendBySource = spendBySource
        )
    }

    private fun findClosestWeight(
        sortedWeights: List<DailyWeightPoint>,
        targetEpochDay: Long,
        maxWindowDays: Long
    ): DailyWeightPoint? {
        var best: DailyWeightPoint? = null
        var bestDistance = Long.MAX_VALUE
        for (point in sortedWeights) {
            val distance = abs(point.dateEpochDay - targetEpochDay)
            if (distance <= maxWindowDays && distance < bestDistance) {
                best = point
                bestDistance = distance
            }
        }
        return best
    }
}
