package com.ovigest.feature.taskassistant

import com.ovigest.core.domain.model.TaskAnimalRef
import com.ovigest.core.domain.model.TaskCampaignRef
import com.ovigest.core.domain.model.TaskDomain
import com.ovigest.core.domain.model.TaskStockRef
import com.ovigest.core.domain.model.TaskWeighingRef
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Suggestions dérivées de données RÉELLES (contrats domaine vérifiés) :
 *  - TaskStockRef.thresholdKg (seuil d'alerte) ;
 *  - TaskCampaignRef.end nullable -> agnelage dérivé (fin + 150 j) UNIQUEMENT si fin connue ;
 *  - les suggestions d'agnelage relèvent de TaskDomain.REPRODUCTION.
 */
class TaskSuggestionEngineTest {

    private val today = LocalDate.of(2026, 12, 5)
    private val animal = TaskAnimalRef(id = "a1", code = "A-001", lotId = null, alive = true)

    @Test fun emptyData_producesNothing() {
        assertTrue(TaskSuggestionEngine.suggest(today, emptyList(), emptyList(), emptyList(), emptyList()).isEmpty())
    }

    @Test fun lowStock_triggersSuggestion_withCatalogLink() {
        val stock = TaskStockRef(id = "s1", name = "Orge", quantityKg = 30.0, thresholdKg = 50.0)
        val out = TaskSuggestionEngine.suggest(today, emptyList(), emptyList(), listOf(stock), emptyList())
        assertEquals(1, out.size)
        assertEquals(TaskDomain.NUTRITION, out[0].domain)
        assertEquals("nutrition_stock", out[0].catalogKey)
        assertEquals("stock.s1", out[0].id)
    }

    @Test fun healthyStock_orNoThreshold_producesNothing() {
        val healthy = TaskStockRef("s1", "Orge", 500.0, 50.0)
        val noThreshold = TaskStockRef("s2", "Paille", 5.0, null)
        val zeroThreshold = TaskStockRef("s3", "Son", 5.0, 0.0)
        assertTrue(
            TaskSuggestionEngine.suggest(today, emptyList(), emptyList(), listOf(healthy, noThreshold, zeroThreshold), emptyList()).isEmpty(),
        )
    }

    @Test fun noWeighing_withAnimals_suggestsFirstWeighing() {
        val out = TaskSuggestionEngine.suggest(today, listOf(animal), emptyList(), emptyList(), emptyList())
        assertEquals(1, out.size)
        assertEquals("weigh.first", out[0].id)
    }

    @Test fun weighingGap_over30days_triggers() {
        val old = TaskWeighingRef(animalId = "a1", date = today.minusDays(45), weightKg = 42.0)
        val out = TaskSuggestionEngine.suggest(today, listOf(animal), emptyList(), emptyList(), listOf(old))
        assertEquals(1, out.size)
        assertEquals("weigh.gap", out[0].id)
        assertEquals(45L, out[0].args[0])
    }

    @Test fun recentWeighing_producesNothing() {
        val recent = TaskWeighingRef("a1", today.minusDays(10), 40.0)
        assertTrue(TaskSuggestionEngine.suggest(today, listOf(animal), emptyList(), emptyList(), listOf(recent)).isEmpty())
    }

    @Test fun campaign_withoutEnd_producesNothing() {
        val campaign = TaskCampaignRef(id = "c1", name = "Lutte 2026", start = today.minusDays(60), end = null)
        assertTrue(TaskSuggestionEngine.suggest(today, emptyList(), listOf(campaign), emptyList(), emptyList()).isEmpty())
    }

    @Test fun campaign_inWindow_triggersPrep() {
        // Fin de lutte il y a 130 j -> agnelage estimé dans 20 j (fenêtre 0..42).
        val campaign = TaskCampaignRef("c1", "Lutte 2026", start = today.minusDays(180), end = today.minusDays(130))
        val out = TaskSuggestionEngine.suggest(today, emptyList(), listOf(campaign), emptyList(), emptyList())
        assertEquals(1, out.size)
        assertEquals(TaskDomain.REPRODUCTION, out[0].domain)
        assertEquals("lambing_prep", out[0].catalogKey)
        assertTrue(!out[0].date.isBefore(today)) // prep déjà passée -> aujourd'hui, jamais dans le passé
    }

    @Test fun suggestions_areSorted_andDeterministic() {
        val stocks = listOf(TaskStockRef("s2", "B", 1.0, 10.0), TaskStockRef("s1", "A", 1.0, 10.0))
        val a = TaskSuggestionEngine.suggest(today, emptyList(), emptyList(), stocks, emptyList())
        val b = TaskSuggestionEngine.suggest(today, emptyList(), emptyList(), stocks, emptyList())
        assertEquals(a, b)
        assertEquals(a.map { it.id }, a.map { it.id }.sorted())
    }
}