package com.regimen.app.domain

import com.regimen.app.data.entity.Glp1Vial
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

data class SplitDrawPlan(
    val needsSplit: Boolean,
    val primaryMg: Double,
    val primaryUnits: Double?,
    val secondaryMg: Double,
    val secondaryUnits: Double?,
    val primaryIsDepletedOrOverfill: Boolean
)

object Glp1DosingCalculator {

    fun volumeMl(doseMg: Double, concentrationMgPerMl: Double?): Double? {
        val conc = concentrationMgPerMl ?: return null
        if (conc <= 0.0 || doseMg < 0.0) return null
        return doseMg / conc
    }

    fun u100Units(doseMg: Double, concentrationMgPerMl: Double?): Double? {
        val ml = volumeMl(doseMg, concentrationMgPerMl) ?: return null
        return ml * 100.0
    }

    fun mgFromU100Units(units: Double, concentrationMgPerMl: Double?): Double? {
        val conc = concentrationMgPerMl ?: return null
        if (conc <= 0.0 || units < 0.0) return null
        return (units / 100.0) * conc
    }

    fun planSplitDraw(
        targetDoseMg: Double,
        primaryVial: Glp1Vial?,
        secondaryVial: Glp1Vial?
    ): SplitDrawPlan {
        val safeTarget = targetDoseMg.coerceAtLeast(0.0)
        if (primaryVial == null) {
            return SplitDrawPlan(
                needsSplit = false,
                primaryMg = safeTarget,
                primaryUnits = null,
                secondaryMg = 0.0,
                secondaryUnits = null,
                primaryIsDepletedOrOverfill = false
            )
        }

        val rem = primaryVial.remainingMg
        val depleted = rem <= 0.005
        val partialAvailable = rem > 0.005 && rem + 0.005 < safeTarget

        if (partialAvailable && secondaryVial != null) {
            val primaryMg = roundTo2(rem)
            val secondaryMg = roundTo2((safeTarget - primaryMg).coerceAtLeast(0.0))
            return SplitDrawPlan(
                needsSplit = true,
                primaryMg = primaryMg,
                primaryUnits = u100Units(primaryMg, primaryVial.concentrationMgPerMl),
                secondaryMg = secondaryMg,
                secondaryUnits = u100Units(secondaryMg, secondaryVial.concentrationMgPerMl),
                primaryIsDepletedOrOverfill = false
            )
        }

        return SplitDrawPlan(
            needsSplit = partialAvailable,
            primaryMg = roundTo2(safeTarget),
            primaryUnits = u100Units(safeTarget, primaryVial.concentrationMgPerMl),
            secondaryMg = 0.0,
            secondaryUnits = null,
            primaryIsDepletedOrOverfill = depleted
        )
    }

    fun formatDoseMg(mg: Double): String {
        val rounded = roundTo2(mg)
        return when {
            abs(rounded - rounded.toLong()) < 0.001 -> rounded.toLong().toString()
            abs((rounded * 10.0) - (rounded * 10.0).roundToInt()) < 0.01 ->
                String.format(Locale.US, "%.1f", rounded)
            else -> String.format(Locale.US, "%.2f", rounded)
        }
    }

    fun formatUnits(units: Double): String {
        val nearestHalf = (units * 2.0).roundToInt() / 2.0
        return if (abs(nearestHalf - nearestHalf.toInt()) < 0.01) {
            "${nearestHalf.toInt()}"
        } else {
            String.format(Locale.US, "%.1f", nearestHalf)
        }
    }

    fun formatMl(ml: Double): String {
        return String.format(Locale.US, "%.2f", ml)
    }

    fun formatCurrency(amount: Double, currency: String = "USD"): String {
        val prefix = if (currency.equals("USD", ignoreCase = true)) "$" else "$currency "
        return "$prefix${String.format(Locale.US, "%.2f", amount)}"
    }

    fun roundTo2(value: Double): Double = kotlin.math.round(value * 100.0) / 100.0
}
