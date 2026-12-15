package com.ovigest.feature.taskassistant

import androidx.annotation.StringRes
import com.ovigest.core.domain.model.SeasonAnchor
import com.ovigest.core.domain.model.TaskDomain
import com.ovigest.core.domain.model.TaskPriority
import com.ovigest.core.domain.model.TaskRecurrence

/**
 * Catalogue prédéfini EN CODE (pattern AdviceCatalog) : jamais dupliqué en base.
 * LOT TA-INTELLIGENCE : 3 entrées addtives (fin d'attente, libération quarantaine, maintenance).
 * Les clés sont un contrat de synchronisation inter-appareils : ne jamais les renommer.
 * Trimestriel/semestriel = EveryNMonths(3|6, …). Les tâches transverses (sauvegarde,
 * sync, rapports) relèvent de TaskDomain.GENERAL (l'enum n'a pas de valeurs dédiées).
 */
object TaskCatalog {

    data class Step(val id: String, @StringRes val labelRes: Int)

    data class Entry(
        val key: String,
        val domain: TaskDomain,
        val recurrence: TaskRecurrence,
        val priority: TaskPriority,
        val estimatedMinutes: Int,
        val graceDays: Int,
        @StringRes val titleRes: Int,
        val steps: List<Step>,
    )

    val entries: List<Entry> = listOf(
        entry("flock_water", TaskDomain.FLOCK, TaskRecurrence.Daily, TaskPriority.HIGH, 20, 0,
            R.string.ta_cat_flock_water, R.string.ta_cat_flock_water_s1, R.string.ta_cat_flock_water_s2, R.string.ta_cat_flock_water_s3),
        entry("flock_fence", TaskDomain.FLOCK, TaskRecurrence.Weekly(setOf(1)), TaskPriority.NORMAL, 45, 2,
            R.string.ta_cat_flock_fence, R.string.ta_cat_flock_fence_s1, R.string.ta_cat_flock_fence_s2),
        entry("flock_hoof", TaskDomain.FLOCK, TaskRecurrence.EveryNMonths(months = 6, anchorMonth = 1, day = 1), TaskPriority.NORMAL, 120, 7,
            R.string.ta_cat_flock_hoof, R.string.ta_cat_flock_hoof_s1, R.string.ta_cat_flock_hoof_s2),
        entry("flock_census", TaskDomain.FLOCK, TaskRecurrence.Once(0L), TaskPriority.NORMAL, 60, 0,
            R.string.ta_cat_flock_census, R.string.ta_cat_flock_census_s1, R.string.ta_cat_flock_census_s2),
        entry("health_vaccine", TaskDomain.HEALTH, TaskRecurrence.Yearly(9, 1), TaskPriority.HIGH, 60, 7,
            R.string.ta_cat_health_vaccine, R.string.ta_cat_health_vaccine_s1, R.string.ta_cat_health_vaccine_s2, R.string.ta_cat_health_vaccine_s3),
        entry("health_deworm", TaskDomain.HEALTH, TaskRecurrence.EveryNMonths(months = 3, anchorMonth = 1, day = 15), TaskPriority.HIGH, 45, 5,
            R.string.ta_cat_health_deworm, R.string.ta_cat_health_deworm_s1, R.string.ta_cat_health_deworm_s2, R.string.ta_cat_health_deworm_s3),
        entry("health_withdrawal_end", TaskDomain.HEALTH, TaskRecurrence.Once(0L), TaskPriority.HIGH, 20, 0,
            R.string.ta_cat_health_withdrawal_end, R.string.ta_cat_health_withdrawal_end_s1, R.string.ta_cat_health_withdrawal_end_s2, R.string.ta_cat_health_withdrawal_end_s3),
        entry("health_quarantine_release", TaskDomain.HEALTH, TaskRecurrence.Once(0L), TaskPriority.HIGH, 30, 1,
            R.string.ta_cat_health_quarantine_release, R.string.ta_cat_health_quarantine_release_s1, R.string.ta_cat_health_quarantine_release_s2, R.string.ta_cat_health_quarantine_release_s3),
        entry("nutrition_stock", TaskDomain.NUTRITION, TaskRecurrence.Monthly(1), TaskPriority.NORMAL, 30, 3,
            R.string.ta_cat_nutrition_stock, R.string.ta_cat_nutrition_stock_s1, R.string.ta_cat_nutrition_stock_s2),
        entry("nutrition_ration", TaskDomain.NUTRITION, TaskRecurrence.Weekly(setOf(4)), TaskPriority.NORMAL, 25, 1,
            R.string.ta_cat_nutrition_ration, R.string.ta_cat_nutrition_ration_s1, R.string.ta_cat_nutrition_ration_s2),
        entry("repro_bcs", TaskDomain.REPRODUCTION, TaskRecurrence.EveryNMonths(months = 3, anchorMonth = 1, day = 20), TaskPriority.NORMAL, 40, 5,
            R.string.ta_cat_repro_bcs, R.string.ta_cat_repro_bcs_s1, R.string.ta_cat_repro_bcs_s2),
        entry("lambing_prep", TaskDomain.REPRODUCTION, TaskRecurrence.Seasonal(SeasonAnchor.LAMBING_START, -35), TaskPriority.HIGH, 90, 5,
            R.string.ta_cat_lambing_prep, R.string.ta_cat_lambing_prep_s1, R.string.ta_cat_lambing_prep_s2, R.string.ta_cat_lambing_prep_s3),
        entry("lambing_kit", TaskDomain.REPRODUCTION, TaskRecurrence.Seasonal(SeasonAnchor.LAMBING_START, -7), TaskPriority.HIGH, 30, 2,
            R.string.ta_cat_lambing_kit, R.string.ta_cat_lambing_kit_s1, R.string.ta_cat_lambing_kit_s2),
        entry("growth_weigh", TaskDomain.GROWTH, TaskRecurrence.Monthly(10), TaskPriority.NORMAL, 60, 3,
            R.string.ta_cat_growth_weigh, R.string.ta_cat_growth_weigh_s1, R.string.ta_cat_growth_weigh_s2, R.string.ta_cat_growth_weigh_s3),
        entry("growth_scale", TaskDomain.GROWTH, TaskRecurrence.Yearly(1, 15), TaskPriority.LOW, 20, 7,
            R.string.ta_cat_growth_scale, R.string.ta_cat_scale_s1, R.string.ta_cat_scale_s2, R.string.ta_cat_scale_s3),
        entry("infra_clean", TaskDomain.INFRASTRUCTURE, TaskRecurrence.EveryNMonths(months = 3, anchorMonth = 1, day = 5), TaskPriority.NORMAL, 90, 5,
            R.string.ta_cat_infra_clean, R.string.ta_cat_infra_clean_s1, R.string.ta_cat_infra_clean_s2),
        entry("infra_maintenance", TaskDomain.INFRASTRUCTURE, TaskRecurrence.Once(0L), TaskPriority.NORMAL, 45, 3,
            R.string.ta_cat_infra_maintenance, R.string.ta_cat_infra_maintenance_s1, R.string.ta_cat_infra_maintenance_s2, R.string.ta_cat_infra_maintenance_s3),
        entry("economics_review", TaskDomain.ECONOMICS, TaskRecurrence.Monthly(28), TaskPriority.NORMAL, 30, 3,
            R.string.ta_cat_economics_review, R.string.ta_cat_economics_review_s1, R.string.ta_cat_economics_review_s2),
        entry("backup_restoretest", TaskDomain.GENERAL, TaskRecurrence.EveryNMonths(months = 6, anchorMonth = 1, day = 20), TaskPriority.HIGH, 30, 7,
            R.string.ta_cat_backup_restoretest, R.string.ta_cat_restoretest_s1, R.string.ta_cat_restoretest_s2, R.string.ta_cat_restoretest_s3),
        entry("sync_check", TaskDomain.GENERAL, TaskRecurrence.Weekly(setOf(5)), TaskPriority.LOW, 10, 2,
            R.string.ta_cat_sync_check, R.string.ta_cat_sync_check_s1, R.string.ta_cat_sync_check_s2),
        entry("reports_register", TaskDomain.GENERAL, TaskRecurrence.Monthly(2), TaskPriority.NORMAL, 25, 3,
            R.string.ta_cat_reports_register, R.string.ta_cat_reports_register_s1, R.string.ta_cat_reports_register_s2),
    )

    private val index = entries.associateBy { it.key }

    fun byKey(key: String?): Entry? = key?.let { index[it] }

    private fun entry(
        key: String,
        domain: TaskDomain,
        recurrence: TaskRecurrence,
        priority: TaskPriority,
        minutes: Int,
        grace: Int,
        @StringRes titleRes: Int,
        @StringRes vararg stepRes: Int,
    ) = Entry(
        key = key, domain = domain, recurrence = recurrence, priority = priority,
        estimatedMinutes = minutes, graceDays = grace, titleRes = titleRes,
        steps = stepRes.mapIndexed { i, res -> Step("$key.s${i + 1}", res) },
    )
}