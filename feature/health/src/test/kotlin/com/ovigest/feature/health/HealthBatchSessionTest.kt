package com.ovigest.feature.health

import com.ovigest.core.common.result.AppResult
import com.ovigest.core.common.result.appError
import com.ovigest.core.domain.model.AdministrationRoute
import com.ovigest.core.domain.model.Animal
import com.ovigest.core.domain.model.LifeStatus
import com.ovigest.core.domain.model.Sex
import com.ovigest.core.domain.model.Treatment
import com.ovigest.core.domain.model.Vaccination
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

/** LOT H3 — orchestration : séquentiel, échec partiel honnête, relance sans doublon. */
class HealthBatchSessionTest {

    private val e: Instant = Instant.EPOCH
    private val today: LocalDate = LocalDate.of(2026, 12, 1)

    private fun animal(id: String, status: LifeStatus = LifeStatus.ALIVE) = Animal(
        id = id, internalCode = id, sex = Sex.FEMALE, lifeStatus = status, lotId = "lot1",
        createdAt = e, updatedAt = e, deletedAt = null,
    )

    private fun treatment(id: String, animalId: String) = Treatment(
        id, animalId, null, null, "Oxy", null, null, AdministrationRoute.INTRAMUSCULAR,
        today, 3, 7, 3, null, null, "Vét", null, null, e, e, null,
    )

    private fun vaccination(id: String, animalId: String) =
        Vaccination(id, animalId, "vac1", today, null, null, "Éleveur", null, e, e, null)

    private fun ids(): () -> String {
        var seq = 0
        return { "gen-${seq++}" }
    }

    @Test
    fun writesOnePerAliveAnimal_inOrder_andReportsSkips() = runBlocking {
        val written = mutableListOf<Treatment>()
        val animals = listOf(animal("a1"), animal("a2"), animal("a3", LifeStatus.SOLD))
        val report = runTreatmentSession(treatment("tpl", ""), animals, emptyList(), e, ids()) { t ->
            written += t
            AppResult.Success(t)
        }
        assertEquals(listOf("a1", "a2"), written.map { it.animalId })
        assertEquals(2, report.written)
        assertEquals(0, report.failed)
        assertEquals(1, report.excluded)
        assertEquals(0, report.alreadyDone)
        assertEquals(7, written.first().withdrawalMeatDays)
        assertNull(written.first().withdrawalMeatUntil)
    }

    @Test
    fun partialFailure_keepsGoing_andReportsPerAnimal() = runBlocking {
        val attempted = mutableListOf<String>()
        val animals = listOf(animal("a1"), animal("a2"), animal("a3"))
        val report = runTreatmentSession(treatment("tpl", ""), animals, emptyList(), e, ids()) { t ->
            attempted += t.animalId
            if (t.animalId == "a2") {
                AppResult.Failure(appError("animal_not_alive", "error_animal_not_alive"))
            } else {
                AppResult.Success(t)
            }
        }
        assertEquals(listOf("a1", "a2", "a3"), attempted)
        assertEquals(listOf("a1", "a3"), report.outcome.succeeded)
        assertEquals("animal_not_alive", report.outcome.failed.single().errorCode)
        assertTrue(report.outcome.isPartial)
    }

    @Test
    fun relaunch_afterPartialFailure_writesOnlyTheMissingAnimal() = runBlocking {
        val animals = listOf(animal("a1"), animal("a2"), animal("a3"))
        val succeeded = listOf(treatment("w1", "a1"), treatment("w3", "a3"))
        val written = mutableListOf<String>()
        val report = runTreatmentSession(treatment("tpl", ""), animals, succeeded, e, ids()) { t ->
            written += t.animalId
            AppResult.Success(t)
        }
        assertEquals(listOf("a2"), written)
        assertEquals(2, report.alreadyDone)
        assertEquals(1, report.written)
    }

    @Test
    fun vaccinationSession_isSymmetric() = runBlocking {
        val written = mutableListOf<String>()
        val animals = listOf(animal("a1"), animal("a2"))
        val existing = listOf(vaccination("v0", "a1"))
        val report = runVaccinationSession(vaccination("tpl", ""), animals, existing, e, ids()) { v ->
            written += v.animalId
            AppResult.Success(v)
        }
        assertEquals(listOf("a2"), written)
        assertEquals(1, report.alreadyDone)
        assertEquals(1, report.written)
    }
}