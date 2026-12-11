package com.ovigest.feature.reports

import com.ovigest.core.common.format.Formatters
import com.ovigest.core.zootech.DashboardDomainMetrics
import com.ovigest.core.zootech.EconomicsSummary
import com.ovigest.core.zootech.HerdGrowthSummary
import com.ovigest.core.zootech.ReproductionSummary
import com.ovigest.core.zootech.valueOrNull
import java.util.Locale

/**
 * Moteur d'ANALYSE pur (testé JVM) : transforme les synthèses zootechniques en points
 * d'attention actionnables. Chaque insight porte une clé i18n stable + des arguments
 * déjà localisés (Formatters) ; le builder résout la chaîne dans la langue active.
 * Seuils professionnels conservateurs, documentés et testés ; aucune donnée inventée :
 * un indicateur non calculable (null) ne produit JAMAIS d'insight.
 *
 * CORRECTIF COMPILATION — valueOrNull() est une fonction d'extension TOP-LEVEL publique
 * de com.ovigest.core.zootech (ZootechResult.kt) : depuis un autre package, elle exige
 * un import explicite (même pattern que toWeightPoint).
 */
object ReportInsights {

    data class Insight(
        val messageKey: String,
        val severity: CalloutSeverity,
        val args: List<String> = emptyList(),
    )

    // Seuils (pourcentages sauf mention) — constants et testés.
    const val NEONATAL_WARN = 10.0
    const val NEONATAL_CRIT = 20.0
    const val FERTILITY_WARN = 70.0
    const val GMQ_WATCH_KG_PER_DAY = 0.10
    const val FEED_SHARE_WARN = 60.0
    const val STOCK_DAYS_WARN = 14.0

    private fun pct(v: Double, locale: Locale): String = Formatters.number(v, locale, 1) + " %"
    private fun n(v: Double, locale: Locale, decimals: Int = 0): String = Formatters.number(v, locale, decimals)

    fun reproduction(r: ReproductionSummary, locale: Locale): List<Insight> = buildList {
        r.neonatalMortalityPercent?.let { v ->
            when {
                v >= NEONATAL_CRIT -> add(Insight("insight_neonatal_high", CalloutSeverity.CRITICAL, listOf(pct(v, locale))))
                v >= NEONATAL_WARN -> add(Insight("insight_neonatal_high", CalloutSeverity.WARNING, listOf(pct(v, locale))))
            }
        }
        r.fertilityPercent?.let { v ->
            if (v < FERTILITY_WARN) add(Insight("insight_fertility_low", CalloutSeverity.WARNING, listOf(pct(v, locale))))
        }
    }

    fun economics(s: EconomicsSummary, locale: Locale): List<Insight> = buildList {
        s.margin?.let { if (it < 0.0) add(Insight("insight_margin_negative", CalloutSeverity.CRITICAL)) }
        s.feedCostSharePercent?.let { v ->
            if (v >= FEED_SHARE_WARN) add(Insight("insight_feed_cost_high", CalloutSeverity.WARNING, listOf(pct(v, locale))))
        }
    }

    fun growth(g: HerdGrowthSummary, locale: Locale): List<Insight> = buildList {
        val watch = g.watch.count { it.gmqKgPerDay < GMQ_WATCH_KG_PER_DAY }
        if (watch > 0) {
            add(Insight("insight_gmq_watch", CalloutSeverity.WARNING, listOf(watch.toString(), n(GMQ_WATCH_KG_PER_DAY, locale, 2))))
        }
    }

    fun health(activeWithdrawals: Int, activeQuarantines: Int, dueVaccinations: Int): List<Insight> = buildList {
        if (activeWithdrawals > 0) add(Insight("insight_withdrawals_active", CalloutSeverity.WARNING, listOf(activeWithdrawals.toString())))
        if (activeQuarantines > 0) add(Insight("insight_quarantine_active", CalloutSeverity.INFO, listOf(activeQuarantines.toString())))
        if (dueVaccinations > 0) add(Insight("insight_vaccinations_due", CalloutSeverity.WARNING, listOf(dueVaccinations.toString())))
    }

    fun nutrition(stockTotalKg: Double, lowStocks: Int, dailyDmKg: Double?, locale: Locale): List<Insight> = buildList {
        if (lowStocks > 0) add(Insight("insight_low_stocks", CalloutSeverity.WARNING, listOf(lowStocks.toString())))
        if (dailyDmKg != null && dailyDmKg > 0.0) {
            val days = stockTotalKg / dailyDmKg
            if (days < STOCK_DAYS_WARN) {
                add(Insight("insight_stock_days_left", CalloutSeverity.WARNING, listOf(n(days, locale, 0))))
            }
        }
    }

    fun tasks(overdue: Int): List<Insight> = buildList {
        if (overdue > 0) add(Insight("insight_overdue_tasks", CalloutSeverity.WARNING, listOf(overdue.toString())))
    }

    /** Variation relative (%) entre deux périodes — délègue au moteur éprouvé (base nulle → null). */
    fun delta(current: Double, previous: Double): Double? =
        DashboardDomainMetrics.deltaPercent(current, previous).valueOrNull()
}