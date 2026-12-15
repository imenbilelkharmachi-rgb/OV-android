package com.ovigest.core.common.id

import java.util.UUID

/** UUID v4 pour les entités métier créées par l'utilisateur. */
fun newUuid(): String = UUID.randomUUID().toString()

/**
 * UUID v3 déterministe pour les données de référence préchargées (races, aliments).
 * Deux appareils produisent les mêmes identifiants → sync sans doublons.
 */
fun referenceUuid(namespace: String, naturalKey: String): String =
    UUID.nameUUIDFromBytes("$namespace:$naturalKey".toByteArray(Charsets.UTF_8)).toString()

/** Types d'entités utilisés par le changelog, les événements, pièces jointes et conflits. */
object EntityTypes {
    const val ANIMAL = "animal"
    const val ANIMAL_NAME = "animal_name"
    const val BREED = "breed"
    const val LOT = "lot"
    const val ANIMAL_LOT_HISTORY = "animal_lot_history"

    /**
     * LOT SORTIES Cheptel — registre des sorties non commerciales (mortalité, réforme, perte).
     * Identifiant STABLE (contrat sync) : sera mappé vers la table `animal_exits` par
     * SyncEntityRegistry et rattaché au domaine FLOCK de BackupTables (lots suivants).
     * Les ventes restent portées par TRANSACTION + ANIMAL (recordAnimalSale) : aucune duplication.
     */
    const val ANIMAL_EXIT = "animal_exit"

    const val LOCATION = "location"
    const val MATING_CAMPAIGN = "mating_campaign"
    const val MATING = "mating"
    const val PREGNANCY_CHECK = "pregnancy_check"
    const val KINDLING = "kindling"
    const val LAMB = "lamb"
    const val HEAT = "heat"
    const val WEIGHING = "weighing"
    const val GROWTH_TARGET = "growth_target"

    /**
     * LOT G4 — note d'état corporel (NEC). Identifiant STABLE (contrat sync) : mappé vers la
     * table `body_condition_scores` par SyncEntityRegistry et rattaché au domaine GROWTH de
     * BackupTables. Les pesées restent portées par WEIGHING : aucune duplication fonctionnelle.
     */
    const val BODY_CONDITION_SCORE = "body_condition_score"

    const val HEALTH_RECORD = "health_record"
    const val TREATMENT = "treatment"
    const val MEDICATION = "medication"
    const val VACCINE = "vaccine"
    const val VACCINATION = "vaccination"
    const val COPROLOGY_TEST = "coprology_test"
    const val QUARANTINE = "quarantine"
    const val FEEDSTUFF = "feedstuff"
    const val FEED_STOCK = "feed_stock"
    const val FEED_STOCK_MOVEMENT = "feed_stock_movement"
    const val RATION = "ration"
    const val RATION_INGREDIENT = "ration_ingredient"
    const val FEED_DISTRIBUTION = "feed_distribution"
    const val SHEARING_RECORD = "shearing_record"
    const val MILK_RECORD = "milk_record"

    /** LOT FINAL Production — registre des livraisons de lait. Identifiant STABLE (contrat sync). */
    const val MILK_DELIVERY = "milk_delivery"

    const val TRANSACTION = "transaction"
    const val PARTNER = "partner"
    const val ATTACHMENT = "attachment"
    const val EVENT = "event"
    const val ALERT = "alert"

    /** LOT RESSOURCES — ressource externe (lien, vidéo, lieu GPS, note). Identifiant STABLE (contrat sync). */
    const val RESOURCE = "resource"

    /**
     * LOT RESSOURCES — propriétaire « exploitation entière » des pièces jointes générales
     * (fichiers partagés vers OVIGEST sans association précise). La table attachments n'a
     * aucune clé étrangère : ce type est un simple regroupement, jamais une entité.
     */
    const val FARM = "farm"
}