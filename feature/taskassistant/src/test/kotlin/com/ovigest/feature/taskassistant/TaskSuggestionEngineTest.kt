package com.ovigest.feature.taskassistant

import com.ovigest.core.domain.model.TaskAnimalRef
import com.ovigest.core.domain.model.TaskCampaignRef
import com.ovigest.core.domain.model.TaskDomain
import com.ovigest.core.domain.model.TaskKindlingRef
import com.ovigest.core.domain.model.TaskMaintenanceRef
import com.ovigest.core.domain.model.TaskPriority
import com.ovigest.core.domain.model.TaskQuarantineRef
import com.ovigest.core.domain.model.TaskStockRef
import com.ovigest.core.domain.model.TaskVaccinationRef
import com.ovigest.core.domain.model.TaskWeighingRef
import com.ovigest.core.domain.model.TaskWithdrawalRef
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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

    // ==================== LOT TA-INTELLIGENCE : nouveaux signaux ====================

    private fun booster(due: LocalDate, animalId: String = "a1", code: String = "A-001") =
        TaskVaccinationRef(id = "v_$animalId", animalId = animalId, animalCode = code, vaccineId = "vac1", vaccineName = "Entérotoxémie", nextDueDate = due)

    @Test fun booster_overdue_isCritical() {
        val out = TaskSuggestionEngine.suggest(today, emptyList(), emptyList(), emptyList(), emptyList(), vaccinations = listOf(booster(today.minusDays(3))))
        assertEquals(1, out.size)
        assertEquals("booster.vac1", out[0].id)
        assertEquals(TaskPriority.CRITICAL, out[0].priority)
        assertEquals("health_vaccine", out[0].catalogKey)
        assertEquals(today, out[0].date)
        assertEquals(1, out[0].args[1])
        assertEquals(3L, out[0].args[2])
    }

    @Test fun booster_soon_isHigh_datedAtDue() {
        val due = today.plusDays(5)
        val out = TaskSuggestionEngine.suggest(today, emptyList(), emptyList(), emptyList(), emptyList(), vaccinations = listOf(booster(due)))
        assertEquals(1, out.size)
        assertEquals(TaskPriority.HIGH, out[0].priority)
        assertEquals(due, out[0].date)
        assertEquals(R.string.ta_sug_booster_body_soon, out[0].bodyRes)
    }

    @Test fun booster_beyondLookahead_producesNothing() {
        assertTrue(
            TaskSuggestionEngine.suggest(today, emptyList(), emptyList(), emptyList(), emptyList(), vaccinations = listOf(booster(today.plusDays(20)))).isEmpty(),
        )
    }

    @Test fun booster_groupedByVaccine_countsAnimals() {
        val doses = listOf(booster(today.plusDays(2), "a1", "A-001"), booster(today.plusDays(2), "a2", "A-002"))
        val out = TaskSuggestionEngine.suggest(today, emptyList(), emptyList(), emptyList(), emptyList(), vaccinations = doses)
        assertEquals(1, out.size)
        assertEquals(2, out[0].args[1])
    }

    @Test fun withdrawal_endingToday_usesTodayBody() {
        val w = TaskWithdrawalRef(id = "t1", animalId = "a1", animalCode = "A-001", medicationId = "med1", medicationName = "Ivermectine", meatUntil = today, milkUntil = null)
        val out = TaskSuggestionEngine.suggest(today, emptyList(), emptyList(), emptyList(), emptyList(), withdrawals = listOf(w))
        assertEquals(1, out.size)
        assertEquals("withdrawal.med1", out[0].id)
        assertEquals(today, out[0].date)
        assertEquals(R.string.ta_sug_withdrawal_body_today, out[0].bodyRes)
        assertEquals(2, out[0].args.size)
        assertEquals(1, out[0].args[1])
    }

    @Test fun withdrawal_beyondWindow_producesNothing() {
        val w = TaskWithdrawalRef("t1", "a1", "A-001", "med1", "Ivermectine", meatUntil = today.plusDays(10), milkUntil = null)
        assertTrue(TaskSuggestionEngine.suggest(today, emptyList(), emptyList(), emptyList(), emptyList(), withdrawals = listOf(w)).isEmpty())
    }

    @Test fun quarantine_overdue_isCritical() {
        val q = TaskQuarantineRef(id = "q1", animalId = "a1", animalCode = "A-001", startDate = today.minusDays(20), plannedEndDate = today.minusDays(2))
        val out = TaskSuggestionEngine.suggest(today, emptyList(), emptyList(), emptyList(), emptyList(), quarantines = listOf(q))
        assertEquals(1, out.size)
        assertEquals("quarantine.release", out[0].id)
        assertEquals(TaskPriority.CRITICAL, out[0].priority)
        assertEquals(today, out[0].date)
    }

    @Test fun quarantine_withoutPlannedEnd_producesNothing() {
        val q = TaskQuarantineRef("q1", "a1", "A-001", today.minusDays(5), plannedEndDate = null)
        assertTrue(TaskSuggestionEngine.suggest(today, emptyList(), emptyList(), emptyList(), emptyList(), quarantines = listOf(q)).isEmpty())
    }

    @Test fun kindling_confirmed_preparesSevenDaysBefore() {
        val k = TaskKindlingRef(id = "k1", animalId = "a1", animalCode = "A-001", expectedDate = today.plusDays(10))
        val out = TaskSuggestionEngine.suggest(today, emptyList(), emptyList(), emptyList(), emptyList(), kindlings = listOf(k))
        assertEquals(1, out.size)
        assertEquals("kindling.confirmed", out[0].id)
        assertEquals(today.plusDays(3), out[0].date)
        assertEquals("lambing_prep", out[0].catalogKey)
        assertEquals(1, out[0].args[0])
        assertEquals(10L, out[0].args[1])
    }

    @Test fun maintenance_overdue_isHigh() {
        val m = TaskMaintenanceRef(id = "m1", title = "Réparer clôture", dueDate = today.minusDays(4))
        val out = TaskSuggestionEngine.suggest(today, emptyList(), emptyList(), emptyList(), emptyList(), maintenance = listOf(m))
        assertEquals(1, out.size)
        assertEquals("maintenance.m1", out[0].id)
        assertEquals(TaskPriority.HIGH, out[0].priority)
        assertEquals(today, out[0].date)
    }

    @Test fun maintenance_far_producesNothing() {
        val m = TaskMaintenanceRef("m1", "Réparer clôture", today.plusDays(30))
        assertTrue(TaskSuggestionEngine.suggest(today, emptyList(), emptyList(), emptyList(), emptyList(), maintenance = listOf(m)).isEmpty())
    }

    @Test fun coveredSuggestionId_suppressesExactSuggestion() {
        val out = TaskSuggestionEngine.suggest(
            today, emptyList(), emptyList(), emptyList(), emptyList(),
            vaccinations = listOf(booster(today.minusDays(3))),
            coveredSuggestionIds = setOf("booster.vac1"),
        )
        assertTrue(out.isEmpty())
    }

    @Test fun routineCoverage_suppressesWeigh_butNotStockAlert() {
        val old = TaskWeighingRef("a1", today.minusDays(45), 42.0)
        val stock = TaskStockRef("s1", "Orge", 30.0, 50.0)
        val out = TaskSuggestionEngine.suggest(
            today, listOf(animal), emptyList(), listOf(stock), listOf(old),
            coveredRoutineKeys = setOf("growth_weigh", "nutrition_stock"),
        )
        assertTrue(out.none { it.id == "weigh.gap" })
        assertTrue(out.any { it.id == "stock.s1" })
    }

    @Test fun priorityOrdering_criticalFirst() {
        val stock = TaskStockRef("s1", "Orge", 30.0, 50.0)
        val out = TaskSuggestionEngine.suggest(
            today, emptyList(), emptyList(), listOf(stock), emptyList(),
            vaccinations = listOf(booster(today.minusDays(3))),
        )
        assertEquals(TaskPriority.CRITICAL, out[0].priority)
        assertEquals("booster.vac1", out[0].id)
    }

    @Test fun marker_roundTrip_andContextCleanup() {
        val notes = "Contexte factuel\n" + TaskSuggestionEngine.markerFor("booster.vac1")
        assertEquals("booster.vac1", TaskSuggestionEngine.suggestionIdFrom(notes))
        assertEquals("Contexte factuel", TaskSuggestionEngine.contextFrom(notes))
        assertNull(TaskSuggestionEngine.suggestionIdFrom(null))
        assertNull(TaskSuggestionEngine.contextFrom(null))
        assertNull(TaskSuggestionEngine.suggestionIdFrom("pas de marqueur"))
    }

    @Test fun legacyFiveArgOverload_keepsNormalPriority() {
        val old = TaskWeighingRef("a1", today.minusDays(45), 42.0)
        val out = TaskSuggestionEngine.suggest(today, listOf(animal), emptyList(), emptyList(), listOf(old))
        assertEquals(1, out.size)
        assertEquals("weigh.gap", out[0].id)
        assertEquals(TaskPriority.NORMAL, out[0].priority)
    }
}