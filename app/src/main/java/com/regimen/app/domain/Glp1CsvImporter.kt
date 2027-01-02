package com.regimen.app.domain

import com.regimen.app.data.entity.Glp1Shot
import com.regimen.app.data.entity.Glp1Vial
import com.regimen.app.data.model.Glp1Compound
import com.regimen.app.data.model.Glp1SupplyType
import com.regimen.app.data.model.Glp1VialStatus
import com.regimen.app.data.model.InjectionPain
import com.regimen.app.data.model.InjectionSite
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

data class ParsedGlp1VialRow(
    val vialNumber: String,
    val supplyType: Glp1SupplyType,
    val compound: Glp1Compound,
    val customCompoundName: String?,
    val blend: String?,
    val concentrationMgPerMl: Double?,
    val initialMg: Double,
    val remainingMg: Double,
    val status: Glp1VialStatus,
    val receivedEpochDay: Long?,
    val openedEpochDay: Long?,
    val budEpochDay: Long?,
    val provider: String?,
    val pharmacy: String?,
    val lotNumber: String?,
    val costAmount: Double?,
    val costCurrency: String,
    val notes: String?
)

data class ParsedGlp1ShotRow(
    val compound: Glp1Compound,
    val customCompoundName: String?,
    val doseMg: Double,
    val loggedAt: Long,
    val site: InjectionSite?,
    val pain: InjectionPain?,
    val notes: String?,
    val vialNumbers: List<String>
)

data class Glp1CsvParseResult(
    val zoneId: ZoneId,
    val vials: List<ParsedGlp1VialRow>,
    val shots: List<ParsedGlp1ShotRow>,
    val warnings: List<String>
)

data class Glp1CsvImportPreview(
    val zoneId: ZoneId,
    val newVials: List<ParsedGlp1VialRow>,
    val skippedDuplicateVialCount: Int,
    val newShots: List<ParsedGlp1ShotRow>,
    val skippedDuplicateShotCount: Int,
    val earliestShotDate: LocalDate?,
    val latestShotDate: LocalDate?,
    val compoundCounts: Map<Glp1Compound, Int>,
    val warnings: List<String>
) {
    val hasChanges: Boolean get() = newVials.isNotEmpty() || newShots.isNotEmpty()
}

object Glp1CsvImporter {

    private val TIME_FORMATTERS = listOf(
        DateTimeFormatter.ofPattern("h:mm a", Locale.US),
        DateTimeFormatter.ofPattern("hh:mm a", Locale.US),
        DateTimeFormatter.ofPattern("H:mm", Locale.US),
        DateTimeFormatter.ofPattern("HH:mm", Locale.US)
    )
    private val MEDICATION_REGEX = Regex("""^\s*([A-Za-z][A-Za-z0-9\s\-/]*?)\s+([0-9]+(?:\.[0-9]+)?)\s*(?:mg)?\s*$""", RegexOption.IGNORE_CASE)
    private val NUMBER_REGEX = Regex("""-?[0-9]+(?:\.[0-9]+)?""")
    private val COST_REGEX = Regex("""^\s*([A-Z]{3})?\s*\$?\s*([0-9]+(?:,[0-9]{3})*(?:\.[0-9]+)?)\s*$""", RegexOption.IGNORE_CASE)
    private val ZONE_PAREN_REGEX = Regex("""\(([^)]+)\)""")
    private const val SHOT_DEDUP_WINDOW_MILLIS = 120_000L

    fun parseCsv(
        csvContent: String,
        fallbackZoneId: ZoneId = ZoneId.systemDefault()
    ): Glp1CsvParseResult {
        val cleaned = csvContent.removePrefix("\uFEFF")
        val rows = parseRfc4180Rows(cleaned)
        if (rows.isEmpty()) {
            return Glp1CsvParseResult(fallbackZoneId, emptyList(), emptyList(), listOf("CSV file is empty."))
        }

        val header = rows.first().map { it.trim() }
        val zoneId = resolveHeaderZone(header, fallbackZoneId)

        fun indexOfHeader(vararg candidates: String): Int {
            for (candidate in candidates) {
                val idx = header.indexOfFirst { it.equals(candidate, ignoreCase = true) }
                if (idx >= 0) return idx
            }
            return -1
        }

        val colDate = indexOfHeader("Date")
        val colTime = header.indexOfFirst { it.equals("Time", ignoreCase = true) || it.startsWith("Time (", ignoreCase = true) }
        val colMed = indexOfHeader("Medication")
        val colSite = indexOfHeader("Site")
        val colPain = indexOfHeader("Pain")
        val colShotNotes = indexOfHeader("Shot notes")
        val colVialNumber = indexOfHeader("Pen or vial number", "Vial number", "Vial")
        val colType = indexOfHeader("Type", "Supply type")
        val colSupplyMed = indexOfHeader("Supply medication")
        val colBlend = indexOfHeader("Blend")
        val colStrength = indexOfHeader("Strength / Concentration", "Concentration")
        val colInitial = indexOfHeader("Initial (mg)", "Initial mg")
        val colRemaining = indexOfHeader("Remaining (mg)", "Remaining mg")
        val colStatus = indexOfHeader("Status")
        val colReceived = indexOfHeader("Received", "Received date")
        val colOpened = indexOfHeader("Opened", "Opened date")
        val colBud = indexOfHeader("BUD / expiry", "BUD", "Expiry")
        val colProvider = indexOfHeader("Provider")
        val colPharmacy = indexOfHeader("Pharmacy")
        val colLot = indexOfHeader("Lot number", "Lot")
        val colCost = indexOfHeader("Cost")
        val colSupplyNotes = indexOfHeader("Supply notes")

        if (colDate < 0) {
            return Glp1CsvParseResult(
                zoneId = zoneId,
                vials = emptyList(),
                shots = emptyList(),
                warnings = listOf("Missing required 'Date' column in CSV header.")
            )
        }

        val vials = mutableListOf<ParsedGlp1VialRow>()
        val shots = mutableListOf<ParsedGlp1ShotRow>()
        val warnings = mutableListOf<String>()

        for (rowIndex in 1 until rows.size) {
            val row = rows[rowIndex]
            if (row.all { it.isBlank() }) continue

            fun cell(idx: Int): String = if (idx in row.indices) row[idx].trim() else ""

            val dateStr = cell(colDate)
            val parsedDate = parseLocalDate(dateStr)

            val supplyMedRaw = cell(colSupplyMed)
            val initialRaw = cell(colInitial)
            val statusRaw = cell(colStatus)
            val isSupplyRow = supplyMedRaw.isNotEmpty() || initialRaw.isNotEmpty() || statusRaw.isNotEmpty()

            if (isSupplyRow) {
                val vialNum = cell(colVialNumber).ifEmpty { "#${vials.size + 1}" }
                val compound = Glp1Compound.fromRaw(supplyMedRaw)
                val customName = if (compound == Glp1Compound.OTHER && supplyMedRaw.isNotEmpty()) supplyMedRaw else null
                val initialMg = parseFirstNumber(initialRaw) ?: 0.0
                val remainingMg = parseFirstNumber(cell(colRemaining)) ?: initialMg
                val (costAmount, costCurrency) = parseCost(cell(colCost))
                vials.add(
                    ParsedGlp1VialRow(
                        vialNumber = vialNum,
                        supplyType = Glp1SupplyType.fromRaw(cell(colType)),
                        compound = compound,
                        customCompoundName = customName,
                        blend = cell(colBlend).ifEmpty { null },
                        concentrationMgPerMl = parseFirstNumber(cell(colStrength)),
                        initialMg = initialMg,
                        remainingMg = remainingMg,
                        status = Glp1VialStatus.fromRaw(statusRaw),
                        receivedEpochDay = parseLocalDate(cell(colReceived))?.toEpochDay() ?: parsedDate?.toEpochDay(),
                        openedEpochDay = parseLocalDate(cell(colOpened))?.toEpochDay(),
                        budEpochDay = parseLocalDate(cell(colBud))?.toEpochDay(),
                        provider = cell(colProvider).ifEmpty { null },
                        pharmacy = cell(colPharmacy).ifEmpty { null },
                        lotNumber = cell(colLot).ifEmpty { null },
                        costAmount = costAmount,
                        costCurrency = costCurrency,
                        notes = cell(colSupplyNotes).ifEmpty { null }
                    )
                )
            }

            // Explicitly ignore Weight (lb) and daily check-in/side-effect columns.
            val medRaw = cell(colMed)
            if (medRaw.isNotEmpty()) {
                if (parsedDate == null) {
                    warnings.add("Row ${rowIndex + 1}: Skipped shot '$medRaw' because date '$dateStr' could not be parsed.")
                    continue
                }
                val parsedMed = parseMedicationAndDose(medRaw)
                if (parsedMed == null) {
                    warnings.add("Row ${rowIndex + 1}: Could not parse dose from '$medRaw'.")
                    continue
                }
                val (compound, customName, doseMg) = parsedMed
                val time = parseLocalTime(cell(colTime)) ?: LocalTime.NOON
                val loggedAt = parsedDate.atTime(time).atZone(zoneId).toInstant().toEpochMilli()
                val vialTokens = cell(colVialNumber)
                    .split(',')
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }

                shots.add(
                    ParsedGlp1ShotRow(
                        compound = compound,
                        customCompoundName = customName,
                        doseMg = doseMg,
                        loggedAt = loggedAt,
                        site = InjectionSite.fromRaw(cell(colSite)),
                        pain = InjectionPain.fromRaw(cell(colPain)),
                        notes = cell(colShotNotes).ifEmpty { null },
                        vialNumbers = vialTokens
                    )
                )
            }
        }

        return Glp1CsvParseResult(
            zoneId = zoneId,
            vials = vials,
            shots = shots,
            warnings = warnings
        )
    }

    fun buildImportPreview(
        parsed: Glp1CsvParseResult,
        existingVials: List<Glp1Vial>,
        existingShots: List<Glp1Shot>
    ): Glp1CsvImportPreview {
        val existingVialKeys = existingVials.mapTo(HashSet()) { vialKey(it.vialNumber, it.lotNumber, it.receivedEpochDay) }
        val newVials = mutableListOf<ParsedGlp1VialRow>()
        var duplicateVials = 0
        val seenImportVialKeys = HashSet<Triple<String, String?, Long?>>()
        for (vial in parsed.vials) {
            val key = vialKey(vial.vialNumber, vial.lotNumber, vial.receivedEpochDay)
            if (key in existingVialKeys || !seenImportVialKeys.add(key)) {
                duplicateVials++
            } else {
                newVials.add(vial)
            }
        }

        val newShots = mutableListOf<ParsedGlp1ShotRow>()
        var duplicateShots = 0
        for (shot in parsed.shots) {
            val matchesExisting = existingShots.any { existing ->
                existing.compound == shot.compound &&
                    abs(existing.doseMg - shot.doseMg) < 0.01 &&
                    abs(existing.loggedAt - shot.loggedAt) <= SHOT_DEDUP_WINDOW_MILLIS
            }
            val matchesEarlierInBatch = newShots.any { seen ->
                seen.compound == shot.compound &&
                    abs(seen.doseMg - shot.doseMg) < 0.01 &&
                    abs(seen.loggedAt - shot.loggedAt) <= SHOT_DEDUP_WINDOW_MILLIS
            }
            if (matchesExisting || matchesEarlierInBatch) {
                duplicateShots++
            } else {
                newShots.add(shot)
            }
        }

        val dates = newShots.map {
            java.time.Instant.ofEpochMilli(it.loggedAt).atZone(parsed.zoneId).toLocalDate()
        }
        val compoundCounts = newShots.groupingBy { it.compound }.eachCount()

        return Glp1CsvImportPreview(
            zoneId = parsed.zoneId,
            newVials = newVials,
            skippedDuplicateVialCount = duplicateVials,
            newShots = newShots,
            skippedDuplicateShotCount = duplicateShots,
            earliestShotDate = dates.minOrNull(),
            latestShotDate = dates.maxOrNull(),
            compoundCounts = compoundCounts,
            warnings = parsed.warnings
        )
    }

    private fun vialKey(
        vialNumber: String,
        lotNumber: String?,
        receivedEpochDay: Long?
    ): Triple<String, String?, Long?> = Triple(
        vialNumber.trim().lowercase(),
        lotNumber?.trim()?.lowercase()?.takeIf { it.isNotEmpty() },
        receivedEpochDay
    )

    private fun resolveHeaderZone(header: List<String>, fallback: ZoneId): ZoneId {
        val timeHeader = header.firstOrNull { it.startsWith("Time (", ignoreCase = true) } ?: return fallback
        val zoneToken = ZONE_PAREN_REGEX.find(timeHeader)?.groupValues?.getOrNull(1)?.trim() ?: return fallback
        return runCatching { ZoneId.of(zoneToken) }.getOrDefault(fallback)
    }

    private fun parseLocalDate(raw: String): LocalDate? {
        if (raw.isBlank()) return null
        return runCatching { LocalDate.parse(raw.trim(), DateTimeFormatter.ISO_LOCAL_DATE) }.getOrNull()
    }

    private fun parseLocalTime(raw: String): LocalTime? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        for (formatter in TIME_FORMATTERS) {
            val parsed = runCatching { LocalTime.parse(trimmed, formatter) }.getOrNull()
            if (parsed != null) return parsed
        }
        return null
    }

    private fun parseFirstNumber(raw: String): Double? {
        if (raw.isBlank()) return null
        return NUMBER_REGEX.find(raw.replace(",", ""))?.value?.toDoubleOrNull()
    }

    private fun parseCost(raw: String): Pair<Double?, String> {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null to "USD"
        val match = COST_REGEX.matchEntire(trimmed)
        if (match != null) {
            val currency = match.groupValues[1].trim().uppercase().ifEmpty { "USD" }
            val amount = match.groupValues[2].replace(",", "").toDoubleOrNull()
            return amount to currency
        }
        return parseFirstNumber(trimmed) to "USD"
    }

    private fun parseMedicationAndDose(raw: String): Triple<Glp1Compound, String?, Double>? {
        val match = MEDICATION_REGEX.matchEntire(raw.trim()) ?: return null
        val namePart = match.groupValues[1].trim()
        val dose = match.groupValues[2].toDoubleOrNull() ?: return null
        if (dose <= 0.0) return null
        val compound = Glp1Compound.fromRaw(namePart)
        val customName = if (compound == Glp1Compound.OTHER) namePart else null
        return Triple(compound, customName, dose)
    }

    /** RFC-4180 compliant parser handling quoted commas, escaped quotes, CRLF/LF, and multiline quoted fields. */
    internal fun parseRfc4180Rows(input: String): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        var currentRow = mutableListOf<String>()
        val field = StringBuilder()
        var inQuotes = false
        var i = 0
        val len = input.length

        while (i < len) {
            val ch = input[i]
            if (inQuotes) {
                if (ch == '"') {
                    if (i + 1 < len && input[i + 1] == '"') {
                        field.append('"')
                        i += 2
                        continue
                    } else {
                        inQuotes = false
                    }
                } else {
                    field.append(ch)
                }
            } else {
                when (ch) {
                    '"' -> inQuotes = true
                    ',' -> {
                        currentRow.add(field.toString())
                        field.setLength(0)
                    }
                    '\r' -> {
                        currentRow.add(field.toString())
                        field.setLength(0)
                        rows.add(currentRow)
                        currentRow = mutableListOf()
                        if (i + 1 < len && input[i + 1] == '\n') {
                            i++
                        }
                    }
                    '\n' -> {
                        currentRow.add(field.toString())
                        field.setLength(0)
                        rows.add(currentRow)
                        currentRow = mutableListOf()
                    }
                    else -> field.append(ch)
                }
            }
            i++
        }

        if (field.isNotEmpty() || currentRow.isNotEmpty()) {
            currentRow.add(field.toString())
            rows.add(currentRow)
        }
        return rows
    }
}
