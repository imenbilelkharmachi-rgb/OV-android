package com.ovigest.feature.health

import com.ovigest.core.common.result.AppResult
import com.ovigest.core.common.result.appError
import com.ovigest.core.domain.model.AdministrationRoute
import com.ovigest.core.domain.model.Animal
import com.ovigest.core.domain.model.LifeStatus
import com.ovigest.core.domain.model.Sex
import com.ovigest.core.domain.model.Treatment
import com.ovigest.core.domain.model.Vaccination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

/** LOT H3 — session par lot : fan-out, déduplication relançable, échec partiel honnête. */
class HealthSessionLogicTest {

    private val e: Instant = Instant.EPOCH
    private val today: LocalDate = LocalDate.of(2026, 12, 1)

    private fun animal(id: String, status: LifeStatus = LifeStatus.ALIVE, deleted: Boolean = false) = Animal(
        id = id, internalCode = id, sex = Sex.FEMALE, lifeStatus = status, lotId = "lot1",
        createdAt = e, updatedAt = e, deletedAt = if (deleted) e else null,
    )

    private fun treatment(
        id: String, animalId: String, date: LocalDate, name: String = "Oxy", deleted: Boolean = false,
    ) = Treatment(
        id, animalId, null, null, name, null, null, AdministrationRoute.INTRAMUSCULAR,
        date, 3, 7, 3, date.plusDays(7), date.plusDays(3), "Vét", null, null,
        e, e, if (deleted) e else null,
    )

    private fun vaccination(id: String, animalId: String, vaccine: String, date: LocalDate) =
        Vaccination(id, animalId, vaccine, date, "L42", null, "Éleveur", null, e, e, null)

    private fun ids(): () -> String {
        var seq = 0
        return { "gen-${seq++}" }
    }

    @Test
    fun treatmentPlan_fansOutPerAliveAnimal_preservingTemplate() {
        val template = treatment("template", "a1", today)
        val animals = listOf(animal("a1"), animal("a2"), animal("a3"))
        val plan = HealthSessionLogic.planTreatments(template, animals, emptyList(), e, ids())
        assertEquals(3, plan.toWrite.size)
        assertEquals(listOf("a1", "a2", "a3"), plan.toWrite.map { it.animalId })
        assertEquals(3, plan.toWrite.map { it.id }.distinct().size)
        val first = plan.toWrite.first()
        assertEquals("Oxy", first.medicationName)
        assertEquals(AdministrationRoute.INTRAMUSCULAR, first.route)
        assertEquals(3, first.durationDays)
        assertEquals("Vét", first.prescriber)
        assertNull(first.deletedAt)
    }

    @Test
    fun plan_excludesNonAliveAndDeleted() {
        val animals = listOf(
            animal("a1"), animal("a2", LifeStatus.DEAD), animal("a3", LifeStatus.SOLD), animal("a4", deleted = true),
        )
        val plan = HealthSessionLogic.planTreatments(treatment("t", "a1", today), animals, emptyList(), e, ids())
        assertEquals(listOf("a1"), plan.toWrite.map { it.animalId })
        assertEquals(listOf("a2", "a3", "a4"), plan.excluded)
    }

    @Test
    fun treatmentPlan_relaunchSkipsAlreadyDone() {
        val animals = listOf(animal("a1"), animal("a2"), animal("a3"))
        val existing = listOf(treatment("old1", "a1", today), treatment("old2", "a2", today, deleted = true))
        val plan = HealthSessionLogic.planTreatments(treatment("t", "a1", today), animals, existing, e, ids())
        assertEquals(listOf("a2", "a3"), plan.toWrite.map { it.animalId })
        assertEquals(listOf("a1"), plan.alreadyDone)
    }

    @Test
    fun treatmentPlan_differentDrugOrDate_isNotSkipped() {
        val animals = listOf(animal("a1"))
        val existing = listOf(treatment("old", "a1", today, name = "Ivermectine"))
        val sameDayOtherDrug = HealthSessionLogic.planTreatments(treatment("t", "a1", today), animals, existing, e, ids())
        assertEquals(1, sameDayOtherDrug.toWrite.size)
        val otherDay = HealthSessionLogic.planTreatments(
            treatment("t", "a1", today.minusDays(1)), animals, listOf(treatment("old", "a1", today)), e, ids(),
        )
        assertEquals(1, otherDay.toWrite.size)
    }

    @Test
    fun vaccinationPlan_dedupAndRelaunch() {
        val animals = listOf(animal("a1"), animal("a2"))
        val existing = listOf(vaccination("v1", "a1", "vac1", today))
        val plan = HealthSessionLogic.planVaccinations(vaccination("t", "a1", "vac1", today), animals, existing, e, ids())
        assertEquals(listOf("a2"), plan.toWrite.map { it.animalId })
        assertEquals(listOf("a1"), plan.alreadyDone)
        val otherVaccine = HealthSessionLogic.planVaccinations(vaccination("t", "a1", "vac2", today), animals, existing, e, ids())
        assertEquals(2, otherVaccine.toWrite.size)
    }

    @Test
    fun validation_blocksInvalidTemplates() {
        assertEquals(
            HealthSessionLogic.Block.EMPTY_NAME,
            HealthSessionLogic.validateTreatment(treatment("t", "a1", today, name = " "), today),
        )
        assertEquals(
            HealthSessionLogic.Block.INVALID_DURATION,
            HealthSessionLogic.validateTreatment(treatment("t", "a1", today).copy(durationDays = 0), today),
        )
        assertEquals(
            HealthSessionLogic.Block.INVALID_WITHDRAWAL,
            HealthSessionLogic.validateTreatment(treatment("t", "a1", today).copy(withdrawalMeatDays = -1), today),
        )
        assertEquals(
            HealthSessionLogic.Block.FUTURE_DATE,
            HealthSessionLogic.validateTreatment(treatment("t", "a1", today.plusDays(1)), today),
        )
        assertNull(HealthSessionLogic.validateTreatment(treatment("t", "a1", today), today))
        assertEquals(
            HealthSessionLogic.Block.FUTURE_DATE,
            HealthSessionLogic.validateVaccination(vaccination("v", "a1", "vac1", today.plusDays(1)), today),
        )
        assertNull(HealthSessionLogic.validateVaccination(vaccination("v", "a1", "vac1", today), today))
    }

    @Test
    fun summarize_partialFailureIsHonest() {
        val results = listOf<Pair<String, AppResult<*>>>(
            "a1" to AppResult.Success(treatment("t1", "a1", today)),
            "a2" to AppResult.Failure(appError("animal_not_alive", "error_animal_not_alive")),
            "a3" to AppResult.Success(treatment("t3", "a3", today)),
        )
        val outcome = HealthSessionLogic.summarize(results)
        assertEquals(listOf("a1", "a3"), outcome.succeeded)
        assertEquals("a2", outcome.failed.single().animalId)
        assertEquals("animal_not_alive", outcome.failed.single().errorCode)
        assertTrue(outcome.isPartial)
        assertFalse(outcome.isTotalFailure)
    }
}