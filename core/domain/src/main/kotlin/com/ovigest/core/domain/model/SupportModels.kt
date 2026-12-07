package com.ovigest.core.domain.model

import java.time.Instant
import java.time.LocalDate

/** Pièce jointe copiée dans le stockage privé ; intégrité vérifiée par SHA-256. */
data class Attachment(
    val id: String,
    val ownerType: String,
    val ownerId: String,
    val kind: AttachmentKind,
    val fileName: String,
    val relativePath: String,
    val mimeType: String? = null,
    val sizeBytes: Long,
    val sha256: String,
    val createdAt: Instant,
    val updatedAt: Instant,
    val deletedAt: Instant? = null,
)

/** Journal chronologique métier (historique de la fiche animal, événements lot…). */
data class FarmEvent(
    val id: String,
    val kind: EventKind,
    val eventDate: Instant,
    val title: String,
    val details: String? = null,
    val animalId: String? = null,
    val lotId: String? = null,
    val sourceType: String? = null,
    val sourceId: String? = null,
    val createdAt: Instant,
    val updatedAt: Instant,
    val deletedAt: Instant? = null,
)

data class Alert(
    val id: String,
    val domain: AlertDomain,
    val severity: AlertSeverity,
    val status: AlertStatus = AlertStatus.ACTIVE,
    val title: String,
    val message: String? = null,
    val animalId: String? = null,
    val sourceType: String? = null,
    val sourceId: String? = null,
    val dueDate: LocalDate? = null,
    val resolvedAt: Instant? = null,
    val createdAt: Instant,
    val updatedAt: Instant,
    val deletedAt: Instant? = null,
)