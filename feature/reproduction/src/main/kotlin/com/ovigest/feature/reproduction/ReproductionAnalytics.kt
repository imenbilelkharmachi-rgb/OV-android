package com.ovigest.feature.reproduction

import com.ovigest.core.domain.model.Animal
import com.ovigest.core.domain.model.HeatObservation
import com.ovigest.core.domain.model.Kindling
import com.ovigest.core.domain.model.LifeStatus
import com.ovigest.core.domain.model.Mating
import com.ovigest.core.domain.model.MatingCampaign
import com.ovigest.core.domain.model.PhysiologicalStatus
import com.ovigest.core.domain.model.PregnancyCheck
import com.ovigest.core.domain.model.PregnancyResult
import com.ovigest.core.domain.model.Sex
import com.ovigest.core.zootech.DateRange
import com.ovigest.core.zootech.GeneticsMetrics
import com.ovigest.core.zootech.PedigreeAnimal
import com.ovigest.core.zootech.ReproductionMetrics
import com.ovigest.core.zootech.RiskLevel
import com.ovigest.core.zootech.valueOrNull
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.abs

/**
 * LOT R1 — noyau analytique PUR de la reproduction (testé JVM, pattern LambingAnalytics).
 *
 * Garanties d'honnêteté (alignées sur core/zootech) :
 * - supprimés logiques exclus partout (tombstones = sync, jamais les statistiques) ;
 * - dénominateur nul / cohorte non recouvrante → null → « — » à l'affichage ;
 * - aucune date inventée : une prévision n'existe que si une saillie ou un diagnostic
 *   réel porte une date prévisionnelle.
 *
 * Constantes SOURCÉES (module Conseils, module reproduction) :
 * - cycle œstral 17 j (14–19) : reproduction.cycle_length ;
 * - retour en chaleurs 18–24 j après saillie : proxy d'échec (reproduction.preg_diag /
 *   heat_detect) ;
 * - diagnostic fiable dès 30–35 j (écho) : reproduction.preg_diag ;
 * - âge minimal ~7 mois (210 j) : genetics.ewe_lamb_breeding (65 % PV adulte, ordre de
 *   grandeur conservateur pour races locales) ;
 * - LOT R4 — repos post-partum 42 j : reproduction.uterine_involution (involution
 *   complète en 3–4 semaines, Pugh & Baird 2012) + marge conservatrice.
 */
internal object ReproductionAnalytics {

    const val CYCLE_DAYS = 17L
    const val RETURN_WINDOW_START = 18L
    const val RETURN_WINDOW_END = 24L
    const val CHECK_DUE_DAYS = 35L
    const val MIN_BREEDING_AGE_DAYS = 210L
    const val DUPLICATE_WINDOW_DAYS = 14L
    const val FORECAST_HORIZON_DAYS = 120L

    /**
     * LOT R4 — repos post-partum INDICATIF avant remise en lutte : involution utérine
     * complète en 3–4 semaines (reproduction.uterine_involution, Pugh & Baird 2012) +
     * marge conservatrice → 42 j (6 semaines). Avertissement NON bloquant, jamais une décision.
     */
    const val POSTPARTUM_REST_DAYS = 42L

    private fun days(from: LocalDate, to: LocalDate): Long = ChronoUnit.DAYS.between(from, to)

    private fun isPositive(result: PregnancyResult): Boolean =
        result == PregnancyResult.SINGLE ||
            result == PregnancyResult.DOUBLE ||
            result == PregnancyResult.MULTIPLE

    // ==================== Statut reproductif par brebis ====================

    enum class EwePhase { OPEN, MATED, CHECK_OVERDUE, PREGNANT, LAMBED, RETURN_SUSPECTED }

    /**
     * Statut DÉRIVÉ (jamais stocké) : dernière saillie, dernier diagnostic postérieur,
     * dernier agnelage, dernière chaleur. Le diagnostic positif prime sur la saillie ;
     * un agnelage postérieur à la saillie clôt le cycle.
     */
    data class EweStatus(
        val eweId: String,
        val phase: EwePhase,
        val lastMatingId: String?,
        val lastMatingDate: LocalDate?,
        val expectedKindlingDate: LocalDate?,
        val checkDueDate: LocalDate?,
        val nextHeatDate: LocalDate?,
        val returnSuspected: Boolean,
        val lastKindlingDate: LocalDate?,
    )

    fun eweStatus(
        eweId: String,
        matings: List<Mating>,
        checks: List<PregnancyCheck>,
        kindlings: List<Kindling>,
        heats: List<HeatObservation>,
        today: LocalDate,
    ): EweStatus {
        val ms = matings.filter { it.deletedAt == null && it.eweId == eweId }
        val cs = checks.filter { it.deletedAt == null && it.animalId == eweId }
        val ks = kindlings.filter { it.deletedAt == null && it.motherId == eweId }
        val hs = heats.filter { it.deletedAt == null && it.eweId == eweId }
        val lastMating = ms.maxByOrNull { it.matingDate }
        val lastKindling = ks.maxByOrNull { it.kindlingDate }
        val lastHeat = hs.maxByOrNull { it.observedDate }
        val nextHeat = lastHeat?.observedDate?.plusDays(CYCLE_DAYS)

        // Agnelage après la dernière saillie (ou sans saillie connue) → cycle clos.
        if (lastKindling != null &&
            (lastMating == null || !lastKindling.kindlingDate.isBefore(lastMating.matingDate))
        ) {
            return EweStatus(
                eweId, EwePhase.LAMBED, lastMating?.id, lastMating?.matingDate,
                null, null, null, false, lastKindling.kindlingDate,
            )
        }
        if (lastMating == null) {
            return EweStatus(eweId, EwePhase.OPEN, null, null, null, null, nextHeat, false, null)
        }

        val latestCheck = cs
            .filter { it.matingId == lastMating.id || !it.checkDate.isBefore(lastMating.matingDate) }
            .maxByOrNull { it.checkDate }
        val heatGap = lastHeat?.let { days(lastMating.matingDate, it.observedDate) }
        val returnSuspected = heatGap != null &&
            heatGap in RETURN_WINDOW_START..RETURN_WINDOW_END &&
            latestCheck?.let { isPositive(it.result) } != true
        val checkDue = lastMating.matingDate.plusDays(CHECK_DUE_DAYS)

        return when {
            latestCheck != null && isPositive(latestCheck.result) -> EweStatus(
                eweId, EwePhase.PREGNANT, lastMating.id, lastMating.matingDate,
                latestCheck.expectedKindlingDate ?: lastMating.expectedKindlingDate,
                null, null, false, null,
            )
            latestCheck != null && latestCheck.result == PregnancyResult.NEGATIVE -> EweStatus(
                eweId, EwePhase.OPEN, lastMating.id, lastMating.matingDate,
                null, null, nextHeat, returnSuspected, null,
            )
            returnSuspected -> EweStatus(
                eweId, EwePhase.RETURN_SUSPECTED, lastMating.id, lastMating.matingDate,
                null, null, nextHeat, true, null,
            )
            days(lastMating.matingDate, today) >= CHECK_DUE_DAYS -> EweStatus(
                eweId, EwePhase.CHECK_OVERDUE, lastMating.id, lastMating.matingDate,
                lastMating.expectedKindlingDate, checkDue, null, false, null,
            )
            else -> EweStatus(
                eweId, EwePhase.MATED, lastMating.id, lastMating.matingDate,
                lastMating.expectedKindlingDate, checkDue, null, false, null,
            )
        }
    }

    fun eweStatuses(
        animals: List<Animal>,
        matings: List<Mating>,
        checks: List<PregnancyCheck>,
        kindlings: List<Kindling>,
        heats: List<HeatObservation>,
        today: LocalDate,
    ): List<EweStatus> = animals
        .filter { it.deletedAt == null && it.lifeStatus == LifeStatus.ALIVE && it.sex == Sex.FEMALE }
        .map { eweStatus(it.id, matings, checks, kindlings, heats, today) }

    // ==================== Prévisions d'agnelage (UNION saillies + diagnostics) ====================

    enum class ForecastSource { MATING, PREGNANCY_CHECK }

    data class KindlingForecast(
        val eweId: String,
        val date: LocalDate,
        val source: ForecastSource,
        val matingId: String?,
        val checkId: String?,
        val confirmed: Boolean,
    )

    /** Saillies clôturées : liées à un agnelage, OU suivies d'un agnelage daté de la même brebis. */
    private fun consumedMatingIds(matings: List<Mating>, kindlings: List<Kindling>): Set<String> {
        val linked = kindlings.mapNotNull { it.matingId }.toSet()
        val byMother = kindlings.groupBy { it.motherId }
        val dated = matings
            .filter { m -> byMother[m.eweId].orEmpty().any { !it.kindlingDate.isBefore(m.matingDate) } }
            .map { it.id }
        return linked + dated
    }

    private fun latestCheckFor(mating: Mating, checks: List<PregnancyCheck>): PregnancyCheck? =
        checks
            .filter {
                it.animalId == mating.eweId &&
                    (it.matingId == mating.id || (it.matingId == null && !it.checkDate.isBefore(mating.matingDate)))
            }
            .maxByOrNull { it.checkDate }

    /**
     * CORRIGE LE TROU « saillies seules » : une saillie non consommée portant une date
     * prévisionnelle produit une prévision MÊME sans échographie. Déduplication par brebis :
     * le diagnostic positif (confirmé) prime sur la saillie ; un diagnostic négatif annule
     * la prévision de la saillie. Fenêtre [today, today + horizonDays].
     */
    fun kindlingForecasts(
        matings: List<Mating>,
        checks: List<PregnancyCheck>,
        kindlings: List<Kindling>,
        today: LocalDate,
        horizonDays: Long = FORECAST_HORIZON_DAYS,
    ): List<KindlingForecast> {
        val limit = today.plusDays(horizonDays)
        val activeMatings = matings.filter { it.deletedAt == null }
        val activeChecks = checks.filter { it.deletedAt == null }
        val activeKindlings = kindlings.filter { it.deletedAt == null }
        val consumed = consumedMatingIds(activeMatings, activeKindlings)
        val kindlingsByMother = activeKindlings.groupBy { it.motherId }
        val matingById = activeMatings.associateBy { it.id }

        // 1) Diagnostics positifs non suivis d'un agnelage (date du check, sinon saillie liée).
        val bestCheckByEwe = activeChecks
            .filter { c ->
                if (!isPositive(c.result)) return@filter false
                val expected = c.expectedKindlingDate ?: c.matingId?.let { matingById[it]?.expectedKindlingDate }
                    ?: return@filter false
                if (expected.isBefore(today) || expected.isAfter(limit)) return@filter false
                kindlingsByMother[c.animalId].orEmpty().none { !it.kindlingDate.isBefore(c.checkDate) }
            }
            .groupBy { it.animalId }
            .mapValues { (_, list) -> list.maxByOrNull { it.checkDate }!! }

        // 2) Saillies non consommées, sans diagnostic positif récent ni négatif dernier.
        val bestMatingByEwe = activeMatings
            .filter { m ->
                if (m.id in consumed || m.eweId in bestCheckByEwe.keys) return@filter false
                val expected = m.expectedKindlingDate ?: return@filter false
                if (expected.isBefore(today) || expected.isAfter(limit)) return@filter false
                val latest = latestCheckFor(m, activeChecks)
                latest == null || (!isPositive(latest.result) && latest.result != PregnancyResult.NEGATIVE)
            }
            .groupBy { it.eweId }
            .mapValues { (_, list) -> list.maxByOrNull { it.matingDate }!! }

        val fromChecks = bestCheckByEwe.map { (ewe, c) ->
            val expected = c.expectedKindlingDate ?: matingById[c.matingId]?.expectedKindlingDate!!
            KindlingForecast(ewe, expected, ForecastSource.PREGNANCY_CHECK, c.matingId, c.id, true)
        }
        val fromMatings = bestMatingByEwe.map { (ewe, m) ->
            KindlingForecast(ewe, m.expectedKindlingDate!!, ForecastSource.MATING, m.id, null, false)
        }
        return (fromChecks + fromMatings).sortedWith(compareBy({ it.date }, { it.eweId }))
    }

    // ==================== Chaleurs : prédiction & retour suspecté ====================

    data class HeatInsight(
        val eweId: String,
        val lastHeatDate: LocalDate,
        val nextHeatDate: LocalDate,
        val daysUntilNextHeat: Long,
        val returnSuspected: Boolean,
        val returnMatingId: String?,
    )

    fun heatInsights(
        heats: List<HeatObservation>,
        matings: List<Mating>,
        checks: List<PregnancyCheck>,
        today: LocalDate,
    ): List<HeatInsight> = heats
        .filter { it.deletedAt == null }
        .groupBy { it.eweId }
        .map { (ewe, list) ->
            val last = list.maxByOrNull { it.observedDate }!!
            val lastMating = matings
                .filter { it.deletedAt == null && it.eweId == ewe }
                .maxByOrNull { it.matingDate }
            val positiveAfter = lastMating != null && checks.any {
                it.deletedAt == null && it.animalId == ewe &&
                    isPositive(it.result) && !it.checkDate.isBefore(lastMating.matingDate)
            }
            val gap = lastMating?.let { days(it.matingDate, last.observedDate) }
            val suspected = gap != null && gap in RETURN_WINDOW_START..RETURN_WINDOW_END && !positiveAfter
            val next = last.observedDate.plusDays(CYCLE_DAYS)
            HeatInsight(
                eweId = ewe,
                lastHeatDate = last.observedDate,
                nextHeatDate = next,
                daysUntilNextHeat = days(today, next),
                returnSuspected = suspected,
                returnMatingId = if (suspected) lastMating?.id else null,
            )
        }
        .sortedBy { it.nextHeatDate }

    /**
     * Taux de NON-RETOUR (proxy documenté, pas un diagnostic) : parmi les saillies dont la
     * fenêtre 18–24 j est écoulée, fraction sans chaleur de retour ni diagnostic négatif.
     * Aucune saillie éligible → null.
     */
    fun nonReturnRatePercent(
        matings: List<Mating>,
        heats: List<HeatObservation>,
        checks: List<PregnancyCheck>,
        today: LocalDate,
    ): Double? {
        val eligible = matings.filter {
            it.deletedAt == null && !it.matingDate.isAfter(today.minusDays(RETURN_WINDOW_END))
        }
        if (eligible.isEmpty()) return null
        val nonReturn = eligible.count { m ->
            val heatReturn = heats.any {
                it.deletedAt == null && it.eweId == m.eweId &&
                    days(m.matingDate, it.observedDate) in RETURN_WINDOW_START..RETURN_WINDOW_END
            }
            val negative = checks.any {
                it.deletedAt == null && it.animalId == m.eweId &&
                    it.result == PregnancyResult.NEGATIVE &&
                    !it.checkDate.isBefore(m.matingDate) &&
                    (it.matingId == m.id || it.matingId == null)
            }
            !heatReturn && !negative
        }
        return nonReturn.toDouble() / eligible.size * 100.0
    }

    // ==================== KPIs de période ====================

    data class ReproKpis(
        val matingCount: Int = 0,
        val exposedEwes: Int = 0,
        val lambedEwes: Int = 0,
        val kindlingCount: Int = 0,
        val bornAlive: Int = 0,
        val stillborn: Int = 0,
        val fertilityPercent: Double? = null,
        val prolificacy: Double? = null,
        val meanLambingIntervalDays: Double? = null,
        val nonReturnPercent: Double? = null,
        val checksPositive: Int = 0,
        val checksNegative: Int = 0,
    )

    /**
     * Fertilité / prolificité déléguées à [ReproductionMetrics] (cohorte non recouvrante →
     * INVALID_INPUT → null, jamais un % inventé). Intervalle moyen = moyenne des intervalles
     * PAR brebis (une brebis = une voix), calculée sur l'historique complet via le moteur.
     */
    fun summarize(
        matings: List<Mating>,
        checks: List<PregnancyCheck>,
        kindlings: List<Kindling>,
        heats: List<HeatObservation>,
        range: DateRange,
        today: LocalDate,
    ): ReproKpis {
        val ms = matings.filter { it.deletedAt == null && range.contains(it.matingDate) }
        val cs = checks.filter { it.deletedAt == null && range.contains(it.checkDate) }
        val ks = kindlings.filter { it.deletedAt == null && range.contains(it.kindlingDate) }
        val exposed = ms.map { it.eweId }.distinct().size
        val lambed = ks.map { it.motherId }.distinct().size
        val bornAlive = ks.sumOf { it.bornAliveCount }
        val intervals = kindlings
            .filter { it.deletedAt == null }
            .groupBy { it.motherId }
            .mapNotNull { (_, list) ->
                ReproductionMetrics.meanLambingIntervalDays(list.map { it.kindlingDate }).valueOrNull()
            }
        return ReproKpis(
            matingCount = ms.size,
            exposedEwes = exposed,
            lambedEwes = lambed,
            kindlingCount = ks.size,
            bornAlive = bornAlive,
            stillborn = ks.sumOf { it.stillbornCount },
            fertilityPercent = ReproductionMetrics.fertilityPercent(lambed, exposed).valueOrNull(),
            prolificacy = ReproductionMetrics.prolificacy(bornAlive, lambed).valueOrNull(),
            meanLambingIntervalDays = intervals.takeIf { it.isNotEmpty() }?.average(),
            nonReturnPercent = nonReturnRatePercent(ms, heats, checks, today),
            checksPositive = cs.count { isPositive(it.result) },
            checksNegative = cs.count { it.result == PregnancyResult.NEGATIVE },
        )
    }

    // ==================== Avancement de campagne ====================

    data class CampaignProgress(
        val campaignId: String,
        val lotId: String?,
        val eweCount: Int?,
        val matingCount: Int,
        val matedEwes: Int,
        val confirmedEwes: Int,
        val lambedEwes: Int,
        val expectedFirst: LocalDate?,
        val expectedLast: LocalDate?,
    )

    fun campaignProgress(
        campaign: MatingCampaign,
        animals: List<Animal>,
        matings: List<Mating>,
        checks: List<PregnancyCheck>,
        kindlings: List<Kindling>,
    ): CampaignProgress {
        val ms = matings.filter { it.deletedAt == null && it.campaignId == campaign.id }
        val matingIds = ms.map { it.id }.toSet()
        val mated = ms.map { it.eweId }.toSet()
        val confirmed = checks
            .filter { it.deletedAt == null && isPositive(it.result) }
            .filter { it.matingId in matingIds || (it.matingId == null && it.animalId in mated && !it.checkDate.isBefore(campaign.startDate)) }
            .map { it.animalId }.toSet()
        val lambed = kindlings
            .filter { it.deletedAt == null }
            .filter { it.matingId in matingIds || (it.motherId in mated && !it.kindlingDate.isBefore(campaign.startDate)) }
            .map { it.motherId }.toSet()
        val window = ms.mapNotNull { it.expectedKindlingDate }
        val lotId = campaign.lotId
        return CampaignProgress(
            campaignId = campaign.id,
            lotId = lotId,
            eweCount = lotId?.let { id ->
                animals.count { it.deletedAt == null && it.lifeStatus == LifeStatus.ALIVE && it.sex == Sex.FEMALE && it.lotId == id }
            },
            matingCount = ms.size,
            matedEwes = mated.size,
            confirmedEwes = confirmed.size,
            lambedEwes = lambed.size,
            expectedFirst = window.minOrNull(),
            expectedLast = window.maxOrNull(),
        )
    }

    // ==================== Garde-fous de saisie (NON bloquants) ====================

    enum class MatingWarningKind {
        EWE_ALREADY_PREGNANT, MATING_BEFORE_BIRTH, TOO_YOUNG, DUPLICATE_CYCLE,
        INBREEDING_RISK, UNKNOWN_PEDIGREE, POSTPARTUM_REST,
    }

    data class MatingWarning(val kind: MatingWarningKind, val detail: String? = null)

    fun matingWarnings(
        ewe: Animal?,
        ram: Animal?,
        matingDate: LocalDate,
        existingMatings: List<Mating>,
        checks: List<PregnancyCheck>,
        kindlings: List<Kindling>,
        pedigree: Map<String, PedigreeAnimal>,
        excludeMatingId: String? = null,
    ): List<MatingWarning> {
        val result = mutableListOf<MatingWarning>()
        if (ewe != null) {
            val birth = ewe.birthDate
            if (birth != null) {
                if (matingDate.isBefore(birth)) result += MatingWarning(MatingWarningKind.MATING_BEFORE_BIRTH)
                else if (days(birth, matingDate) < MIN_BREEDING_AGE_DAYS) result += MatingWarning(MatingWarningKind.TOO_YOUNG)
            }
            val lastPositive = checks
                .filter { it.deletedAt == null && it.animalId == ewe.id && isPositive(it.result) }
                .maxByOrNull { it.checkDate }
            val pregnantByCheck = lastPositive != null && kindlings.none {
                it.deletedAt == null && it.motherId == ewe.id && !it.kindlingDate.isBefore(lastPositive.checkDate)
            }
            if (ewe.physiologicalStatus == PhysiologicalStatus.PREGNANT || pregnantByCheck) {
                result += MatingWarning(MatingWarningKind.EWE_ALREADY_PREGNANT)
            }
            if (existingMatings.any {
                    it.deletedAt == null && it.id != excludeMatingId &&
                        abs(days(it.matingDate, matingDate)) < DUPLICATE_WINDOW_DAYS
                }
            ) {
                result += MatingWarning(MatingWarningKind.DUPLICATE_CYCLE)
            }
            // LOT R4 — repos post-partum : agnelage récent (< 42 j) avant la saillie saisie.
            val lastKindling = kindlings
                .filter { it.deletedAt == null && it.motherId == ewe.id }
                .maxByOrNull { it.kindlingDate }
            if (lastKindling != null && !matingDate.isBefore(lastKindling.kindlingDate) &&
                days(lastKindling.kindlingDate, matingDate) < POSTPARTUM_REST_DAYS
            ) {
                result += MatingWarning(MatingWarningKind.POSTPARTUM_REST)
            }
        }
        if (ewe != null && ram != null) {
            val risk = GeneticsMetrics.assessMatingRisk(ram.id, ewe.id, pedigree)
            when (risk.level) {
                RiskLevel.HIGH, RiskLevel.MODERATE ->
                    result += MatingWarning(MatingWarningKind.INBREEDING_RISK, risk.level.name)
                RiskLevel.UNKNOWN ->
                    result += MatingWarning(MatingWarningKind.UNKNOWN_PEDIGREE)
                RiskLevel.LOW -> Unit
            }
        }
        return result
    }

    // ==================== Diagnostic : candidates & cohérence ====================

    enum class CheckWarningKind { BEFORE_MATING, TOO_EARLY, NO_MATING }

    /** Saillies candidates pour un diagnostic : non consommées, datées ≤ date du diagnostic. */
    fun candidateMatingsForCheck(
        eweId: String,
        checkDate: LocalDate,
        matings: List<Mating>,
        kindlings: List<Kindling>,
    ): List<Mating> {
        val active = matings.filter { it.deletedAt == null && it.eweId == eweId }
        val consumed = consumedMatingIds(active, kindlings.filter { it.deletedAt == null })
        return active
            .filter { it.id !in consumed && !it.matingDate.isAfter(checkDate) }
            .sortedByDescending { it.matingDate }
    }

    fun suggestMatingForCheck(candidates: List<Mating>): String? = candidates.firstOrNull()?.id

    fun checkWarnings(checkDate: LocalDate, mating: Mating?): List<CheckWarningKind> {
        if (mating == null) return listOf(CheckWarningKind.NO_MATING)
        val result = mutableListOf<CheckWarningKind>()
        if (checkDate.isBefore(mating.matingDate)) result += CheckWarningKind.BEFORE_MATING
        else if (days(mating.matingDate, checkDate) < 30L) result += CheckWarningKind.TOO_EARLY
        return result
    }
}