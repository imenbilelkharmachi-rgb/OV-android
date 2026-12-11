package com.ovigest.feature.reports

import com.ovigest.core.zootech.DateRange
import com.ovigest.core.zootech.EconomicsSummary
import com.ovigest.core.zootech.GmqRow
import com.ovigest.core.zootech.HerdGrowthSummary
import com.ovigest.core.zootech.ReproductionSummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.util.Locale

/** Insights : seuils documentés, sévérités correctes, aucune donnée inventée (null → rien). */
class ReportInsightsTest {

    private fun repro(neonatal: Double?, fertility: Double?) = ReproductionSummary(
        exposedEwes = 10, lambedEwes = 8, kindlingCount = 8, bornAlive = 12, stillborn = 1,
        mummified = 0, fertilityPercent = fertility, prolificacy = 1.5, weanedCount = 10,
        numericalProductivityPercent = null, neonatalDeaths = 2, neonatalMortalityPercent = neonatal,
        deathsInPeriod = 2,
    )

    @Test fun neonatal_criticalAbove20_warningAbove10_noneBelow() {
        val crit = ReportInsights.reproduction(repro(25.0, 90.0), Locale.FRENCH)
        assertEquals(CalloutSeverity.CRITICAL, crit.first { it.messageKey == "insight_neonatal_high" }.severity)
        val warn = ReportInsights.reproduction(repro(12.0, 90.0), Locale.FRENCH)
        assertEquals(CalloutSeverity.WARNING, warn.first { it.messageKey == "insight_neonatal_high" }.severity)
        val ok = ReportInsights.reproduction(repro(5.0, 90.0), Locale.FRENCH)
        assertTrue(ok.none { it.messageKey == "insight_neonatal_high" })
    }

    @Test fun nullIndicators_produceNoInsight() {
        assertTrue(ReportInsights.reproduction(repro(null, null), Locale.FRENCH).isEmpty())
    }

    @Test fun fertility_lowBelow70() {
        val list = ReportInsights.reproduction(repro(null, 65.0), Locale.FRENCH)
        assertEquals("insight_fertility_low", list.single().messageKey)
        assertTrue(ReportInsights.reproduction(repro(null, 85.0), Locale.FRENCH).isEmpty())
    }

    @Test fun economics_negativeMargin_isCritical() {
        val summary = EconomicsSummary(
            income = 100.0, expenses = 150.0, margin = -50.0, marginPercent = -50.0,
            feedCostSharePercent = 70.0, revenuePerHead = null, salesCount = 0, purchasesCount = 0,
            expenseByCategory = emptyList(),
        )
        val list = ReportInsights.economics(summary, Locale.FRENCH)
        assertEquals(CalloutSeverity.CRITICAL, list.first { it.messageKey == "insight_margin_negative" }.severity)
        assertEquals(CalloutSeverity.WARNING, list.first { it.messageKey == "insight_feed_cost_high" }.severity)
    }

    @Test fun growth_watchCountsBelowThreshold() {
        val g = HerdGrowthSummary(
            weighingCount = 6, meanLatestWeightKg = 30.0, latestSample = 3, meanGmqKgPerDay = 0.15,
            gmqSample = 3,
            best = listOf(GmqRow("a", 0.25, 3)),
            watch = listOf(GmqRow("b", 0.05, 2), GmqRow("c", 0.09, 2), GmqRow("d", 0.2, 2)),
        )
        val insight = ReportInsights.growth(g, Locale.FRENCH).single()
        assertEquals("insight_gmq_watch", insight.messageKey)
        assertEquals("2", insight.args.first())
    }

    @Test fun nutrition_stockDays_computedOnlyWhenPossible() {
        val low = ReportInsights.nutrition(stockTotalKg = 100.0, lowStocks = 2, dailyDmKg = 20.0, locale = Locale.FRENCH)
        assertTrue(low.any { it.messageKey == "insight_low_stocks" })
        assertTrue(low.any { it.messageKey == "insight_stock_days_left" })
        val ok = ReportInsights.nutrition(1000.0, 0, 20.0, Locale.FRENCH)
        assertTrue(ok.isEmpty())
        val unknown = ReportInsights.nutrition(100.0, 0, null, Locale.FRENCH)
        assertTrue(unknown.isEmpty())
    }

    @Test fun health_and_tasks_counts() {
        val h = ReportInsights.health(3, 1, 4)
        assertEquals(3, h.size)
        assertEquals(CalloutSeverity.INFO, h.first { it.messageKey == "insight_quarantine_active" }.severity)
        assertTrue(ReportInsights.health(0, 0, 0).isEmpty())
        assertEquals("insight_overdue_tasks", ReportInsights.tasks(2).single().messageKey)
        assertTrue(ReportInsights.tasks(0).isEmpty())
    }

    @Test fun delta_zeroBase_isNull() {
        assertNull(ReportInsights.delta(10.0, 0.0))
        assertEquals(50.0, ReportInsights.delta(150.0, 100.0)!!, 1e-6)
    }
}

/** Trimestre en cours : bornes correctes, jamais de fenêtre future. */
class ReportPeriodQuarterTest {

    private val today = LocalDate.of(2026, 12, 11)

    @Test fun quarter_isFirstMonthOfQuarterToToday() {
        val range = ReportPeriod.range(ReportPeriod.QUARTER, today, null, null)!!
        assertEquals(LocalDate.of(2026, 10, 1), range.from)
        assertEquals(today, range.to)
    }

    @Test fun quarter_january_startOfYear() {
        val jan = LocalDate.of(2026, 1, 15)
        val range = ReportPeriod.range(ReportPeriod.QUARTER, jan, null, null)!!
        assertEquals(LocalDate.of(2026, 1, 1), range.from)
    }

    @Test fun quarter_previousRange_sameLength() {
        val range = DateRange(LocalDate.of(2026, 10, 1), LocalDate.of(2026, 12, 11))
        val prev = range.previous()
        assertEquals(range.lengthDays, prev.lengthDays)
        assertTrue(prev.to.isBefore(range.from))
    }
}