package com.regimen.app.domain

import com.regimen.app.data.entity.Glp1Shot
import com.regimen.app.data.model.InjectionSite
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

data class SiteHistoryEntry(
    val site: InjectionSite,
    val lastUsedMillis: Long?,
    val daysSinceUsed: Int?
)

data class SiteRecommendation(
    val suggestedSite: InjectionSite,
    val lastUsedDaysAgo: Int?,
    val historyBySite: Map<InjectionSite, SiteHistoryEntry>
)

object InjectionSiteAdvisor {

    fun recommendNextSite(
        shots: List<Glp1Shot>,
        rotationSites: List<InjectionSite> = InjectionSite.DEFAULT_ROTATION,
        nowMillis: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): SiteRecommendation {
        val cycle = rotationSites.distinct().ifEmpty { InjectionSite.DEFAULT_ROTATION }
        val today = Instant.ofEpochMilli(nowMillis).atZone(zoneId).toLocalDate()

        val lastUsedBySite = mutableMapOf<InjectionSite, Long>()
        var latestShotWithSite: Glp1Shot? = null
        for (shot in shots.sortedBy { it.loggedAt }) {
            val site = shot.site ?: continue
            lastUsedBySite[site] = shot.loggedAt
            latestShotWithSite = shot
        }

        val history = InjectionSite.entries.associateWith { site ->
            val lastMillis = lastUsedBySite[site]
            val daysAgo = lastMillis?.let { millis ->
                val date = Instant.ofEpochMilli(millis).atZone(zoneId).toLocalDate()
                ChronoUnit.DAYS.between(date, today).toInt().coerceAtLeast(0)
            }
            SiteHistoryEntry(
                site = site,
                lastUsedMillis = lastMillis,
                daysSinceUsed = daysAgo
            )
        }

        val suggested = when {
            latestShotWithSite?.site != null && latestShotWithSite.site in cycle -> {
                val idx = cycle.indexOf(latestShotWithSite.site)
                cycle[(idx + 1) % cycle.size]
            }
            else -> {
                // Pick the never-used site first (in cycle order), otherwise least-recently-used.
                cycle.firstOrNull { lastUsedBySite[it] == null }
                    ?: cycle.minBy { lastUsedBySite[it] ?: Long.MIN_VALUE }
            }
        }

        return SiteRecommendation(
            suggestedSite = suggested,
            lastUsedDaysAgo = history[suggested]?.daysSinceUsed,
            historyBySite = history
        )
    }
}
