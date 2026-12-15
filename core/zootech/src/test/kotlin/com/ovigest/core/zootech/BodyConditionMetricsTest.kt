package com.ovigest.core.zootech

import com.ovigest.core.domain.model.Animal
import com.ovigest.core.domain.model.AnimalCategory
import com.ovigest.core.domain.model.BodyConditionScore
import com.ovigest.core.domain.model.LifeStatus
import com.ovigest.core.domain.model.PhysiologicalStatus
import com.ovigest.core.domain.model.Sex
import com.ovigest.core.domain.model.Species
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

/** LOT G4 — tests JVM du moteur NEC (bandes, évaluation, tendance, synthèses, honnêteté). */
class BodyConditionMetricsTest {

    private val today: LocalDate = LocalDate.of(2026, 12, 16)
    private val now: Instant = Instant.parse("2026-12-16T08:00:00Z")

    private fun animal(
        id: String,
        sex: Sex = Sex.FEMALE,
        status: PhysiologicalStatus = PhysiologicalStatus.OPEN,
        life: LifeStatus = LifeStatus.ALIVE,
    ) = Animal(
        id = id, internalCode = id, earTag = null, rfidCode = null, qrCode = null,
        species = Species.SHEEP, breedId = null, sex = sex, birthDate = LocalDate.of(2023, 1, 1),
        birthWeightKg = 3.5, category = AnimalCategory.BREEDING_EWE, physiologicalStatus = status,
        lifeStatus = life, motherId = null, fatherId = null, lotId = null, locationId = null,
        notes = null, createdAt = now, updatedAt = now, deletedAt = null,
    )

    private fun score(id: String, animalId: String, date: LocalDate, value: Double, deleted: Boolean = false) =
        BodyConditionScore(
            id = id, animalId = animalId, lotId = null, scoreDate = date, score = value,
            notes = null, createdAt = now, updatedAt = now,
            deletedAt = if (deleted) now else null,
        )

    @Test fun validScore_isFiniteAndBounded() {
        assertTrue(BodyConditionMetrics.isValidScore(0.0))
        assertTrue(BodyConditionMetrics.isValidScore(5.0))
        assertTrue(BodyConditionMetrics.isValidScore(3.25))
        assertFalse(BodyConditionMetrics.isValidScore(-0.25))
        assertFalse(BodyConditionMetrics.isValidScore(5.25))
        assertFalse(BodyConditionMetrics.isValidScore(Double.NaN))
        assertFalse(BodyConditionMetrics.isValidScore(Double.POSITIVE_INFINITY))
    }

    @Test fun targetBand_eweStages_areSourced() {
        assertEquals(BcsBand(2.75, 3.5, "open"), BodyConditionMetrics.targetBand(Sex.FEMALE, PhysiologicalStatus.OPEN))
        assertEquals(BcsBand(2.75, 3.25, "mid_gestation"), BodyConditionMetrics.targetBand(Sex.FEMALE, PhysiologicalStatus.PREGNANT))
        assertEquals(BcsBand(3.0, 3.5, "late_gestation"), BodyConditionMetrics.targetBand(Sex.FEMALE, PhysiologicalStatus.PREGNANT, lateGestation = true))
        assertEquals(BcsBand(2.75, 3.5, "lactation"), BodyConditionMetrics.targetBand(Sex.FEMALE, PhysiologicalStatus.LACTATING))
        assertEquals(BcsBand(2.75, 3.25, "dry"), BodyConditionMetrics.targetBand(Sex.FEMALE, PhysiologicalStatus.DRY))
        assertEquals(BcsBand(2.5, 3.0, "resting"), BodyConditionMetrics.targetBand(Sex.FEMALE, PhysiologicalStatus.RESTING))
        assertEquals(BcsBand(2.5, 3.5, "growing"), BodyConditionMetrics.targetBand(Sex.FEMALE, PhysiologicalStatus.GROWING))
    }

    @Test fun targetBand_rams_notFat() {
        assertEquals(BcsBand(3.0, 3.5, "ram"), BodyConditionMetrics.targetBand(Sex.MALE, PhysiologicalStatus.OPEN))
        assertEquals(BcsBand(2.5, 3.5, "ram_growing"), BodyConditionMetrics.targetBand(Sex.MALE, PhysiologicalStatus.FATTENING))
        // Sexe inconnu → bandes brebis par défaut (documenté).
        assertEquals(BcsBand(2.75, 3.5, "open"), BodyConditionMetrics.targetBand(Sex.UNKNOWN, PhysiologicalStatus.OPEN))
    }

    @Test fun assess_boundariesAreInclusive() {
        val band = BcsBand(2.75, 3.5, "open")
        assertEquals(BcsStatus.IN_BAND, BodyConditionMetrics.assess(2.75, band).status)
        assertEquals(BcsStatus.IN_BAND, BodyConditionMetrics.assess(3.5, band).status)
        assertEquals(BcsStatus.BELOW, BodyConditionMetrics.assess(2.5, band).status)
        assertEquals(BcsStatus.ABOVE, BodyConditionMetrics.assess(3.75, band).status)
        assertEquals(0.0, BodyConditionMetrics.assess(3.0, band).deviation!!, 1e-9)
        assertEquals(-0.25, BodyConditionMetrics.assess(2.5, band).deviation!!, 1e-9)
        assertEquals(0.25, BodyConditionMetrics.assess(3.75, band).deviation!!, 1e-9)
    }

    @Test fun assess_unknownWhenNoBandOrInvalid() {
        assertEquals(BcsStatus.UNKNOWN, BodyConditionMetrics.assess(3.0, null).status)
        assertEquals(BcsStatus.UNKNOWN, BodyConditionMetrics.assess(Double.NaN, BcsBand(2.0, 4.0, "x")).status)
        assertNull(BodyConditionMetrics.assess(3.0, null).deviation)
    }

    @Test fun snapshot_latestPreviousDelta_andStale() {
        val a = animal("A1")
        val scores = listOf(
            score("s1", "A1", today.minusDays(90), 2.5),
            score("s2", "A1", today.minusDays(10), 3.0),
        )
        val snap = BodyConditionMetrics.animalSnapshot(a, scores, today)
        assertEquals(3.0, snap.latest!!.score, 1e-9)
        assertEquals(2.5, snap.previous!!.score, 1e-9)
        assertEquals(0.5, snap.delta!!, 1e-9)
        assertFalse(snap.stale)
        assertEquals(BcsStatus.IN_BAND, snap.assessment!!.status)
    }

    @Test fun snapshot_neverScored_isStaleWithoutInventedValue() {
        val snap = BodyConditionMetrics.animalSnapshot(animal("A1"), emptyList(), today)
        assertNull(snap.latest)
        assertNull(snap.delta)
        assertNull(snap.assessment)
        assertTrue(snap.stale)
    }

    @Test fun snapshot_oldNote_isStale() {
        val a = animal("A1")
        val snap = BodyConditionMetrics.animalSnapshot(a, listOf(score("s1", "A1", today.minusDays(61), 3.0)), today)
        assertTrue(snap.stale)
        val fresh = BodyConditionMetrics.animalSnapshot(a, listOf(score("s2", "A1", today.minusDays(60), 3.0)), today)
        assertFalse(fresh.stale)
    }

    @Test fun orderedScores_excludesDeletedAndInvalid_tieBreakDeterministic() {
        val scores = listOf(
            score("s2", "A1", today, 3.0),
            score("s1", "A1", today, 2.5),
            score("s3", "A1", today, 9.0),
            score("s4", "A1", today.minusDays(1), 3.0, deleted = true),
        )
        val ordered = BodyConditionMetrics.orderedScores(scores)
        assertEquals(listOf("s1", "s2"), ordered.map { it.id })
    }

    @Test fun summarize_countsMedianAndActionLists() {
        val animals = listOf(
            animal("A1"), // open → 2.75–3.5 ; 2.5 = maigre
            animal("A2"), // 3.0 = dans la cible
            animal("A3"), // 4.0 = grasse
            animal("A4"), // jamais notée
            animal("A5", life = LifeStatus.SOLD), // exclue
        )
        val scores = listOf(
            score("s1", "A1", today.minusDays(5), 2.5),
            score("s2", "A2", today.minusDays(5), 3.0),
            score("s3", "A3", today.minusDays(5), 4.0),
            score("s5", "A5", today.minusDays(5), 3.0),
        )
        val summary = BodyConditionMetrics.summarize(animals, scores, today)
        assertEquals(4, summary.animalCount)
        assertEquals(3, summary.scoredCount)
        assertEquals(3.0, summary.meanScore!!, 1e-9)
        assertEquals(3.0, summary.medianScore!!, 1e-9)
        assertEquals(1, summary.belowCount)
        assertEquals(1, summary.inBandCount)
        assertEquals(1, summary.aboveCount)
        assertEquals(1, summary.unknownCount) // A4 jamais notée
        assertEquals(1, summary.staleCount)
        assertEquals(listOf("A1"), summary.thin.map { it.animalId })
        assertEquals(listOf("A3"), summary.fat.map { it.animalId })
        assertEquals(listOf("A4"), summary.stale.map { it.animalId })
        // Ordre d'affichage : maigre, grasse, inconnu, dans la cible.
        assertEquals(listOf("A1", "A3", "A4", "A2"), summary.rows.map { it.animalId })
    }

    @Test fun summarize_emptyScope_nullAggregates() {
        val summary = BodyConditionMetrics.summarize(emptyList(), emptyList(), today)
        assertEquals(0, summary.animalCount)
        assertNull(summary.meanScore)
        assertNull(summary.medianScore)
        assertTrue(summary.rows.isEmpty())
    }

    @Test fun summarize_lateGestationSwitchesBand() {
        val pregnant = animal("A1", status = PhysiologicalStatus.PREGNANT)
        val scores = listOf(score("s1", "A1", today.minusDays(2), 3.0))
        val mid = BodyConditionMetrics.summarize(listOf(pregnant), scores, today)
        assertEquals(BcsStatus.IN_BAND, mid.rows.single().assessment!!.status) // 3.0 dans 2.75–3.25
        val late = BodyConditionMetrics.summarize(listOf(pregnant), scores, today, lateGestationIds = setOf("A1"))
        assertEquals(BcsStatus.IN_BAND, late.rows.single().assessment!!.status) // 3.0 dans 3.0–3.5
        assertEquals("late_gestation", late.rows.single().assessment!!.band!!.stageKey)
        val thinLate = BodyConditionMetrics.summarize(
            listOf(pregnant), listOf(score("s2", "A1", today, 2.75)), today, lateGestationIds = setOf("A1"),
        )
        assertEquals(BcsStatus.BELOW, thinLate.rows.single().assessment!!.status) // 2.75 < 3.0 en fin de gestation
    }
}