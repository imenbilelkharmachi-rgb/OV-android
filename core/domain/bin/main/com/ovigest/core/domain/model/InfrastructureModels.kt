package com.ovigest.core.domain.model

import java.time.Instant
import java.time.LocalDate

/** Équipement d'élevage (abreuvoir, mangeoire, bascule…), rattaché à un emplacement. */
data class Equipment(
    val id: String,
    val name: String,
    val kind: EquipmentKind = EquipmentKind.OTHER,
    val locationId: String? = null,
    val serialNumber: String? = null,
    val purchaseDate: LocalDate? = null,
    val purchaseCost: Double? = null,
    val notes: String? = null,
    val createdAt: Instant,
    val updatedAt: Instant,
    val deletedAt: Instant? = null,
)

/**
 * Tâche de maintenance planifiée. La complétion peut générer une dépense
 * (transaction MAINTENANCE) dans la MÊME transaction Room que la mise à jour du statut.
 */
data class MaintenanceTask(
    val id: String,
    val title: String,
    val equipmentId: String? = null,
    val locationId: String? = null,
    val dueDate: LocalDate,
    val status: MaintenanceStatus = MaintenanceStatus.PLANNED,
    val completedDate: LocalDate? = null,
    val cost: Double? = null,
    val transactionId: String? = null,
    val notes: String? = null,
    val createdAt: Instant,
    val updatedAt: Instant,
    val deletedAt: Instant? = null,
)