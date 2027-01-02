package com.regimen.app.export

import com.regimen.app.data.entity.Glp1Shot
import com.regimen.app.data.entity.Glp1ShotVialUsage
import com.regimen.app.data.entity.Glp1Vial
import com.regimen.app.data.entity.Habit
import com.regimen.app.data.entity.HabitLog
import com.regimen.app.data.entity.MedLog
import com.regimen.app.data.entity.MedSchedule
import com.regimen.app.data.entity.Medication
import com.regimen.app.data.model.Glp1Compound
import com.regimen.app.domain.ComplianceReport
import com.regimen.app.domain.DailyWeightPoint
import com.regimen.app.domain.Glp1AnalyticsCalculator
import com.regimen.app.domain.Glp1DosingCalculator
import com.regimen.app.domain.Glp1Pharmacokinetics
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

object RegimenReportFormatter {

    private val isoDateFormatter = DateTimeFormatter.ISO_LOCAL_DATE
    private val isoTimestampFormatter = DateTimeFormatter.ISO_OFFSET_DATE_TIME

    fun csvEscape(value: String): String {
        val needsQuoting = value.any { it == ',' || it == '"' || it == '\n' || it == '\r' }
        if (!needsQuoting) return value
        return buildString(value.length + 2) {
            append('"')
            for (ch in value) {
                if (ch == '"') append("\"\"") else append(ch)
            }
            append('"')
        }
    }

    fun formatGeminiPayload(
        report: ComplianceReport,
        medications: List<Medication>,
        schedules: List<MedSchedule>,
        medLogs: List<MedLog>,
        habits: List<Habit>,
        habitLogs: List<HabitLog>,
        zoneId: ZoneId = ZoneId.systemDefault(),
        glp1Shots: List<Glp1Shot> = emptyList(),
        glp1Vials: List<Glp1Vial> = emptyList(),
        glp1Usages: List<Glp1ShotVialUsage> = emptyList(),
        weightPoints: List<DailyWeightPoint> = emptyList()
    ): String {
        val medById = medications.associateBy { it.id }
        val scheduleById = schedules.associateBy { it.id }
        val habitById = habits.associateBy { it.id }

        val windowMedLogs = medLogs
            .filter { log ->
                val effectiveMillis = if (log.scheduleId != null) log.scheduledFor else log.loggedAt
                val date = Instant.ofEpochMilli(effectiveMillis).atZone(zoneId).toLocalDate()
                !date.isBefore(report.startDate) && !date.isAfter(report.endDate)
            }
            .sortedWith(
                compareBy<MedLog>({ if (it.scheduleId != null) it.scheduledFor else it.loggedAt }, { it.loggedAt })
            )

        val windowHabitLogs = habitLogs
            .filter { log ->
                val date = LocalDate.ofEpochDay(log.dateEpochDay)
                !date.isBefore(report.startDate) && !date.isAfter(report.endDate)
            }
            .sortedWith(compareBy<HabitLog> { it.dateEpochDay }.thenBy { it.habitId })

        return buildString {
            appendLine(
                "Analyze my Regimen health compliance report (${report.startDate.format(isoDateFormatter)} to ${report.endDate.format(isoDateFormatter)}, ${report.window.label})."
            )
            appendLine(
                "Spot medication adherence patterns, frequently missed or skipped time blocks, PRN usage trends, low-supply risks, and correlations between medication adherence and daily habits."
            )
            appendLine()
            appendLine(
                "OVERVIEW: MedAdherence=${report.overallMedAdherencePercent}% (${report.totalScheduledTaken}/${report.totalScheduledExpected}), PRNDoses=${report.totalPrnDoses}, OffScheduleDoses=${report.totalOffScheduleDoses}, LowSupplyMeds=${report.lowSupplyMedCount}, HabitCompletion=${report.overallHabitCompletionPercent}% (${report.totalHabitCompleted}/${report.totalHabitTarget}), ActiveStreaks=${report.activeStreakCount}"
            )
            appendLine()

            appendLine("MEDS_SUMMARY_CSV")
            appendLine("med_name,current_dosage,taken,expected,skipped,missed,off_schedule,adherence_pct,low_supply,pill_count")
            for (med in report.medSummaries) {
                appendLine(
                    listOf(
                        csvEscape(med.name),
                        csvEscape(med.currentDosage),
                        med.takenCount.toString(),
                        med.expectedCount.toString(),
                        med.skippedCount.toString(),
                        med.missedCount.toString(),
                        med.offScheduleCount.toString(),
                        med.adherencePercent.toString(),
                        med.isLowSupply.toString(),
                        formatNum(med.pillCount)
                    ).joinToString(",")
                )
            }
            appendLine()

            appendLine("DAILY_MED_LOGS_CSV")
            appendLine("date,logged_at,med_name,dosage_snapshot,time_block,status,quantity_taken,is_prn")
            for (log in windowMedLogs) {
                val med = medById[log.medId]
                val medName = med?.name ?: "Med#${log.medId}"
                val schedule = log.scheduleId?.let { scheduleById[it] }
                val block = when {
                    log.scheduleId != null -> schedule?.timeBlock?.name ?: "SCHEDULED"
                    med?.isPrn == false -> "OFF_SCHEDULE"
                    else -> "PRN"
                }
                val isPrnLog = log.scheduleId == null && med?.isPrn != false
                val effectiveMillis = if (log.scheduleId != null) log.scheduledFor else log.loggedAt
                val effectiveDate = Instant.ofEpochMilli(effectiveMillis).atZone(zoneId).toLocalDate()
                val loggedZdt = Instant.ofEpochMilli(log.loggedAt).atZone(zoneId)
                appendLine(
                    listOf(
                        effectiveDate.format(isoDateFormatter),
                        csvEscape(loggedZdt.format(isoTimestampFormatter)),
                        csvEscape(medName),
                        csvEscape(log.dosageSnapshot),
                        block,
                        log.status.name,
                        formatNum(log.quantityTaken),
                        isPrnLog.toString()
                    ).joinToString(",")
                )
            }
            appendLine()

            appendLine("HABIT_SUMMARY_CSV")
            appendLine("habit_name,completed,target,skipped,completion_pct,current_streak,hc_linked")
            for (habit in report.habitSummaries) {
                appendLine(
                    listOf(
                        csvEscape(habit.name),
                        habit.completedCount.toString(),
                        habit.targetCount.toString(),
                        habit.skippedCount.toString(),
                        habit.completionPercent.toString(),
                        habit.currentStreak.toString(),
                        habit.isHealthConnectLinked.toString()
                    ).joinToString(",")
                )
            }
            appendLine()

            appendLine("DAILY_HABIT_LOGS_CSV")
            appendLine("date,habit_name,completed,skipped,value,source")
            for (log in windowHabitLogs) {
                val habitName = habitById[log.habitId]?.name ?: "Habit#${log.habitId}"
                val dateStr = LocalDate.ofEpochDay(log.dateEpochDay).format(isoDateFormatter)
                appendLine(
                    listOf(
                        dateStr,
                        csvEscape(habitName),
                        log.completed.toString(),
                        log.skipped.toString(),
                        formatNum(log.value),
                        log.source.name
                    ).joinToString(",")
                )
            }

            if (glp1Shots.isNotEmpty() || glp1Vials.isNotEmpty()) {
                appendLine()
                appendGlp1Sections(
                    builder = this,
                    glp1Shots = glp1Shots,
                    glp1Vials = glp1Vials,
                    glp1Usages = glp1Usages,
                    weightPoints = weightPoints,
                    zoneId = zoneId,
                    targetIntervalDays = 7
                )
            }
        }.trimEnd()
    }

    fun formatGlp1GeminiPayload(
        activeCompound: Glp1Compound,
        targetIntervalDays: Int,
        glp1Shots: List<Glp1Shot>,
        glp1Vials: List<Glp1Vial>,
        glp1Usages: List<Glp1ShotVialUsage>,
        weightPoints: List<DailyWeightPoint> = emptyList(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): String {
        val sortedShots = glp1Shots.sortedBy { it.loggedAt }
        val earliest = sortedShots.firstOrNull()?.let {
            Instant.ofEpochMilli(it.loggedAt).atZone(zoneId).toLocalDate().format(isoDateFormatter)
        } ?: "N/A"
        val latest = sortedShots.lastOrNull()?.let {
            Instant.ofEpochMilli(it.loggedAt).atZone(zoneId).toLocalDate().format(isoDateFormatter)
        } ?: "N/A"

        return buildString {
            appendLine("Analyze my Regimen GLP-1 tracking history ($earliest to $latest, active compound: ${activeCompound.displayName}, target interval: ${targetIntervalDays}d).")
            appendLine("Identify dose titration efficiency (rate of weight change per dose if weight is present), dosing consistency, estimated active medication trough/peak stability, vial stockpile runway, and cost efficiency.")
            appendLine()
            appendGlp1Sections(
                builder = this,
                glp1Shots = sortedShots,
                glp1Vials = glp1Vials,
                glp1Usages = glp1Usages,
                weightPoints = weightPoints,
                zoneId = zoneId,
                targetIntervalDays = targetIntervalDays,
                activeCompound = activeCompound
            )
        }.trimEnd()
    }

    private fun appendGlp1Sections(
        builder: StringBuilder,
        glp1Shots: List<Glp1Shot>,
        glp1Vials: List<Glp1Vial>,
        glp1Usages: List<Glp1ShotVialUsage>,
        weightPoints: List<DailyWeightPoint>,
        zoneId: ZoneId,
        targetIntervalDays: Int,
        activeCompound: Glp1Compound? = null
    ) {
        val sortedShots = glp1Shots.sortedBy { it.loggedAt }
        val effectiveCompound = activeCompound ?: sortedShots.lastOrNull()?.compound ?: Glp1Compound.TIRZEPATIDE
        val currentDoseMg = sortedShots.lastOrNull { it.compound == effectiveCompound }?.doseMg
        val cycle = Glp1Pharmacokinetics.summarizeCurrentCycle(
            shots = sortedShots,
            compound = effectiveCompound,
            nowMillis = System.currentTimeMillis(),
            targetIntervalDays = targetIntervalDays
        )
        val stockpile = Glp1AnalyticsCalculator.calculateStockpileSummary(
            vials = glp1Vials,
            currentDoseMg = currentDoseMg,
            targetIntervalDays = targetIntervalDays
        )
        val phases = Glp1AnalyticsCalculator.calculateTitrationPhases(
            shots = sortedShots,
            weightPoints = weightPoints,
            zoneId = zoneId
        )
        val vialById = glp1Vials.associateBy { it.id }
        val usagesByShot = glp1Usages.groupBy { it.shotId }

        builder.appendLine(
            "GLP1_OVERVIEW: Compound=${effectiveCompound.displayName}, TotalShots=${sortedShots.size}, CurrentDoseMg=${currentDoseMg?.let { Glp1DosingCalculator.formatDoseMg(it) } ?: "N/A"}, EstLevelMg=${formatNum(cycle.currentLevelMg)}, ActiveStockpileMg=${formatNum(stockpile.activeRemainingMg)}, EstDosesRemaining=${stockpile.estimatedDosesRemaining?.let { formatNum(it) } ?: "N/A"}, AvgCostPerMg=${stockpile.overallCostPerMg?.let { String.format(Locale.US, "%.2f", it) } ?: "N/A"}, TotalSpent=${String.format(Locale.US, "%.2f", stockpile.totalSpentAllTime)}"
        )
        builder.appendLine()

        builder.appendLine("GLP1_TITRATION_CSV")
        builder.appendLine("compound,dose_mg,start_date,end_date,shots,duration_weeks,avg_interval_days,start_wt_lb,end_wt_lb,change_lb,avg_lb_per_week")
        for (phase in phases) {
            builder.appendLine(
                listOf(
                    csvEscape(phase.compound.displayName),
                    Glp1DosingCalculator.formatDoseMg(phase.doseMg),
                    phase.startDate.format(isoDateFormatter),
                    phase.endDate.format(isoDateFormatter),
                    phase.shotCount.toString(),
                    formatNum(phase.durationWeeks),
                    phase.avgIntervalDays?.let { formatNum(it) }.orEmpty(),
                    phase.startWeightLb?.let { formatNum(it) }.orEmpty(),
                    phase.endWeightLb?.let { formatNum(it) }.orEmpty(),
                    phase.weightChangeLb?.let { formatNum(it) }.orEmpty(),
                    phase.avgLbPerWeek?.let { String.format(Locale.US, "%.2f", it) }.orEmpty()
                ).joinToString(",")
            )
        }
        builder.appendLine()

        builder.appendLine("GLP1_VIALS_CSV")
        builder.appendLine("vial_number,compound,blend,conc_mg_per_ml,initial_mg,remaining_mg,overfill_mg,status,opened,bud,provider,pharmacy,cost")
        for (vial in glp1Vials) {
            builder.appendLine(
                listOf(
                    csvEscape(vial.vialNumber),
                    csvEscape(vial.compoundDisplayName),
                    csvEscape(vial.blend.orEmpty()),
                    vial.concentrationMgPerMl?.let { formatNum(it) }.orEmpty(),
                    formatNum(vial.initialMg),
                    formatNum(vial.remainingMg),
                    formatNum(vial.overfillDrawnMg),
                    vial.status.name,
                    vial.openedEpochDay?.let { LocalDate.ofEpochDay(it).format(isoDateFormatter) }.orEmpty(),
                    vial.budEpochDay?.let { LocalDate.ofEpochDay(it).format(isoDateFormatter) }.orEmpty(),
                    csvEscape(vial.provider.orEmpty()),
                    csvEscape(vial.pharmacy.orEmpty()),
                    vial.costAmount?.let { String.format(Locale.US, "%.2f", it) }.orEmpty()
                ).joinToString(",")
            )
        }
        builder.appendLine()

        builder.appendLine("GLP1_SHOTS_CSV")
        builder.appendLine("date,timestamp,compound,dose_mg,site,pain,vials,notes")
        for (shot in sortedShots) {
            val zdt = Instant.ofEpochMilli(shot.loggedAt).atZone(zoneId)
            val vialsLabel = usagesByShot[shot.id].orEmpty()
                .mapNotNull { vialById[it.vialId]?.vialNumber }
                .joinToString("; ")
            builder.appendLine(
                listOf(
                    zdt.toLocalDate().format(isoDateFormatter),
                    csvEscape(zdt.format(isoTimestampFormatter)),
                    csvEscape(shot.compoundDisplayName),
                    Glp1DosingCalculator.formatDoseMg(shot.doseMg),
                    csvEscape(shot.site?.csvLabel.orEmpty()),
                    csvEscape(shot.pain?.displayName.orEmpty()),
                    csvEscape(vialsLabel),
                    csvEscape(shot.notes.orEmpty())
                ).joinToString(",")
            )
        }
    }

    fun formatRawCsv(
        report: ComplianceReport,
        medications: List<Medication>,
        schedules: List<MedSchedule>,
        medLogs: List<MedLog>,
        habits: List<Habit>,
        habitLogs: List<HabitLog>,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): String {
        val medById = medications.associateBy { it.id }
        val scheduleById = schedules.associateBy { it.id }
        val habitById = habits.associateBy { it.id }

        data class RawCsvRow(
            val sortKey: Long,
            val line: String
        )

        val rows = mutableListOf<RawCsvRow>()

        for (log in medLogs) {
            val effectiveMillis = if (log.scheduleId != null) log.scheduledFor else log.loggedAt
            val loggedZdt = Instant.ofEpochMilli(log.loggedAt).atZone(zoneId)
            val date = Instant.ofEpochMilli(effectiveMillis).atZone(zoneId).toLocalDate()
            if (date.isBefore(report.startDate) || date.isAfter(report.endDate)) continue

            val med = medById[log.medId]
            val medName = med?.name ?: "Med#${log.medId}"
            val schedule = log.scheduleId?.let { scheduleById[it] }
            val block = when {
                log.scheduleId != null -> schedule?.timeBlock?.name ?: "SCHEDULED"
                med?.isPrn == false -> "OFF_SCHEDULE"
                else -> "PRN"
            }
            val source = when {
                log.scheduleId != null -> "SCHEDULED"
                med?.isPrn == false -> "OFF_SCHEDULE"
                else -> "PRN"
            }
            val line = listOf(
                "MEDICATION",
                date.format(isoDateFormatter),
                csvEscape(loggedZdt.format(isoTimestampFormatter)),
                csvEscape(medName),
                csvEscape(log.dosageSnapshot),
                block,
                log.status.name,
                formatNum(log.quantityTaken),
                source
            ).joinToString(",")
            rows.add(RawCsvRow(effectiveMillis, line))
        }

        for (log in habitLogs) {
            val date = LocalDate.ofEpochDay(log.dateEpochDay)
            if (date.isBefore(report.startDate) || date.isAfter(report.endDate)) continue

            val habit = habitById[log.habitId]
            val habitName = habit?.name ?: "Habit#${log.habitId}"
            val unit = habit?.unit.orEmpty()
            val updatedZdt = Instant.ofEpochMilli(log.updatedAt).atZone(zoneId)
            val status = when {
                log.completed -> "COMPLETED"
                log.skipped -> "SKIPPED"
                else -> "INCOMPLETE"
            }
            val line = listOf(
                "HABIT",
                date.format(isoDateFormatter),
                csvEscape(updatedZdt.format(isoTimestampFormatter)),
                csvEscape(habitName),
                csvEscape(unit),
                habit?.frequencyType?.name.orEmpty(),
                status,
                formatNum(log.value),
                log.source.name
            ).joinToString(",")
            rows.add(RawCsvRow(log.updatedAt, line))
        }

        return buildString {
            appendLine("record_type,date,timestamp,name,dosage_or_unit,block_or_frequency,status,quantity_or_value,source")
            for (row in rows.sortedBy { it.sortKey }) {
                appendLine(row.line)
            }
        }
    }

    private fun formatNum(value: Double): String {
        return if (abs(value - value.toLong()) < 0.001) {
            value.toLong().toString()
        } else {
            String.format(Locale.US, "%.1f", value)
        }
    }
}
