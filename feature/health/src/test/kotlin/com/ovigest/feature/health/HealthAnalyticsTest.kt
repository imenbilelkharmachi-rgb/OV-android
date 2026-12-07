package com.ovigest.feature.health

import com.ovigest.core.domain.model.AdministrationRoute
import com.ovigest.core.domain.model.CoprologyTest
import com.ovigest.core.domain.model.HealthRecord
import com.ovigest.core.domain.model.HealthRecordType
import com.ovigest.core.domain.model.Quarantine
import com.ovigest.core.domain.model.QuarantineStatus
import com.ovigest.core.domain.model.Treatment
import com.ovigest.core.domain.model.Vaccination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

/** LOT H1 — moteur sanitaire pur : triage, FECRT, récidives, morbidité, prophylaxie, retraits. */
class HealthAnalyticsTest {

    private val e: Instant = Instant.EPOCH
    private val today: LocalDate = LocalDate.of(2026, 12, 1)
    private val alive = setOf("a1", "a2", "a3", "a4")

    private fun treatment(
        id: String, animal: String, date: LocalDate, name: String = "Oxy",
        meatUntil: LocalDate? = null, milkUntil: LocalDate? = null, deleted: Boolean = false,
    ) = Treatment(
        id, animal, null, null, name, null, null, AdministrationRoute.INTRAMUSCULAR,
        date, 3, 7, 3, meatUntil, milkUntil, "Vét", null, null, e, e, if (deleted) e else null,
    )

    private fun vaccination(
        id: String, animal: String, vaccine: String, date: LocalDate,
        nextDue: LocalDate? = null, deleted: Boolean = false,
    ) = Vaccination(id, animal, vaccine, date, "L42", nextDue, "Éleveur", null, e, e, if (deleted) e else null)

    private fun coprology(
        id: String, animal: String, date: LocalDate, epg: Int? = null,
        famacha: Int? = null, deleted: Boolean = false,
    ) = CoprologyTest(id, animal, date, epg, "McMaster", famacha, null, e, e, if (deleted) e else null)

    private fun record(id: String, animal: String, date: LocalDate) =
        HealthRecord(id, animal, date, HealthRecordType.OBSERVATION, listOf("toux"), null, "Vét", null, e, e, null)

    private fun quarantine(id: String, animal: String, start: LocalDate, plannedEnd: LocalDate?, deleted: Boolean = false) =
        Quarantine(id, animal, null, start, plannedEnd, null, QuarantineStatus.ACTIVE, "Achat", null, e, e, if (deleted) e else null)

    @Test
    fun constants_areSourced() {
        assertEquals(4, HealthAnalytics.FAMACHA_TREAT_MIN)
        assertEquals(10L, HealthAnalytics.FECRT_MIN_DAYS)
        assertEquals(14L, HealthAnalytics.FECRT_MAX_DAYS)
        assertEquals(95.0, HealthAnalytics.FECRT_EFFICACY_PERCENT, 1e-9)
    }

    @Test
    fun epgBands_boundaries() {
        assertEquals(HealthAnalytics.EpgBand.LOW, HealthAnalytics.epgBand(199))
        assertEquals(HealthAnalytics.EpgBand.MODERATE, HealthAnalytics.epgBand(200))
        assertEquals(HealthAnalytics.EpgBand.HIGH, HealthAnalytics.epgBand(500))
        assertEquals(HealthAnalytics.EpgBand.HIGH, HealthAnalytics.epgBand(1000))
        assertEquals(HealthAnalytics.EpgBand.VERY_HIGH, HealthAnalytics.epgBand(1001))
    }

    @Test
    fun triage_famachaRules_andLatestTestOnly() {
        val tests = listOf(
            coprology("c1", "a1", today.minusDays(20), famacha = 5),
            coprology("c2", "a1", today.minusDays(2), famacha = 1),
            coprology("c3", "a2", today, famacha = 4),
            coprology("c4", "a3", today, famacha = 3),
            coprology("c5", "a4", today, famacha = 2),
            coprology("c6", "a1", today, famacha = 5, deleted = true),
            coprology("c7", "mort", today, famacha = 5),
        )
        val triage = HealthAnalytics.parasiteTriage(tests, alive)
        assertEquals(listOf("a2"), triage.toTreat.map { it.animalId })
        assertEquals(listOf("a3"), triage.toRecheck.map { it.animalId })
        assertEquals(4, triage.assessedCount)
        assertEquals(2 * 100.0 / 3, triage.refugiaPercent!!, 1e-9)
    }

    @Test
    fun triage_epgOnly_highMeansRecheck_neverBlindTreat() {
        val triage = HealthAnalytics.parasiteTriage(
            listOf(coprology("c1", "a1", today, epg = 1200), coprology("c2", "a2", today, epg = 150)),
            alive,
        )
        assertTrue(triage.toTreat.isEmpty())
        assertEquals(listOf("a1"), triage.toRecheck.map { it.animalId })
        assertNull(triage.refugiaPercent)
    }

    @Test
    fun fecrt_windowBoundaries_andEfficacy() {
        fun pair(animal: String, gap: Long, pre: Int, post: Int) = listOf(
            coprology("$animal-pre", animal, today.minusDays(gap), epg = pre),
            coprology("$animal-post", animal, today, epg = post),
        )
        val ok = HealthAnalytics.fecrt(pair("a1", 12, 1000, 20), alive).single()
        assertEquals(98.0, ok.reductionPercent, 1e-9)
        assertTrue(ok.effective)
        val suspect = HealthAnalytics.fecrt(pair("a2", 12, 1000, 200), alive).single()
        assertEquals(80.0, suspect.reductionPercent, 1e-9)
        assertFalse(suspect.effective)
        assertTrue(HealthAnalytics.fecrt(pair("a3", 9, 1000, 0), alive).isEmpty())
        assertTrue(HealthAnalytics.fecrt(pair("a4", 15, 1000, 0), alive).isEmpty())
        assertTrue(HealthAnalytics.fecrt(pair("a1", 12, 0, 0), alive).isEmpty())
        assertTrue(HealthAnalytics.fecrt(pair("a2", 10, 500, 25), alive).isNotEmpty())
        assertTrue(HealthAnalytics.fecrt(pair("a3", 14, 500, 25), alive).isNotEmpty())
    }

    @Test
    fun recurrences_windowAndGrouping() {
        val treatments = listOf(
            treatment("t1", "a1", today.minusDays(20)),
            treatment("t2", "a1", today.minusDays(5)),
            treatment("t3", "a1", today.minusDays(5), name = "Ivermectine"),
            treatment("t4", "a2", today.minusDays(40)),
            treatment("t5", "a2", today),
            treatment("t6", "a3", today),
            treatment("t7", "a3", today),
            treatment("t8", "a4", today, deleted = true),
        )
        val rec = HealthAnalytics.recurrences(treatments, alive)
        assertEquals(1, rec.size)
        assertEquals("a1", rec.single().animalId)
        assertEquals(15L, rec.single().daysBetween)
    }

    @Test
    fun morbidity_incidenceAndNullDenominator() {
        val from = today.minusDays(30)
        val records = listOf(record("r1", "a1", from), record("r2", "a2", today), record("r3", "a3", today.plusDays(1)))
        val treatments = listOf(treatment("t1", "a2", today), treatment("t2", "a4", from.minusDays(1)))
        val summary = HealthAnalytics.morbidity(records, treatments, alive, from, today)
        assertEquals(2, summary.affectedAnimals)
        assertEquals(50.0, summary.incidencePercent!!, 1e-9)
        assertNull(HealthAnalytics.morbidity(records, treatments, emptySet(), from, today).incidencePercent)
    }

    @Test
    fun prophylaxis_latestDoseSupersedesOldDue() {
        val vaccinations = listOf(
            vaccination("v1", "a1", "vac1", today.minusDays(400), nextDue = today.minusDays(35)),
            vaccination("v2", "a1", "vac1", today.minusDays(10), nextDue = today.plusDays(355)),
            vaccination("v3", "a2", "vac1", today.minusDays(400), nextDue = today.minusDays(5)),
            vaccination("v4", "a3", "vac2", today.minusDays(1), nextDue = today.plusDays(10)),
            vaccination("v5", "a4", "vac2", today.minusDays(400), nextDue = today, deleted = true),
        )
        val summary = HealthAnalytics.prophylaxis(vaccinations, alive, today, today.minusDays(30), today)
        assertEquals(listOf("a2"), summary.overdue.map { it.animalId })
        assertEquals(listOf("a3"), summary.upcoming.map { it.animalId })
        val vac1 = summary.coverage.single { it.vaccineId == "vac1" }
        assertEquals(1, vac1.vaccinatedAnimals)
        assertEquals(25.0, vac1.percent!!, 1e-9)
    }

    @Test
    fun quarantine_overdueOnly() {
        val quarantines = listOf(
            quarantine("q1", "a1", today.minusDays(30), today.minusDays(3)),
            quarantine("q2", "a2", today.minusDays(10), today.plusDays(10)),
            quarantine("q3", "a3", today.minusDays(30), null),
            quarantine("q4", "a4", today.minusDays(30), today.minusDays(1), deleted = true),
        )
        val alerts = HealthAnalytics.quarantineAlerts(quarantines, alive, today)
        assertEquals(1, alerts.size)
        assertEquals("q1", alerts.single().quarantine.id)
        assertEquals(3L, alerts.single().daysOverdue)
    }

    @Test
    fun withdrawal_aggregatesMaxPerAnimal() {
        val treatments = listOf(
            treatment("t1", "a1", today.minusDays(5), meatUntil = today.plusDays(2)),
            treatment("t2", "a1", today.minusDays(2), meatUntil = today.plusDays(6), milkUntil = today.plusDays(1)),
            treatment("t3", "a2", today.minusDays(10), meatUntil = today.minusDays(1)),
            treatment("t4", "a3", today, milkUntil = today),
        )
        val statuses = HealthAnalytics.withdrawalSafety(treatments, alive, today)
        assertEquals(listOf("a1", "a3"), statuses.map { it.animalId })
        val a1 = statuses.first()
        assertEquals(today.plusDays(6), a1.meatUntil)
        assertEquals(6L, a1.meatDaysLeft)
        assertEquals(1L, a1.milkDaysLeft)
        assertEquals(0L, statuses[1].milkDaysLeft)
        assertNull(statuses[1].meatDaysLeft)
    }
}