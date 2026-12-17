package com.ovigest.feature.decision

import androidx.annotation.StringRes
import com.ovigest.core.decision.ForecastKind
import com.ovigest.core.decision.ScenarioKind
import com.ovigest.core.decision.ScenarioOptionKind

/** LOT DECISION COPILOT — libellés traduits (FR/EN/AR, RTL inclus) des nouveaux types. */

@StringRes internal fun ForecastKind.label(): Int = when (this) {
    ForecastKind.KINDLING -> R.string.decc_kind_kindling
    ForecastKind.KINDLING_ESTIMATED -> R.string.decc_kind_kindling_est
    ForecastKind.WEANING -> R.string.decc_kind_weaning
    ForecastKind.DRY_OFF -> R.string.decc_kind_dryoff
    ForecastKind.VACCINE_BOOSTER -> R.string.decc_kind_booster
    ForecastKind.PREGNANCY_CHECK -> R.string.decc_kind_check
    ForecastKind.STOCK_RUNOUT -> R.string.decc_kind_runout
    ForecastKind.COMMERCIAL_READY -> R.string.decc_kind_commercial
    ForecastKind.MATING_CAMPAIGN -> R.string.decc_kind_campaign
    ForecastKind.QUARANTINE_END -> R.string.decc_kind_quarantine_end
    ForecastKind.WITHDRAWAL_END -> R.string.decc_kind_withdrawal_end
}

@StringRes internal fun ScenarioKind.label(): Int = when (this) {
    ScenarioKind.SELL_TIMING -> R.string.decc_scenario_sell
    ScenarioKind.CULL_TIMING -> R.string.decc_scenario_cull
}

@StringRes internal fun ScenarioOptionKind.label(): Int = when (this) {
    ScenarioOptionKind.SELL_NOW -> R.string.decc_opt_sell_now
    ScenarioOptionKind.FINISH_TO_TARGET -> R.string.decc_opt_finish
    ScenarioOptionKind.REFORM_NOW -> R.string.decc_opt_reform
    ScenarioOptionKind.KEEP_30_DAYS -> R.string.decc_opt_keep30
}

@StringRes internal fun copilotRiskLabel(key: String): Int? = when (key) {
    "risk_price_estimate" -> R.string.decc_risk_price_estimate
    "risk_weight_estimate" -> R.string.decc_risk_weight_estimate
    "risk_gmq_extrapolation" -> R.string.decc_risk_gmq_extrapolation
    "risk_feed_estimate" -> R.string.decc_risk_feed_estimate
    "risk_cull_price" -> R.string.decc_risk_cull_price
    else -> null
}

@StringRes internal fun copilotTraitLabel(key: String): Int? = when (key) {
    "gmq" -> R.string.decc_trait_gmq
    "prolificacy" -> R.string.decc_trait_prolificacy
    "weaning_weight" -> R.string.decc_trait_weaning
    else -> null
}

@StringRes internal fun copilotUnitLabel(key: String): Int? = when (key) {
    "kg_day" -> R.string.decc_unit_kg_day
    "lamb_per_ewe" -> R.string.decc_unit_lamb
    "kg" -> R.string.decc_unit_kg
    else -> null
}

/** Nouvelles lacunes uniquement ; les clés historiques restent gérées par DecisionShortcutMap. */
@StringRes internal fun copilotGapLabel(key: String): Int? = when (key) {
    "gap_sale_price" -> R.string.decc_gap_sale_price
    "gap_feed_cost" -> R.string.decc_gap_feed_cost
    "gap_replacement_candidates" -> R.string.decc_gap_replacement_candidates
    "gap_ram" -> R.string.decc_gap_ram
    "gap_ram_capacity" -> R.string.decc_gap_ram_capacity
    else -> null
}

@StringRes internal fun assignmentRiskLabel(key: String): Int = when (key) {
    "low" -> R.string.decc_risk_low
    "moderate" -> R.string.decc_risk_moderate
    "high" -> R.string.decc_risk_high
    else -> R.string.decc_risk_unknown
}