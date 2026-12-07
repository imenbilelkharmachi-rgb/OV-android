package com.ovigest.feature.reproduction

import com.ovigest.core.domain.model.HeatObservation
import com.ovigest.core.domain.model.Mating
import com.ovigest.core.domain.model.MatingMethod
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

/** LOT R3 — périmètre de suivi borné, agenda unifié, conversions UI. */
class ReproductionOverviewTest {
    private val e = Instant.EPOCH
    private val today = LocalDate.of(2026, 11, 30)

    private fun mating(
        id: String, ewe: String, date: LocalDate,
        ram: String? = "r1", campaign: String? = null, deleted: Boolean = false,
    ) = Mating(id, campaign, ewe, ram, MatingMethod.CONTROLLED, date, null, null, e, e, if (deleted) e else null)

    private fun heat(id: String, ewe: String, date: LocalDate, deleted: Boolean = false) =
        HeatObservation(id, ewe, date, null, e, e, if (deleted) e else null)

    // ---- Périmètre ----
    @Test fun tracked_orderedByActivity_andCapped_coverageHonest() {
        val matings = listOf(
            mating("m1", "old", today.minusDays(200)),
            mating("m2", "recent", today.minusDays(2)),
            mating("m3", "mid", today.minusDays(30)),
        )
        val all = ReproductionOverview.trackedEwes(matings, emptyList(), ReproductionFilter(), today)
        assertEquals(listOf("recent", "mid", "old"), all.ids)
        assertEquals(3, all.eligible)
        assertFalse(all.isPartial)
        val capped = ReproductionOverview.trackedEwes(matings, emptyList(), ReproductionFilter(), today, limit = 2)
        assertEquals(listOf("recent", "mid"), capped.ids)
        assertEquals(3, capped.eligible)
        assertTrue(capped.isPartial)
    }

    @Test fun tracked_windowDeletedAndFilters() {
        val matings = listOf(
            mating("in", "e1", today.minusDays(10), ram = "r1", campaign = "c1"),
            mating("ancient", "e2", today.minusDays(600)),
            mating("del", "e3", today.minusDays(5), deleted = true),
            mating("otherRam", "e4", today.minusDays(5), ram = "r2"),
        )
        assertEquals(listOf("e1"), ReproductionOverview.trackedEwes(matings, emptyList(), ReproductionFilter(), today).ids)
        assertEquals(
            listOf("e1"),
            ReproductionOverview.trackedEwes(matings, emptyList(), ReproductionFilter(ramId = "r1"), today).ids,
        )
        assertEquals(
            listOf("e1"),
            ReproductionOverview.trackedEwes(matings, emptyList(), ReproductionFilter(campaignId = "c1"), today).ids,
        )
    }

    @Test fun tracked_heatsIncluded_unlessRamOrCampaignFilter() {
        val heats = listOf(heat("h", "e9", today.minusDays(1)))
        assertEquals(listOf("e9"), ReproductionOverview.trackedEwes(emptyList(), heats, ReproductionFilter(), today).ids)
        assertTrue(ReproductionOverview.trackedEwes(emptyList(), heats, ReproductionFilter(ramId = "r1"), today).ids.isEmpty())
    }

    @Test fun tracked_latestActivityWins_acrossMatingsAndHeats() {
        val scope = ReproductionOverview.trackedEwes(
            listOf(mating("m", "e1", today.minusDays(40))),
            listOf(heat("h", "e1", today.minusDays(1)), heat("h2", "e2", today.minusDays(10))),
            ReproductionFilter(), today,
        )
        assertEquals(listOf("e1", "e2"), scope.ids)
        assertEquals(2, scope.eligible)
    }

    // ---- Agenda ----
    private fun forecast(ewe: String, date: LocalDate, confirmed: Boolean) =
        ReproductionAnalytics.KindlingForecast(
            ewe, date,
            if (confirmed) ReproductionAnalytics.ForecastSource.PREGNANCY_CHECK else ReproductionAnalytics.ForecastSource.MATING,
            null, null, confirmed,
        )

    private fun status(ewe: String, phase: EwePhaseUi, due: LocalDate? = null) =
        EweStatusUi(ewe, phase, null, null, due, null, false, null)

    private fun insight(ewe: String, next: LocalDate) =
        HeatInsightUi(ewe, next.minusDays(17), next, 0, false)

    @Test fun agenda_unionSortedAndHorizonBounded() {
        val agenda = ReproductionOverview.agenda(
            today = today,
            forecasts = listOf(forecast("e1", today.plusDays(10), true), forecast("e2", today.plusDays(90), false)),
            heats = listOf(insight("e3", today.plusDays(3))),
            statuses = listOf(
                status("e4", EwePhaseUi.CHECK_OVERDUE, today.minusDays(2)),
                status("e3", EwePhaseUi.OPEN),
            ),
        )
        assertEquals(listOf("e4", "e3", "e1"), agenda.map { it.eweId })
        assertEquals(ReproAgendaKind.PREGNANCY_CHECK, agenda.first().kind)
        assertTrue(agenda.first().date.isBefore(today))
        assertTrue(agenda.none { it.eweId == "e2" })
    }

    @Test fun agenda_heatOnlyForOpenOrReturnSuspected() {
        val heats = listOf(insight("preg", today.plusDays(2)), insight("ret", today.plusDays(2)))
        val agenda = ReproductionOverview.agenda(
            today, emptyList(), heats,
            listOf(status("preg", EwePhaseUi.PREGNANT), status("ret", EwePhaseUi.RETURN_SUSPECTED)),
        )
        assertEquals(listOf("ret"), agenda.map { it.eweId })
        assertEquals(ReproAgendaKind.HEAT, agenda.first().kind)
    }

    @Test fun agenda_emptyInputs_isEmpty() {
        assertTrue(ReproductionOverview.agenda(today, emptyList(), emptyList(), emptyList()).isEmpty())
    }

    // ---- Conversions ----
    @Test fun statusUi_mapsEveryPhase() {
        ReproductionAnalytics.EwePhase.entries.forEach { phase ->
            val ui = ReproductionOverview.statusUi(
                ReproductionAnalytics.EweStatus("e", phase, null, null, null, null, false, null),
            )
            assertEquals(phase.name, ui.phase.name)
        }
    }

    @Test fun campaignUi_carriesPartialFlag() {
        val ui = ReproductionOverview.campaignUi(
            ReproductionAnalytics.CampaignProgress("c", null, null, 3, 3, 1, 0, null, null),
            partial = true,
        )
        assertEquals(3, ui.matedEwes)
        assertEquals(1, ui.confirmedEwes)
        assertTrue(ui.partial)
    }
}