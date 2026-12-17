package com.ovigest.core.decision

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** LOT EXPERT v3 — tests unitaires du socle scientifique additif (formules, seuils, cas limites). */
class DecisionExpertV3Test {

    private val today: LocalDate = LocalDate.of(2026, 12, 17)

    // ---- Colostrum (Teagasc : 50 / 200 ml par kg) ----

    @Test
    fun `colostrum agneau 5 kg donne 250 ml premier repas et 1000 ml sur 24 h`() {
        val a = ExpertKnowledgeV3.colostrumAdvice(5.0, 0, false)!!
        assertEquals(250.0, a.firstFeedMl, 1e-9)
        assertEquals(1000.0, a.total24hMl, 1e-9)
        assertEquals(ExpertKnowledgeV3.ColostrumUrgency.FIRST_FEED_NOW, a.urgency)
        assertEquals(EvidenceLevel.ESTABLISHED, a.evidence)
    }

    @Test
    fun `colostrum sans poids de naissance ne produit aucun volume invente`() {
        assertNull(ExpertKnowledgeV3.colostrumAdvice(null, 0, false))
        assertNull(ExpertKnowledgeV3.colostrumAdvice(0.0, 0, false))
    }

    @Test
    fun `colostrum deja recu ou fenetre depassee ne produit pas d action`() {
        assertNull(ExpertKnowledgeV3.colostrumAdvice(4.0, 0, true))
        assertNull(ExpertKnowledgeV3.colostrumAdvice(4.0, 1, false))
        assertNull(ExpertKnowledgeV3.colostrumAdvice(4.0, null, false))
    }

    // ---- Flushing (AHDB : NEC 2–4 ; Atti : Barbarine) ----

    @Test
    fun `flushing classe les brebis selon la NEC`() {
        assertEquals(ExpertKnowledgeV3.FlushingBand.THIN, ExpertKnowledgeV3.flushingAssessment(1.5, null, null).band)
        assertEquals(ExpertKnowledgeV3.FlushingBand.ELIGIBLE, ExpertKnowledgeV3.flushingAssessment(3.0, null, null).band)
        assertEquals(ExpertKnowledgeV3.FlushingBand.FAT, ExpertKnowledgeV3.flushingAssessment(4.5, null, null).band)
        assertEquals(ExpertKnowledgeV3.FlushingBand.UNKNOWN, ExpertKnowledgeV3.flushingAssessment(null, null, null).band)
    }

    @Test
    fun `flushing NEC 2 a 3 porte un avertissement portees multiples`() {
        assertTrue(ExpertKnowledgeV3.flushingAssessment(2.5, null, null).cautionMultiples)
        assertFalse(ExpertKnowledgeV3.flushingAssessment(3.5, null, null).cautionMultiples)
    }

    @Test
    fun `barbarine maigre selon Atti et cible raciale 2 a 3`() {
        val a = ExpertKnowledgeV3.flushingAssessment(2.5, "barbarine", 30.0)
        assertEquals(true, a.thinByBreed)
        assertEquals(2.0, a.breedTargetMin!!, 1e-9)
        assertEquals(3.0, a.breedTargetMax!!, 1e-9)
        val generic = ExpertKnowledgeV3.flushingAssessment(2.5, "lacaune", 30.0)
        assertNull(generic.breedTargetMin)
        assertNull(generic.thinByBreed)
    }

    // ---- BSE (Teagasc 6–8 sem ; AHDB >= 10 sem) ----

    @Test
    fun `bse echue 8 semaines avant la lutte et fenetre 70 jours`() {
        val start = LocalDate.of(2027, 3, 1)
        assertEquals(LocalDate.of(2027, 1, 4), ExpertKnowledgeV3.bseDueDate(start))
        assertTrue(ExpertKnowledgeV3.bseWindowOpen(start, today))
        assertFalse(ExpertKnowledgeV3.bseWindowOpen(start, start.plusDays(1)))
    }

    // ---- ΔF / Ne (FAO) ----

    @Test
    fun `delta F par generation et taille efficace calcules sur cohortes suffisantes`() {
        val t = ExpertKnowledgeV3.inbreedingTrend(
            listOf(ExpertKnowledgeV3.CohortF(2020, 2.0, 10), ExpertKnowledgeV3.CohortF(2023, 5.0, 10)),
        )
        assertEquals(2.5, t.deltaPerGenerationPercent!!, 1e-9)
        assertEquals(20.0, t.effectivePopulationSize!!, 1e-9)
        assertTrue(t.alert)
        assertEquals(EvidenceLevel.ESTIMATED, t.evidence)
    }

    @Test
    fun `delta F refuse les echantillons insuffisants sans inventer de valeur`() {
        val t = ExpertKnowledgeV3.inbreedingTrend(listOf(ExpertKnowledgeV3.CohortF(2020, 2.0, 3)))
        assertNull(t.deltaPerGenerationPercent)
        assertNull(t.effectivePopulationSize)
        assertFalse(t.alert)
        assertEquals(EvidenceLevel.INSUFFICIENT, t.evidence)
    }

    @Test
    fun `diversite qui se retablit n alerte pas et ne produit pas de Ne`() {
        val t = ExpertKnowledgeV3.inbreedingTrend(
            listOf(ExpertKnowledgeV3.CohortF(2020, 6.0, 10), ExpertKnowledgeV3.CohortF(2023, 3.0, 10)),
        )
        assertTrue(t.deltaPerGenerationPercent!! < 0.0)
        assertNull(t.effectivePopulationSize)
        assertFalse(t.alert)
    }

    // ---- Classe de portée ----

    @Test
    fun `classe de portee stable et honnete`() {
        assertEquals("single", ExpertKnowledgeV3.litterClass(1))
        assertEquals("multiple", ExpertKnowledgeV3.litterClass(2))
        assertEquals("multiple", ExpertKnowledgeV3.litterClass(3))
        assertEquals("unknown", ExpertKnowledgeV3.litterClass(null))
        assertEquals("unknown", ExpertKnowledgeV3.litterClass(0))
    }
}