package com.regimen.app

import com.regimen.app.data.entity.Glp1Shot
import com.regimen.app.data.model.Glp1Compound
import com.regimen.app.data.model.InjectionSite
import com.regimen.app.domain.InjectionSiteAdvisor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class InjectionSiteAdvisorTest {

    private val ny = ZoneId.of("America/New_York")

    @Test
    fun rotatesThroughFourSiteLoopAndTracksDaysAgo() {
        val base = LocalDate.of(2026, 12, 1)
        val shots = listOf(
            Glp1Shot(1L, Glp1Compound.TIRZEPATIDE, null, 15.0, base.atTime(22, 0).atZone(ny).toInstant().toEpochMilli(), InjectionSite.ABDOMEN_LOWER_LEFT),
            Glp1Shot(2L, Glp1Compound.TIRZEPATIDE, null, 15.0, base.plusDays(7).atTime(22, 0).atZone(ny).toInstant().toEpochMilli(), InjectionSite.ABDOMEN_LOWER_RIGHT),
            Glp1Shot(3L, Glp1Compound.TIRZEPATIDE, null, 15.0, base.plusDays(14).atTime(22, 0).atZone(ny).toInstant().toEpochMilli(), InjectionSite.THIGH_LEFT),
            Glp1Shot(4L, Glp1Compound.TIRZEPATIDE, null, 15.0, base.plusDays(21).atTime(22, 0).atZone(ny).toInstant().toEpochMilli(), InjectionSite.THIGH_RIGHT)
        )
        val now = base.plusDays(28).atTime(10, 0).atZone(ny).toInstant().toEpochMilli()
        val rec = InjectionSiteAdvisor.recommendNextSite(
            shots = shots,
            rotationSites = InjectionSite.DEFAULT_ROTATION,
            nowMillis = now,
            zoneId = ny
        )
        assertEquals(InjectionSite.ABDOMEN_LOWER_LEFT, rec.suggestedSite)
        assertEquals(28, rec.lastUsedDaysAgo)
        assertEquals(7, rec.historyBySite[InjectionSite.THIGH_RIGHT]?.daysSinceUsed)
    }

    @Test
    fun picksFirstUnusedSiteWhenEmpty() {
        val rec = InjectionSiteAdvisor.recommendNextSite(
            shots = emptyList(),
            rotationSites = InjectionSite.DEFAULT_ROTATION,
            nowMillis = 1_798_000_000_000L,
            zoneId = ny
        )
        assertEquals(InjectionSite.THIGH_LEFT, rec.suggestedSite)
        assertNull(rec.lastUsedDaysAgo)
    }

    @Test
    fun fallsBackToLeastRecentlyUsedWhenLastShotOffCycle() {
        val base = LocalDate.of(2026, 12, 1)
        val shots = listOf(
            Glp1Shot(1L, Glp1Compound.TIRZEPATIDE, null, 15.0, base.atTime(20, 0).atZone(ny).toInstant().toEpochMilli(), InjectionSite.ARM_LEFT)
        )
        val rec = InjectionSiteAdvisor.recommendNextSite(
            shots = shots,
            rotationSites = InjectionSite.DEFAULT_ROTATION,
            nowMillis = base.plusDays(7).atTime(20, 0).atZone(ny).toInstant().toEpochMilli(),
            zoneId = ny
        )
        assertEquals(InjectionSite.THIGH_LEFT, rec.suggestedSite)
    }
}
