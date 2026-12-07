package com.ovigest.feature.reproduction

import com.ovigest.core.domain.model.HeatObservation
import com.ovigest.core.domain.model.Mating
import java.time.LocalDate

/**
 * LOT R3 — périmètre du SUIVI (option a : lectures ciblées, aucun flux global de diagnostics).
 * [ids] est borné ; [eligible] est le nombre réel de brebis actives → l'UI affiche la couverture.
 */
data class TrackedEwes(val ids: List<String>, val eligible: Int) {
    val isPartial: Boolean get() = ids.size < eligible
}

enum class EwePhaseUi { OPEN, MATED, CHECK_OVERDUE, PREGNANT, LAMBED, RETURN_SUSPECTED }

data class EweStatusUi(
    val eweId: String,
    val phase: EwePhaseUi,
    val lastMatingDate: LocalDate?,
    val expectedKindlingDate: LocalDate?,
    val checkDueDate: LocalDate?,
    val nextHeatDate: LocalDate?,
    val returnSuspected: Boolean,
    val lastKindlingDate: LocalDate?,
)

data class HeatInsightUi(
    val eweId: String,
    val lastHeatDate: LocalDate,
    val nextHeatDate: LocalDate,
    val daysUntilNextHeat: Long,
    val returnSuspected: Boolean,
)

data class CampaignProgressUi(
    val campaignId: String,
    val eweCount: Int?,
    val matingCount: Int,
    val matedEwes: Int,
    val confirmedEwes: Int,
    val lambedEwes: Int,
    val expectedFirst: LocalDate?,
    val expectedLast: LocalDate?,
    /** Des brebis de la campagne hors suivi : confirmations potentiellement sous-estimées. */
    val partial: Boolean,
)

data class ReproKpisUi(
    val matingCount: Int,
    val exposedEwes: Int,
    val lambedEwes: Int,
    val kindlingCount: Int,
    val bornAlive: Int,
    val stillborn: Int,
    val fertilityPercent: Double?,
    val prolificacy: Double?,
    val meanLambingIntervalDays: Double?,
    /** Proxy calculé sur les SEULES brebis suivies (diagnostics négatifs requis). */
    val nonReturnPercent: Double?,
    val nonReturnSample: Int,
)

enum class ReproAgendaKind { KINDLING, PREGNANCY_CHECK, HEAT }

data class ReproAgendaItem(
    val kind: ReproAgendaKind,
    val date: LocalDate,
    val eweId: String,
    val confirmed: Boolean = false,
)

/**
 * Sélection du périmètre de suivi, agenda unifié et conversions vers les modèles UI.
 * PUR (testé JVM). Le suivi est borné à l'ACTIVITÉ RÉCENTE (≈18 mois : gestation + post-partum
 * + retour en lutte), indépendamment de la période d'affichage des listes.
 */
internal object ReproductionOverview {

    const val TRACKED_EWE_LIMIT = 40
    const val ACTIVITY_WINDOW_DAYS = 540L
    const val AGENDA_HORIZON_DAYS = 60L
    const val KPI_DEFAULT_WINDOW_DAYS = 365L

    fun trackedEwes(
        matings: List<Mating>,
        heats: List<HeatObservation>,
        filter: ReproductionFilter,
        today: LocalDate,
        limit: Int = TRACKED_EWE_LIMIT,
    ): TrackedEwes {
        val from = today.minusDays(ACTIVITY_WINDOW_DAYS)
        val last = HashMap<String, LocalDate>()
        fun keep(eweId: String, date: LocalDate) {
            val current = last[eweId]
            if (current == null || date.isAfter(current)) last[eweId] = date
        }
        matings.filter {
            it.deletedAt == null && !it.matingDate.isBefore(from) &&
                (filter.eweId == null || it.eweId == filter.eweId) &&
                (filter.ramId == null || it.ramId == filter.ramId) &&
                (filter.campaignId == null || it.campaignId == filter.campaignId)
        }.forEach { keep(it.eweId, it.matingDate) }
        // Une chaleur ne porte ni bélier ni campagne : ces filtres excluent les chaleurs seules.
        heats.filter {
            it.deletedAt == null && !it.observedDate.isBefore(from) &&
                (filter.eweId == null || it.eweId == filter.eweId) &&
                filter.ramId == null && filter.campaignId == null
        }.forEach { keep(it.eweId, it.observedDate) }
        val ordered = last.entries
            .sortedWith(compareByDescending<Map.Entry<String, LocalDate>> { it.value }.thenBy { it.key })
            .map { it.key }
        return TrackedEwes(ordered.take(limit.coerceAtLeast(1)), ordered.size)
    }

    /** Agenda : agnelages (union), diagnostics à faire (retard inclus), chaleurs attendues. */
    fun agenda(
        today: LocalDate,
        forecasts: List<ReproductionAnalytics.KindlingForecast>,
        heats: List<HeatInsightUi>,
        statuses: List<EweStatusUi>,
        horizonDays: Long = AGENDA_HORIZON_DAYS,
    ): List<ReproAgendaItem> {
        val limit = today.plusDays(horizonDays)
        val items = mutableListOf<ReproAgendaItem>()
        forecasts.forEach { forecast ->
            if (!forecast.date.isAfter(limit)) {
                items += ReproAgendaItem(ReproAgendaKind.KINDLING, forecast.date, forecast.eweId, forecast.confirmed)
            }
        }
        statuses.forEach { status ->
            val due = status.checkDueDate
            if ((status.phase == EwePhaseUi.MATED || status.phase == EwePhaseUi.CHECK_OVERDUE) &&
                due != null && !due.isAfter(limit)
            ) {
                items += ReproAgendaItem(ReproAgendaKind.PREGNANCY_CHECK, due, status.eweId)
            }
        }
        val phases = statuses.associate { it.eweId to it.phase }
        heats.forEach { insight ->
            val phase = phases[insight.eweId]
            // Une chaleur « attendue » n'a de sens que sur brebis vide ou en retour suspecté.
            if ((phase == EwePhaseUi.OPEN || phase == EwePhaseUi.RETURN_SUSPECTED) &&
                !insight.nextHeatDate.isAfter(limit)
            ) {
                items += ReproAgendaItem(ReproAgendaKind.HEAT, insight.nextHeatDate, insight.eweId)
            }
        }
        return items.sortedWith(compareBy({ it.date }, { it.kind.ordinal }, { it.eweId }))
    }

    fun statusUi(status: ReproductionAnalytics.EweStatus): EweStatusUi = EweStatusUi(
        eweId = status.eweId,
        phase = when (status.phase) {
            ReproductionAnalytics.EwePhase.OPEN -> EwePhaseUi.OPEN
            ReproductionAnalytics.EwePhase.MATED -> EwePhaseUi.MATED
            ReproductionAnalytics.EwePhase.CHECK_OVERDUE -> EwePhaseUi.CHECK_OVERDUE
            ReproductionAnalytics.EwePhase.PREGNANT -> EwePhaseUi.PREGNANT
            ReproductionAnalytics.EwePhase.LAMBED -> EwePhaseUi.LAMBED
            ReproductionAnalytics.EwePhase.RETURN_SUSPECTED -> EwePhaseUi.RETURN_SUSPECTED
        },
        lastMatingDate = status.lastMatingDate,
        expectedKindlingDate = status.expectedKindlingDate,
        checkDueDate = status.checkDueDate,
        nextHeatDate = status.nextHeatDate,
        returnSuspected = status.returnSuspected,
        lastKindlingDate = status.lastKindlingDate,
    )

    fun heatUi(insight: ReproductionAnalytics.HeatInsight): HeatInsightUi = HeatInsightUi(
        eweId = insight.eweId,
        lastHeatDate = insight.lastHeatDate,
        nextHeatDate = insight.nextHeatDate,
        daysUntilNextHeat = insight.daysUntilNextHeat,
        returnSuspected = insight.returnSuspected,
    )

    fun campaignUi(progress: ReproductionAnalytics.CampaignProgress, partial: Boolean): CampaignProgressUi =
        CampaignProgressUi(
            campaignId = progress.campaignId,
            eweCount = progress.eweCount,
            matingCount = progress.matingCount,
            matedEwes = progress.matedEwes,
            confirmedEwes = progress.confirmedEwes,
            lambedEwes = progress.lambedEwes,
            expectedFirst = progress.expectedFirst,
            expectedLast = progress.expectedLast,
            partial = partial,
        )
}