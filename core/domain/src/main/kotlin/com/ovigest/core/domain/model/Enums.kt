package com.ovigest.core.domain.model

/** Espèce gérée (ovin en priorité ; extensible). */
enum class Species { SHEEP }

enum class Sex { FEMALE, MALE, UNKNOWN }

/** Statut de vie : la suppression métier passe par un statut, jamais par DELETE physique. */
enum class LifeStatus { ALIVE, SOLD, DEAD, LOST, CULLED }

enum class AnimalCategory { BREEDING_EWE, RAM, EWE_LAMB, RAM_LAMB, LAMB, GROWING, FATTENING }

enum class PhysiologicalStatus { OPEN, PREGNANT, LACTATING, DRY, GROWING, FATTENING, RESTING }

enum class LotPurpose { BREEDING, FATTENING, QUARANTINE, LAMBING, MIXED, OTHER }

enum class LocationKind { BARN, PEN, QUARANTINE, LAMBING, STORAGE, OTHER }

/** LOT 1 — Infrastructures : type d'équipement d'élevage. */
enum class EquipmentKind { FEEDER, WATERER, FENCE, WEIGHING, SHEARING, HOUSING, OTHER }

/** LOT 1 — Infrastructures : statut d'une tâche de maintenance. */
enum class MaintenanceStatus { PLANNED, DONE, CANCELLED }

enum class MatingMethod { FREE, CONTROLLED, AI }

enum class PregnancyResult { UNKNOWN, NEGATIVE, SINGLE, DOUBLE, MULTIPLE }

enum class KindlingEase { NORMAL, ASSISTED, DYSTOCIA, CESAREAN }

enum class BirthType { SINGLE, DOUBLE, TRIPLE, QUADRUPLE_PLUS }

enum class LambOutcome { LIVE, STILLBORN, MUMMIFIED }

enum class Vitality { VIGOROUS, WEAK, CRITICAL }

/** Distinction fondamentale exigée : mesuré / estimé / calculé. */
enum class WeightKind { MEASURED, ESTIMATED, CALCULATED }

enum class WeightStage { BIRTH, WEANING, GROWTH, FATTENING, SALE, OTHER }

enum class HealthRecordType { OBSERVATION, CONSULTATION, DIAGNOSIS, LAB_RESULT }

enum class AdministrationRoute { ORAL, INTRAMUSCULAR, SUBCUTANEOUS, INTRAVENOUS, TOPICAL, INTRAMAMMARY }

enum class QuarantineStatus { ACTIVE, RELEASED }

enum class FeedCategory { ENERGY, PROTEIN, FORAGE, BYPRODUCT, MINERAL, OTHER }

enum class StockMovementType { IN, OUT, ADJUSTMENT }

enum class WoolQuality { FINE, MEDIUM, COARSE }

/**
 * LOT FINAL Production — session de traite.
 * Les NOMS font partie du contrat de synchronisation et du schéma Room (TypeConverter) :
 * ne jamais les renommer sans migration. `null` sur un enregistrement = session non précisée
 * (historique antérieur au lot final, intégralement préservé).
 */
enum class MilkSession { MORNING, EVENING, SINGLE }

enum class TransactionType { INCOME, EXPENSE }

/**
 * Catégories de transactions. LOT 1 : ajout de MAINTENANCE (ajout pur —
 * les noms existants font partie du contrat de synchronisation : ne jamais renommer).
 */
enum class TransactionCategory {
    ANIMAL_PURCHASE, ANIMAL_SALE, WOOL_SALE, MILK_SALE, FEED, VETERINARY,
    REPRODUCTION, FATTENING, INVESTMENT, MAINTENANCE, OTHER
}

enum class PartnerType { CLIENT, SUPPLIER, VETERINARIAN, OTHER }

enum class AlertSeverity { INFO, WARNING, CRITICAL }

enum class AlertDomain { HEALTH, REPRODUCTION, FEED, STOCK, GENERAL }

enum class AlertStatus { ACTIVE, RESOLVED, DISMISSED }

enum class EventKind {
    BIRTH, MOVEMENT, WEIGHT, HEALTH, MATING, KINDLING, SALE, PURCHASE,
    FEED, SHEARING, MILK, QUARANTINE, OTHER
}

enum class AttachmentKind { PHOTO, DOCUMENT, VET_REPORT, LAB_REPORT, OTHER }

enum class SyncOperation { CREATE, UPDATE, DELETE }

enum class SyncSessionStatus { PENDING, RUNNING, COMPLETED, FAILED, INTERRUPTED }

enum class ConflictStatus { OPEN, RESOLVED_LOCAL, RESOLVED_REMOTE, RESOLVED_MERGED }

/**
 * LOT SORTIES Cheptel — nature d'une sortie NON COMMERCIALE du cheptel.
 * Correspondance imposée avec [LifeStatus] (garde repository au lot suivant) :
 * DEATH → DEAD, CULLING → CULLED, LOSS → LOST.
 * Les ventes (SOLD) restent gérées par EconomicsRepository.recordAnimalSale : aucune duplication.
 * Enums NOUVEAUX (ajout pur) : aucun enum existant n'est modifié, contrat sync/Room intact.
 * Les NOMS font partie du contrat de synchronisation : ne jamais les renommer sans migration.
 */
enum class ExitKind { DEATH, CULLING, LOSS }

/**
 * LOT SORTIES Cheptel — cause documentée d'une sortie (jamais une valeur inventée :
 * null = non renseignée, UNKNOWN = constatée mais indéterminée).
 * Causes attendues par nature de sortie (validation UI/repository au lot suivant) :
 *  - DEATH    : DISEASE, PARASITES, LAMBING_COMPLICATION, METABOLIC, PREDATION, ACCIDENT, POISONING, UNKNOWN, OTHER ;
 *  - CULLING  : AGE, INFERTILITY, LOW_PRODUCTION, MASTITIS, LAMENESS, DENTITION, OTHER ;
 *  - LOSS     : PREDATION, ACCIDENT, OTHER, UNKNOWN (cause nullable).
 */
enum class ExitCause {
    DISEASE, PARASITES, LAMBING_COMPLICATION, METABOLIC, PREDATION, ACCIDENT, POISONING,
    AGE, INFERTILITY, LOW_PRODUCTION, MASTITIS, LAMENESS, DENTITION,
    OTHER, UNKNOWN
}