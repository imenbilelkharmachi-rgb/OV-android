package com.ovigest.core.decision

import java.time.LocalDate

/**
 * LOT DECISION COPILOT — types publics des scénarios économiques, de la stratégie
 * d'élevage et des prévisions. Ajout pur : aucun type existant modifié, aucun type
 * zootech exposé (convention core:decision). Tous ces types sont CALCULÉS à la volée :
 * jamais persistés, jamais synchronisés (aucun impact Room / contrat de sync).
 */

// ================= SCÉNARIOS ÉCONOMIQUES =================

/** Nature du scénario comparé : fenêtre de vente (engraissement) ou arbitrage de réforme. */
enum class ScenarioKind { SELL_TIMING, CULL_TIMING }

/** Option d'un scénario (clé stable, traduite côté feature). */
enum class ScenarioOptionKind { SELL_NOW, FINISH_TO_TARGET, REFORM_NOW, KEEP_30_DAYS }

/**
 * Option chiffrée. [net] = revenu − coût aliment supplémentaire ; null si l'un des deux
 * est inconnu (jamais de valeur inventée). [riskKeys] = limites documentées de l'estimation.
 */
data class ScenarioOption(
    val kind: ScenarioOptionKind,
    val horizonDays: Int,
    val expectedWeightKg: Double?,
    val revenue: Double?,
    val extraFeedCost: Double?,
    val net: Double?,
    val evidence: EvidenceLevel,
    val riskKeys: List<String> = emptyList(),
)

/**
 * Comparaison par animal. [bestOption] null si vente bloquée (sanitaire) ou comparaison
 * impossible (données insuffisantes) — dans ce cas [dataGapKeys] guide la saisie.
 * [netAdvantage] = marge nette de la meilleure option − meilleure alternative.
 */
data class AnimalScenario(
    val animalId: String,
    val code: String,
    val kind: ScenarioKind,
    val currentWeightKg: Double?,
    val weightEvidence: EvidenceLevel,
    val gmqKgPerDay: Double?,
    val targetWeightKg: Double?,
    val daysToTarget: Int?,
    val readyDate: LocalDate?,
    val options: List<ScenarioOption>,
    val bestOption: ScenarioOptionKind?,
    val netAdvantage: Double?,
    val blocked: Boolean,
    val blockedUntil: LocalDate?,
    val dataGapKeys: List<String>,
    val evidence: EvidenceLevel,
)

/**
 * Prix de marché OBSERVÉ : médiane des ventes ANIMAL_SALE (365 j) appariées à une pesée
 * (±30 j, pesée de vente préférée). Échantillon < 3 → pricePerKgLive null (aucune décision
 * de prix sur un échantillon insuffisant). Toujours ESTIMATED : le marché varie.
 */
data class MarketPrice(
    val pricePerKgLive: Double?,
    val priceSampleSize: Int,
    val medianSalePricePerHead: Double?,
    val saleCount: Int,
    val windowDays: Int,
    val evidence: EvidenceLevel,
)

// ================= STRATÉGIE D'ÉLEVAGE =================

/**
 * Plan de renouvellement chiffré. Besoin = réformes proposées ∪ brebis âgées (sans double
 * compte), plancher 15 % de l'effectif reproducteur (renouvellement minimal viable,
 * FAO / Massey — ESTIMATED). Candidates = agnelles classées KEEP, triées par score.
 */
data class ReplacementPlan(
    val eweCount: Int,
    val agedEweCount: Int,
    val cullCandidateCount: Int,
    val replacementNeed: Int?,
    val candidateIds: List<String>,
    val deficit: Int?,
    val surplus: Int?,
    val evidence: EvidenceLevel,
)

/**
 * Projection de progrès génétique : gain/génération = différentiel de sélection × héritabilité
 * (h² documentés, Safari et al. 2005). Projection linéaire PRUDENTE sur [generations]
 * générations (intervalle 2,5 ans) — à réévaluer à chaque campagne (réponse décélère).
 * null partout si échantillons insuffisants (jamais de gain inventé).
 */
data class GeneticGainProjection(
    val traitKey: String,
    val unitKey: String,
    val selectedMean: Double?,
    val populationMean: Double?,
    val selectionDifferential: Double?,
    val heritability: Double,
    val gainPerGeneration: Double?,
    val generations: Int,
    val generationIntervalYears: Double,
    val projectedGain: Double?,
    val sampleSize: Int,
    val evidence: EvidenceLevel,
)

/** Affectation brebis → bélier (issue de HerdGenetics.matingPlan, réutilisé sans doublon). */
data class MatingAssignment(
    val eweId: String,
    val ramId: String,
    val expectedInbreedingPercent: Double?,
    val riskKey: String,
)

data class BreedingStrategy(
    val replacement: ReplacementPlan,
    val gains: List<GeneticGainProjection>,
    val assignments: List<MatingAssignment>,
    val unassignedEweIds: List<String>,
    val meanOffspringInbreedingPercent: Double?,
    val activeRamCount: Int,
    val openEweCount: Int,
    val ramCapacityNeeded: Int?,
    val ramCapacityPerRam: Int,
    val sireRotationDue: Boolean,
    val topSireSharePercent: Double?,
    val dataGapKeys: List<String>,
    val evidence: EvidenceLevel,
)

// ================= PRÉVISIONS 90 JOURS =================

enum class ForecastKind {
    KINDLING, KINDLING_ESTIMATED, WEANING, DRY_OFF, VACCINE_BOOSTER, PREGNANCY_CHECK,
    STOCK_RUNOUT, COMMERCIAL_READY, MATING_CAMPAIGN, QUARANTINE_END, WITHDRAWAL_END,
}

/** Événement prévisible daté. [count] = effectif concerné (1 pour stock/campagne). */
data class ForecastEvent(
    val kind: ForecastKind,
    val date: LocalDate,
    val count: Int,
    val animalIds: List<String> = emptyList(),
    val lotId: String? = null,
    val label: String? = null,
    val evidence: EvidenceLevel,
)

data class ForecastWeek(
    val weekStart: LocalDate,
    val weekEnd: LocalDate,
    val events: List<ForecastEvent>,
    val workloadCount: Int,
)

/**
 * Timeline 90 jours agrégée par semaine. Dérivée UNIQUEMENT des données enregistrées
 * (diagnostics, saillies, agnelages, rappels, stocks, pesées) ; les dates estimées sont
 * marquées ESTIMATED. [expectedLambs] = portée attendue des diagnostics confirmés
 * (SIMPLE 1 / DOUBLE 2 / MULTIPLE 3, convention prudente) — null sans diagnostic.
 */
data class ForecastTimeline(
    val today: LocalDate,
    val horizonDays: Int,
    val weeks: List<ForecastWeek>,
    val totalEvents: Int,
    val peakWeekStart: LocalDate?,
    val expectedKindlings: Int,
    val expectedLambs: Int?,
    val expectedWeanings: Int,
    val dataGapKeys: List<String>,
)