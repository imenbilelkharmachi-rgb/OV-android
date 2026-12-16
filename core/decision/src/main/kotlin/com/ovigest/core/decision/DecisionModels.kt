package com.ovigest.core.decision

import com.ovigest.core.domain.model.AnimalCategory
import com.ovigest.core.domain.model.Sex
import java.time.LocalDate

enum class DecisionHorizon { IMMEDIATE, SHORT_TERM, MEDIUM_TERM, LONG_TERM }
enum class DecisionPriority { CRITICAL, HIGH, MEDIUM, LOW }
enum class DecisionDomain { HEALTH, REPRODUCTION, NUTRITION, GROWTH, GENETICS, ECONOMICS, MANAGEMENT, DATA }
enum class AnimalClass { KEEP, WATCH, SELL_OR_CULL }
enum class EvidenceLevel { ESTABLISHED, ESTIMATED, INSUFFICIENT }

/**
 * Composante du score. [score] null = données insuffisantes : pondération RENORMALISÉE,
 * couverture baisse. [reliability] (0..1) = fiabilité liée à la taille d'échantillon
 * (régression vers la moyenne pour les caractères à faible héritabilité).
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
    // ---- Ajouts (défauts = compatibilité ascendante) ----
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
    // ---- Nouvelles actions intelligentes ----
    BCS_LOW_LATE_GESTATION, BCS_LOW, BCS_LOSS, BCS_SCORING_DUE,
    RAM_BSE, PRE_LAMBING_VACCINE, WEAN_OVERDUE, PREGNANCY_CHECK_OVERDUE,
    KINDLING_ESTIMATED, MILK_DROP, MILK_RECORD_STALE, DRY_OFF_PLAN,
    PARASITE_WATCH, PARASITE_CLUSTER, CULL_REVIEW, REPLACEMENT_SELECTION,
    MATING_RISK, LOT_OVERCROWD,
    DATA_BIRTHDATES, DATA_WEIGHING, DATA_BCS, DATA_PEDIGREE, DATA_REPRO, DATA_ECON,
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
) {
    /** Identifiant stable et UNIQUE (inclut le libellé : évite les collisions de clés LazyColumn). */
    val id: String get() = kind.name + ":" + (animalIds.firstOrNull() ?: lotId ?: "-") + ":" + (params["label"] ?: "")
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
    // ---- Ajouts ----
    val meanBcs: Double? = null,
    val thinPercent: Double? = null,
    val weanedKgPerEweExposed: Double? = null,
    val numericalProductivityPercent: Double? = null,
    val milkAvgLitersPerDay: Double? = null,
    val youngMeanScore: Double? = null,
    val adultMeanScore: Double? = null,
)

data class DecisionReport(
    val today: LocalDate,
    val evaluations: List<AnimalEvaluation>,
    val recommendations: List<Recommendation>,
    val kpis: HerdKpis,
    val herdGapKeys: List<String>,
    val currency: String,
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
    // ---- Ajouts (défauts = l'ancien appel de test compile toujours) ----
    val bcsScores: List<com.ovigest.core.domain.model.BodyConditionScore> = emptyList(),
    val feedstuffs: List<com.ovigest.core.domain.model.Feedstuff> = emptyList(),
)