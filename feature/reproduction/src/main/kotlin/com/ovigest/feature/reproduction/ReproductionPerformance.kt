package com.ovigest.feature.reproduction

import com.ovigest.core.domain.model.HeatObservation
import com.ovigest.core.domain.model.Kindling
import com.ovigest.core.domain.model.Mating
import com.ovigest.core.domain.model.MatingCampaign
import com.ovigest.core.domain.model.PregnancyCheck
import com.ovigest.core.domain.model.PregnancyResult
import com.ovigest.core.zootech.DateRange
import com.ovigest.core.zootech.ReproductionMetrics
import com.ovigest.core.zootech.valueOrNull
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * LOT R4 — noyau analytique PUR du pilotage de la lutte (testé JVM, pattern LambingPerformance).
 *
 * Garanties d'honnêteté (alignées sur core/zootech et ReproductionAnalytics) :
 * - supprimés logiques exclus partout (tombstones = sync, jamais les statistiques) ;
 * - dénominateur nul / cohorte non à terme → null → « — » à l'affichage ;
 * - attribution des agnelages JAMAIS inventée : lien explicite (matingId), paternité
 *   déclarée (fatherId), ou repli NON AMBIGU (un seul bélier candidat sur la fenêtre
 *   de gestation) ; les agnelages multi-béliers sont comptés comme non attribuables ;
 * - fertilité calculée UNIQUEMENT sur la cohorte à terme (dernière saillie ≥ TERM_DAYS) ;
 * - non-retour : proxy documenté 18–24 j, délégué à ReproductionAnalytics (source unique).
 *
 * Constantes SOURCÉES (module Conseils, knowledge reproduction) :
 * - gestation 147–151 j selon race (reproduction.gestation_length, INRA 2018 /
 *   Pugh & Baird 2012) → terme conservateur TERM_DAYS = 160 j (marge incluse) ;
 * - retour en chaleurs 18–24 j (reproduction.cycle_length / preg_diag) ;
 * - seuils « à examiner » INDICATIFS et conservateurs (jamais une réforme automatique) :
 *   fertilité < 70 % à terme sur ≥ 5 brebis, non-retour < 50 % sur n ≥ 5
 *   (pattern LambingPerformance.REVIEW_*). Examen pré-lutte : reproduction.ram_exam.
 */
internal object ReproductionPerformance {

    const val TERM_DAYS = 160L
    const val AUDIT_WINDOW_DAYS = 365L
    const val REVIEW_MIN_EWES = 5
    const val REVIEW_FERTILITY_PERCENT = 70.0
    const val REVIEW_NON_RETURN_PERCENT = 50.0
    const val REVIEW_MIN_NON_RETURN_SAMPLE = 5
    const val WAVE_DAYS = 7L

    enum class RamReviewReason { LOW_FERTILITY, LOW_NON_RETURN }

    /**
     * Audit d'un bélier sur la fenêtre. [confirmedPercent] porte sur les seules brebis
     * DIAGNOSTIQUÉES (couverture exposée via [checkedEwes]) ; [fertilityPercent] sur la
     * seule cohorte à terme ([matureEwes]). Champs null = non calculable.
     */
    data class RamPerformance(
        val ramId: String,
        val matingCount: Int,
        val servedEwes: Int,
        val lastMatingDate: LocalDate?,
        val checkedEwes: Int,
        val confirmedEwes: Int,
        val confirmedPercent: Double?,
        val matureEwes: Int,
        val lambedEwes: Int,
        val fertilityPercent: Double?,
        val bornAlive: Int,
        val stillborn: Int,
        val prolificacy: Double?,
        val nonReturnPercent: Double?,
        val nonReturnSample: Int,
        val alive: Boolean,
        val review: Boolean,
        val reviewReasons: List<RamReviewReason>,
    )

    /** Synthèse de l'audit. [ambiguousKindlings] = agnelages non attribuables (multi-béliers). */
    data class RamAudit(
        val rams: List<RamPerformance>,
        val from: LocalDate,
        val to: LocalDate,
        val ambiguousKindlings: Int,
    )

    /** Vague d'agnelage prévue : semaine (lundi) → effectif attendu / confirmé. */
    data class KindlingWave(
        val weekStart: LocalDate,
        val expected: Int,
        val confirmed: Int,
    )

    /**
     * Bilan RÉEL d'une campagne. Attribution des agnelages : convention IDENTIQUE à
     * ReproductionAnalytics.campaignProgress (lien matingId, OU mère mise en lutte et
     * agnelage postérieur au début de campagne). Vagues = prévisions des brebis de la
     * campagne, regroupées par semaine de 7 jours (lundi).
     */
    data class CampaignReport(
        val campaignId: String,
        val matingCount: Int,
        val servedEwes: Int,
        val lambedEwes: Int,
        val fertilityPercent: Double?,
        val bornAlive: Int,
        val stillborn: Int,
        val prolificacy: Double?,
        val firstKindling: LocalDate?,
        val lastKindling: LocalDate?,
        val waves: List<KindlingWave>,
    )

    private fun isPositive(result: PregnancyResult): Boolean =
        result == PregnancyResult.SINGLE ||
            result == PregnancyResult.DOUBLE ||
            result == PregnancyResult.MULTIPLE

    private fun days(from: LocalDate, to: LocalDate): Long = ChronoUnit.DAYS.between(from, to)

    // ==================== Audit de fertilité des béliers ====================

    /**
     * [campaignId] non null → périmètre = saillies de la campagne (les dates peuvent
     * déborder de la fenêtre d'affichage) ; null → saillies datées dans [range].
     * [checks] doit couvrir la fenêtre prolongée de TERM_DAYS (lecture bornée R4).
     */
    fun ramAudit(
        matings: List<Mating>,
        checks: List<PregnancyCheck>,
        kindlings: List<Kindling>,
        heats: List<HeatObservation>,
        aliveIds: Set<String>,
        range: DateRange,
        today: LocalDate,
        campaignId: String? = null,
    ): RamAudit {
        val activeMatings = matings.filter {
            it.deletedAt == null && it.ramId != null &&
                (if (campaignId != null) it.campaignId == campaignId else range.contains(it.matingDate))
        }
        val activeChecks = checks.filter { it.deletedAt == null }
        val activeKindlings = kindlings.filter { it.deletedAt == null }
        val matingById = activeMatings.associateBy { it.id }

        // Attribution des agnelages : explicite > paternité déclarée > repli non ambigu.
        var ambiguous = 0
        val attributedByRam = mutableMapOf<String, MutableList<Kindling>>()
        activeKindlings.forEach { k ->
            val ramId: String? = when {
                k.matingId != null -> matingById[k.matingId]?.ramId
                k.fatherId != null -> k.fatherId
                else -> {
                    val candidates = activeMatings.filter { m ->
                        m.eweId == k.motherId &&
                            !k.kindlingDate.isBefore(m.matingDate) &&
                            days(m.matingDate, k.kindlingDate) <= TERM_DAYS
                    }.mapNotNull { it.ramId }.toSet()
                    if (candidates.size > 1) {
                        ambiguous++
                        null
                    } else {
                        candidates.firstOrNull()
                    }
                }
            }
            if (ramId != null) attributedByRam.getOrPut(ramId) { mutableListOf() }.add(k)
        }

        val rams = activeMatings.groupBy { it.ramId!! }.map { (ramId, ms) ->
            val served = ms.map { it.eweId }.toSet()
            // Diagnostics rattachables à une saillie de CE bélier (lien explicite ou
            // diagnostic postérieur dans la fenêtre de gestation, sans lien explicite).
            val relevantChecks = activeChecks.filter { c ->
                c.animalId in served && ms.any { m ->
                    m.eweId == c.animalId && (
                        c.matingId == m.id || (
                            c.matingId == null && !c.checkDate.isBefore(m.matingDate) &&
                                days(m.matingDate, c.checkDate) <= TERM_DAYS
                            )
                        )
                }
            }
            val checkedEwes = relevantChecks.map { it.animalId }.toSet()
            val confirmedEwes = relevantChecks.filter { isPositive(it.result) }.map { it.animalId }.toSet()
            // Agnelages attribués restreints aux brebis réellement mises en lutte avec ce bélier.
            val attributed = attributedByRam[ramId].orEmpty().filter { it.motherId in served }
            val lambedEwes = attributed.map { it.motherId }.toSet()
            val matureEwes = served.filter { ewe ->
                val last = ms.filter { it.eweId == ewe }.maxOf { it.matingDate }
                days(last, today) >= TERM_DAYS
            }.toSet()
            val lambedMature = lambedEwes.intersect(matureEwes).size
            val bornAlive = attributed.sumOf { it.bornAliveCount }
            val stillborn = attributed.sumOf { it.stillbornCount }
            val fertility = ReproductionMetrics.fertilityPercent(lambedMature, matureEwes.size).valueOrNull()
            val prolificacy = ReproductionMetrics.prolificacy(bornAlive, lambedEwes.size).valueOrNull()
            val nonReturn = ReproductionAnalytics.nonReturnRatePercent(ms, heats, activeChecks, today)
            val nonReturnSample = ms.count {
                !it.matingDate.isAfter(today.minusDays(ReproductionAnalytics.RETURN_WINDOW_END))
            }
            val alive = ramId in aliveIds
            val reasons = buildList {
                if (fertility != null && fertility < REVIEW_FERTILITY_PERCENT) add(RamReviewReason.LOW_FERTILITY)
                if (nonReturn != null && nonReturnSample >= REVIEW_MIN_NON_RETURN_SAMPLE &&
                    nonReturn < REVIEW_NON_RETURN_PERCENT
                ) {
                    add(RamReviewReason.LOW_NON_RETURN)
                }
            }
            RamPerformance(
                ramId = ramId,
                matingCount = ms.size,
                servedEwes = served.size,
                lastMatingDate = ms.maxOfOrNull { it.matingDate },
                checkedEwes = checkedEwes.size,
                confirmedEwes = confirmedEwes.size,
                confirmedPercent = if (checkedEwes.isNotEmpty()) {
                    confirmedEwes.size.toDouble() / checkedEwes.size * 100.0
                } else null,
                matureEwes = matureEwes.size,
                lambedEwes = lambedEwes.size,
                fertilityPercent = fertility,
                bornAlive = bornAlive,
                stillborn = stillborn,
                prolificacy = prolificacy,
                nonReturnPercent = nonReturn,
                nonReturnSample = nonReturnSample,
                alive = alive,
                review = alive && served.size >= REVIEW_MIN_EWES && reasons.isNotEmpty(),
                reviewReasons = reasons,
            )
        }.sortedWith(
            compareByDescending<RamPerformance> { it.review }
                .thenBy { it.fertilityPercent ?: Double.MAX_VALUE }
                .thenByDescending { it.servedEwes }
                .thenBy { it.ramId },
        )
        return RamAudit(rams, range.from, range.to, ambiguous)
    }

    // ==================== Bilan de campagne & vagues d'agnelage ====================

    fun campaignReport(
        campaign: MatingCampaign,
        matings: List<Mating>,
        kindlings: List<Kindling>,
        forecasts: List<ReproductionAnalytics.KindlingForecast>,
    ): CampaignReport {
        val ms = matings.filter { it.deletedAt == null && it.campaignId == campaign.id }
        val matingIds = ms.map { it.id }.toSet()
        val served = ms.map { it.eweId }.toSet()
        val attributed = kindlings.filter {
            it.deletedAt == null && (
                it.matingId in matingIds ||
                    (it.motherId in served && !it.kindlingDate.isBefore(campaign.startDate))
                )
        }
        val lambed = attributed.map { it.motherId }.toSet()
        val bornAlive = attributed.sumOf { it.bornAliveCount }
        val stillborn = attributed.sumOf { it.stillbornCount }
        val waves = forecasts
            .filter { it.eweId in served }
            .groupBy { it.date.minusDays((it.date.dayOfWeek.value - 1).toLong()) }
            .toSortedMap()
            .map { (week, list) -> KindlingWave(week, list.size, list.count { it.confirmed }) }
        return CampaignReport(
            campaignId = campaign.id,
            matingCount = ms.size,
            servedEwes = served.size,
            lambedEwes = lambed.size,
            fertilityPercent = ReproductionMetrics.fertilityPercent(lambed.size, served.size).valueOrNull(),
            bornAlive = bornAlive,
            stillborn = stillborn,
            prolificacy = ReproductionMetrics.prolificacy(bornAlive, lambed.size).valueOrNull(),
            firstKindling = attributed.minOfOrNull { it.kindlingDate },
            lastKindling = attributed.maxOfOrNull { it.kindlingDate },
            waves = waves,
        )
    }
}