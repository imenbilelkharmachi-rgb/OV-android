package com.ovigest.core.decision

import com.ovigest.core.domain.model.AnimalCategory
import com.ovigest.core.domain.model.FarmLocation
import com.ovigest.core.domain.model.FeedCategory
import com.ovigest.core.domain.model.Sex
import com.ovigest.core.domain.model.TaskOccurrence
import com.ovigest.core.domain.model.TaskPlan
import java.time.LocalDate

enum class DecisionHorizon { IMMEDIATE, SHORT_TERM, MEDIUM_TERM, LONG_TERM }
enum class DecisionPriority { CRITICAL, HIGH, MEDIUM, LOW }
enum class DecisionDomain { HEALTH, REPRODUCTION, NUTRITION, GROWTH, GENETICS, ECONOMICS, MANAGEMENT, DATA }
enum class AnimalClass { KEEP, WATCH, SELL_OR_CULL }
enum class EvidenceLevel { ESTABLISHED, ESTIMATED, INSUFFICIENT }

/**
 * Composante du score. [score] null = données insuffisantes : pondération RENORMALISÉE,
 * couverture baisse. [reliability] (0..1) = fiabilité liée à la taille d'échantillon.
 */
data class ScoreComponent(
    val key: String,
    val score: Double?,
    val weight: Double,
    val evidence: EvidenceLevel,
    val gapKey: String? = null,
    val reliability: Double = 1.0,
)

/** Signaux négatifs INDÉPENDANTS — réforme exige ≥ 2 signaux (garde-fou absolu). */
enum class NegativeSignal {
    INFERTILITY_CONFIRMED, RECURRENT_DISEASE, CHRONIC_LOW_GROWTH,
    LOW_MATERNAL_PERFORMANCE, AGED_WITH_DECLINE, NEGATIVE_ANIMAL_MARGIN,
    CHRONIC_LOW_BCS,
}

enum class AnimalFlag {
    HIGH_INBREEDING, AGED, YOUNG_UNPROVEN, PREGNANT, NURSING,
    ACTIVE_QUARANTINE, ACTIVE_WITHDRAWAL, WEIGHT_LOSS, THIN_DATA, NO_HEALTH_RECORDS,
    LOW_BCS, HIGH_BCS, BCS_STALE, LOW_MILK,
}

data class AnimalEvaluation(
    val animalId: String,
    val code: String,
    val earTag: String?,
    val sex: Sex,
    val category: AnimalCategory,
    val breedName: String?,
    val ageDays: Int?,
    val lotId: String?,
    val components: List<ScoreComponent>,
    val globalScore: Double?,
    val coverage: Double,
    val classification: AnimalClass,
    val negativeSignals: Set<NegativeSignal>,
    val flags: Set<AnimalFlag>,
    val dataGapKeys: List<String>,
    val inbreedingPercent: Double?,
    val bcs: Double? = null,
    val bcsStatusKey: String? = null,
    val milkLitersPerDay: Double? = null,
    val reliability: Double = 1.0,
)

enum class ActionKind {
    WITHDRAWAL_ACTIVE, QUARANTINE_OVERDUE, DISEASE_CLUSTER, WEIGHT_LOSS,
    STOCK_RUNOUT, KINDLING_SOON, VACCINE_OVERDUE,
    VACCINE_DUE, PREGNANCY_CHECK_DUE, WEIGHING_STALE, WEAN_PLAN,
    COMMERCIAL_READY, LOW_STOCK, FLUSHING_PREP, HEAT_STRESS_PREP,
    FERTILITY_REVIEW, NEONATAL_REVIEW, FEED_COST_REVIEW, MARGIN_REVIEW,
    SIRE_ROTATION, RENEWAL_PLAN, DATA_COMPLETION,
    BCS_LOW_LATE_GESTATION, BCS_LOW, BCS_LOSS, BCS_SCORING_DUE,
    RAM_BSE, PRE_LAMBING_VACCINE, WEAN_OVERDUE, PREGNANCY_CHECK_OVERDUE,
    KINDLING_ESTIMATED, MILK_DROP, MILK_RECORD_STALE, DRY_OFF_PLAN,
    PARASITE_WATCH, PARASITE_CLUSTER, CULL_REVIEW, REPLACEMENT_SELECTION,
    MATING_RISK, LOT_OVERCROWD,
    DATA_BIRTHDATES, DATA_WEIGHING, DATA_BCS, DATA_PEDIGREE, DATA_REPRO, DATA_ECON,
    // ---- LOT DECISION+ : alimentation, stocks, programme (ajout pur en fin d'enum) ----
    STOCK_ORDER, STOCK_OVERSTOCK, STORAGE_CHECK, RATION_IMBALANCE, RATION_TRANSITION,
    WATER_SUPPLY, DATA_FEED_PRICES, DATA_FEED_ANALYSIS, DATA_STOCK_USAGE, DATA_EXPIRY,
    // ---- LOT COPILOT v2 (ajout pur en fin d'enum : contrats sync/Room intacts) ----
    /** Anomalies de saisie détectées (naissance future, mort avant naissance, généalogie cyclique…). */
    DATA_ANOMALY,
    /** Substitution d'aliment iso-énergie moins coûteuse, chiffrée (économie/jour). */
    RATION_COST_SWAP,
}

/** Matériel nécessaire à l'intervention (libellés traduits côté feature). */
enum class MaterialKind {
    WEIGHING_SCALE, SYRINGE, VACCINE_COOLER, DEWORMER, FEC_KIT, DISINFECTANT,
    LAMBING_KIT, FEED_SCALE, WATER_TROUGH, SHADE, RECORDS, GLOVES, SCANNER,
    MINERAL_BLOCK, TRANSPORT, EAR_TAG,
}

data class Recommendation(
    val kind: ActionKind,
    val horizon: DecisionHorizon,
    val priority: DecisionPriority,
    val domain: DecisionDomain,
    val animalIds: List<String> = emptyList(),
    val lotId: String? = null,
    val dueDate: LocalDate? = null,
    val evidence: EvidenceLevel,
    val sourceIds: List<String>,
    val params: Map<String, String> = emptyMap(),
    val materials: List<MaterialKind> = emptyList(),
    val alreadyPlanned: Boolean = false,
) {
    /**
     * Identifiant stable et UNIQUE (inclut le libellé : évite les collisions de clés LazyColumn).
     * CORRECTIF COPILOT A1 : horizon + échéance inclus — deux actions de même kind sur le même
     * animal (ex. deux rappels vaccinaux à des dates différentes) ne partagent plus la même clé.
     */
    val id: String get() = kind.name + ":" + horizon.name + ":" +
        (animalIds.firstOrNull() ?: lotId ?: "-") + ":" + (dueDate?.toString() ?: "-") + ":" + (params["label"] ?: "")
}

data class HerdKpis(
    val aliveCount: Int,
    val fertilityPercent: Double?,
    val prolificacy: Double?,
    val neonatalMortalityPercent: Double?,
    val meanInbreedingPercent: Double?,
    val pedigreeCompletenessPercent: Double?,
    val agedEwePercent: Double?,
    val margin90: Double?,
    val feedSharePercent90: Double?,
    val commercialReady30: Int,
    val commercialReady60: Int,
    val keepCount: Int,
    val watchCount: Int,
    val cullCount: Int,
    val meanCoveragePercent: Double?,
    val meanBcs: Double? = null,
    val thinPercent: Double? = null,
    val weanedKgPerEweExposed: Double? = null,
    val numericalProductivityPercent: Double? = null,
    val milkAvgLitersPerDay: Double? = null,
    val youngMeanScore: Double? = null,
    val adultMeanScore: Double? = null,
    val feedAutonomyDays: Double? = null,
    val dailyFeedCostProjected: Double? = null,
    val waterLitersPerDay: Double? = null,
)

/** Stade physiologique de groupe pour les besoins et rations. */
enum class GroupStage {
    MAINTENANCE, EARLY_GESTATION, LATE_GESTATION, LACTATION,
    GROWTH, FATTENING, RAM_MAINTENANCE, RAM_MATING,
}

/** Besoins journaliers par tête (convertis depuis le moteur zootechnique ; eau = heuristique documentée). */
data class GroupRequirements(
    val dryMatterIntakeKg: Double,
    val energyMeMjPerDay: Double,
    val crudeProteinGPerDay: Double,
    val calciumGPerDay: Double,
    val phosphorusGPerDay: Double,
    val waterLitersPerDay: Double,
)

/** Anomalie / alerte d'une ration proposée (mapping local des drapeaux zootechniques + garde-fous module). */
enum class RationIssue {
    ENERGY_DEFICIT, ENERGY_EXCESS, PROTEIN_DEFICIT, PROTEIN_EXCESS,
    CA_P_RATIO_LOW, CA_P_RATIO_HIGH, CALCIUM_DEFICIT, PHOSPHORUS_DEFICIT,
    MINERAL_DATA_MISSING, DM_INTAKE_EXCEEDED, NO_FORAGE, TRANSITION_NEEDED,
}

/** Ingrédient proposé : kg TEL QUEL / jour / tête (arrondi au gramme supérieur). */
data class RationIngredientAdvice(
    val feedstuffId: String,
    val feedName: String,
    val category: FeedCategory,
    val quantityKgPerHeadDay: Double,
    val dryMatterKg: Double,
    val costPerHeadDay: Double?,
    val availableKg: Double,
)

/**
 * Ration conseillée pour un groupe (heuristique coût/qualité DOCUMENTÉE, ESTIMATED).
 * Complémentaire de l'optimiseur simplexe exact du module Nutrition (lien profond, aucun doublon).
 * [representativeWeightKg] null = aucune donnée de poids honnête disponible → pas de besoins inventés.
 */
data class GroupRationAdvice(
    val groupKey: String,
    val category: AnimalCategory,
    val stage: GroupStage,
    val animalIds: List<String>,
    val headCount: Int,
    val representativeWeightKg: Double?,
    val weightEvidence: EvidenceLevel,
    val weightStale: Boolean,
    val requirements: GroupRequirements?,
    val ingredients: List<RationIngredientAdvice>,
    val energyCoveragePercent: Double?,
    val proteinCoveragePercent: Double?,
    val caPRatio: Double?,
    val issues: List<RationIssue>,
    val costPerHeadDay: Double?,
    val costPerDayTotal: Double?,
    val observedCostPerHeadDay: Double?,
    val forageSharePercent: Double?,
    val evidence: EvidenceLevel,
    val transitionNewFeedNames: List<String>,
    val dataGapKeys: List<String>,
)

/** Comparaison nutritionnelle et économique d'un aliment (coûts null si prix inconnu). */
data class FeedComparison(
    val feedstuffId: String,
    val feedName: String,
    val category: FeedCategory,
    val dryMatterPct: Double,
    val energyMeMjPerKgDm: Double,
    val crudeProteinPctDm: Double,
    val pricePerKgAsFed: Double?,
    val costPerMjMe: Double?,
    val costPerKgProtein: Double?,
    val availableKg: Double,
    val inStock: Boolean,
)

enum class StockRiskKind { RUNOUT, LOW, OVERSTOCK, STAGNANT, EXPIRY_UNKNOWN, STORAGE_UNKNOWN }

/**
 * État consolidé d'un aliment (tous stocks/emplacements cumulés).
 * Autonomie OBSERVÉE = distributions tracées 30 j (établi) ; PRÉVUE = rations conseillées (estimé).
 * Jamais de prévision sans base : les deux null → autonomie inconnue, signalée.
 */
data class FeedStockStatus(
    val feedstuffId: String,
    val feedName: String,
    val category: FeedCategory,
    val stockIds: List<String>,
    val availableKg: Double,
    val minThresholdKg: Double?,
    val observedDailyUseKg: Double?,
    val observedDaysLeft: Double?,
    val observedRunOutDate: LocalDate?,
    val projectedDailyUseKg: Double?,
    val projectedDaysLeft: Double?,
    val projectedRunOutDate: LocalDate?,
    val orderQuantityKg: Double?,
    val orderByDate: LocalDate?,
    val orderCost: Double?,
    val pricePerKgAsFed: Double?,
    val risks: Set<StockRiskKind>,
    val storageLocationNames: List<String>,
    val evidence: EvidenceLevel,
)

/**
 * LOT COPILOT v2 — substitution d'aliment ISO-ÉNERGIE moins coûteuse (ESTIMATED, heuristique
 * documentée). Quantité substituée calculée en base MS puis reconvertie tel quel.
 * Garde-fous : même catégorie, PB à ±3 points, prix connus, alternatif EN STOCK ≥ 7 jours,
 * gain ≥ 20 % du coût de l'ingrédient remplacé. Ce n'est PAS une formulation complète :
 * l'optimiseur exact reste dans le module Nutrition.
 */
data class FeedSwapSuggestion(
    val groupKey: String,
    val fromFeedstuffId: String,
    val fromFeedName: String,
    val toFeedstuffId: String,
    val toFeedName: String,
    val fromQuantityKgPerDay: Double,
    val toQuantityKgPerDay: Double,
    val dailySaving: Double,
    val availableDaysAtSwapRate: Double,
    val evidence: EvidenceLevel,
)

/** Plan alimentaire global du troupeau (stocks, achats, eau, comparaisons, lacunes). */
data class FeedPlan(
    val today: LocalDate,
    val stocks: List<FeedStockStatus>,
    val comparisons: List<FeedComparison>,
    val herdDailyDmNeedKg: Double?,
    val herdProjectedDailyAsFedKg: Double?,
    val herdObservedDailyAsFedKg: Double?,
    val herdDailyFeedCost: Double?,
    val herdObservedDailyFeedCost: Double?,
    val waterLitersPerDay: Double?,
    val minAutonomyDays: Double?,
    val totalOrderCost: Double?,
    val unpricedFeedCount: Int,
    val dataGapKeys: List<String>,
    // ---- LOT COPILOT v2 (défaut = compatibilité ascendante intégrale) ----
    val swapSuggestions: List<FeedSwapSuggestion> = emptyList(),
)

enum class ProgramItemSource { RECOMMENDATION, TASK_OCCURRENCE }
enum class RoutineCadence { DAILY, WEEKLY, MONTHLY, QUARTERLY, SEMIANNUAL, ANNUAL, SEASONAL }

/**
 * Élément du programme : recommandation datée OU occurrence de tâche déjà planifiée (Assistant).
 * LOT COPILOT v2 : [planId]/[occurrenceId] permettent l'ouverture DIRECTE de l'exécution de la
 * tâche côté UI (navigation à câbler au lot suivant). [estimatedMinutes] est un placeholder
 * documenté (null tant que la source n'est pas vérifiée) — aucune donnée inventée.
 * LOT COPILOT v2 (correctif A1) : une recommandation COURT TERME sans échéance est datée
 * d'aujourd'hui (« à faire dès que possible ») — elle n'est plus invisible du programme.
 */
data class ProgramItem(
    val id: String,
    val date: LocalDate,
    val source: ProgramItemSource,
    val recommendation: Recommendation? = null,
    val taskTitle: String? = null,
    val taskDomain: DecisionDomain? = null,
    val taskStatusKey: String? = null,
    val overdue: Boolean = false,
    val planId: String? = null,
    val occurrenceId: String? = null,
    val estimatedMinutes: Int? = null,
)

data class WorkProgram(
    val overdue: List<ProgramItem>,
    val today: List<ProgramItem>,
    val week: List<ProgramItem>,
    // ---- LOT COPILOT v2 : charge estimée (minutes). Null tant que la source n'est pas câblée. ----
    val todayEstimatedMinutes: Int? = null,
    val weekEstimatedMinutes: Int? = null,
)

/**
 * Routine d'élevage suggérée. [key] = clé du catalogue de l'Assistant tâches (contrat existant,
 * aucune duplication de catalogue) : alreadyPlanned = un plan actif porte déjà cette clé.
 */
data class RoutineSuggestion(
    val key: String,
    val cadence: RoutineCadence,
    val domain: DecisionDomain,
    val alreadyPlanned: Boolean,
    val seasonActive: Boolean,
)

data class DecisionReport(
    val today: LocalDate,
    val evaluations: List<AnimalEvaluation>,
    val recommendations: List<Recommendation>,
    val kpis: HerdKpis,
    val herdGapKeys: List<String>,
    val currency: String,
    val feedPlan: FeedPlan? = null,
    val groupRations: List<GroupRationAdvice> = emptyList(),
    val program: WorkProgram? = null,
    val routines: List<RoutineSuggestion> = emptyList(),
    val market: MarketPrice? = null,
    val scenarios: List<AnimalScenario> = emptyList(),
    val strategy: BreedingStrategy? = null,
    val forecast: ForecastTimeline? = null,
)

data class DecisionInput(
    val today: LocalDate,
    val animals: List<com.ovigest.core.domain.model.Animal>,
    val breeds: List<com.ovigest.core.domain.model.Breed>,
    val lots: List<com.ovigest.core.domain.model.Lot>,
    val pedigree: List<com.ovigest.core.domain.model.PedigreeLink>,
    val campaigns: List<com.ovigest.core.domain.model.MatingCampaign>,
    val matings: List<com.ovigest.core.domain.model.Mating>,
    val kindlings: List<com.ovigest.core.domain.model.Kindling>,
    val lambs: List<com.ovigest.core.domain.model.LambBirth>,
    val pregnancyChecks: List<com.ovigest.core.domain.model.PregnancyCheck>,
    val weighings: List<com.ovigest.core.domain.model.Weighing>,
    val growthTargets: List<com.ovigest.core.domain.model.GrowthTarget>,
    val treatments: List<com.ovigest.core.domain.model.Treatment>,
    val healthRecords: List<com.ovigest.core.domain.model.HealthRecord>,
    val coprology: List<com.ovigest.core.domain.model.CoprologyTest>,
    val latestVaccinations: List<com.ovigest.core.domain.model.Vaccination>,
    val vaccinesDue: List<com.ovigest.core.domain.model.Vaccination>,
    val withdrawals: List<com.ovigest.core.domain.model.Treatment>,
    val quarantines: List<com.ovigest.core.domain.model.Quarantine>,
    val stocks: List<com.ovigest.core.domain.model.FeedStock>,
    val lowStockIds: Set<String>,
    val distributions: List<com.ovigest.core.domain.model.FeedDistribution>,
    val transactions: List<com.ovigest.core.domain.model.FinancialTransaction>,
    val milkRecords: List<com.ovigest.core.domain.model.MilkRecord>,
    val currency: String,
    val country: com.ovigest.core.domain.model.FarmCountry,
    val milkEnabled: Boolean,
    val bcsScores: List<com.ovigest.core.domain.model.BodyConditionScore> = emptyList(),
    val feedstuffs: List<com.ovigest.core.domain.model.Feedstuff> = emptyList(),
    val taskPlans: List<TaskPlan> = emptyList(),
    val taskOccurrences: List<TaskOccurrence> = emptyList(),
    val locations: List<FarmLocation> = emptyList(),
)