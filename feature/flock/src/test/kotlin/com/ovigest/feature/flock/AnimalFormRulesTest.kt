package com.ovigest.feature.flock

import com.ovigest.core.domain.model.Animal
import com.ovigest.core.domain.model.AnimalCategory
import com.ovigest.core.domain.model.LifeStatus
import com.ovigest.core.domain.model.PhysiologicalStatus
import com.ovigest.core.domain.model.Sex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

class AnimalFormRulesTest {

    private fun animal(
        id: String,
        sex: Sex = Sex.FEMALE,
        birth: LocalDate? = null,
        lifeStatus: LifeStatus = LifeStatus.ALIVE,
    ) = Animal(
        id = id, internalCode = id, sex = sex, birthDate = birth, lifeStatus = lifeStatus,
        createdAt = Instant.EPOCH, updatedAt = Instant.EPOCH,
    )

    // ---- Sexe ↔ catégorie ----

    @Test
    fun categoriesFor_excludesOppositeSexCategories() {
        assertFalse(AnimalCategory.RAM in AnimalFormRules.categoriesFor(Sex.FEMALE))
        assertFalse(AnimalCategory.BREEDING_EWE in AnimalFormRules.categoriesFor(Sex.MALE))
        assertEquals(AnimalCategory.entries.toList(), AnimalFormRules.categoriesFor(Sex.UNKNOWN))
    }

    @Test
    fun adjustCategory_mapsOppositePairs_keepsCompatible() {
        assertEquals(AnimalCategory.RAM, AnimalFormRules.adjustCategory(Sex.MALE, AnimalCategory.BREEDING_EWE))
        assertEquals(AnimalCategory.BREEDING_EWE, AnimalFormRules.adjustCategory(Sex.FEMALE, AnimalCategory.RAM))
        assertEquals(AnimalCategory.RAM_LAMB, AnimalFormRules.adjustCategory(Sex.MALE, AnimalCategory.EWE_LAMB))
        assertEquals(AnimalCategory.EWE_LAMB, AnimalFormRules.adjustCategory(Sex.FEMALE, AnimalCategory.RAM_LAMB))
        assertEquals(AnimalCategory.LAMB, AnimalFormRules.adjustCategory(Sex.MALE, AnimalCategory.LAMB))
        assertEquals(AnimalCategory.RAM, AnimalFormRules.adjustCategory(Sex.UNKNOWN, AnimalCategory.RAM))
    }

    // ---- Sexe ↔ physiologie ----

    @Test
    fun physioStatusesFor_maleExcludesFemaleOnlyStates() {
        val male = AnimalFormRules.physioStatusesFor(Sex.MALE)
        assertFalse(PhysiologicalStatus.PREGNANT in male)
        assertFalse(PhysiologicalStatus.LACTATING in male)
        assertFalse(PhysiologicalStatus.DRY in male)
        assertTrue(PhysiologicalStatus.PREGNANT in AnimalFormRules.physioStatusesFor(Sex.FEMALE))
        assertTrue(PhysiologicalStatus.PREGNANT in AnimalFormRules.physioStatusesFor(Sex.UNKNOWN))
    }

    @Test
    fun adjustPhysio_deterministicFallbackByCategory() {
        assertEquals(
            PhysiologicalStatus.RESTING,
            AnimalFormRules.adjustPhysio(Sex.MALE, AnimalCategory.RAM, PhysiologicalStatus.PREGNANT),
        )
        assertEquals(
            PhysiologicalStatus.GROWING,
            AnimalFormRules.adjustPhysio(Sex.MALE, AnimalCategory.GROWING, PhysiologicalStatus.LACTATING),
        )
        assertEquals(
            PhysiologicalStatus.FATTENING,
            AnimalFormRules.adjustPhysio(Sex.MALE, AnimalCategory.FATTENING, PhysiologicalStatus.DRY),
        )
        assertEquals(
            PhysiologicalStatus.PREGNANT,
            AnimalFormRules.adjustPhysio(Sex.FEMALE, AnimalCategory.BREEDING_EWE, PhysiologicalStatus.PREGNANT),
        )
    }

    // ---- Candidats parents ----

    @Test
    fun eligibleParents_selfExcluded_unknownSexIncluded_deadIncluded() {
        val child = LocalDate.of(2026, 1, 1)
        val animals = listOf(
            animal("self", sex = Sex.FEMALE, birth = LocalDate.of(2020, 1, 1)),
            animal("mother", sex = Sex.FEMALE, birth = LocalDate.of(2020, 1, 1)),
            animal("unknown", sex = Sex.UNKNOWN, birth = LocalDate.of(2020, 1, 1)),
            animal("deadMother", sex = Sex.FEMALE, birth = LocalDate.of(2020, 1, 1), lifeStatus = LifeStatus.DEAD),
            animal("ram", sex = Sex.MALE, birth = LocalDate.of(2020, 1, 1)),
        )
        val result = AnimalFormRules.eligibleParents(animals, Sex.FEMALE, "self", child)
        assertEquals(listOf("mother", "unknown", "deadMother"), result.map { it.id })
    }

    @Test
    fun eligibleParents_youngerOrSameDayExcluded_unknownBirthKept() {
        val child = LocalDate.of(2026, 1, 1)
        val animals = listOf(
            animal("younger", birth = LocalDate.of(2026, 2, 1)),
            animal("sameDay", birth = child),
            animal("noBirth", birth = null),
            animal("older", birth = LocalDate.of(2020, 1, 1)),
        )
        val result = AnimalFormRules.eligibleParents(animals, Sex.FEMALE, null, child)
        assertEquals(listOf("noBirth", "older"), result.map { it.id })
        assertEquals(4, AnimalFormRules.eligibleParents(animals, Sex.FEMALE, null, null).size)
    }

    // ---- Suggestion de code ----

    @Test
    fun nextInternalCode_emptyStartsAtOne() {
        assertEquals("OV-0001", AnimalFormRules.nextInternalCode(emptyList()))
        assertEquals("OV-0001", AnimalFormRules.nextInternalCode(listOf("A-12", "BREBIS-7")))
    }

    @Test
    fun nextInternalCode_maxPlusOne_caseInsensitive() {
        assertEquals("OV-0008", AnimalFormRules.nextInternalCode(listOf("OV-0007", "ov-0003")))
    }

    @Test
    fun nextInternalCode_skipsCollisionsWithAnyExistingCode() {
        assertEquals(
            "OV-0010",
            AnimalFormRules.nextInternalCode(listOf("OV-0007", "OV-0008", "ov-0009")),
        )
    }

    // ---- Saisies numériques ----

    @Test
    fun parsePositiveWeight_commaAccepted_nonFiniteRejected() {
        assertEquals(3.5, AnimalFormRules.parsePositiveWeight("3,5")!!, 1e-9)
        assertNull(AnimalFormRules.parsePositiveWeight("Infinity"))
        assertNull(AnimalFormRules.parsePositiveWeight("1e999"))
        assertNull(AnimalFormRules.parsePositiveWeight("-2"))
        assertNull(AnimalFormRules.parsePositiveWeight("0"))
        assertNull(AnimalFormRules.parsePositiveWeight("  "))
        assertNull(AnimalFormRules.parsePositiveWeight("abc"))
    }

    @Test
    fun isCapacityValid_blankOrNonNegativeIntegerOnly() {
        assertTrue(AnimalFormRules.isCapacityValid(""))
        assertTrue(AnimalFormRules.isCapacityValid("0"))
        assertTrue(AnimalFormRules.isCapacityValid(" 12 "))
        assertFalse(AnimalFormRules.isCapacityValid("-1"))
        assertFalse(AnimalFormRules.isCapacityValid("abc"))
        assertFalse(AnimalFormRules.isCapacityValid("2.5"))
    }

    // ---- Gardes de cohérence ----

    @Test
    fun parentBirthError_youngerOrSameDayParentRejected() {
        val child = LocalDate.of(2026, 1, 1)
        val younger = animal("m", birth = LocalDate.of(2026, 1, 2))
        val sameDay = animal("f", birth = child)
        val older = animal("ok", birth = LocalDate.of(2020, 1, 1))
        assertEquals("flock_error_parent_younger", AnimalFormRules.parentBirthError(child, younger, null))
        assertEquals("flock_error_parent_younger", AnimalFormRules.parentBirthError(child, null, sameDay))
        assertNull(AnimalFormRules.parentBirthError(child, older, older))
        assertNull(AnimalFormRules.parentBirthError(child, animal("nb", birth = null), null))
        assertNull(AnimalFormRules.parentBirthError(null, younger, younger))
    }

    @Test
    fun consistencyErrorKey_detectsIncompatibilities() {
        assertEquals(
            "flock_error_sex_category",
            AnimalFormRules.consistencyErrorKey(Sex.FEMALE, AnimalCategory.RAM, PhysiologicalStatus.OPEN),
        )
        assertEquals(
            "flock_error_physio_sex",
            AnimalFormRules.consistencyErrorKey(Sex.MALE, AnimalCategory.RAM, PhysiologicalStatus.PREGNANT),
        )
        assertNull(
            AnimalFormRules.consistencyErrorKey(Sex.FEMALE, AnimalCategory.BREEDING_EWE, PhysiologicalStatus.PREGNANT),
        )
        assertNull(
            AnimalFormRules.consistencyErrorKey(Sex.UNKNOWN, AnimalCategory.RAM, PhysiologicalStatus.PREGNANT),
        )
    }
}