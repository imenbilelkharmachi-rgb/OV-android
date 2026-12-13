package com.ovigest.core.domain.model

import java.time.Instant

/**
 * LOT RESSOURCES — ressource externe conservée dans la bibliothèque de l'exploitation.
 *
 * - LINK / VIDEO : adresse http/https (VIDEO = lien YouTube détecté) ;
 * - PLACE : coordonnées GPS partagées depuis Maps / OSM / Waze ou saisies ;
 * - NOTE : texte libre partagé (corps d'e-mail, message…).
 *
 * Les FICHIERS binaires (photos, PDF…) ne sont PAS stockés ici : ils réutilisent la
 * table `attachments` existante (copie privée + SHA-256 + sync + sauvegarde déjà câblés).
 *
 * Association optionnelle à un métier via [ownerType]/[ownerId] (EntityTypes.ANIMAL,
 * LOT, LOCATION, TaskEntityTypes.PLAN). null = ressource générale de l'exploitation.
 * Suppression LOGIQUE (deletedAt) : les tombstones alimentent la synchronisation.
 */
enum class ResourceKind { LINK, VIDEO, PLACE, NOTE }

data class Resource(
    val id: String,
    val kind: ResourceKind,
    val title: String,
    val url: String? = null,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val note: String? = null,
    val ownerType: String? = null,
    val ownerId: String? = null,
    val createdAt: Instant,
    val updatedAt: Instant,
    val deletedAt: Instant? = null,
)