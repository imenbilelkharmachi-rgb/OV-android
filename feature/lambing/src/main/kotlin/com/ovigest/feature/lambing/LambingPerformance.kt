package com.ovigest.feature.lambing

import com.ovigest.core.domain.model.Kindling
import com.ovigest.core.domain.model.KindlingEase
import com.ovigest.core.domain.model.LambBirth
import com.ovigest.core.domain.model.LambOutcome
import com.ovigest.core.zootech.DateRange
import com.ovigest.core.zootech.GrowthMetrics
import com.ovigest.core.zootech.MortalityMetrics
import com.ovigest.core.zootech.ReproductionMetrics
import com.ovigest.core.zootech.valueOrNull
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.Locale

/** Tri du classement des mères (nulls toujours en dernier, départage stable par id). */
enum class MotherSort { WEANED, WEANED_KG, PROLIFICACY }

/**
 * LOT L5 — performance maternelle d'une brebis sur la sélection.
 * Un champ null = non calculable (« — » à l'affichage, jamais de valeur inventée).
 * [weaningRatePercent] ne porte QUE sur la cohorte sevrable (agnelages ayant atteint
 * l'âge cible) : une portée récente non sevrée ne pénalise jamais la brebis.
 * [totalWeanedKg] = somme des poids de sevrage SAISIS (null si aucun agneau pesé).
 * [review] = signal INDICATIF « à examiner » (jamais une réforme automatique).
 */
data class MotherPerformance(
    val motherId: String,
    val kindlingCount: Int,
    val bornAlive: Int,
    val stillborn: Int,
    val neonatalDeaths: Int,
    val weanedCount: Int,
    val prolificacy: Double?,
    val weaningRatePercent: Double?,
    val matureKindlingCount: Int,
    val neonatalMortalityPercent: Double?,
    val totalWeanedKg: Double?,
    val weanedKgPerKindling: Double?,
    val meanWeaningAgeDays: Double?,
    val meanLambingIntervalDays: Double?,
    val lastKindlingDate: LocalDate?,
    val alive: Boolean,
    val review: Boolean,
)

/** Statut d'un agneau vis-à-vis de l'âge cible de sevrage. */
enum class WeaningStatus { OVERDUE, DUE_SOON, GROWING }

/** Ligne d'échéancier de sevrage (agneau vivant, non sevré, non décédé). */
data class WeaningRow(
    val lambId: String,
    val animalId: String?,
    val kindlingId: String,
    val motherId: String,
    val birthDate: LocalDate,
    val ageDays: Int,
    val targetDate: LocalDate,
    /** targetDate − today : négatif ou nul = à sevrer. */
    val daysToTarget: Long,
    val status: WeaningStatus,
    val birthWeightKg: Double?,
    /** Repère INDICATIF ≈ 2,8 × poids de naissance (conseil lambing.weaning_weight). */
    val indicativeTargetWeightKg: Double?,
)

/** Portée de l'échéancier (regroupement pour le sevrage groupé). */
data class WeaningLitter(
    val kindlingId: String,
    val motherId: String,
    val kindlingDate: LocalDate,
    val rows: List<WeaningRow>,
)

/** Compteurs de l'échéancier (têtes). */
data class WeaningCounts(
    val overdue: Int = 0,
    val dueSoon: Int = 0,
    val growing: Int = 0,
) {
    val total: Int get() = overdue + dueSoon + growing
}

/** Cause de décès regroupée (libellé vide = cause non renseignée, toujours en dernier). */
data class CauseCount(
    val label: String,
    val count: Int,
    val neonatalCount: Int,
    val percent: Double?,
)

/** Ventilation des pertes par difficulté d'agnelage. */
data class EaseLoss(
    val ease: KindlingEase,
    val kindlingCount: Int,
    val bornAlive: Int,
    val neonatalDeaths: Int,
    val neonatalMortalityPercent: Double?,
)

/**
 * LOT L5 — bilan des pertes sur la sélection (cohorte = date de MISE BAS,
 * convention identique aux KPIs de la liste). Décès néonatal = 0–7 j
 * (constante partagée LambingAnalytics.NEONATAL_WINDOW_DAYS).
 */
data class LossSummary(
    val bornAlive: Int = 0,
    val stillborn: Int = 0,
    val mummified: Int = 0,
    val neonatalDeaths: Int = 0,
    val lateDeaths: Int = 0,
    val totalDeaths: Int = 0,
    val neonatalMortalityPercent: Double? = null,
    val unknownCauseDeaths: Int = 0,
    val causes: List<CauseCount> = emptyList(),
    val byEase: List<EaseLoss> = emptyList(),
)

private class CauseAcc(val label: String) {
    var total: Int = 0
    var neonatal: Int = 0
}

private class EaseAcc {
    var kindlings: Int = 0
    var bornAlive: Int = 0
    var neonatal: Int = 0
}

/**
 * LOT L5 — noyau analytique PUR du pilotage d'agnelage (testé JVM, pattern LambingAnalytics).
 *
 * Garanties d'honnêteté (alignées sur core/zootech et LambingAnalytics) :
 * - supprimés logiques exclus partout (tombstones = sync, jamais les statistiques) ;
 * - dénominateur nul → null → « — » (délégation aux moteurs éprouvés) ;
 * - aucune donnée inventée : kg sevrés = poids réellement saisis ; poids cible = repère
 *   INDICATIF documenté ; intervalles de dates inversés ignorés, jamais corrigés.
 *
 * Constantes SOURCÉES (module Conseils, knowledge lambing) :
 * - âge de sevrage par défaut 90 j (système pastoral ; 55–90 j selon système —
 *   lambing.weaning_age, INRA 2018 / NRC 2007), bornes de saisie 14–240 j ;
 * - poids de sevrage indicatif ≈ 2,8 × naissance (lambing.weaning_weight) ;
 * - fenêtre d'anticipation 14 j (organisation du chantier de sevrage, convention UI) ;
 * - seuils « à examiner » : ≥ 2 agnelages ET (taux de sevrage < 50 % sur la cohorte
 *   à l'âge OU prolificité < 1,0) — repères conservateurs, jamais une décision automatique.
 */
internal object LambingPerformance {

    const val DEFAULT_WEANING_AGE_DAYS = 90
    const val MIN_WEANING_AGE_DAYS = 14
    const val MAX_WEANING_AGE_DAYS = 240
    const val DUE_SOON_DAYS = 14L
    const val WEANING_WEIGHT_FACTOR = 2.8
    const val REVIEW_MIN_KINDLINGS = 2
    const val REVIEW_WEANING_RATE_PERCENT = 50.0
    const val REVIEW_PROLIFICACY = 1.0

    // ==================== Performance maternelle ====================

    fun mothers(
        kindlings: List<Kindling>,
        lambsByKindling: Map<String, List<LambBirth>>,
        aliveIds: Set<String>,
        today: LocalDate,
        weaningTargetAgeDays: Int,
        range: DateRange?,
        sort: MotherSort,
    ): List<MotherPerformance> {
        val active = kindlings.filter {
            it.deletedAt == null && (range == null || range.contains(it.kindlingDate))
        }
        return active.groupBy { it.motherId }.map { (motherId, list) ->
            val ordered = list.sortedByDescending { it.kindlingDate }
            val lambsByK = ordered.associateWith { k ->
                lambsByKindling[k.id].orEmpty().filter { it.deletedAt == null }
            }
            val allLambs = lambsByK.values.flatten()
            val bornAlive = ordered.sumOf { it.bornAliveCount }
            val neonatalDeaths = ordered.sumOf { k ->
                lambsByK.getValue(k).count { LambingAnalytics.isNeonatalDeath(it, k.kindlingDate) }
            }
            val live = allLambs.filter { it.outcome == LambOutcome.LIVE }
            val weaned = live.filter { it.weaningDate != null }
            val weights = weaned.mapNotNull { it.weaningWeightKg }.filter { it.isFinite() && it > 0.0 }
            val totalKg = weights.takeIf { it.isNotEmpty() }?.sum()
            val weaningAges = ordered.flatMap { k ->
                lambsByK.getValue(k).mapNotNull { lamb ->
                    val weaning = lamb.weaningDate ?: return@mapNotNull null
                    if (lamb.outcome != LambOutcome.LIVE) return@mapNotNull null
                    GrowthMetrics.weaningAgeDays(k.kindlingDate, weaning).valueOrNull()
                }
            }
            // Cohorte sevrable : agnelages ayant atteint l'âge cible (jamais de
            // pénalisation des portées trop jeunes pour être sevrées).
            val mature = ordered.filter {
                ChronoUnit.DAYS.between(it.kindlingDate, today) >= weaningTargetAgeDays.toLong()
            }
            val matureBorn = mature.sumOf { it.bornAliveCount }
            val matureWeaned = mature.sumOf { k ->
                lambsByK.getValue(k).count { it.outcome == LambOutcome.LIVE && it.weaningDate != null }
            }
            // Incohérence de compteurs (sevrés > nés vivants) → null, jamais un % inventé.
            val rate = if (mature.isNotEmpty() && matureBorn > 0 && matureWeaned <= matureBorn) {
                matureWeaned.toDouble() / matureBorn * 100.0
            } else null
            val prolificacy = ReproductionMetrics.prolificacy(bornAlive, ordered.size).valueOrNull()
            val alive = motherId in aliveIds
            val review = alive && ordered.size >= REVIEW_MIN_KINDLINGS &&
                ((rate != null && rate < REVIEW_WEANING_RATE_PERCENT) ||
                    (prolificacy != null && prolificacy < REVIEW_PROLIFICACY))
            MotherPerformance(
                motherId = motherId,
                kindlingCount = ordered.size,
                bornAlive = bornAlive,
                stillborn = ordered.sumOf { it.stillbornCount },
                neonatalDeaths = neonatalDeaths,
                weanedCount = weaned.size,
                prolificacy = prolificacy,
                weaningRatePercent = rate,
                matureKindlingCount = mature.size,
                neonatalMortalityPercent =
                    MortalityMetrics.neonatalMortalityPercent(neonatalDeaths, bornAlive).valueOrNull(),
                totalWeanedKg = totalKg,
                weanedKgPerKindling = totalKg?.div(ordered.size.toDouble()),
                meanWeaningAgeDays = weaningAges.takeIf { it.isNotEmpty() }?.map { it.toDouble() }?.average(),
                meanLambingIntervalDays =
                    ReproductionMetrics.meanLambingIntervalDays(ordered.map { it.kindlingDate }).valueOrNull(),
                lastKindlingDate = ordered.maxOfOrNull { it.kindlingDate },
                alive = alive,
                review = review,
            )
        }.sortedWith(comparator(sort))
    }

    private fun comparator(sort: MotherSort): Comparator<MotherPerformance> = when (sort) {
        MotherSort.WEANED -> compareByDescending<MotherPerformance> { it.weanedCount }
            .thenByDescending { it.totalWeanedKg ?: -1.0 }
            .thenByDescending { it.prolificacy ?: -1.0 }
            .thenBy { it.motherId }
        MotherSort.WEANED_KG -> compareByDescending<MotherPerformance> { it.totalWeanedKg ?: -1.0 }
            .thenByDescending { it.weanedCount }
            .thenByDescending { it.prolificacy ?: -1.0 }
            .thenBy { it.motherId }
        MotherSort.PROLIFICACY -> compareByDescending<MotherPerformance> { it.prolificacy ?: -1.0 }
            .thenByDescending { it.weanedCount }
            .thenByDescending { it.totalWeanedKg ?: -1.0 }
            .thenBy { it.motherId }
    }

    // ==================== Échéancier de sevrage ====================

    /**
     * Agneaux vivants, non sevrés, non décédés, regroupés par portée.
     * Portées triées par date cible la plus proche ; agneaux par date cible puis id.
     * Un âge négatif (donnée incohérente) est exclu, jamais corrigé.
     */
    fun weaningPlan(
        kindlings: List<Kindling>,
        lambsByKindling: Map<String, List<LambBirth>>,
        today: LocalDate,
        weaningTargetAgeDays: Int,
    ): List<WeaningLitter> {
        val target = weaningTargetAgeDays.toLong()
        return kindlings.filter { it.deletedAt == null }.mapNotNull { k ->
            val age = ChronoUnit.DAYS.between(k.kindlingDate, today)
            if (age < 0) return@mapNotNull null
            val rows = lambsByKindling[k.id].orEmpty().filter {
                it.deletedAt == null &&
                    it.outcome == LambOutcome.LIVE &&
                    it.deathDate == null &&
                    it.weaningDate == null
            }.map { lamb ->
                val targetDate = k.kindlingDate.plusDays(target)
                val daysToTarget = ChronoUnit.DAYS.between(today, targetDate)
                val status = when {
                    daysToTarget <= 0L -> WeaningStatus.OVERDUE
                    daysToTarget <= DUE_SOON_DAYS -> WeaningStatus.DUE_SOON
                    else -> WeaningStatus.GROWING
                }
                val birthKg = lamb.birthWeightKg?.takeIf { it.isFinite() && it > 0.0 }
                WeaningRow(
                    lambId = lamb.id,
                    animalId = lamb.animalId,
                    kindlingId = k.id,
                    motherId = k.motherId,
                    birthDate = k.kindlingDate,
                    ageDays = age.toInt(),
                    targetDate = targetDate,
                    daysToTarget = daysToTarget,
                    status = status,
                    birthWeightKg = birthKg,
                    indicativeTargetWeightKg = birthKg?.times(WEANING_WEIGHT_FACTOR),
                )
            }.sortedWith(compareBy({ it.targetDate }, { it.lambId }))
            if (rows.isEmpty()) null else WeaningLitter(k.id, k.motherId, k.kindlingDate, rows)
        }.sortedWith(compareBy({ it.rows.first().targetDate }, { it.kindlingId }))
    }

    fun weaningCounts(litters: List<WeaningLitter>): WeaningCounts {
        var overdue = 0
        var soon = 0
        var growing = 0
        litters.forEach { litter ->
            litter.rows.forEach { row ->
                when (row.status) {
                    WeaningStatus.OVERDUE -> overdue++
                    WeaningStatus.DUE_SOON -> soon++
                    WeaningStatus.GROWING -> growing++
                }
            }
        }
        return WeaningCounts(overdue, soon, growing)
    }

    // ==================== Analyse des pertes ====================

    /**
     * Bilan des pertes de la sélection. Causes regroupées par libellé normalisé
     * (casse + espaces) ; le libellé affiché est la première graphie rencontrée
     * (ordre déterministe : agnelages récents d'abord, agneaux par id).
     * « Non renseignée » (libellé vide) est toujours classée en dernier.
     */
    fun losses(
        kindlings: List<Kindling>,
        lambsByKindling: Map<String, List<LambBirth>>,
        range: DateRange?,
    ): LossSummary {
        val active = kindlings
            .filter { it.deletedAt == null && (range == null || range.contains(it.kindlingDate)) }
            .sortedWith(compareByDescending<Kindling> { it.kindlingDate }.thenBy { it.id })
        val bornAlive = active.sumOf { it.bornAliveCount }
        var neonatal = 0
        var late = 0
        val acc = linkedMapOf<String, CauseAcc>()
        val easeStats = linkedMapOf<KindlingEase, EaseAcc>()
        active.forEach { k ->
            val lambs = lambsByKindling[k.id].orEmpty().filter { it.deletedAt == null }
            val kNeonatal = lambs.count { LambingAnalytics.isNeonatalDeath(it, k.kindlingDate) }
            val e = easeStats.getOrPut(k.ease) { EaseAcc() }
            e.kindlings++
            e.bornAlive += k.bornAliveCount
            e.neonatal += kNeonatal
            lambs
                .filter { it.outcome == LambOutcome.LIVE && it.deathDate != null }
                .sortedBy { it.id }
                .forEach { lamb ->
                    val age = ChronoUnit.DAYS.between(k.kindlingDate, lamb.deathDate!!)
                    if (age < 0) return@forEach
                    val isNeonatal = age <= LambingAnalytics.NEONATAL_WINDOW_DAYS
                    if (isNeonatal) neonatal++ else late++
                    val key = normalizeCause(lamb.deathCause)
                    val display = lamb.deathCause?.trim()?.replace(Regex("\\s+"), " ").orEmpty()
                    val a = acc.getOrPut(key) { CauseAcc(if (key.isEmpty()) "" else display) }
                    a.total++
                    if (isNeonatal) a.neonatal++
                }
        }
        val total = neonatal + late
        val ranked = acc.values
            .map { a ->
                CauseCount(
                    label = a.label,
                    count = a.total,
                    neonatalCount = a.neonatal,
                    percent = if (total > 0) a.total.toDouble() / total * 100.0 else null,
                )
            }
            .sortedWith(compareByDescending<CauseCount> { it.count }.thenBy { it.label })
        val causes = ranked.filter { it.label.isNotEmpty() } + ranked.filter { it.label.isEmpty() }
        val byEase = easeStats.entries
            .map { (ease, a) ->
                EaseLoss(
                    ease = ease,
                    kindlingCount = a.kindlings,
                    bornAlive = a.bornAlive,
                    neonatalDeaths = a.neonatal,
                    neonatalMortalityPercent =
                        MortalityMetrics.neonatalMortalityPercent(a.neonatal, a.bornAlive).valueOrNull(),
                )
            }
            .sortedBy { it.ease.ordinal }
        return LossSummary(
            bornAlive = bornAlive,
            stillborn = active.sumOf { it.stillbornCount },
            mummified = active.sumOf { it.mummifiedCount },
            neonatalDeaths = neonatal,
            lateDeaths = late,
            totalDeaths = total,
            neonatalMortalityPercent =
                MortalityMetrics.neonatalMortalityPercent(neonatal, bornAlive).valueOrNull(),
            unknownCauseDeaths = acc[""]?.total ?: 0,
            causes = causes,
            byEase = byEase,
        )
    }

    private fun normalizeCause(raw: String?): String =
        raw?.trim()?.replace(Regex("\\s+"), " ")?.lowercase(Locale.ROOT).orEmpty()
}