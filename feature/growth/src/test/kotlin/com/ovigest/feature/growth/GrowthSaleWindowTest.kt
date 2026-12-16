package com.ovigest.feature.growth

import com.ovigest.core.domain.model.Animal
import com.ovigest.core.domain.model.GrowthTarget
import com.ovigest.core.domain.model.LifeStatus
import com.ovigest.core.domain.model.Sex
import com.ovigest.core.domain.model.Weighing
import com.ovigest.core.domain.model.WeightKind
import com.ovigest.core.domain.model.WeightStage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

/**
 * LOT G5 — fenêtre de vente : dates prévisionnelles exposées, liste triée, poids cumulé.
 * Les sémantiques historiques (ready, readySoonCount, laggards, stale) sont vérifiées
 * inchangées par GrowthAnalyticsTest. :feature:growth:testDebugUnitTest
 */
class GrowthSaleWindowTest {
    private val e = Instant.EPOCH
    private val today = LocalDate.of(2026, 12, 16)
    private val d0 = today.minusDays(20)

    private fun animal(id: String) = Animal(
        id = id, internalCode = id, breedId = "B1", sex = Sex.FEMALE, lifeStatus = LifeStatus.ALIVE,
        createdAt = e, updatedAt = e, deletedAt = null,
    )

    private fun weighing(id: String, animalId: String, date: LocalDate, kg: Double, deleted: Boolean = false) =
        Weighing(id, animalId, null, date, kg, WeightKind.MEASURED, WeightStage.GROWTH, null, e, e, if (deleted) e else null)

    private fun target(id: String, age: Int, kg: Double) =
        GrowthTarget(id, null, null, age, kg, null, e, e, null)

    @Test
    fun forecastSaleDate_exposedPerAnimal_withinHorizon() {
        val animals = listOf(animal("a1"), animal("a2"), animal("a3"), animal("a4"), animal("a5"))
        val weighings = listOf(
            weighing("w11", "a1", d0, 20.0), weighing("w12", "a1", today, 24.0), // GMQ 0,2 ; (45−24)/0,2 = 105 j > 60 → null
            weighing("w21", "a2", d0, 38.0), weighing("w22", "a2", today, 42.0), // (45−42)/0,2 = 15 j → today+15
            weighing("w31", "a3", d0, 44.0), weighing("w32", "a3", today, 46.0), // déjà prêt → pas de prévision
            weighing("w41", "a4", today, 40.0),                                   // une seule pesée → null
            weighing("w51", "a5", d0, 40.0), weighing("w52", "a5", today, 38.0), // GMQ négatif → null
        )
        val summary = GrowthAnalytics.lotSummary(animals, weighings, emptyList(), today)
        val rows = summary.rows.associateBy { it.animalId }
        assertNull(rows.getValue("a1").forecastSaleDate)
        assertEquals(today.plusDays(15), rows.getValue("a2").forecastSaleDate)
        assertNull(rows.getValue("a3").forecastSaleDate)
        assertNull(rows.getValue("a4").forecastSaleDate)
        assertNull(rows.getValue("a5").forecastSaleDate)
        // Liste readySoon : uniquement a2, avec sa date ; compteur historique cohérent.
        assertEquals(listOf("a2"), summary.readySoon.map { it.animalId })
        assertEquals(1, summary.readySoonCount)
        assertEquals(today.plusDays(15), summary.readySoon.single().forecastSaleDate)
        assertTrue(summary.ready.map { it.animalId }.contains("a3"))
    }

    @Test
    fun readySoon_boundary30Days_included_sortedByDate() {
        val animals = listOf(animal("a1"), animal("a2"))
        val weighings = listOf(
            weighing("w11", "a1", d0, 20.0), weighing("w12", "a1", today, 24.0), // cible 30 : (30−24)/0,2 = 30 j → inclus (borne)
            weighing("w21", "a2", d0, 25.0), weighing("w22", "a2", today, 28.0), // (30−28)/0,2 = 10 j → avant a1
        )
        val summary = GrowthAnalytics.lotSummary(animals, weighings, listOf(target("t", 120, 30.0)), today)
        assertEquals(listOf("a2", "a1"), summary.readySoon.map { it.animalId })
        assertEquals(today.plusDays(10), summary.readySoon[0].forecastSaleDate)
        assertEquals(today.plusDays(30), summary.readySoon[1].forecastSaleDate)
        assertEquals(2, summary.readySoonCount)
    }

    @Test
    fun totalLatestWeight_sumOfWeighedAnimals_neverInvented() {
        val animals = listOf(animal("a1"), animal("a2"), animal("a3"))
        val weighings = listOf(
            weighing("w11", "a1", d0, 20.0), weighing("w12", "a1", today, 24.0),
            weighing("w21", "a2", today, 42.0),
            weighing("w31", "a3", d0, 30.0, deleted = true), // supprimée → a3 jamais pesé
        )
        val summary = GrowthAnalytics.lotSummary(animals, weighings, emptyList(), today)
        assertEquals(66.0, summary.totalLatestWeightKg!!, 1e-9) // 24 + 42, jamais 30 (supprimée)
        assertEquals(2, summary.weighedCount)
        val none = GrowthAnalytics.lotSummary(listOf(animal("x")), emptyList(), emptyList(), today)
        assertNull(none.totalLatestWeightKg)
        assertTrue(none.readySoon.isEmpty())
    }

    @Test
    fun estimatedWeighings_feedTheSameForecast() {
        // Une pesée ESTIMÉE (barymétrie) alimente la prévision comme une mesurée :
        // le pipeline est unique, aucune duplication fonctionnelle.
        val animals = listOf(animal("a1"))
        val weighings = listOf(
            weighing("w1", "a1", d0, 38.0),
            Weighing("w2", "a1", null, today, 42.0, WeightKind.ESTIMATED, WeightStage.GROWTH, "Barymétrie", e, e, null),
        )
        val summary = GrowthAnalytics.lotSummary(animals, weighings, emptyList(), today)
        assertEquals(today.plusDays(15), summary.rows.single().forecastSaleDate)
        assertEquals(listOf("a1"), summary.readySoon.map { it.animalId })
    }
}