package com.ovigest.feature.decision

import androidx.annotation.StringRes
import com.ovigest.core.advice.AdviceSource
import com.ovigest.core.advice.AdviceSources
import com.ovigest.core.decision.ActionKind
import com.ovigest.core.decision.AnimalClass
import com.ovigest.core.decision.AnimalFlag
import com.ovigest.core.decision.DecisionDomain
import com.ovigest.core.decision.DecisionHorizon
import com.ovigest.core.decision.DecisionPriority
import com.ovigest.core.decision.DecisionSourceIds
import com.ovigest.core.decision.EvidenceLevel
import com.ovigest.core.decision.NegativeSignal

/** Textes d'une action : titre, justification scientifique, bénéfice attendu, risque d'inaction. */
data class ActionTexts(
    @StringRes val title: Int, @StringRes val why: Int,
    @StringRes val benefit: Int, @StringRes val risk: Int,
)

internal fun ActionKind.texts(): ActionTexts = when (this) {
    ActionKind.WITHDRAWAL_ACTIVE -> ActionTexts(R.string.dec_withdrawal_t, R.string.dec_withdrawal_w, R.string.dec_withdrawal_b, R.string.dec_withdrawal_r)
    ActionKind.QUARANTINE_OVERDUE -> ActionTexts(R.string.dec_quarantine_t, R.string.dec_quarantine_w, R.string.dec_quarantine_b, R.string.dec_quarantine_r)
    ActionKind.DISEASE_CLUSTER -> ActionTexts(R.string.dec_cluster_t, R.string.dec_cluster_w, R.string.dec_cluster_b, R.string.dec_cluster_r)
    ActionKind.WEIGHT_LOSS -> ActionTexts(R.string.dec_weightloss_t, R.string.dec_weightloss_w, R.string.dec_weightloss_b, R.string.dec_weightloss_r)
    ActionKind.STOCK_RUNOUT -> ActionTexts(R.string.dec_runout_t, R.string.dec_runout_w, R.string.dec_runout_b, R.string.dec_runout_r)
    ActionKind.KINDLING_SOON -> ActionTexts(R.string.dec_kindling_t, R.string.dec_kindling_w, R.string.dec_kindling_b, R.string.dec_kindling_r)
    ActionKind.VACCINE_OVERDUE -> ActionTexts(R.string.dec_vaxover_t, R.string.dec_vaxover_w, R.string.dec_vaxover_b, R.string.dec_vaxover_r)
    ActionKind.VACCINE_DUE -> ActionTexts(R.string.dec_vaxdue_t, R.string.dec_vaxdue_w, R.string.dec_vaxdue_b, R.string.dec_vaxdue_r)
    ActionKind.PREGNANCY_CHECK_DUE -> ActionTexts(R.string.dec_check_t, R.string.dec_check_w, R.string.dec_check_b, R.string.dec_check_r)
    ActionKind.WEIGHING_STALE -> ActionTexts(R.string.dec_stale_t, R.string.dec_stale_w, R.string.dec_stale_b, R.string.dec_stale_r)
    ActionKind.WEAN_PLAN -> ActionTexts(R.string.dec_wean_t, R.string.dec_wean_w, R.string.dec_wean_b, R.string.dec_wean_r)
    ActionKind.COMMERCIAL_READY -> ActionTexts(R.string.dec_commercial_t, R.string.dec_commercial_w, R.string.dec_commercial_b, R.string.dec_commercial_r)
    ActionKind.LOW_STOCK -> ActionTexts(R.string.dec_lowstock_t, R.string.dec_lowstock_w, R.string.dec_lowstock_b, R.string.dec_lowstock_r)
    ActionKind.FLUSHING_PREP -> ActionTexts(R.string.dec_flushing_t, R.string.dec_flushing_w, R.string.dec_flushing_b, R.string.dec_flushing_r)
    ActionKind.HEAT_STRESS_PREP -> ActionTexts(R.string.dec_heat_t, R.string.dec_heat_w, R.string.dec_heat_b, R.string.dec_heat_r)
    ActionKind.FERTILITY_REVIEW -> ActionTexts(R.string.dec_fertility_t, R.string.dec_fertility_w, R.string.dec_fertility_b, R.string.dec_fertility_r)
    ActionKind.NEONATAL_REVIEW -> ActionTexts(R.string.dec_neonatal_t, R.string.dec_neonatal_w, R.string.dec_neonatal_b, R.string.dec_neonatal_r)
    ActionKind.FEED_COST_REVIEW -> ActionTexts(R.string.dec_feedcost_t, R.string.dec_feedcost_w, R.string.dec_feedcost_b, R.string.dec_feedcost_r)
    ActionKind.MARGIN_REVIEW -> ActionTexts(R.string.dec_margin_t, R.string.dec_margin_w, R.string.dec_margin_b, R.string.dec_margin_r)
    ActionKind.SIRE_ROTATION -> ActionTexts(R.string.dec_sire_t, R.string.dec_sire_w, R.string.dec_sire_b, R.string.dec_sire_r)
    ActionKind.RENEWAL_PLAN -> ActionTexts(R.string.dec_renewal_t, R.string.dec_renewal_w, R.string.dec_renewal_b, R.string.dec_renewal_r)
    ActionKind.DATA_COMPLETION -> ActionTexts(R.string.dec_data_t, R.string.dec_data_w, R.string.dec_data_b, R.string.dec_data_r)
}

@StringRes internal fun DecisionHorizon.label(): Int = when (this) {
    DecisionHorizon.IMMEDIATE -> R.string.dec_horizon_immediate
    DecisionHorizon.SHORT_TERM -> R.string.dec_horizon_short
    DecisionHorizon.MEDIUM_TERM -> R.string.dec_horizon_medium
    DecisionHorizon.LONG_TERM -> R.string.dec_horizon_long
}

@StringRes internal fun DecisionPriority.label(): Int = when (this) {
    DecisionPriority.CRITICAL -> R.string.dec_priority_critical
    DecisionPriority.HIGH -> R.string.dec_priority_high
    DecisionPriority.MEDIUM -> R.string.dec_priority_medium
    DecisionPriority.LOW -> R.string.dec_priority_low
}

@StringRes internal fun AnimalClass.label(): Int = when (this) {
    AnimalClass.KEEP -> R.string.dec_class_keep
    AnimalClass.WATCH -> R.string.dec_class_watch
    AnimalClass.SELL_OR_CULL -> R.string.dec_class_cull
}

@StringRes internal fun EvidenceLevel.label(): Int = when (this) {
    EvidenceLevel.ESTABLISHED -> R.string.dec_evidence_established
    EvidenceLevel.ESTIMATED -> R.string.dec_evidence_estimated
    EvidenceLevel.INSUFFICIENT -> R.string.dec_evidence_insufficient
}

@StringRes internal fun DecisionDomain.label(): Int = when (this) {
    DecisionDomain.HEALTH -> R.string.dec_domain_health
    DecisionDomain.REPRODUCTION -> R.string.dec_domain_repro
    DecisionDomain.NUTRITION -> R.string.dec_domain_nutrition
    DecisionDomain.GROWTH -> R.string.dec_domain_growth
    DecisionDomain.GENETICS -> R.string.dec_domain_genetics
    DecisionDomain.ECONOMICS -> R.string.dec_domain_economics
    DecisionDomain.MANAGEMENT -> R.string.dec_domain_management
    DecisionDomain.DATA -> R.string.dec_domain_data
}

@StringRes internal fun NegativeSignal.label(): Int = when (this) {
    NegativeSignal.INFERTILITY_CONFIRMED -> R.string.dec_signal_infertility
    NegativeSignal.RECURRENT_DISEASE -> R.string.dec_signal_disease
    NegativeSignal.CHRONIC_LOW_GROWTH -> R.string.dec_signal_growth
    NegativeSignal.LOW_MATERNAL_PERFORMANCE -> R.string.dec_signal_maternal
    NegativeSignal.AGED_WITH_DECLINE -> R.string.dec_signal_aged
    NegativeSignal.NEGATIVE_ANIMAL_MARGIN -> R.string.dec_signal_margin
}

@StringRes internal fun AnimalFlag.label(): Int = when (this) {
    AnimalFlag.HIGH_INBREEDING -> R.string.dec_flag_inbreeding
    AnimalFlag.AGED -> R.string.dec_flag_aged
    AnimalFlag.YOUNG_UNPROVEN -> R.string.dec_flag_young
    AnimalFlag.PREGNANT -> R.string.dec_flag_pregnant
    AnimalFlag.NURSING -> R.string.dec_flag_nursing
    AnimalFlag.ACTIVE_QUARANTINE -> R.string.dec_flag_quarantine
    AnimalFlag.ACTIVE_WITHDRAWAL -> R.string.dec_flag_withdrawal
    AnimalFlag.WEIGHT_LOSS -> R.string.dec_flag_weightloss
    AnimalFlag.THIN_DATA -> R.string.dec_flag_thin
    AnimalFlag.NO_HEALTH_RECORDS -> R.string.dec_flag_nohealth
}

@StringRes internal fun componentLabel(key: String): Int = when (key) {
    "repro" -> R.string.dec_comp_repro
    "maternal" -> R.string.dec_comp_maternal
    "growth" -> R.string.dec_comp_growth
    "health" -> R.string.dec_comp_health
    "genetics" -> R.string.dec_comp_genetics
    "economics" -> R.string.dec_comp_economics
    "fertility" -> R.string.dec_comp_fertility
    "dam" -> R.string.dec_comp_dam
    else -> R.string.dec_comp_other
}

@StringRes internal fun gapLabel(key: String): Int = when (key) {
    "gap_growth" -> R.string.dec_gap_growth
    "gap_repro" -> R.string.dec_gap_repro
    "gap_maternal" -> R.string.dec_gap_maternal
    "gap_sire_fertility" -> R.string.dec_gap_sire
    "gap_health" -> R.string.dec_gap_health
    "gap_genetics" -> R.string.dec_gap_genetics
    "gap_economics" -> R.string.dec_gap_economics
    "gap_dam" -> R.string.dec_gap_dam
    "gap_no_score" -> R.string.dec_gap_noscore
    "gap_conformation" -> R.string.dec_gap_conformation
    "herd_gap_empty" -> R.string.dec_herdgap_empty
    "herd_gap_birthdates" -> R.string.dec_herdgap_birth
    "herd_gap_repro" -> R.string.dec_herdgap_repro
    "herd_gap_weights" -> R.string.dec_herdgap_weights
    "herd_gap_economics" -> R.string.dec_herdgap_econ
    "herd_gap_campaigns" -> R.string.dec_herdgap_campaigns
    else -> R.string.dec_gap_other
}

/** Cible de navigation suggérée selon le domaine de l'action. */
internal fun DecisionDomain.target(): DecisionTarget = when (this) {
    DecisionDomain.HEALTH -> DecisionTarget.HEALTH
    DecisionDomain.REPRODUCTION -> DecisionTarget.REPRODUCTION
    DecisionDomain.NUTRITION -> DecisionTarget.NUTRITION
    DecisionDomain.GROWTH -> DecisionTarget.GROWTH
    DecisionDomain.GENETICS -> DecisionTarget.GENETICS
    DecisionDomain.ECONOMICS -> DecisionTarget.ECONOMICS
    DecisionDomain.MANAGEMENT -> DecisionTarget.FLOCK
    DecisionDomain.DATA -> DecisionTarget.FLOCK
}

/**
 * Résolution des références : catalogue EXISTANT AdviceSources réutilisé tel quel ;
 * 4 compléments vérifiables ajoutés ici (revue à comité de lecture + institutions).
 */
internal object DecisionReferences {
    private val extras = mapOf(
        DecisionSourceIds.SAFARI to AdviceSource(
            DecisionSourceIds.SAFARI,
            "Safari E., Fogarty N.M., Gilmour A.R. (2005). A review of genetic parameter estimates for wool, growth, meat and reproduction traits in sheep. Livestock Production Science 92:271–289.",
        ),
        DecisionSourceIds.ILRI to AdviceSource(
            DecisionSourceIds.ILRI,
            "ILRI — International Livestock Research Institute : small ruminant production, health and value chains (research for development).",
        ),
        DecisionSourceIds.WAGENINGEN to AdviceSource(
            DecisionSourceIds.WAGENINGEN,
            "Wageningen University & Research — Animal Breeding & Genomics / Adaptation Physiology : sélection, consanguinité, robustesse des petits ruminants.",
        ),
        DecisionSourceIds.MASSEY to AdviceSource(
            DecisionSourceIds.MASSEY,
            "Massey University — Sheep & Beef Cattle Science : flock management, breeding objectives and ewe performance recording.",
        ),
    )

    fun resolve(id: String): AdviceSource? =
        AdviceSources.ALL.firstOrNull { it.id == id } ?: extras[id]

    fun all(): List<AdviceSource> = AdviceSources.ALL + extras.values
}