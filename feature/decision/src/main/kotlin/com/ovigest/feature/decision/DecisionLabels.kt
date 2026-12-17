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
import com.ovigest.core.decision.GroupStage
import com.ovigest.core.decision.MaterialKind
import com.ovigest.core.decision.NegativeSignal
import com.ovigest.core.decision.RationIssue
import com.ovigest.core.decision.RoutineCadence
import com.ovigest.core.decision.StockRiskKind
import com.ovigest.core.domain.model.AnimalCategory
import com.ovigest.core.domain.model.FeedCategory

data class ActionTexts(@StringRes val title: Int, @StringRes val why: Int, @StringRes val benefit: Int, @StringRes val risk: Int)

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
    ActionKind.BCS_LOW_LATE_GESTATION -> ActionTexts(R.string.dec_bcslate_t, R.string.dec_bcslate_w, R.string.dec_bcslate_b, R.string.dec_bcslate_r)
    ActionKind.BCS_LOW -> ActionTexts(R.string.dec_bcslow_t, R.string.dec_bcslow_w, R.string.dec_bcslow_b, R.string.dec_bcslow_r)
    ActionKind.BCS_LOSS -> ActionTexts(R.string.dec_bcsloss_t, R.string.dec_bcsloss_w, R.string.dec_bcsloss_b, R.string.dec_bcsloss_r)
    ActionKind.BCS_SCORING_DUE -> ActionTexts(R.string.dec_bcsstale_t, R.string.dec_bcsstale_w, R.string.dec_bcsstale_b, R.string.dec_bcsstale_r)
    ActionKind.RAM_BSE -> ActionTexts(R.string.dec_bse_t, R.string.dec_bse_w, R.string.dec_bse_b, R.string.dec_bse_r)
    ActionKind.PRE_LAMBING_VACCINE -> ActionTexts(R.string.dec_prevax_t, R.string.dec_prevax_w, R.string.dec_prevax_b, R.string.dec_prevax_r)
    ActionKind.WEAN_OVERDUE -> ActionTexts(R.string.dec_weanover_t, R.string.dec_weanover_w, R.string.dec_weanover_b, R.string.dec_weanover_r)
    ActionKind.PREGNANCY_CHECK_OVERDUE -> ActionTexts(R.string.dec_checkover_t, R.string.dec_checkover_w, R.string.dec_checkover_b, R.string.dec_checkover_r)
    ActionKind.KINDLING_ESTIMATED -> ActionTexts(R.string.dec_kindlest_t, R.string.dec_kindlest_w, R.string.dec_kindlest_b, R.string.dec_kindlest_r)
    ActionKind.MILK_DROP -> ActionTexts(R.string.dec_milkdrop_t, R.string.dec_milkdrop_w, R.string.dec_milkdrop_b, R.string.dec_milkdrop_r)
    ActionKind.MILK_RECORD_STALE -> ActionTexts(R.string.dec_milkstale_t, R.string.dec_milkstale_w, R.string.dec_milkstale_b, R.string.dec_milkstale_r)
    ActionKind.DRY_OFF_PLAN -> ActionTexts(R.string.dec_dryoff_t, R.string.dec_dryoff_w, R.string.dec_dryoff_b, R.string.dec_dryoff_r)
    ActionKind.PARASITE_WATCH -> ActionTexts(R.string.dec_parasite_t, R.string.dec_parasite_w, R.string.dec_parasite_b, R.string.dec_parasite_r)
    ActionKind.PARASITE_CLUSTER -> ActionTexts(R.string.dec_paracluster_t, R.string.dec_paracluster_w, R.string.dec_paracluster_b, R.string.dec_paracluster_r)
    ActionKind.CULL_REVIEW -> ActionTexts(R.string.dec_cullreview_t, R.string.dec_cullreview_w, R.string.dec_cullreview_b, R.string.dec_cullreview_r)
    ActionKind.REPLACEMENT_SELECTION -> ActionTexts(R.string.dec_replace_t, R.string.dec_replace_w, R.string.dec_replace_b, R.string.dec_replace_r)
    ActionKind.MATING_RISK -> ActionTexts(R.string.dec_matingrisk_t, R.string.dec_matingrisk_w, R.string.dec_matingrisk_b, R.string.dec_matingrisk_r)
    ActionKind.LOT_OVERCROWD -> ActionTexts(R.string.dec_crowd_t, R.string.dec_crowd_w, R.string.dec_crowd_b, R.string.dec_crowd_r)
    ActionKind.DATA_BIRTHDATES -> ActionTexts(R.string.dec_dbirth_t, R.string.dec_dbirth_w, R.string.dec_dbirth_b, R.string.dec_dbirth_r)
    ActionKind.DATA_WEIGHING -> ActionTexts(R.string.dec_dweight_t, R.string.dec_dweight_w, R.string.dec_dweight_b, R.string.dec_dweight_r)
    ActionKind.DATA_BCS -> ActionTexts(R.string.dec_dbcs_t, R.string.dec_dbcs_w, R.string.dec_dbcs_b, R.string.dec_dbcs_r)
    ActionKind.DATA_PEDIGREE -> ActionTexts(R.string.dec_dpedigree_t, R.string.dec_dpedigree_w, R.string.dec_dpedigree_b, R.string.dec_dpedigree_r)
    ActionKind.DATA_REPRO -> ActionTexts(R.string.dec_drepro_t, R.string.dec_drepro_w, R.string.dec_drepro_b, R.string.dec_drepro_r)
    ActionKind.DATA_ECON -> ActionTexts(R.string.dec_decon_t, R.string.dec_decon_w, R.string.dec_decon_b, R.string.dec_decon_r)
    ActionKind.STOCK_ORDER -> ActionTexts(R.string.decplus_order_t, R.string.decplus_order_w, R.string.decplus_order_b, R.string.decplus_order_r)
    ActionKind.STOCK_OVERSTOCK -> ActionTexts(R.string.decplus_overstock_t, R.string.decplus_overstock_w, R.string.decplus_overstock_b, R.string.decplus_overstock_r)
    ActionKind.STORAGE_CHECK -> ActionTexts(R.string.decplus_storage_t, R.string.decplus_storage_w, R.string.decplus_storage_b, R.string.decplus_storage_r)
    ActionKind.RATION_IMBALANCE -> ActionTexts(R.string.decplus_imbalance_t, R.string.decplus_imbalance_w, R.string.decplus_imbalance_b, R.string.decplus_imbalance_r)
    ActionKind.RATION_TRANSITION -> ActionTexts(R.string.decplus_transition_t, R.string.decplus_transition_w, R.string.decplus_transition_b, R.string.decplus_transition_r)
    ActionKind.WATER_SUPPLY -> ActionTexts(R.string.decplus_water_t, R.string.decplus_water_w, R.string.decplus_water_b, R.string.decplus_water_r)
    ActionKind.DATA_FEED_PRICES -> ActionTexts(R.string.decplus_dprices_t, R.string.decplus_dprices_w, R.string.decplus_dprices_b, R.string.decplus_dprices_r)
    ActionKind.DATA_FEED_ANALYSIS -> ActionTexts(R.string.decplus_danalysis_t, R.string.decplus_danalysis_w, R.string.decplus_danalysis_b, R.string.decplus_danalysis_r)
    ActionKind.DATA_STOCK_USAGE -> ActionTexts(R.string.decplus_dusage_t, R.string.decplus_dusage_w, R.string.decplus_dusage_b, R.string.decplus_dusage_r)
    ActionKind.DATA_EXPIRY -> ActionTexts(R.string.decplus_dexpiry_t, R.string.decplus_dexpiry_w, R.string.decplus_dexpiry_b, R.string.decplus_dexpiry_r)
    // ---- LOT COPILOT v2 ----
    ActionKind.DATA_ANOMALY -> ActionTexts(R.string.decv2_anomaly_t, R.string.decv2_anomaly_w, R.string.decv2_anomaly_b, R.string.decv2_anomaly_r)
    ActionKind.RATION_COST_SWAP -> ActionTexts(R.string.decv2_swap_t, R.string.decv2_swap_w, R.string.decv2_swap_b, R.string.decv2_swap_r)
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
    NegativeSignal.CHRONIC_LOW_BCS -> R.string.dec_signal_bcs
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
    AnimalFlag.LOW_BCS -> R.string.dec_flag_lowbcs
    AnimalFlag.HIGH_BCS -> R.string.dec_flag_highbcs
    AnimalFlag.BCS_STALE -> R.string.dec_flag_bcsstale
    AnimalFlag.LOW_MILK -> R.string.dec_flag_lowmilk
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
    "bcs" -> R.string.dec_comp_bcs
    "milk" -> R.string.dec_comp_milk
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
    "gap_bcs" -> R.string.dec_gap_bcs
    "gap_milk" -> R.string.dec_gap_milk
    "gap_no_score" -> R.string.dec_gap_noscore
    "gap_conformation" -> R.string.dec_gap_conformation
    "herd_gap_empty" -> R.string.dec_herdgap_empty
    "herd_gap_birthdates" -> R.string.dec_herdgap_birth
    "herd_gap_repro" -> R.string.dec_herdgap_repro
    "herd_gap_weights" -> R.string.dec_herdgap_weights
    "herd_gap_economics" -> R.string.dec_herdgap_econ
    "herd_gap_campaigns" -> R.string.dec_herdgap_campaigns
    "herd_gap_bcs" -> R.string.dec_herdgap_bcs
    "herd_gap_milk" -> R.string.dec_herdgap_milk
    "herd_gap_pedigree" -> R.string.dec_herdgap_pedigree
    "gap_group_weight" -> R.string.decplus_gap_weight
    "gap_feed_prices" -> R.string.decplus_gap_prices
    "gap_feed_minerals" -> R.string.decplus_gap_minerals
    "gap_stock_usage" -> R.string.decplus_gap_usage
    "gap_expiry" -> R.string.decplus_gap_expiry
    "gap_storage" -> R.string.decplus_gap_storage
    "gap_stock_for_ration" -> R.string.decplus_gap_stockration
    "gap_ration_no_feed" -> R.string.decplus_gap_nofeed
    else -> R.string.dec_gap_other
}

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

@StringRes internal fun MaterialKind.label(): Int = when (this) {
    MaterialKind.WEIGHING_SCALE -> R.string.decplus_mat_scale
    MaterialKind.SYRINGE -> R.string.decplus_mat_syringe
    MaterialKind.VACCINE_COOLER -> R.string.decplus_mat_cooler
    MaterialKind.DEWORMER -> R.string.decplus_mat_dewormer
    MaterialKind.FEC_KIT -> R.string.decplus_mat_feckit
    MaterialKind.DISINFECTANT -> R.string.decplus_mat_disinfectant
    MaterialKind.LAMBING_KIT -> R.string.decplus_mat_lambingkit
    MaterialKind.FEED_SCALE -> R.string.decplus_mat_feedscale
    MaterialKind.WATER_TROUGH -> R.string.decplus_mat_trough
    MaterialKind.SHADE -> R.string.decplus_mat_shade
    MaterialKind.RECORDS -> R.string.decplus_mat_records
    MaterialKind.GLOVES -> R.string.decplus_mat_gloves
    MaterialKind.SCANNER -> R.string.decplus_mat_scanner
    MaterialKind.MINERAL_BLOCK -> R.string.decplus_mat_mineral
    MaterialKind.TRANSPORT -> R.string.decplus_mat_transport
    MaterialKind.EAR_TAG -> R.string.decplus_mat_eartag
}

@StringRes internal fun RoutineCadence.label(): Int = when (this) {
    RoutineCadence.DAILY -> R.string.decplus_cad_daily
    RoutineCadence.WEEKLY -> R.string.decplus_cad_weekly
    RoutineCadence.MONTHLY -> R.string.decplus_cad_monthly
    RoutineCadence.QUARTERLY -> R.string.decplus_cad_quarterly
    RoutineCadence.SEMIANNUAL -> R.string.decplus_cad_semiannual
    RoutineCadence.ANNUAL -> R.string.decplus_cad_annual
    RoutineCadence.SEASONAL -> R.string.decplus_cad_seasonal
}

@StringRes internal fun routineTitle(key: String): Int = when (key) {
    "flock_water" -> R.string.decplus_rt_water
    "flock_fence" -> R.string.decplus_rt_fence
    "nutrition_ration" -> R.string.decplus_rt_ration
    "sync_check" -> R.string.decplus_rt_sync
    "nutrition_stock" -> R.string.decplus_rt_stock
    "growth_weigh" -> R.string.decplus_rt_weigh
    "economics_review" -> R.string.decplus_rt_econ
    "reports_register" -> R.string.decplus_rt_reports
    "repro_bcs" -> R.string.decplus_rt_bcs
    "health_deworm" -> R.string.decplus_rt_deworm
    "infra_clean" -> R.string.decplus_rt_clean
    "flock_hoof" -> R.string.decplus_rt_hoof
    "backup_restoretest" -> R.string.decplus_rt_backup
    "health_vaccine" -> R.string.decplus_rt_vaccine
    "growth_scale" -> R.string.decplus_rt_scalecal
    "lambing_prep" -> R.string.decplus_rt_lambprep
    "lambing_kit" -> R.string.decplus_rt_lambkit
    else -> R.string.decplus_task_generic
}

@StringRes internal fun GroupStage.label(): Int = when (this) {
    GroupStage.MAINTENANCE -> R.string.decplus_stage_maintenance
    GroupStage.EARLY_GESTATION -> R.string.decplus_stage_earlygest
    GroupStage.LATE_GESTATION -> R.string.decplus_stage_lategest
    GroupStage.LACTATION -> R.string.decplus_stage_lactation
    GroupStage.GROWTH -> R.string.decplus_stage_growth
    GroupStage.FATTENING -> R.string.decplus_stage_fattening
    GroupStage.RAM_MAINTENANCE -> R.string.decplus_stage_ram
    GroupStage.RAM_MATING -> R.string.decplus_stage_rammating
}

@StringRes internal fun RationIssue.label(): Int = when (this) {
    RationIssue.ENERGY_DEFICIT -> R.string.decplus_issue_energydef
    RationIssue.ENERGY_EXCESS -> R.string.decplus_issue_energyexc
    RationIssue.PROTEIN_DEFICIT -> R.string.decplus_issue_protdef
    RationIssue.PROTEIN_EXCESS -> R.string.decplus_issue_protext
    RationIssue.CA_P_RATIO_LOW -> R.string.decplus_issue_caplow
    RationIssue.CA_P_RATIO_HIGH -> R.string.decplus_issue_caphigh
    RationIssue.CALCIUM_DEFICIT -> R.string.decplus_issue_cadef
    RationIssue.PHOSPHORUS_DEFICIT -> R.string.decplus_issue_pdef
    RationIssue.MINERAL_DATA_MISSING -> R.string.decplus_issue_mineralmissing
    RationIssue.DM_INTAKE_EXCEEDED -> R.string.decplus_issue_intake
    RationIssue.NO_FORAGE -> R.string.decplus_issue_noforage
    RationIssue.TRANSITION_NEEDED -> R.string.decplus_issue_transition
}

@StringRes internal fun StockRiskKind.label(): Int = when (this) {
    StockRiskKind.RUNOUT -> R.string.decplus_risk_runout
    StockRiskKind.LOW -> R.string.decplus_risk_low
    StockRiskKind.OVERSTOCK -> R.string.decplus_risk_overstock
    StockRiskKind.STAGNANT -> R.string.decplus_risk_stagnant
    StockRiskKind.EXPIRY_UNKNOWN -> R.string.decplus_risk_expiry
    StockRiskKind.STORAGE_UNKNOWN -> R.string.decplus_risk_storage
}

@StringRes internal fun feedCategoryLabel(category: FeedCategory): Int = when (category) {
    FeedCategory.ENERGY -> R.string.decplus_feedcat_energy
    FeedCategory.PROTEIN -> R.string.decplus_feedcat_protein
    FeedCategory.FORAGE -> R.string.decplus_feedcat_forage
    FeedCategory.BYPRODUCT -> R.string.decplus_feedcat_byproduct
    FeedCategory.MINERAL -> R.string.decplus_feedcat_mineral
    FeedCategory.OTHER -> R.string.decplus_feedcat_other
}

@StringRes internal fun animalCategoryLabel(category: AnimalCategory): Int = when (category) {
    AnimalCategory.BREEDING_EWE -> R.string.decplus_cat_ewe
    AnimalCategory.RAM -> R.string.decplus_cat_ram
    AnimalCategory.EWE_LAMB -> R.string.decplus_cat_ewelamb
    AnimalCategory.RAM_LAMB -> R.string.decplus_cat_ramlamb
    AnimalCategory.LAMB -> R.string.decplus_cat_lamb
    AnimalCategory.GROWING -> R.string.decplus_cat_growing
    AnimalCategory.FATTENING -> R.string.decplus_cat_fattening
}

@StringRes internal fun taskStatusLabel(key: String): Int = when (key) {
    "planned" -> R.string.decplus_status_planned
    "in_progress" -> R.string.decplus_status_in_progress
    "done" -> R.string.decplus_status_done
    "skipped" -> R.string.decplus_status_skipped
    "overdue" -> R.string.decplus_status_overdue
    else -> R.string.decplus_status_planned
}

internal object DecisionReferences {
    private val extras = mapOf(
        DecisionSourceIds.SAFARI to AdviceSource(DecisionSourceIds.SAFARI, "Safari E., Fogarty N.M., Gilmour A.R. (2005). A review of genetic parameter estimates for wool, growth, meat and reproduction traits in sheep. Livestock Production Science 92:271–289."),
        DecisionSourceIds.ILRI to AdviceSource(DecisionSourceIds.ILRI, "ILRI — International Livestock Research Institute : small ruminant production, health and value chains."),
        DecisionSourceIds.WAGENINGEN to AdviceSource(DecisionSourceIds.WAGENINGEN, "Wageningen University & Research — Animal Breeding & Genomics / Adaptation Physiology."),
        DecisionSourceIds.MASSEY to AdviceSource(DecisionSourceIds.MASSEY, "Massey University — Sheep & Beef Cattle Science : flock management, breeding objectives and ewe performance recording."),
        DecisionSourceIds.BCS_OSU to AdviceSource(DecisionSourceIds.BCS_OSU, "Thompson J.M. & Meyer H. (1994). Body Condition Scoring of Sheep. Oregon State University Extension Service, EC 1433."),
        DecisionSourceIds.KAPLAN to AdviceSource(DecisionSourceIds.KAPLAN, "Kaplan R.M. & Vidyashankar A.N. (2012). An inconvenient truth: global worming and anthelmintic resistance. Veterinary Parasitology 186:70–78."),
        DecisionSourceIds.FAMACHA to AdviceSource(DecisionSourceIds.FAMACHA, "van Wyk J.A. & Bath G.F. (2002). The FAMACHA system for managing haemonchosis in sheep and goats by clinically identifying individual animals for treatment. Veterinary Research 33:509–529."),
    )

    fun resolve(id: String): AdviceSource? = AdviceSources.ALL.firstOrNull { it.id == id } ?: extras[id]
    fun all(): List<AdviceSource> = AdviceSources.ALL + extras.values
}