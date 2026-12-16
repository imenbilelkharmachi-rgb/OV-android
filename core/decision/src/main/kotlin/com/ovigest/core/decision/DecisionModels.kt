package com.ovigest.core.decision

import com.ovigest.core.domain.model.AnimalCategory
import com.ovigest.core.domain.model.Sex
import java.time.LocalDate

/** Horizons de planification exigés par le cahier des charges. */
enum class DecisionHorizon { IMMEDIATE, SHORT_TERM, MEDIUM_TERM, LONG_TERM }

/** Priorité d'une action (indépendante de l'horizon : une action long terme peut être prioritaire). */
enum class DecisionPriority { CRITICAL, HIGH, MEDIUM, LOW }

enum class DecisionDomain { HEALTH, REPRODUCTION, NUTRITION, GROWTH, GENETICS, ECONOMICS, MANAGEMENT, DATA }

/**
 * Classement individuel : A conserver / B surveiller / C vente ou réforme À ENVISAGER.
 * La classe C est une PROPOSITION soumise à l'éleveur, jamais une décision automatique.
 */
enum class AnimalClass { KEEP, WATCH, SELL_OR_CULL }

/**
 * Niveau de preuve — distinction fondamentale exigée :
 *  - ESTABLISHED : règle scientifiquement établie appliquée à des données mesurées/calculées ;
 *  - ESTIMATED   : projection/modélisation (interpolation, extrapolation, inférence datée) ;
 *  - INSUFFICIENT: données manquantes — signalé explicitement, jamais inventé.
 */
enum class EvidenceLevel { ESTABLISHED, ESTIMATED, INSUFFICIENT }

/**
 * Composante du score multicritère. [score] null = données insuffisantes :
 * la pondération est RENORMALISÉE sur les composantes disponibles (jamais de valeur inventée)
 * et la couverture ([AnimalEvaluation.coverage]) baisse d'autant.
 */
data class ScoreComponent(
    val key: String,
    val score: Double?,
    val weight: Double,
    val evidence: EvidenceLevel,
    val gapKey: String? = null,
)

/** Signaux négatifs INDÉPENDANTS — la réforme exige ≥ 2 signaux (garde-fou absolu). */
enum class NegativeSignal {
    INFERTILITY_CONFIRMED, RECURRENT_DISEASE, CHRONIC_LOW_GROWTH,
    LOW_MATERNAL_PERFORMANCE, AGED_WITH_DECLINE, NEGATIVE_ANIMAL_MARGIN,
}

/** Drapeaux informatifs (n'entraînent jamais seuls une réforme). */
enum class AnimalFlag {
    HIGH_INBREEDING, AGED, YOUNG_UNPROVEN, PREGNANT, NURSING,
    ACTIVE_QUARANTINE, ACTIVE_WITHDRAWAL, WEIGHT_LOSS, THIN_DATA, NO_HEALTH_RECORDS,
}

/** Évaluation individuelle complète, explorable dans l'UI (scores + lacunes + raisons). */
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
    /** Fraction de la pondération totale couverte par des données réelles (0..1). */
    val coverage: Double,
    val classification: AnimalClass,
    val negativeSignals: Set<NegativeSignal>,
    val flags: Set<AnimalFlag>,
    /** Clés de lacunes de données (traduites par l'UI) — jamais de valeur substituée. */
    val dataGapKeys: List<String>,
    val inbreedingPercent: Double?,
)

/** Types d'actions planifiées. Chaque type mappe 4 textes UI : titre, justification, bénéfice, risque. */
enum class ActionKind {
    WITHDRAWAL_ACTIVE, QUARANTINE_OVERDUE, DISEASE_CLUSTER, WEIGHT_LOSS,
    STOCK_RUNOUT, KINDLING_SOON, VACCINE_OVERDUE,
    VACCINE_DUE, PREGNANCY_CHECK_DUE, WEIGHING_STALE, WEAN_PLAN,
    COMMERCIAL_READY, LOW_STOCK, FLUSHING_PREP, HEAT_STRESS_PREP,
    FERTILITY_REVIEW, NEONATAL_REVIEW, FEED_COST_REVIEW, MARGIN_REVIEW,
    SIRE_ROTATION, RENEWAL_PLAN, DATA_COMPLETION,
}

/**
 * Recommandation concrète. Les textes sont portés par l'UI (clés = [kind]) :
 * le moteur reste pur et 100 % testable ; [params] transporte les valeurs de formatage
 * (effectifs, pourcentages, dates) SANS jamais inventer de donnée.
 */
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
    /** Identifiant stable (état d'expansion UI survit à la rotation). */
    val id: String get() = kind.name + ":" + (animalIds.firstOrNull() ?: lotId ?: "-")
}

/** Indicateurs de troupeau — null = données insuffisantes (jamais 0 par défaut). */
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
)

data class DecisionReport(
    val today: LocalDate,
    val evaluations: List<AnimalEvaluation>,
    val recommendations: List<Recommendation>,
    val kpis: HerdKpis,
    val herdGapKeys: List<String>,
    val currency: String,
)

/** Entrée brute du moteur — listes déjà chargées par la couche réactive (tombstones tolérés). */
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
)