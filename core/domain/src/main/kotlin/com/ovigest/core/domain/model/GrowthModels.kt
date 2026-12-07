package com.ovigest.core.domain.model

import java.time.Instant
import java.time.LocalDate

/** Pesée individuelle (animalId) ou collective (lotId). [kind] distingue mesuré/estimé. */
data class Weighing(
    val id: String,
    val animalId: String? = null,
    val lotId: String? = null,
    val weighingDate: LocalDate,
    val weightKg: Double,
    val kind: WeightKind = WeightKind.MEASURED,
    val stage: WeightStage = WeightStage.OTHER,
    val notes: String? = null,
    val createdAt: Instant,
    val updatedAt: Instant,
    val deletedAt: Instant? = null,
)

/** Objectif de poids par race/sexe/âge (référence, ni mesuré ni estimé au sens animal). */
data class GrowthTarget(
    val id: String,
    val breedId: String? = null,
    val sex: Sex? = null,
    val ageDays: Int,
    val targetWeightKg: Double,
    val notes: String? = null,
    val createdAt: Instant,
    val updatedAt: Instant,
    val deletedAt: Instant? = null,
)