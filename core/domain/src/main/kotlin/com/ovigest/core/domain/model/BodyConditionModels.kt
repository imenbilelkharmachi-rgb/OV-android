package com.ovigest.core.domain.model

import java.time.Instant
import java.time.LocalDate

/**
 * LOT G4 — Note d'État Corporel (NEC / BCS) d'un animal, échelle 0–5 (quart de point recommandé).
 *
 * Indicateur terrain de référence des réserves corporelles (palpation lombaire), complémentaire
 * du poids : il pilote le flushing, la fin de gestation, le sevrage et l'état des béliers.
 * Le wiki de l'application (nutrition/body-condition) recommande de noter PAR LOT à chaque
 * manipulation (lutte, échographie, sevrage) : [lotId] trace la session de notation quand elle
 * a lieu, sans dupliquer la notion de lot (aucune moyenne de lot stockée : une note = un animal).
 *
 * Suppression LOGIQUE (deletedAt) : les tombstones alimentent la synchronisation, comme toutes
 * les entités métier. Aucune valeur inventée : une note absente reste absente (« — » à l'affichage).
 */
data class BodyConditionScore(
    val id: String,
    val animalId: String,
    val lotId: String? = null,
    val scoreDate: LocalDate,
    /** NEC sur l'échelle 0–5 (finie, bornée). Quarter-point (0,25) recommandé à la saisie. */
    val score: Double,
    val notes: String? = null,
    val createdAt: Instant,
    val updatedAt: Instant,
    val deletedAt: Instant? = null,
)