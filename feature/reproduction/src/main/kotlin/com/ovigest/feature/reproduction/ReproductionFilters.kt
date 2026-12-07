package com.ovigest.feature.reproduction

import com.ovigest.core.domain.model.HeatObservation
import com.ovigest.core.domain.model.Mating
import com.ovigest.core.domain.model.MatingCampaign
import com.ovigest.core.zootech.DateRange
import java.time.LocalDate

/**
 * LOT R2 — période d'analyse du module Reproduction.
 * [ALL] est le DÉFAUT : le comportement historique de la liste (tout l'historique) est préservé
 * tant que l'éleveur ne choisit pas de période.
 */
enum class ReproductionPeriod { ALL, MONTH, DAYS30, YEAR }

/**
 * Filtres combinables (null = ignoré).
 * [eweId] s'applique aux saillies ET aux chaleurs ; [ramId] et [campaignId] ne concernent
 * que les saillies (une chaleur observée ne porte ni bélier ni campagne).
 */
data class ReproductionFilter(
    val period: ReproductionPeriod = ReproductionPeriod.ALL,
    val eweId: String? = null,
    val ramId: String? = null,
    val campaignId: String? = null,
) {
    val isActive: Boolean
        get() = period != ReproductionPeriod.ALL || eweId != null || ramId != null || campaignId != null
}

/**
 * Filtrage PUR des listes du module (testé JVM, pattern LambingAnalytics).
 * Les supprimés logiques sont exclus par défense (tombstones = sync, jamais les listes).
 */
internal object ReproductionFilters {

    fun range(period: ReproductionPeriod, today: LocalDate): DateRange? = when (period) {
        ReproductionPeriod.ALL -> null
        ReproductionPeriod.MONTH -> DateRange(today.withDayOfMonth(1), today)
        ReproductionPeriod.DAYS30 -> DateRange(today.minusDays(29), today)
        ReproductionPeriod.YEAR -> DateRange(today.withDayOfYear(1), today)
    }

    fun matings(matings: List<Mating>, filter: ReproductionFilter, today: LocalDate): List<Mating> {
        val range = range(filter.period, today)
        return matings.filter { mating ->
            mating.deletedAt == null &&
                (range == null || range.contains(mating.matingDate)) &&
                (filter.eweId == null || mating.eweId == filter.eweId) &&
                (filter.ramId == null || mating.ramId == filter.ramId) &&
                (filter.campaignId == null || mating.campaignId == filter.campaignId)
        }.sortedByDescending { it.matingDate }
    }

    /** Chaleurs : brebis + période uniquement (bélier/campagne sans objet sur une observation). */
    fun heats(heats: List<HeatObservation>, filter: ReproductionFilter, today: LocalDate): List<HeatObservation> {
        val range = range(filter.period, today)
        return heats.filter { heat ->
            heat.deletedAt == null &&
                (range == null || range.contains(heat.observedDate)) &&
                (filter.eweId == null || heat.eweId == filter.eweId)
        }.sortedByDescending { it.observedDate }
    }

    /**
     * Campagnes : identifiant + CHEVAUCHEMENT de la période.
     * Une campagne sans date de fin est considérée EN COURS (active jusqu'à la fin de la période) :
     * aucune date de clôture n'est inventée.
     */
    fun campaigns(
        campaigns: List<MatingCampaign>,
        filter: ReproductionFilter,
        today: LocalDate,
    ): List<MatingCampaign> {
        val range = range(filter.period, today)
        return campaigns.filter { campaign ->
            campaign.deletedAt == null &&
                (filter.campaignId == null || campaign.id == filter.campaignId) &&
                (range == null || overlaps(campaign, range))
        }.sortedByDescending { it.startDate }
    }

    private fun overlaps(campaign: MatingCampaign, range: DateRange): Boolean {
        val end = campaign.endDate ?: range.to
        return !campaign.startDate.isAfter(range.to) && !end.isBefore(range.from)
    }
}