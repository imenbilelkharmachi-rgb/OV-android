package com.ovigest.feature.taskassistant

import androidx.annotation.StringRes
import com.ovigest.core.domain.model.TaskAnimalRef
import com.ovigest.core.domain.model.TaskCampaignRef
import com.ovigest.core.domain.model.TaskDomain
import com.ovigest.core.domain.model.TaskStockRef
import com.ovigest.core.domain.model.TaskWeighingRef
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * Suggestion dérivée de données RÉELLES (aucune invention) : id déterministe pour
 * clés LazyColumn stables, catalogKey = planification en un tap via le catalogue.
 *
 * Aligné sur le domaine réel :
 *  - TaskStockRef expose `thresholdKg` (seuil d'alerte) → stock sous seuil ;
 *  - TaskCampaignRef.end est nullable → agnelage dérivé (fin + 150 j) UNIQUEMENT si fin connue ;
 *  - les suggestions d'agnelage relèvent de TaskDomain.REPRODUCTION.
 */
data class TaskSuggestion(
    val id: String,
    val domain: TaskDomain,
    val date: LocalDate,
    @StringRes val titleRes: Int,
    @StringRes val bodyRes: Int,
    val args: List<Any> = emptyList(),
    val catalogKey: String? = null,
)

object TaskSuggestionEngine {

    const val WEIGH_GAP_DAYS = 30L
    const val LAMBING_WINDOW_DAYS = 42L
    private const val LAMBING_PREP_OFFSET = 35L
    private const val GESTATION_DAYS = 150L

    fun suggest(
        today: LocalDate,
        animals: List<TaskAnimalRef>,
        campaigns: List<TaskCampaignRef>,
        stocks: List<TaskStockRef>,
        weighings: List<TaskWeighingRef>,
    ): List<TaskSuggestion> {
        val out = mutableListOf<TaskSuggestion>()

        // 1) Stock sous le seuil d'alerte (seuil renseigné et strictement positif).
        stocks.forEach { stock ->
            val threshold = stock.thresholdKg
            if (threshold != null && threshold > 0.0 &&
                stock.quantityKg.isFinite() && stock.quantityKg <= threshold
            ) {
                out += TaskSuggestion(
                    id = "stock.${stock.id}",
                    domain = TaskDomain.NUTRITION,
                    date = today,
                    titleRes = R.string.ta_sug_stock_title,
                    bodyRes = R.string.ta_sug_stock_body,
                    args = listOf(stock.name, stock.quantityKg, threshold),
                    catalogKey = "nutrition_stock",
                )
            }
        }

        // 2) Pesée : première pesée manquante, ou écart > seuil.
        if (animals.isNotEmpty()) {
            val last = weighings.maxOfOrNull { it.date }
            if (last == null) {
                out += TaskSuggestion(
                    id = "weigh.first",
                    domain = TaskDomain.GROWTH,
                    date = today,
                    titleRes = R.string.ta_sug_first_weigh_title,
                    bodyRes = R.string.ta_sug_first_weigh_body,
                    catalogKey = "growth_weigh",
                )
            } else {
                val gap = ChronoUnit.DAYS.between(last, today)
                if (gap > WEIGH_GAP_DAYS) {
                    out += TaskSuggestion(
                        id = "weigh.gap",
                        domain = TaskDomain.GROWTH,
                        date = today,
                        titleRes = R.string.ta_sug_weigh_title,
                        bodyRes = R.string.ta_sug_weigh_body,
                        args = listOf(gap),
                        catalogKey = "growth_weigh",
                    )
                }
            }
        }

        // 3) Préparation d'agnelage : dérivée de la fin de campagne (+ gestation), si connue.
        campaigns.forEach { campaign ->
            val end = campaign.end ?: return@forEach
            val lambing = end.plusDays(GESTATION_DAYS)
            val days = ChronoUnit.DAYS.between(today, lambing)
            if (days in 0..LAMBING_WINDOW_DAYS) {
                val prep = lambing.minusDays(LAMBING_PREP_OFFSET)
                out += TaskSuggestion(
                    id = "lambing.${campaign.id}",
                    domain = TaskDomain.REPRODUCTION,
                    date = if (prep.isBefore(today)) today else prep,
                    titleRes = R.string.ta_sug_lambing_title,
                    bodyRes = R.string.ta_sug_lambing_body,
                    args = listOf(campaign.name, days),
                    catalogKey = "lambing_prep",
                )
            }
        }

        return out.sortedWith(compareBy({ it.date }, { it.id }))
    }
}