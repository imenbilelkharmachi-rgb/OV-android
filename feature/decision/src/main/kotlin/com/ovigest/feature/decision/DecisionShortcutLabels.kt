package com.ovigest.feature.decision

import androidx.annotation.StringRes

/** Libellés traduits des raccourcis et de la gravité des lacunes (FR/EN/AR, RTL inclus). */

@StringRes internal fun DecisionShortcutKind.label(): Int = when (this) {
    DecisionShortcutKind.ANIMAL_FICHE -> R.string.decs_sc_fiche
    DecisionShortcutKind.ANIMAL_EDIT -> R.string.decs_sc_animal_edit
    DecisionShortcutKind.WEIGHING -> R.string.decs_sc_weighing
    DecisionShortcutKind.BCS -> R.string.decs_sc_bcs
    DecisionShortcutKind.HEALTH_CARE -> R.string.decs_sc_health_care
    DecisionShortcutKind.HEALTH_VACCINE -> R.string.decs_sc_vaccine
    DecisionShortcutKind.HEALTH_COPRO -> R.string.decs_sc_copro
    DecisionShortcutKind.MATING -> R.string.decs_sc_mating
    DecisionShortcutKind.PREGNANCY_CHECK -> R.string.decs_sc_check
    DecisionShortcutKind.KINDLING_RECORD -> R.string.decs_sc_kindling
    DecisionShortcutKind.WEANING -> R.string.decs_sc_weaning
    DecisionShortcutKind.MILK_RECORD -> R.string.decs_sc_milk
    DecisionShortcutKind.TRANSACTION -> R.string.decs_sc_tx
    DecisionShortcutKind.FEED_EDITOR -> R.string.decs_sc_feed
    DecisionShortcutKind.FEED_STOCK -> R.string.decs_sc_stock
    DecisionShortcutKind.FEED_DISTRIBUTION -> R.string.decs_sc_distribution
    DecisionShortcutKind.RATION -> R.string.decs_sc_ration
    DecisionShortcutKind.PEDIGREE -> R.string.decs_sc_pedigree
    DecisionShortcutKind.TASK_PLAN -> R.string.decs_sc_plan
    DecisionShortcutKind.MODULE -> R.string.decs_sc_module
    // LOT COPILOT TRANSVERSAL (additif).
    DecisionShortcutKind.TASK_EXECUTION -> R.string.cop_sc_execution
}

@StringRes internal fun DecisionGapSeverity.label(): Int = when (this) {
    DecisionGapSeverity.REQUIRED -> R.string.decs_sev_required
    DecisionGapSeverity.RECOMMENDED -> R.string.decs_sev_recommended
    DecisionGapSeverity.OPTIONAL -> R.string.decs_sev_optional
}