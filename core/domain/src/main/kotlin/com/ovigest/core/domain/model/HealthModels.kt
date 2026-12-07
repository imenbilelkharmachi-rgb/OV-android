package com.ovigest.core.domain.model

import java.time.Instant
import java.time.LocalDate

/**
 * Dossier sanitaire. L'app stocke observations/protocoles validés par vétérinaire ;
 * elle ne génère JAMAIS de prescription obligatoire.
 */
data class HealthRecord(
    val id: String,
    val animalId: String,
    val recordDate: LocalDate,
    val type: HealthRecordType,
    val symptoms: List<String> = emptyList(),
    val diagnosis: String? = null,
    val veterinarian: String? = null,
    val notes: String? = null,
    val createdAt: Instant,
    val updatedAt: Instant,
    val deletedAt: Instant? = null,
)

/** Traitement saisi (non imposé). Délais d'attente viande/lait → dates CALCULÉES + alerte. */
data class Treatment(
    val id: String,
    val animalId: String,
    val healthRecordId: String? = null,
    val medicationId: String? = null,
    val medicationName: String,
    val doseAmount: Double? = null,
    val doseUnit: String? = null,
    val route: AdministrationRoute? = null,
    val startDate: LocalDate,
    val durationDays: Int? = null,
    val withdrawalMeatDays: Int? = null,
    val withdrawalMilkDays: Int? = null,
    val withdrawalMeatUntil: LocalDate? = null,
    val withdrawalMilkUntil: LocalDate? = null,
    val prescribedBy: String? = null,
    val protocolRef: String? = null,
    val notes: String? = null,
    val createdAt: Instant,
    val updatedAt: Instant,
    val deletedAt: Instant? = null,
)

data class Medication(
    val id: String,
    val name: String,
    val activeIngredient: String? = null,
    val defaultWithdrawalMeatDays: Int? = null,
    val defaultWithdrawalMilkDays: Int? = null,
    val unit: String? = null,
    val notes: String? = null,
    val createdAt: Instant,
    val updatedAt: Instant,
    val deletedAt: Instant? = null,
)

data class Vaccine(
    val id: String,
    val name: String,
    val disease: String,
    val revaccinationDays: Int? = null,
    val notes: String? = null,
    val createdAt: Instant,
    val updatedAt: Instant,
    val deletedAt: Instant? = null,
)

data class Vaccination(
    val id: String,
    val animalId: String,
    val vaccineId: String,
    val vaccinationDate: LocalDate,
    val batchNumber: String? = null,
    val nextDueDate: LocalDate? = null,
    val administeredBy: String? = null,
    val notes: String? = null,
    val createdAt: Instant,
    val updatedAt: Instant,
    val deletedAt: Instant? = null,
)

/** OPG/FEC (œufs par gramme) + score FAMACHA (1–5). */
data class CoprologyTest(
    val id: String,
    val animalId: String,
    val testDate: LocalDate,
    val epg: Int? = null,
    val method: String? = null,
    val famachaScore: Int? = null,
    val notes: String? = null,
    val createdAt: Instant,
    val updatedAt: Instant,
    val deletedAt: Instant? = null,
)

data class Quarantine(
    val id: String,
    val animalId: String,
    val locationId: String? = null,
    val startDate: LocalDate,
    val plannedEndDate: LocalDate? = null,
    val actualEndDate: LocalDate? = null,
    val status: QuarantineStatus = QuarantineStatus.ACTIVE,
    val reason: String? = null,
    val notes: String? = null,
    val createdAt: Instant,
    val updatedAt: Instant,
    val deletedAt: Instant? = null,
)