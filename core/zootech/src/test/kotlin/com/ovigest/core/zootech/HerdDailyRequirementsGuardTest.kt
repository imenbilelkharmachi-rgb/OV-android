package com.ovigest.core.zootech

import com.ovigest.core.domain.model.*
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant
import kotlin.math.pow

/**
 * CORRECTIF F1 (audit 9eabc6f) — garde du repli « poids de naissance » dans
 * [DashboardDomainMetrics.herdDailyRequirements].
 *
 * Règle vérifiée : un adulte sans pesée n'est JAMAIS estimé à son poids de naissance
 * (3–5 kg) ; le repli n'est autorisé que pour LAMB / EWE_LAMB / RAM_LAMB. Les poids
 * non finis (NaN, infini) ou non strictement positifs sont exclus (jamais de besoin NaN).
 *
 * Constantes de référence (NutritionRequirements, statut OPEN) :
 *  - CMS = 2,5 % du poids vif  → 50 kg → 1,25 kg MS/j ; 4 kg → 0,10 kg MS/j ;
 *  - entretien ME = 0,45 MJ/kg^0,75/j.
 * Exécution : ./gradlew :core:zootech:test
 */
class HerdDailyRequirementsGuardTest {

    private val epoch = Instant.EPOCH

    private fun animal(
        id: String,
        category: AnimalCategory,
        birthWeight: Double? = null,
        lifeStatus: LifeStatus = LifeStatus.ALIVE,
        deletedAt: Instant? = null,
    ) = Animal(
        id = id,
        internalCode = id,
        sex = Sex.FEMALE,
        birthWeightKg = birthWeight,
        category = category,
        physiologicalStatus = PhysiologicalStatus.OPEN,
        lifeStatus = lifeStatus,
        createdAt = epoch,
        updatedAt = epoch,
        deletedAt = deletedAt,
    )

    @Test fun adultWithoutWeighing_neverEstimatedAtBirthWeight() {
        val ewe = animal("e1", AnimalCategory.BREEDING_EWE, birthWeight = 4.0)
        val req = DashboardDomainMetrics.herdDailyRequirements(listOf(ewe), emptyMap())
        assertEquals(1, req.eligibleCount)
        assertEquals(0, req.sampleSize)
        assertEquals(0.0, req.dailyDmKg, 1e-9)
        assertEquals(0.0, req.dailyMeMj, 1e-9)
    }

    @Test fun youngCategories_birthWeightFallbackAllowed() {
        val young = listOf(
            animal("l1", AnimalCategory.LAMB, birthWeight = 4.0),
            animal("l2", AnimalCategory.EWE_LAMB, birthWeight = 4.0),
            animal("l3", AnimalCategory.RAM_LAMB, birthWeight = 4.0),
        )
        val req = DashboardDomainMetrics.herdDailyRequirements(young, emptyMap())
        assertEquals(3, req.eligibleCount)
        assertEquals(3, req.sampleSize)
        assertEquals(0.3, req.dailyDmKg, 1e-9) // 3 × (4 kg × 2,5 %)
    }

    @Test fun weighedAdult_includedWithMeasuredWeight() {
        val ewe = animal("e1", AnimalCategory.BREEDING_EWE, birthWeight = 4.0)
        val req = DashboardDomainMetrics.herdDailyRequirements(listOf(ewe), mapOf("e1" to 50.0))
        assertEquals(1, req.sampleSize)
        assertEquals(1.25, req.dailyDmKg, 1e-9)
        assertEquals(0.45 * 50.0.pow(0.75), req.dailyMeMj, 1e-9)
    }

    @Test fun growingCategoryWithoutWeighing_excluded() {
        val grower = animal("g1", AnimalCategory.GROWING, birthWeight = 4.0)
        val req = DashboardDomainMetrics.herdDailyRequirements(listOf(grower), emptyMap())
        assertEquals(1, req.eligibleCount)
        assertEquals(0, req.sampleSize)
    }

    @Test fun mixedHerd_honestCountsAndSums() {
        val animals = listOf(
            animal("e1", AnimalCategory.BREEDING_EWE, birthWeight = 4.0),          // pesée 50 kg → inclus
            animal("e2", AnimalCategory.BREEDING_EWE, birthWeight = 4.0),          // adulte sans pesée → exclu
            animal("l1", AnimalCategory.LAMB, birthWeight = 4.0),                  // jeune → repli autorisé
            animal("d1", AnimalCategory.BREEDING_EWE, lifeStatus = LifeStatus.DEAD), // mort → hors périmètre
            animal("x1", AnimalCategory.LAMB, birthWeight = 4.0, deletedAt = epoch), // supprimé → hors périmètre
        )
        val req = DashboardDomainMetrics.herdDailyRequirements(animals, mapOf("e1" to 50.0))
        assertEquals(3, req.eligibleCount)
        assertEquals(2, req.sampleSize)
        assertEquals(1.35, req.dailyDmKg, 1e-9) // 1,25 + 0,10
    }

    @Test fun nonFiniteOrNonPositiveWeights_excluded() {
        val animals = listOf(
            animal("a1", AnimalCategory.BREEDING_EWE),
            animal("a2", AnimalCategory.BREEDING_EWE),
            animal("a3", AnimalCategory.BREEDING_EWE),
            animal("a4", AnimalCategory.BREEDING_EWE),
        )
        val weights = mapOf(
            "a1" to Double.NaN,
            "a2" to Double.POSITIVE_INFINITY,
            "a3" to 0.0,
            "a4" to -5.0,
        )
        val req = DashboardDomainMetrics.herdDailyRequirements(animals, weights)
        assertEquals(4, req.eligibleCount)
        assertEquals(0, req.sampleSize)
        assertEquals(0.0, req.dailyDmKg, 1e-9)
        assertEquals(0.0, req.dailyMeMj, 1e-9)
    }
}