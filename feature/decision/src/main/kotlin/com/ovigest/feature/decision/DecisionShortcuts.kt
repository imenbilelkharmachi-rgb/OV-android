package com.ovigest.feature.decision

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AssistChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.ovigest.core.decision.ActionKind
import com.ovigest.core.decision.DecisionReport
import com.ovigest.core.decision.Recommendation

/**
 * LOT DECISION RACCOURCIS — cartographie « action / lacune → écran existant ».
 *
 * Ce module ne connaît AUCUNE route d'un autre module : il décrit des cibles typées
 * ([DecisionShortcut]) ; l'app fait la correspondance vers les routes réelles
 * (pattern DashboardDomain / DecisionTarget). Aucune fonctionnalité n'est dupliquée :
 * chaque raccourci ouvre un écran ou un formulaire EXISTANT, prérempli quand la route
 * le permet (fiche animal, édition animal, pesée, NEC, agnelage, plan de tâche).
 *
 * [LocalDecisionShortcut] est fourni par DecisionScreen : ActionCard, les lignes de
 * lacunes et l'onglet Programme héritent ainsi des raccourcis SANS changement de signature.
 *
 * LOT COPILOT v2 : raccourcis des nouvelles actions DATA_ANOMALY (fiche à corriger) et
 * RATION_COST_SWAP (ration + stock). Aucune route existante modifiée.
 */

enum class DecisionShortcutKind {
    ANIMAL_FICHE, ANIMAL_EDIT, WEIGHING, BCS,
    HEALTH_CARE, HEALTH_VACCINE, HEALTH_COPRO,
    MATING, PREGNANCY_CHECK, KINDLING_RECORD, WEANING,
    MILK_RECORD, TRANSACTION,
    FEED_EDITOR, FEED_STOCK, FEED_DISTRIBUTION, RATION,
    PEDIGREE, TASK_PLAN, MODULE,
}

data class DecisionShortcut(
    val kind: DecisionShortcutKind,
    val animalId: String? = null,
    val catalogKey: String? = null,
    val module: DecisionTarget? = null,
)

/** Gestionnaire injecté par l'écran (fourni par l'app via decisionScreen). No-op par défaut. */
val LocalDecisionShortcut = compositionLocalOf<(DecisionShortcut) -> Unit> { {} }

/** Gravité d'une donnée manquante : obligatoire / recommandée / facultative. */
enum class DecisionGapSeverity { REQUIRED, RECOMMENDED, OPTIONAL }

data class DecisionGapInfo(val severity: DecisionGapSeverity, val shortcut: DecisionShortcut?)

internal object DecisionShortcutMap {

    private fun fiche(animalId: String?) = DecisionShortcut(DecisionShortcutKind.ANIMAL_FICHE, animalId = animalId)
    private fun edit(animalId: String?) = DecisionShortcut(DecisionShortcutKind.ANIMAL_EDIT, animalId = animalId)
    private fun module(target: DecisionTarget) = DecisionShortcut(DecisionShortcutKind.MODULE, module = target)

    private fun firstWithGap(report: DecisionReport, vararg keys: String): String? =
        report.evaluations.firstOrNull { e -> keys.any { it in e.dataGapKeys } }?.animalId

    /**
     * Clé du catalogue Assistant tâches couvrant l'action — MIROIR VOLONTAIRE des clés de
     * déduplication de TaskProgramPlanner (contrat de chaînes du catalogue, pas une logique
     * dupliquée) : sert au préremplissage du plan de tâche (TaskPlanEditRoute(catalogKey)).
     */
    fun catalogKeyFor(kind: ActionKind): String? = when (kind) {
        ActionKind.WEIGHING_STALE, ActionKind.DATA_WEIGHING -> "growth_weigh"
        ActionKind.BCS_SCORING_DUE, ActionKind.DATA_BCS -> "repro_bcs"
        ActionKind.VACCINE_OVERDUE, ActionKind.VACCINE_DUE, ActionKind.PRE_LAMBING_VACCINE -> "health_vaccine"
        ActionKind.PARASITE_WATCH, ActionKind.PARASITE_CLUSTER -> "health_deworm"
        ActionKind.LOW_STOCK, ActionKind.STOCK_RUNOUT, ActionKind.STOCK_ORDER, ActionKind.DATA_STOCK_USAGE -> "nutrition_stock"
        ActionKind.RATION_IMBALANCE, ActionKind.RATION_TRANSITION, ActionKind.RATION_COST_SWAP -> "nutrition_ration"
        ActionKind.KINDLING_SOON, ActionKind.KINDLING_ESTIMATED -> "lambing_prep"
        ActionKind.WITHDRAWAL_ACTIVE -> "health_withdrawal_end"
        ActionKind.QUARANTINE_OVERDUE -> "health_quarantine_release"
        ActionKind.MARGIN_REVIEW, ActionKind.FEED_COST_REVIEW, ActionKind.DATA_ECON -> "economics_review"
        ActionKind.STORAGE_CHECK -> "infra_clean"
        else -> null
    }

    /** Raccourcis contextuels d'une recommandation (1 à 2 cibles, préremplies si possible). */
    fun forRecommendation(rec: Recommendation, report: DecisionReport): List<DecisionShortcut> {
        val first = rec.animalIds.firstOrNull()
        val primary: List<DecisionShortcut> = when (rec.kind) {
            ActionKind.WITHDRAWAL_ACTIVE -> listOfNotNull(first?.let { fiche(it) })
            ActionKind.QUARANTINE_OVERDUE, ActionKind.DISEASE_CLUSTER ->
                listOf(DecisionShortcut(DecisionShortcutKind.HEALTH_CARE, animalId = first))
            ActionKind.WEIGHT_LOSS -> listOf(
                DecisionShortcut(DecisionShortcutKind.WEIGHING, animalId = first),
                DecisionShortcut(DecisionShortcutKind.BCS, animalId = first),
            )
            ActionKind.STOCK_RUNOUT, ActionKind.LOW_STOCK, ActionKind.STOCK_ORDER,
            ActionKind.STOCK_OVERSTOCK, ActionKind.DATA_EXPIRY ->
                listOf(DecisionShortcut(DecisionShortcutKind.FEED_STOCK))
            ActionKind.KINDLING_SOON, ActionKind.KINDLING_ESTIMATED ->
                listOf(module(DecisionTarget.LAMBING), DecisionShortcut(DecisionShortcutKind.KINDLING_RECORD))
            ActionKind.VACCINE_OVERDUE, ActionKind.VACCINE_DUE, ActionKind.PRE_LAMBING_VACCINE ->
                listOf(DecisionShortcut(DecisionShortcutKind.HEALTH_VACCINE, animalId = first))
            ActionKind.PREGNANCY_CHECK_DUE, ActionKind.PREGNANCY_CHECK_OVERDUE ->
                listOf(DecisionShortcut(DecisionShortcutKind.PREGNANCY_CHECK, animalId = first))
            ActionKind.WEIGHING_STALE -> listOf(DecisionShortcut(DecisionShortcutKind.WEIGHING, animalId = first))
            ActionKind.DATA_WEIGHING -> listOf(DecisionShortcut(DecisionShortcutKind.WEIGHING,
                animalId = first ?: firstWithGap(report, "gap_growth")))
            ActionKind.WEAN_PLAN, ActionKind.WEAN_OVERDUE ->
                listOf(DecisionShortcut(DecisionShortcutKind.WEANING, animalId = first))
            ActionKind.COMMERCIAL_READY -> listOf(DecisionShortcut(DecisionShortcutKind.TRANSACTION), fiche(first))
            ActionKind.FLUSHING_PREP -> listOf(DecisionShortcut(DecisionShortcutKind.RATION))
            ActionKind.HEAT_STRESS_PREP, ActionKind.WATER_SUPPLY, ActionKind.LOT_OVERCROWD, ActionKind.STORAGE_CHECK ->
                listOf(module(DecisionTarget.FLOCK))
            ActionKind.FERTILITY_REVIEW -> listOf(DecisionShortcut(DecisionShortcutKind.MATING))
            ActionKind.NEONATAL_REVIEW -> listOf(DecisionShortcut(DecisionShortcutKind.KINDLING_RECORD))
            ActionKind.FEED_COST_REVIEW, ActionKind.MARGIN_REVIEW, ActionKind.DATA_ECON ->
                listOf(DecisionShortcut(DecisionShortcutKind.TRANSACTION))
            ActionKind.SIRE_ROTATION, ActionKind.MATING_RISK, ActionKind.RENEWAL_PLAN ->
                listOf(module(DecisionTarget.GENETICS))
            ActionKind.DATA_COMPLETION -> listOf(edit(first))
            ActionKind.BCS_LOW_LATE_GESTATION, ActionKind.BCS_LOW, ActionKind.BCS_LOSS -> listOf(
                DecisionShortcut(DecisionShortcutKind.RATION),
                DecisionShortcut(DecisionShortcutKind.BCS, animalId = first),
            )
            ActionKind.BCS_SCORING_DUE -> listOf(DecisionShortcut(DecisionShortcutKind.BCS, animalId = first))
            ActionKind.DATA_BCS -> listOf(DecisionShortcut(DecisionShortcutKind.BCS,
                animalId = first ?: firstWithGap(report, "gap_bcs")))
            ActionKind.RAM_BSE -> listOf(DecisionShortcut(DecisionShortcutKind.HEALTH_CARE, animalId = first))
            ActionKind.MILK_DROP, ActionKind.MILK_RECORD_STALE, ActionKind.DRY_OFF_PLAN ->
                listOf(DecisionShortcut(DecisionShortcutKind.MILK_RECORD, animalId = first))
            ActionKind.PARASITE_WATCH, ActionKind.PARASITE_CLUSTER ->
                listOf(DecisionShortcut(DecisionShortcutKind.HEALTH_COPRO, animalId = first))
            ActionKind.CULL_REVIEW -> listOfNotNull(first?.let { fiche(it) }, DecisionShortcut(DecisionShortcutKind.TRANSACTION))
            ActionKind.REPLACEMENT_SELECTION -> listOfNotNull(first?.let { fiche(it) }, module(DecisionTarget.GENETICS))
            ActionKind.DATA_BIRTHDATES -> listOf(edit(report.evaluations.firstOrNull { it.ageDays == null }?.animalId))
            ActionKind.DATA_PEDIGREE -> listOf(edit(firstWithGap(report, "gap_genetics")))
            ActionKind.DATA_REPRO -> listOf(DecisionShortcut(DecisionShortcutKind.MATING))
            ActionKind.RATION_IMBALANCE, ActionKind.RATION_TRANSITION ->
                listOf(DecisionShortcut(DecisionShortcutKind.RATION))
            ActionKind.DATA_FEED_PRICES, ActionKind.DATA_FEED_ANALYSIS ->
                listOf(DecisionShortcut(DecisionShortcutKind.FEED_EDITOR))
            ActionKind.DATA_STOCK_USAGE -> listOf(DecisionShortcut(DecisionShortcutKind.FEED_DISTRIBUTION))
            // ---- LOT COPILOT v2 ----
            ActionKind.DATA_ANOMALY -> listOfNotNull(first?.let { edit(it) })
            ActionKind.RATION_COST_SWAP -> listOf(
                DecisionShortcut(DecisionShortcutKind.RATION),
                DecisionShortcut(DecisionShortcutKind.FEED_STOCK),
            )
        }
        return primary.filter { it.kind != DecisionShortcutKind.ANIMAL_FICHE || it.animalId != null }
    }

    /** Gravité + raccourci de saisie pour une lacune (animal, troupeau ou alimentation). */
    fun forGap(key: String, animalId: String?, report: DecisionReport?): DecisionGapInfo {
        fun s(kind: DecisionShortcutKind, aid: String? = animalId) = DecisionShortcut(kind, animalId = aid)
        return when (key) {
            "gap_growth" -> DecisionGapInfo(DecisionGapSeverity.REQUIRED, s(DecisionShortcutKind.WEIGHING))
            "gap_repro" -> DecisionGapInfo(DecisionGapSeverity.REQUIRED, s(DecisionShortcutKind.MATING))
            "gap_maternal" -> DecisionGapInfo(DecisionGapSeverity.REQUIRED, s(DecisionShortcutKind.KINDLING_RECORD))
            "gap_sire_fertility" -> DecisionGapInfo(DecisionGapSeverity.RECOMMENDED, s(DecisionShortcutKind.PREGNANCY_CHECK))
            "gap_health" -> DecisionGapInfo(DecisionGapSeverity.RECOMMENDED, s(DecisionShortcutKind.HEALTH_CARE))
            "gap_genetics" -> DecisionGapInfo(DecisionGapSeverity.RECOMMENDED, s(DecisionShortcutKind.ANIMAL_EDIT))
            "gap_economics" -> DecisionGapInfo(DecisionGapSeverity.RECOMMENDED, s(DecisionShortcutKind.TRANSACTION))
            "gap_dam" -> DecisionGapInfo(DecisionGapSeverity.REQUIRED, s(DecisionShortcutKind.ANIMAL_EDIT))
            "gap_bcs" -> DecisionGapInfo(DecisionGapSeverity.RECOMMENDED, s(DecisionShortcutKind.BCS))
            "gap_milk" -> DecisionGapInfo(DecisionGapSeverity.REQUIRED, s(DecisionShortcutKind.MILK_RECORD))
            "gap_no_score" -> DecisionGapInfo(DecisionGapSeverity.REQUIRED, null)
            "gap_conformation" -> DecisionGapInfo(DecisionGapSeverity.OPTIONAL, null)
            "herd_gap_empty" -> DecisionGapInfo(DecisionGapSeverity.REQUIRED, edit(null))
            "herd_gap_birthdates" -> DecisionGapInfo(DecisionGapSeverity.REQUIRED,
                edit(report?.evaluations?.firstOrNull { it.ageDays == null }?.animalId))
            "herd_gap_repro" -> DecisionGapInfo(DecisionGapSeverity.REQUIRED, s(DecisionShortcutKind.MATING, null))
            "herd_gap_weights" -> DecisionGapInfo(DecisionGapSeverity.REQUIRED, s(DecisionShortcutKind.WEIGHING, null))
            "herd_gap_economics" -> DecisionGapInfo(DecisionGapSeverity.RECOMMENDED, s(DecisionShortcutKind.TRANSACTION, null))
            "herd_gap_campaigns" -> DecisionGapInfo(DecisionGapSeverity.RECOMMENDED, s(DecisionShortcutKind.MATING, null))
            "herd_gap_bcs" -> DecisionGapInfo(DecisionGapSeverity.RECOMMENDED, s(DecisionShortcutKind.BCS, null))
            "herd_gap_milk" -> DecisionGapInfo(DecisionGapSeverity.REQUIRED, s(DecisionShortcutKind.MILK_RECORD, null))
            "herd_gap_pedigree" -> DecisionGapInfo(DecisionGapSeverity.RECOMMENDED, edit(null))
            "gap_group_weight" -> DecisionGapInfo(DecisionGapSeverity.REQUIRED, s(DecisionShortcutKind.WEIGHING, null))
            "gap_feed_prices", "gap_feed_minerals" -> DecisionGapInfo(DecisionGapSeverity.RECOMMENDED, s(DecisionShortcutKind.FEED_EDITOR, null))
            "gap_stock_usage" -> DecisionGapInfo(DecisionGapSeverity.RECOMMENDED, s(DecisionShortcutKind.FEED_DISTRIBUTION, null))
            "gap_expiry" -> DecisionGapInfo(DecisionGapSeverity.RECOMMENDED, s(DecisionShortcutKind.FEED_STOCK, null))
            "gap_storage" -> DecisionGapInfo(DecisionGapSeverity.RECOMMENDED, module(DecisionTarget.FLOCK))
            "gap_stock_for_ration" -> DecisionGapInfo(DecisionGapSeverity.REQUIRED, s(DecisionShortcutKind.FEED_STOCK, null))
            "gap_ration_no_feed" -> DecisionGapInfo(DecisionGapSeverity.REQUIRED, s(DecisionShortcutKind.FEED_EDITOR, null))
            else -> DecisionGapInfo(DecisionGapSeverity.RECOMMENDED, null)
        }
    }
}

/** Rangée de puces-raccourcis (visible sans déplier la carte : accès immédiat). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ShortcutChips(shortcuts: List<DecisionShortcut>) {
    if (shortcuts.isEmpty()) return
    val onShortcut = LocalDecisionShortcut.current
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        shortcuts.forEach { sc ->
            AssistChip(onClick = { onShortcut(sc) }, label = { Text(stringResource(sc.kind.label())) })
        }
    }
}

/** Lignes de lacunes : libellé + gravité (obligatoire/recommandé/facultatif) + bouton « Saisir ». */
@Composable
internal fun GapRows(keys: List<String>, animalId: String?, report: DecisionReport? = null) {
    val onShortcut = LocalDecisionShortcut.current
    keys.forEach { key ->
        val info = DecisionShortcutMap.forGap(key, animalId, report)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("• " + stringResource(gapLabel(key)), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
            AssistChip(onClick = {}, label = { Text(stringResource(info.severity.label()), style = MaterialTheme.typography.labelSmall) })
            info.shortcut?.let { sc ->
                TextButton(onClick = { onShortcut(sc) }) { Text(stringResource(R.string.decs_enter)) }
            }
        }
    }
}