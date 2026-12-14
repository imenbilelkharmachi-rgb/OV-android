package com.ovigest.core.domain.model

import java.time.Instant
import java.time.LocalDate

/** Race ovine : durée de gestation moyenne configurable (jours), utilisée pour la date prévisionnelle de mise bas. */
data class Breed(
    val id: String,
    val name: String,
    val origin: String? = null,
    val species: Species = Species.SHEEP,
    val gestationLengthDays: Int = 150,
    val notes: String? = null,
    val isPreloaded: Boolean = false,
    val createdAt: Instant,
    val updatedAt: Instant,
    val deletedAt: Instant? = null,
)

/** Animal individuel. Identification : UUID interne + code interne + boucle + RFID + QR. */
data class Animal(
    val id: String,
    val internalCode: String,
    val earTag: String? = null,
    val rfidCode: String? = null,
    val qrCode: String? = null,
    val species: Species = Species.SHEEP,
    val breedId: String? = null,
    val sex: Sex = Sex.UNKNOWN,
    val birthDate: LocalDate? = null,
    val birthWeightKg: Double? = null,
    val category: AnimalCategory = AnimalCategory.LAMB,
    val physiologicalStatus: PhysiologicalStatus = PhysiologicalStatus.OPEN,
    val lifeStatus: LifeStatus = LifeStatus.ALIVE,
    val motherId: String? = null,
    val fatherId: String? = null,
    val lotId: String? = null,
    val locationId: String? = null,
    val notes: String? = null,
    val createdAt: Instant,
    val updatedAt: Instant,
    val deletedAt: Instant? = null,
)

/** Nom localisé ou alternatif d'un animal (recherche multilingue). */
data class AnimalName(
    val id: String,
    val animalId: String,
    val language: String,
    val name: String,
    val isPrimary: Boolean = false,
    val createdAt: Instant,
    val updatedAt: Instant,
    val deletedAt: Instant? = null,
)

data class Lot(
    val id: String,
    val name: String,
    val purpose: LotPurpose = LotPurpose.MIXED,
    val locationId: String? = null,
    val capacity: Int? = null,
    val notes: String? = null,
    val createdAt: Instant,
    val updatedAt: Instant,
    val deletedAt: Instant? = null,
)

/** Emplacement physique (bergerie, case, quarantaine, agnelage, stockage). */
data class FarmLocation(
    val id: String,
    val name: String,
    val kind: LocationKind = LocationKind.PEN,
    val parentId: String? = null,
    val capacity: Int? = null,
    val notes: String? = null,
    val createdAt: Instant,
    val updatedAt: Instant,
    val deletedAt: Instant? = null,
)

/** Historique immuable des transferts entre lots. */
data class AnimalLotHistory(
    val id: String,
    val animalId: String,
    val fromLotId: String? = null,
    val toLotId: String? = null,
    val movedAt: Instant,
    val reason: String? = null,
    val createdAt: Instant,
    val updatedAt: Instant,
    val deletedAt: Instant? = null,
)

/**
 * Maillon de généalogie : projection légère (id, code, parents).
 * Inclut les animaux supprimés logiquement pour ne jamais casser une lignée.
 */
data class PedigreeLink(
    val id: String,
    val code: String,
    val motherId: String?,
    val fatherId: String?,
)

/**
 * LOT SORTIES Cheptel — sortie NON COMMERCIALE datée et documentée d'un animal
 * (mortalité, réforme, perte). Complète le trou fonctionnel vérifié : la bascule
 * lifeStatus seule ne portait ni date métier ni cause ni événement.
 *
 * Règles (appliquées par FlockRepository.recordExit / undoExit, lot suivant) :
 *  - une seule sortie ACTIVE par animal (deletedAt == null) ;
 *  - [kind] impose le LifeStatus de l'animal : DEATH → DEAD, CULLING → CULLED, LOSS → LOST ;
 *  - [exitDate] non future, postérieure ou égale à la naissance si connue ;
 *  - annulation = suppression LOGIQUE (tombstone) + retour ALIVE, jamais un DELETE physique ;
 *  - les ventes restent dans economics (recordAnimalSale) : ce registre ne les duplique pas ;
 *  - aucune valorisation monétaire stockée ici (l'argent appartient au module Économie).
 */
data class AnimalExit(
    val id: String,
    val animalId: String,
    val kind: ExitKind,
    val exitDate: LocalDate,
    val cause: ExitCause? = null,
    val notes: String? = null,
    val createdAt: Instant,
    val updatedAt: Instant,
    val deletedAt: Instant? = null,
)