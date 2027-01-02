package com.regimen.app

import com.regimen.app.data.model.Glp1Compound
import com.regimen.app.data.model.Glp1VialStatus
import com.regimen.app.data.model.InjectionPain
import com.regimen.app.data.model.InjectionSite
import com.regimen.app.domain.Glp1CsvImporter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class Glp1CsvImporterTest {

    private val sampleCsv = "\uFEFF" + """
        Date,Time (America/New_York),Medication,Site,Pain,Shot notes,Weight (lb),Mood,Energy,Hunger,Food noise,Cravings,Feelings,Sleep quality,Sleep duration,Stool,Stool effort,Notes,Side effects,Belching,Constipation,Dehydration,Fatigue,Headache / migraine,Nausea,Pen or vial number,Type,Supply medication,Blend,Strength / Concentration,Initial (mg),Remaining (mg),Status,Received,Opened,BUD / expiry,Provider,Pharmacy,Lot number,Cost,Supply notes
        2024-09-09,,,,,,230.8,,,,,,,,,,,,,,,,,,,,,,,,,,,,,,,,,,
        2024-09-10,11:00 PM,Semaglutide 0.25 mg,,,,230.8,,,,,,,,,,,,,,,,,,,,,,,,,,,,,,,,,,
        2026-07-08,,,,,,,,,,,,,,,,,,,,,,,,,#9,Vial,Tirzepatide,Tirzepatide and Vitamin B6,17 mg/mL,68,11.9,Open,2026-07-08,2026-12-06,2026-10-04,"Pomegranate ",BPI Labs,I860I001A1,USD 114.75,Red cap
        2026-07-08,,,,,,,,,,,,,,,,,,,,,,,,,#11,Vial,Tirzepatide,Tirzepatide and Vitamin B6,17 mg/mL,68,68,Sealed,2026-07-08,,2026-10-04,"Pomegranate ",BPI Labs,I860I001A1,USD 114.75,Red cap
        2026-12-06,6:45 PM,Tirzepatide 15 mg,Abdomen: Lower Left,Mild,"Note, with comma",225.5,,,,,,,,,,,,,,,,,,,"#7, #9",,,,,,,,,,,,,,,
        2026-12-29,5:15 PM,Tirzepatide 15 mg,Thigh: Right,No pain,,229.6,,,,,,,,,,,,,,,,,,,#9,,,,,,,,,,,,,,,
    """.trimIndent().replace("\n", "\r\n")

    @Test
    fun parsesBomQuotedMultiVialsTimezoneAndSkipsWeightOnlyRows() {
        val parsed = Glp1CsvImporter.parseCsv(sampleCsv)
        assertEquals(ZoneId.of("America/New_York"), parsed.zoneId)
        assertTrue("Expected no warnings, got ${parsed.warnings}", parsed.warnings.isEmpty())

        assertEquals(2, parsed.vials.size)
        val vial9 = parsed.vials.first()
        assertEquals("#9", vial9.vialNumber)
        assertEquals(Glp1Compound.TIRZEPATIDE, vial9.compound)
        assertEquals("Tirzepatide and Vitamin B6", vial9.blend)
        assertEquals(17.0, vial9.concentrationMgPerMl!!, 0.01)
        assertEquals(68.0, vial9.initialMg, 0.01)
        assertEquals(11.9, vial9.remainingMg, 0.01)
        assertEquals(Glp1VialStatus.OPEN, vial9.status)
        assertEquals("Pomegranate", vial9.provider)
        assertEquals("BPI Labs", vial9.pharmacy)
        assertEquals(114.75, vial9.costAmount!!, 0.01)
        assertEquals("USD", vial9.costCurrency)
        assertEquals("Red cap", vial9.notes)

        assertEquals(3, parsed.shots.size)
        assertEquals(Glp1Compound.SEMAGLUTIDE, parsed.shots[0].compound)
        assertEquals(0.25, parsed.shots[0].doseMg, 0.01)

        val splitShot = parsed.shots[1]
        assertEquals(Glp1Compound.TIRZEPATIDE, splitShot.compound)
        assertEquals(15.0, splitShot.doseMg, 0.01)
        assertEquals(InjectionSite.ABDOMEN_LOWER_LEFT, splitShot.site)
        assertEquals(InjectionPain.MILD, splitShot.pain)
        assertEquals("Note, with comma", splitShot.notes)
        assertEquals(listOf("#7", "#9"), splitShot.vialNumbers)
        val splitZdt = Instant.ofEpochMilli(splitShot.loggedAt).atZone(parsed.zoneId)
        assertEquals(LocalDate.of(2026, 12, 6), splitZdt.toLocalDate())
        assertEquals(18, splitZdt.hour)
        assertEquals(45, splitZdt.minute)
    }

    @Test
    fun dedupPreviewIsIdempotentOnReimport() {
        val parsed = Glp1CsvImporter.parseCsv(sampleCsv)
        val existingVials = parsed.vials.mapIndexed { idx, v ->
            com.regimen.app.data.entity.Glp1Vial(
                id = idx + 1L,
                vialNumber = v.vialNumber,
                compound = v.compound,
                initialMg = v.initialMg,
                remainingMg = v.remainingMg,
                status = v.status,
                receivedEpochDay = v.receivedEpochDay,
                lotNumber = v.lotNumber
            )
        }
        val existingShots = parsed.shots.mapIndexed { idx, s ->
            com.regimen.app.data.entity.Glp1Shot(
                id = idx + 1L,
                compound = s.compound,
                doseMg = s.doseMg,
                loggedAt = s.loggedAt
            )
        }
        val preview = Glp1CsvImporter.buildImportPreview(parsed, existingVials, existingShots)
        assertEquals(0, preview.newVials.size)
        assertEquals(2, preview.skippedDuplicateVialCount)
        assertEquals(0, preview.newShots.size)
        assertEquals(3, preview.skippedDuplicateShotCount)
        assertTrue(!preview.hasChanges)
    }
}
