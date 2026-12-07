package com.ovigest.feature.reproduction

import com.ovigest.core.domain.model.HeatObservation
import com.ovigest.core.domain.model.Mating
import com.ovigest.core.domain.model.MatingCampaign
import com.ovigest.core.domain.model.MatingMethod
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

/** LOT R2 — périodes, filtres combinables, chevauchement de campagne, supprimés exclus. */
class ReproductionFiltersTest {
    private val e = Instant.EPOCH
    private val today = LocalDate.of(2026, 11, 30)

    private fun mating(
        id: String,
        ewe: String = "e1",
        ram: String? = "r1",
        campaign: String? = null,
        date: LocalDate = today,
        deleted: Boolean = false,
    ) = Mating(id, campaign, ewe, ram, MatingMethod.CONTROLLED, date, null, null, e, e, if (deleted) e else null)

    private fun heat(id: String, ewe: String = "e1", date: LocalDate = today, deleted: Boolean = false) =
        HeatObservation(id, ewe, date, null, e, e, if (deleted) e else null)

    private fun campaign(
        id: String,
        start: LocalDate = today.minusDays(10),
        end: LocalDate? = null,
        deleted: Boolean = false,
    ) = MatingCampaign(id, id, start, end, MatingMethod.FREE, null, null, e, e, if (deleted) e else null)

    // ---- Périodes ----
    @Test fun range_allIsNull_othersInclusive() {
        assertNull(ReproductionFilters.range(ReproductionPeriod.ALL, today))
        assertEquals(today.withDayOfMonth(1), ReproductionFilters.range(ReproductionPeriod.MONTH, today)?.from)
        assertEquals(today.minusDays(29), ReproductionFilters.range(ReproductionPeriod.DAYS30, today)?.from)
        assertEquals(today.withDayOfYear(1), ReproductionFilters.range(ReproductionPeriod.YEAR, today)?.from)
        assertEquals(today, ReproductionFilters.range(ReproductionPeriod.MONTH, today)?.to)
    }

    // ---- Saillies ----
    @Test fun matings_defaultKeepsAll_sortedDesc_deletedExcluded() {
        val list = listOf(
            mating("old", date = today.minusDays(400)),
            mating("recent"),
            mating("del", deleted = true),
        )
        val result = ReproductionFilters.matings(list, ReproductionFilter(), today)
        assertEquals(listOf("recent", "old"), result.map { it.id })
    }

    @Test fun matings_periodMonth() {
        val list = listOf(
            mating("in", date = today.withDayOfMonth(1)),
            mating("out", date = today.minusDays(60)),
        )
        assertEquals(
            listOf("in"),
            ReproductionFilters.matings(list, ReproductionFilter(period = ReproductionPeriod.MONTH), today).map { it.id },
        )
    }

    @Test fun matings_eweRamAndCampaignFilters() {
        val list = listOf(
            mating("a", ewe = "e1", ram = "r1", campaign = "c1"),
            mating("b", ewe = "e2", ram = "r1", campaign = "c1"),
            mating("c", ewe = "e1", ram = "r2", campaign = "c2"),
            mating("d", ewe = "e1", ram = null),
        )
        assertEquals(listOf("a", "c", "d"), ReproductionFilters.matings(list, ReproductionFilter(eweId = "e1"), today).map { it.id })
        assertEquals(listOf("a", "b"), ReproductionFilters.matings(list, ReproductionFilter(ramId = "r1"), today).map { it.id })
        assertEquals(listOf("c"), ReproductionFilters.matings(list, ReproductionFilter(campaignId = "c2"), today).map { it.id })
        assertEquals(
            listOf("a"),
            ReproductionFilters.matings(list, ReproductionFilter(eweId = "e1", ramId = "r1", campaignId = "c1"), today).map { it.id },
        )
    }

    // ---- Chaleurs ----
    @Test fun heats_eweAndPeriod_ramFilterHasNoEffect() {
        val list = listOf(
            heat("h1"),
            heat("h2", ewe = "e2"),
            heat("h3", date = today.minusDays(90)),
            heat("h4", deleted = true),
        )
        assertEquals(listOf("h1", "h3"), ReproductionFilters.heats(list, ReproductionFilter(), today).map { it.id })
        assertEquals(listOf("h1"), ReproductionFilters.heats(list, ReproductionFilter(eweId = "e1", period = ReproductionPeriod.MONTH), today).map { it.id })
        // Un filtre bélier ne restreint pas une observation de chaleurs.
        assertEquals(listOf("h1", "h3"), ReproductionFilters.heats(list, ReproductionFilter(ramId = "r9"), today).map { it.id })
    }

    // ---- Campagnes ----
    @Test fun campaigns_overlapOpenCampaignAndIdFilter() {
        val list = listOf(
            campaign("running", start = today.minusDays(120), end = null),
            campaign("closed", start = today.minusDays(20), end = today.minusDays(5)),
            campaign("old", start = today.minusDays(400), end = today.minusDays(300)),
            campaign("future", start = today.plusDays(30), end = today.plusDays(60)),
            campaign("del", deleted = true),
        )
        val month = ReproductionFilters.campaigns(list, ReproductionFilter(period = ReproductionPeriod.MONTH), today)
        assertEquals(listOf("closed", "running"), month.map { it.id })
        assertEquals(listOf("closed"), ReproductionFilters.campaigns(list, ReproductionFilter(campaignId = "closed"), today).map { it.id })
        assertEquals(4, ReproductionFilters.campaigns(list, ReproductionFilter(), today).size)
    }

    @Test fun campaigns_allPeriod_keepsEverythingActive() {
        val list = listOf(campaign("a"), campaign("b", start = today.minusDays(900), end = today.minusDays(800)))
        assertEquals(listOf("a", "b"), ReproductionFilters.campaigns(list, ReproductionFilter(), today).map { it.id })
    }

    // ---- État du filtre ----
    @Test fun filter_isActive() {
        assertFalse(ReproductionFilter().isActive)
        assertTrue(ReproductionFilter(period = ReproductionPeriod.YEAR).isActive)
        assertTrue(ReproductionFilter(eweId = "e1").isActive)
        assertTrue(ReproductionFilter(ramId = "r1").isActive)
        assertTrue(ReproductionFilter(campaignId = "c1").isActive)
    }
}