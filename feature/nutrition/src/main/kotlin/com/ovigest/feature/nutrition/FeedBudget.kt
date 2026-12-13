package com.ovigest.feature.nutrition

import com.ovigest.core.domain.model.FeedStock
import com.ovigest.core.domain.model.Feedstuff
import com.ovigest.core.domain.model.RationIngredient
import com.ovigest.core.zootech.NutritionRequirements
import com.ovigest.core.zootech.valueOrNull
import java.time.LocalDate
import kotlin.math.ceil
import kotlin.math.floor

/**
 * LOT N3 — prévisions d'alimentation PURES du module Nutrition (testées JVM, pattern NutritionPlanning).
 *
 * Deux outils complémentaires, sans doublon avec N2 :
 * - BILAN D'UNE RATION SUR UN HORIZON (ration × effectif × jours, taux constant) :
 *   besoin par aliment, stock disponible, jours de couverture, date de rupture DANS l'horizon,
 *   quantité à acheter et coût estimé. Active NutritionRequirements.seasonalDryMatterNeedKg
 *   (fonction du moteur testée jusque-là sans appelant UI) pour le besoin de MS.
 * - SUGGESTION DE RÉAPPROVISIONNEMENT d'un stock depuis la consommation OUT observée
 *   (autonomie N2) : quantité conseillée pour tenir [REORDER_TARGET_DAYS] jours.
 *
 * Garanties d'honnêteté (alignées sur core/zootech et NutritionPlanning) :
 * - supprimés logiques exclus partout ; effectif/horizon invalides → null (aucune projection inventée) ;
 * - projection à TAUX CONSTANT documentée : pas de saisonnalité inventée ;
 * - rupture datée UNIQUEMENT si elle tombe dans l'horizon (au-delà : pas de date affichée) ;
 * - coût d'achat null si le prix de l'aliment manque ; coût total null si une ligne à acheter
 *   n'est pas valorisée (partiel signalé par pricedDeficitCount/deficitLineCount) ;
 * - MS : seuls les aliments RÉSOLUS contribuent ; couverture MS publiée seulement si tout est résolu.
 */

/** Ligne de bilan par aliment (quantités en kg TEL QUEL). */
data class FeedBudgetLine(
    val feedstuffId: String,
    val feedName: String,
    val perHeadKgPerDay: Double,
    val dailyNeedKg: Double,
    val horizonNeedKg: Double,
    val availableKg: Double,
    /** Jours de couverture au taux de la ration (null si besoin journalier nul). */
    val coverageDays: Double?,
    /** Date de rupture estimée, UNIQUEMENT si elle tombe dans l'horizon (sinon null). */
    val shortageDate: LocalDate?,
    val deficitKg: Double,
    /** Coût du déficit : 0 si rien à acheter, null si déficit > 0 et prix manquant. */
    val deficitCost: Double?,
)

/** Bilan COMPLET d'une ration sur un horizon (aucune écriture, aucun achat automatique). */
data class FeedBudgetSummary(
    val from: LocalDate,
    val days: Int,
    val headCount: Int,
    val lines: List<FeedBudgetLine>,
    /** Besoin de MS sur l'horizon (moteur zootechnique, aliments résolus uniquement). */
    val totalDmNeedKg: Double,
    /** MS disponible dans les stocks des aliments de la ration (aliment résolu uniquement). */
    val totalDmAvailableKg: Double,
    /** Couverture MS (%) — null si besoin nul ou aliment non résolu. */
    val dmCoveragePercent: Double?,
    /** false = un aliment de la ration est introuvable/supprimé (MS partielle). */
    val dmResolved: Boolean,
    /** Coût total des achats nécessaires — null si une ligne déficitaire n'est pas valorisée. */
    val totalDeficitCost: Double?,
    val deficitLineCount: Int,
    val pricedDeficitCount: Int,
    val fullyCovered: Boolean,
)

/** Suggestion de réapprovisionnement d'un stock (consommation observée, pas la ration). */
data class ReorderSuggestion(
    val stockId: String,
    val quantityKg: Double,
    val estimatedCost: Double?,
)

internal object FeedBudget {

    const val DEFAULT_HORIZON_DAYS = 90
    const val MAX_HORIZON_DAYS = 730

    /** Objectif de couverture d'un réapprovisionnement (jours) et seuil anti-bruit (kg). */
    const val REORDER_TARGET_DAYS = 30L
    const val REORDER_MIN_KG = 1.0

    /**
     * Bilan d'une ration pour [headCount] têtes sur [days] jours à partir de [today].
     * Ingrédients d'un même aliment CUMULÉS (deux lignes du même aliment = un besoin).
     * null si entrées invalides ou ration sans ingrédient actif.
     */
    fun compute(
        ingredients: List<RationIngredient>,
        headCount: Int,
        days: Int,
        today: LocalDate,
        feedstuffs: List<Feedstuff>,
        stocks: List<FeedStock>,
    ): FeedBudgetSummary? {
        if (headCount < 1 || days < 1 || days > MAX_HORIZON_DAYS) return null
        val active = ingredients.filter {
            it.deletedAt == null && it.quantityKgPerDay.isFinite() && it.quantityKgPerDay > 0.0
        }
        if (active.isEmpty()) return null
        val perHeadByFeed = active.groupBy { it.feedstuffId }
            .mapValues { (_, list) -> list.sumOf { it.quantityKgPerDay } }
        val feedsById = feedstuffs.filter { it.deletedAt == null }.associateBy { it.id }
        val stocksByFeed = stocks.filter { it.deletedAt == null && it.quantityKg.isFinite() }
            .groupBy { it.feedstuffId }

        val lines = perHeadByFeed.map { (feedId, perHead) ->
            val feed = feedsById[feedId]
            val daily = perHead * headCount
            val horizon = daily * days
            val available = stocksByFeed[feedId].orEmpty().sumOf { it.quantityKg }
            val coverage = if (daily > 0.0) available / daily else null
            val shortage = coverage?.takeIf { it < days.toDouble() }
                ?.let { today.plusDays(floor(it).toLong().coerceAtLeast(0L)) }
            val deficit = maxOf(0.0, horizon - available)
            val cost = when {
                deficit <= 0.0 -> 0.0
                feed?.pricePerKgAsFed != null -> deficit * feed.pricePerKgAsFed!!
                else -> null
            }
            FeedBudgetLine(
                feedstuffId = feedId,
                feedName = feed?.name ?: "—",
                perHeadKgPerDay = perHead,
                dailyNeedKg = daily,
                horizonNeedKg = horizon,
                availableKg = available,
                coverageDays = coverage,
                shortageDate = shortage,
                deficitKg = deficit,
                deficitCost = cost,
            )
        }.sortedWith(
            compareByDescending<FeedBudgetLine> { it.deficitKg }
                .thenBy { it.feedName }
                .thenBy { it.feedstuffId },
        )

        val resolved = lines.filter { feedsById[it.feedstuffId] != null }
        val dmResolved = resolved.size == lines.size
        val dailyDmPerHead = resolved.sumOf { line ->
            line.perHeadKgPerDay * feedsById.getValue(line.feedstuffId).dryMatterPct / 100.0
        }
        val dmNeed = NutritionRequirements.seasonalDryMatterNeedKg(dailyDmPerHead, headCount, days).valueOrNull() ?: 0.0
        val dmAvailable = resolved.sumOf { line ->
            line.availableKg * feedsById.getValue(line.feedstuffId).dryMatterPct / 100.0
        }
        val deficitLines = lines.filter { it.deficitKg > 0.0 }
        val pricedDeficits = deficitLines.filter { it.deficitCost != null }
        val totalCost = if (deficitLines.isEmpty()) 0.0
        else if (pricedDeficits.size == deficitLines.size) deficitLines.sumOf { it.deficitCost!! }
        else null
        return FeedBudgetSummary(
            from = today,
            days = days,
            headCount = headCount,
            lines = lines,
            totalDmNeedKg = dmNeed,
            totalDmAvailableKg = dmAvailable,
            dmCoveragePercent = if (dmResolved && dmNeed > 0.0) dmAvailable / dmNeed * 100.0 else null,
            dmResolved = dmResolved,
            totalDeficitCost = totalCost,
            deficitLineCount = deficitLines.size,
            pricedDeficitCount = pricedDeficits.size,
            fullyCovered = deficitLines.isEmpty(),
        )
    }

    /**
     * Quantité conseillée pour couvrir [targetDays] jours de consommation OBSERVÉE
     * (dailyUseKg issu de l'autonomie N2 — mouvements OUT tracés). Arrondi au kg supérieur.
     * null si consommation inconnue/nulle, stock supprimé ou besoin < [REORDER_MIN_KG].
     * Le coût est estimatif (prix courant de l'aliment), null si prix manquant.
     */
    fun reorderSuggestion(
        stock: FeedStock,
        dailyUseKg: Double?,
        feedstuffs: List<Feedstuff>,
        targetDays: Long = REORDER_TARGET_DAYS,
    ): ReorderSuggestion? {
        if (stock.deletedAt != null || targetDays < 1) return null
        val use = dailyUseKg?.takeIf { it.isFinite() && it > 0.0 } ?: return null
        val needed = use * targetDays - stock.quantityKg
        if (!needed.isFinite() || needed < REORDER_MIN_KG) return null
        val quantity = ceil(needed)
        val price = feedstuffs.firstOrNull { it.id == stock.feedstuffId && it.deletedAt == null }?.pricePerKgAsFed
        return ReorderSuggestion(
            stockId = stock.id,
            quantityKg = quantity,
            estimatedCost = price?.let { it * quantity }?.takeIf { it.isFinite() },
        )
    }
}