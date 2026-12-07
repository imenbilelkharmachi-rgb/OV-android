package com.ovigest.feature.lambing

import com.ovigest.core.domain.model.Kindling
import com.ovigest.core.domain.model.LambBirth
import com.ovigest.core.domain.model.LambOutcome
import com.ovigest.core.zootech.DateRange
import com.ovigest.core.zootech.GrowthMetrics
import com.ovigest.core.zootech.MortalityMetrics
import com.ovigest.core.zootech.ReproductionMetrics
import com.ovigest.core.zootech.valueOrNull
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** Période d'analyse. ALL = aucun filtre de date (comportement historique de la liste). */
enum class LambingPeriod { ALL, MONTH, DAYS30, YEAR }

/** Filtre d'issue au niveau de la portée. */
enum class LambingIssueFilter { ANY, ALL_LIVE, HAS_STILLBORN, HAS_NEONATAL_DEATH }

data class LambingFilter(
    val period: LambingPeriod = LambingPeriod.ALL,
    val motherId: String? = null,
    val fatherId: String? = null,
    val issue: LambingIssueFilter = LambingIssueFilter.ANY,
) {
    val isActive: Boolean
        get() = period != LambingPeriod.ALL || motherId != null ||
            fatherId != null || issue != LambingIssueFilter.ANY
}

/** Indicateurs calculés sur la sélection. Un dénominateur nul reste null (« — » à l'affichage). */
data class LambingKpis(
    val kindlingCount: Int = 0,
    val bornAlive: Int = 0,
    val stillborn: Int = 0,
    val mummified: Int = 0,
    val prolificacy: Double? = null,
    val neonatalDeaths: Int = 0,
    val neonatalMortalityPercent: Double? = null,
    val weanedCount: Int = 0,
    val meanWeaningAgeDays: Double? = null,
)

/** Performance d'un bélier via les agnelages où il est enregistré comme père. */
data class SirePerformance(
    val sireId: String,
    val kindlingCount: Int,
    val bornAlive: Int,
    val stillborn: Int,
    val neonatalDeaths: Int,
    val prolificacy: Double?,
    val neonatalMortalityPercent: Double?,
)

/** Bilan d'une portée (écran de détail). */
data class LitterStats(
    val liveCount: Int = 0,
    val weanedCount: Int = 0,
    val neonatalDeaths: Int = 0,
    val neonatalMortalityPercent: Double? = null,
    val meanBirthWeightKg: Double? = null,
    val meanWeaningWeightKg: Double? = null,
    val meanWeaningAgeDays: Double? = null,
)

/**
 * LOT 3 — analyse PURE des agnelages (testée JVM).
 * Aucune donnée inventée : les pourcentages délèguent aux moteurs éprouvés de core:zootech
 * (dénominateur nul → null), les supprimés logiques sont exclus, la fenêtre néonatale est 0–7 j.
 * Prolificité = agneaux nés vivants / agnelages de la sélection (une mise bas = une brebis).
 */
internal object LambingAnalytics {

    const val NEONATAL_WINDOW_DAYS = 7L
    const val DEFAULT_SIRE_LIMIT = 5

    fun range(period: LambingPeriod, today: LocalDate): DateRange? = when (period) {
        LambingPeriod.ALL -> null
        LambingPeriod.MONTH -> DateRange(today.withDayOfMonth(1), today)
        LambingPeriod.DAYS30 -> DateRange(today.minusDays(29), today)
        LambingPeriod.YEAR -> DateRange(today.withDayOfYear(1), today)
    }

    /** Regroupe les agneaux actifs par agnelage (lecture globale, aucune troncature). */
    fun groupLambs(lambs: List<LambBirth>): Map<String, List<LambBirth>> =
        lambs.filter { it.deletedAt == null }.groupBy { it.kindlingId }

    fun isNeonatalDeath(lamb: LambBirth, birthDate: LocalDate?): Boolean {
        val death = lamb.deathDate ?: return false
        if (birthDate == null || lamb.deletedAt != null || lamb.outcome != LambOutcome.LIVE) return false
        return ChronoUnit.DAYS.between(birthDate, death) in 0..NEONATAL_WINDOW_DAYS
    }

    fun applyFilter(
        kindlings: List<Kindling>,
        lambsByKindling: Map<String, List<LambBirth>>,
        filter: LambingFilter,
        today: LocalDate,
    ): List<Kindling> {
        val range = range(filter.period, today)
        return kindlings.filter { kindling ->
            kindling.deletedAt == null &&
                (range == null || range.contains(kindling.kindlingDate)) &&
                (filter.motherId == null || kindling.motherId == filter.motherId) &&
                (filter.fatherId == null || kindling.fatherId == filter.fatherId) &&
                matchesIssue(kindling, lambsByKindling[kindling.id].orEmpty(), filter.issue)
        }.sortedByDescending { it.kindlingDate }
    }

    private fun matchesIssue(
        kindling: Kindling,
        lambs: List<LambBirth>,
        issue: LambingIssueFilter,
    ): Boolean = when (issue) {
        LambingIssueFilter.ANY -> true
        LambingIssueFilter.ALL_LIVE -> kindling.stillbornCount == 0 && kindling.mummifiedCount == 0
        LambingIssueFilter.HAS_STILLBORN -> kindling.stillbornCount > 0
        LambingIssueFilter.HAS_NEONATAL_DEATH -> lambs.any { isNeonatalDeath(it, kindling.kindlingDate) }
    }

    fun summarize(
        kindlings: List<Kindling>,
        lambsByKindling: Map<String, List<LambBirth>>,
    ): LambingKpis {
        val active = kindlings.filter { it.deletedAt == null }
        val lambs = active.flatMap { lambsByKindling[it.id].orEmpty() }
        val bornAlive = active.sumOf { it.bornAliveCount }
        val deaths = active.sumOf { kindling ->
            lambsByKindling[kindling.id].orEmpty().count { isNeonatalDeath(it, kindling.kindlingDate) }
        }
        val weaningAges = active.flatMap { kindling ->
            lambsByKindling[kindling.id].orEmpty().mapNotNull { lamb ->
                val weaning = lamb.weaningDate ?: return@mapNotNull null
                GrowthMetrics.weaningAgeDays(kindling.kindlingDate, weaning).valueOrNull()
            }
        }
        return LambingKpis(
            kindlingCount = active.size,
            bornAlive = bornAlive,
            stillborn = active.sumOf { it.stillbornCount },
            mummified = active.sumOf { it.mummifiedCount },
            prolificacy = ReproductionMetrics.prolificacy(bornAlive, active.size).valueOrNull(),
            neonatalDeaths = deaths,
            neonatalMortalityPercent =
                MortalityMetrics.neonatalMortalityPercent(deaths, bornAlive).valueOrNull(),
            weanedCount = lambs.count { it.weaningDate != null },
            meanWeaningAgeDays = weaningAges.takeIf { it.isNotEmpty() }?.map { it.toDouble() }?.average(),
        )
    }

    /** Classement des béliers : descendance vivante, puis prolificité (départage stable par id). */
    fun sirePerformance(
        kindlings: List<Kindling>,
        lambsByKindling: Map<String, List<LambBirth>>,
        limit: Int = DEFAULT_SIRE_LIMIT,
    ): List<SirePerformance> =
        kindlings.filter { it.deletedAt == null && it.fatherId != null }
            .groupBy { it.fatherId!! }
            .map { (sireId, list) ->
                val kpis = summarize(list, lambsByKindling)
                SirePerformance(
                    sireId = sireId,
                    kindlingCount = kpis.kindlingCount,
                    bornAlive = kpis.bornAlive,
                    stillborn = kpis.stillborn,
                    neonatalDeaths = kpis.neonatalDeaths,
                    prolificacy = kpis.prolificacy,
                    neonatalMortalityPercent = kpis.neonatalMortalityPercent,
                )
            }
            .sortedWith(
                compareByDescending<SirePerformance> { it.bornAlive }
                    .thenByDescending { it.prolificacy ?: 0.0 }
                    .thenBy { it.sireId },
            )
            .take(limit)

    fun litterStats(kindling: Kindling, lambs: List<LambBirth>): LitterStats {
        val active = lambs.filter { it.deletedAt == null && it.kindlingId == kindling.id }
        val live = active.filter { it.outcome == LambOutcome.LIVE }
        val deaths = live.count { isNeonatalDeath(it, kindling.kindlingDate) }
        val weaned = live.filter { it.weaningDate != null }
        val birthWeights = active.mapNotNull { it.birthWeightKg }.filter { it > 0.0 }
        val weaningWeights = weaned.mapNotNull { it.weaningWeightKg }.filter { it > 0.0 }
        val weaningAges = weaned.mapNotNull { lamb ->
            val weaning = lamb.weaningDate ?: return@mapNotNull null
            GrowthMetrics.weaningAgeDays(kindling.kindlingDate, weaning).valueOrNull()
        }
        return LitterStats(
            liveCount = live.size,
            weanedCount = weaned.size,
            neonatalDeaths = deaths,
            neonatalMortalityPercent =
                MortalityMetrics.neonatalMortalityPercent(deaths, live.size).valueOrNull(),
            meanBirthWeightKg = birthWeights.takeIf { it.isNotEmpty() }?.average(),
            meanWeaningWeightKg = weaningWeights.takeIf { it.isNotEmpty() }?.average(),
            meanWeaningAgeDays = weaningAges.takeIf { it.isNotEmpty() }?.map { it.toDouble() }?.average(),
        )
    }
}