package com.ovigest.feature.lambing

import com.ovigest.core.domain.model.Animal
import com.ovigest.core.domain.model.LambBirth
import com.ovigest.core.domain.model.LambOutcome
import com.ovigest.core.domain.model.LifeStatus
import com.ovigest.core.domain.model.Sex
import com.ovigest.core.domain.model.Vitality
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

/** Lots 2 & 3 — néonatalogie, édition des soins, gardes-fous de sevrage. */
class LambingCareLogicTest {

    private val e = Instant.EPOCH
    private val birth = LocalDate.of(2026, 11, 30)

    private fun animal(id: String, status: LifeStatus = LifeStatus.ALIVE, deleted: Boolean = false) =
        Animal(
            id = id, internalCode = id, sex = Sex.FEMALE, lifeStatus = status,
            createdAt = e, updatedAt = e, deletedAt = if (deleted) e else null,
        )

    private fun lamb(
        id: String,
        outcome: LambOutcome = LambOutcome.LIVE,
        vitality: Vitality? = null,
        colostrum: Boolean? = null,
        adoption: Boolean = false,
        artificial: Boolean = false,
        weaning: LocalDate? = null,
        death: LocalDate? = null,
        deleted: Boolean = false,
    ) = LambBirth(
        id = id, kindlingId = "k", outcome = outcome, vitality = vitality,
        colostrumReceived = colostrum, adoption = adoption, artificialRearing = artificial,
        weaningDate = weaning, deathDate = death,
        createdAt = e, updatedAt = e, deletedAt = if (deleted) e else null,
    )

    // ---- Mères adoptives ----
    @Test fun fosterCandidates_excludeBiologicalMother_deadAndDeleted() {
        val candidates = LambingCareLogic.fosterCandidates(
            listOf(animal("mother"), animal("f1"), animal("f2", LifeStatus.DEAD), animal("f3", deleted = true)),
            motherId = "mother",
        )
        assertEquals(listOf("f1"), candidates.map { it.id })
    }

    // ---- Garde-fous adoption ----
    @Test fun fosterError_notLiveOrNoAdoption_isNull() {
        assertNull(LambingCareLogic.fosterError(LambDraftUi(outcome = LambOutcome.STILLBORN, adoption = true), "m"))
        assertNull(LambingCareLogic.fosterError(LambDraftUi(adoption = false), "m"))
    }

    @Test fun fosterError_missingFoster_isRequired() {
        assertEquals("lambing_error_foster_required", LambingCareLogic.fosterError(LambDraftUi(adoption = true), "m"))
    }

    @Test fun fosterError_sameAsMother_isInvalid() {
        assertEquals(
            "lambing_error_foster_invalid",
            LambingCareLogic.fosterError(LambDraftUi(adoption = true, fosterMotherId = "m"), "m"),
        )
    }

    @Test fun fosterError_valid_isNull() {
        assertNull(LambingCareLogic.fosterError(LambDraftUi(adoption = true, fosterMotherId = "f1"), "m"))
    }

    @Test fun fosterError_overloadOnRecordedLamb() {
        assertEquals(
            "lambing_error_foster_required",
            LambingCareLogic.fosterError(LambOutcome.LIVE, adoption = true, fosterMotherId = null, motherId = "m"),
        )
        assertNull(LambingCareLogic.fosterError(LambOutcome.LIVE, adoption = true, fosterMotherId = "f1", motherId = "m"))
    }

    // ---- Normalisation saisie → domaine ----
    @Test fun toDraft_live_keepsNeonatalCare() {
        val draft = LambingCareLogic.toDraft(
            LambDraftUi(
                vitality = Vitality.WEAK, colostrumReceived = true, adoption = true,
                fosterMotherId = "f1", artificialRearing = true, notes = "  tétée assistée  ",
            ),
            birthWeightKg = 3.2,
        )
        assertEquals(Vitality.WEAK, draft.vitality)
        assertEquals(true, draft.colostrumReceived)
        assertTrue(draft.adoption)
        assertEquals("f1", draft.fosterMotherId)
        assertTrue(draft.artificialRearing)
        assertEquals("tétée assistée", draft.notes)
        assertEquals(3.2, draft.birthWeightKg!!, 1e-9)
    }

    @Test fun toDraft_stillborn_clearsNeonatalCare() {
        val draft = LambingCareLogic.toDraft(
            LambDraftUi(
                outcome = LambOutcome.STILLBORN, vitality = Vitality.CRITICAL, colostrumReceived = true,
                adoption = true, fosterMotherId = "f1", artificialRearing = true,
            ),
            birthWeightKg = null,
        )
        assertNull(draft.vitality)
        assertNull(draft.colostrumReceived)
        assertFalse(draft.adoption)
        assertNull(draft.fosterMotherId)
        assertFalse(draft.artificialRearing)
    }

    @Test fun toDraft_adoptionOff_dropsFoster_andBlankNotesBecomeNull() {
        val draft = LambingCareLogic.toDraft(LambDraftUi(adoption = false, fosterMotherId = "f1", notes = "   "), null)
        assertNull(draft.fosterMotherId)
        assertNull(draft.notes)
    }

    // ---- Édition post-naissance (lot 3) ----
    @Test fun applyCare_updatesCareOnly_andPreservesLifecycle() {
        val original = lamb("l1", weaning = birth.plusDays(70), death = null)
            .copy(birthWeightKg = 3.4, weaningWeightKg = 15.0, animalId = "a1")
        val edited = LambingCareLogic.applyCare(
            original, Vitality.VIGOROUS, colostrumReceived = true, adoption = true,
            fosterMotherId = "f1", artificialRearing = false, notes = "  relu  ",
        )
        assertEquals(Vitality.VIGOROUS, edited.vitality)
        assertEquals(true, edited.colostrumReceived)
        assertEquals("f1", edited.fosterMotherId)
        assertEquals("relu", edited.notes)
        assertEquals(original.id, edited.id)
        assertEquals(original.animalId, edited.animalId)
        assertEquals(original.birthWeightKg!!, edited.birthWeightKg!!, 1e-9)
        assertEquals(original.weaningDate, edited.weaningDate)
        assertEquals(original.weaningWeightKg!!, edited.weaningWeightKg!!, 1e-9)
        assertEquals(original.createdAt, edited.createdAt)
    }

    @Test fun applyCare_adoptionOff_dropsFoster() {
        val edited = LambingCareLogic.applyCare(
            lamb("l1"), null, null, adoption = false, fosterMotherId = "f1",
            artificialRearing = false, notes = "",
        )
        assertFalse(edited.adoption)
        assertNull(edited.fosterMotherId)
        assertNull(edited.notes)
    }

    @Test fun applyCare_notLive_clearsCare() {
        val edited = LambingCareLogic.applyCare(
            lamb("l1", outcome = LambOutcome.STILLBORN), Vitality.WEAK, true, true, "f1", true, "x",
        )
        assertNull(edited.vitality)
        assertNull(edited.colostrumReceived)
        assertFalse(edited.adoption)
        assertNull(edited.fosterMotherId)
        assertFalse(edited.artificialRearing)
    }

    // ---- Dates ----
    @Test fun deathBeforeBirth_isDetected() {
        assertTrue(LambingCareLogic.isDeathBeforeBirth(birth, birth.minusDays(1)))
        assertFalse(LambingCareLogic.isDeathBeforeBirth(birth, birth))
        assertFalse(LambingCareLogic.isDeathBeforeBirth(birth, birth.plusDays(3)))
    }

    @Test fun weaningBeforeBirth_isDetected() {
        assertTrue(LambingCareLogic.isWeaningBeforeBirth(birth, birth.minusDays(1)))
        assertFalse(LambingCareLogic.isWeaningBeforeBirth(birth, birth))
        assertFalse(LambingCareLogic.isWeaningBeforeBirth(birth, birth.plusDays(60)))
    }

    @Test fun weanableLambs_excludeWeanedDeadStillbornAndDeleted() {
        val list = listOf(
            lamb("ok"),
            lamb("weaned", weaning = birth.plusDays(60)),
            lamb("dead", death = birth.plusDays(2)),
            lamb("still", outcome = LambOutcome.STILLBORN),
            lamb("del", deleted = true),
        )
        assertEquals(listOf("ok"), LambingCareLogic.weanableLambs(list).map { it.id })
    }

    // ---- Bilan ----
    @Test fun summary_countsLiveOnly_andUnknownColostrumExcluded() {
        val summary = LambingCareLogic.summarize(
            listOf(
                lamb("l1", vitality = Vitality.VIGOROUS, colostrum = true, adoption = true),
                lamb("l2", vitality = Vitality.CRITICAL, colostrum = false, artificial = true),
                lamb("l3"),
                lamb("l4", outcome = LambOutcome.STILLBORN, vitality = Vitality.CRITICAL, colostrum = true),
                lamb("l5", vitality = Vitality.WEAK, deleted = true),
            ),
        )
        assertEquals(3, summary.liveCount)
        assertEquals(1, summary.vigorous)
        assertEquals(0, summary.weak)
        assertEquals(1, summary.critical)
        assertEquals(2, summary.vitalityKnown)
        assertEquals(1, summary.colostrumYes)
        assertEquals(2, summary.colostrumKnown)
        assertEquals(1, summary.adoptions)
        assertEquals(1, summary.artificialRearing)
    }

    @Test fun summary_empty_isAllZero() {
        assertEquals(NeonatalSummary(), LambingCareLogic.summarize(emptyList()))
    }
}