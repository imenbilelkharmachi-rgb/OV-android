package com.ovigest.core.domain.model

import java.time.Instant

/** Catégories d'interlocuteurs professionnels de l'éleveur. */
enum class ContactCategory { VETERINARIAN, ADVISOR, SUPPLIER, BUYER, LABORATORY, COOPERATIVE, OTHER }

/** Canal d'un échange consigné. SHARE = partage externe préparé via le sélecteur Android. */
enum class ExchangeChannel { CALL, VISIT, SMS, EMAIL, MESSAGING, SHARE, NOTE }

/** Nature d'un média capturé/importé dans le stockage privé du module. */
enum class CommMediaKind { PHOTO, VIDEO, AUDIO, DOCUMENT }

/** Interlocuteur (vétérinaire, conseiller, acheteur…). Données locales à l'appareil (v1, non synchronisées). */
data class Contact(
    val id: String,
    val name: String,
    val category: ContactCategory,
    val phone: String? = null,
    val email: String? = null,
    val organization: String? = null,
    val notes: String? = null,
    val createdAt: Instant,
    val updatedAt: Instant,
    val deletedAt: Instant? = null,
)

/** Échange consigné dans le journal (appel, visite, message, partage…). */
data class Exchange(
    val id: String,
    val contactId: String? = null,
    val channel: ExchangeChannel,
    val subject: String,
    val notes: String? = null,
    val animalIds: List<String> = emptyList(),
    val date: Instant,
    val createdAt: Instant,
    val deletedAt: Instant? = null,
)

/** Média privé du module. [fileName] est relatif à filesDir/communication/media. */
data class CommMedia(
    val id: String,
    val fileName: String,
    val mimeType: String,
    val kind: CommMediaKind,
    val sizeBytes: Long,
    val caption: String? = null,
    val animalId: String? = null,
    val contactId: String? = null,
    val exchangeId: String? = null,
    val createdAt: Instant,
    val deletedAt: Instant? = null,
)