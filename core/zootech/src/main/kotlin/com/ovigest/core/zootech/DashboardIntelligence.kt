package com.ovigest.core.zootech

import com.ovigest.core.domain.model.Animal
import com.ovigest.core.domain.model.AnimalCategory
import com.ovigest.core.domain.model.FeedDistribution
import com.ovigest.core.domain.model.FeedStock
import com.ovigest.core.domain.model.Kindling
import com.ovigest.core.domain.model.LambBirth
import com.ovigest.core.domain.model.LifeStatus
import com.ovigest.core.domain.model.PhysiologicalStatus
import com.ovigest.core.domain.model.PregnancyCheck
import com.ovigest.core.domain.model.Quarantine
import com.ovigest.core.domain.model.Treatment
import com.ovigest.core.domain.model.Vaccination
import com.ovigest.core.domain.model.Weighing
import java.time.LocalDate
import kotlin.math.floor

/**
 * LOT 3 — Analyse intelligente du cheptel : anomalies, risques, opportunités, agenda et prévisions.
 * Fonctions PURES (testées JVM), calculées EXCLUSIVEMENT depuis les enregistrements réels.
 * Chaque règle est gardée par un échantillon minimal pour éviter le bruit ; les seuils sont
 * documentés et alignés sur les références du module Conseils (mortalité néonatale 5 %,
 * part aliment ~75 %, fertilité 80 %). Une alerte disparaît d'elle-même quand la donnée est
 * corrigée (réactivité Room) : rien n'est masquable, rien n'est inventé.
 *
 * CORRECTIF COMPILATION (ligne 165) : l'alerte STOCK_RUNOUT était ajoutée via
 * `insights += DashboardInsight(...).let { insights[insights.lastIndex] = it }`.
 * Le bloc `.let` se terminait par une affectation (type Unit) : `plusAssign(Unit)`
 * n'existe pas, le compilateur retombait donc sur `insights = insights + Unit`,
 * soit la réassignation d'un `val` → « 'val' cannot be reassigned ».
 * L'ajout se fait désormais directement via le constructeur de la data class
 * (arguments nommés) ; la fonction privée d'ordonnancement des paramètres est supprimée.
 * Comportement métier STRICTEMENT identique (mêmes seuils, même tri, mêmes valeurs).
 */

enum class InsightSeverity { CRITICAL, WARNING, INFO, OPPORTUNITY }
enum class InsightDomain { HEALTH, REPRODUCTION, NUTRITION, GROWTH, ECONOMICS, DATA }

enum class InsightKind {
    NEONATAL_HIGH, MARGIN_NEGATIVE, FEED_SHARE_HIGH, STOCK_LOW, STOCK_RUNOUT,
    VACCINE_OVERDUE, KINDLING_SOON, WITHDRAWAL_ACTIVE, QUARANTINE_OVERDUE,
    WEIGHT_LOSS, WEIGHING_STALE, FERTILITY_LOW, BIRTH_FUTURE, DEATH_BEFORE_BIRTH,
    COMMERCIAL_READY,
}

data class DashboardInsight(
    val kind: InsightKind,
    val severity: InsightSeverity,
    val domain: InsightDomain,
    val count: Int = 0,
    val value: Double? = null,
    val threshold: Double? = null,
    val subjectId: String? = null,
) {
    /** Identifiant stable (état d'expansion UI survit à la rotation). */
    val id: String get() = kind.name + ":" + (subjectId ?: "-")
}

enum class AgendaKind { KINDLING, BOOSTER, QUARANTINE_END, WITHDRAWAL_MEAT, WITHDRAWAL_MILK, STOCK_RUNOUT, COMMERCIAL }

data class AgendaItem(val kind: AgendaKind, val date: LocalDate, val subjectId: String?)

/** Prévision de rupture : basée sur la consommation OBSERVÉE (fenêtre 30 j). Null si non observée. */
data class StockForecast(
    val stockId: String,
    val quantityKg: Double,
    val avgDailyOutKg: Double?,
    val daysOfCover: Double?,
    val runOutDate: LocalDate?,
)

data class CommercialItem(val animalId: String, val date: LocalDate)

/** Pipeline commercial — ESTIMÉ (extrapolation GMQ, cible 45 kg documentée, horizon 60 j). */
data class CommercialPipeline(
    val items: List<CommercialItem>,
    val ready30: Int,
    val ready60: Int,
    val sampleSize: Int,
)

data class IntelligenceReport(
    val insights: List<DashboardInsight>,
    val agenda: List<AgendaItem>,
    val stockForecasts: List<StockForecast>,
    val commercial: CommercialPipeline,
)

/** Entrées déjà filtrées par la sélection cheptel (cohérence avec les lots 1–2). */
data class IntelligenceInput(
    val today: LocalDate,
    val animals: List<Animal>,
    val repro: ReproductionSummary,
    val economics: EconomicsSummary,
    val growth: HerdGrowthSummary,
    val stocks: List<FeedStock>,
    val lowStockIds: Set<String>,
    val distributions: List<FeedDistribution>,
    val vaccinations: List<Vaccination>,
    val withdrawals: List<Treatment>,
    val quarantines: List<Quarantine>,
    val upcoming: List<PregnancyCheck>,
    val weighings: List<Weighing>,
    val lambs: List<LambBirth>,
    val kindlings: List<Kindling>,
)

object DashboardIntelligence {
    const val NEONATAL_WARN_PCT = 5.0
    const val NEONATAL_CRITICAL_PCT = 10.0
    const val FEED_SHARE_WARN_PCT = 75.0
    const val FERTILITY_WARN_PCT = 80.0
    const val MIN_EWES_SAMPLE = 5
    const val MIN_BORN_SAMPLE = 5
    const val STALE_WEIGHING_DAYS = 30L
    const val KINDLING_PREP_DAYS = 14L
    const val RUNOUT_WARN_DAYS = 7.0
    const val RUNOUT_CRITICAL_DAYS = 3.0
    const val CONSUMPTION_WINDOW_DAYS = 30L
    const val AGENDA_HORIZON_DAYS = 60L
    val COMMERCIAL_TARGET_KG: Double = GrowthMetrics.DEFAULT_COMMERCIAL_WEIGHT_KG

    fun analyze(input: IntelligenceInput): IntelligenceReport {
        val today = input.today
        val insights = mutableListOf<DashboardInsight>()
        val forecasts = stockForecasts(input.stocks, input.distributions, today)
        val pipeline = commercialPipeline(input.animals, input.weighings, today)

        // ---- Santé ----
        input.repro.neonatalMortalityPercent?.let { pct ->
            if (input.repro.bornAlive >= MIN_BORN_SAMPLE && pct > NEONATAL_WARN_PCT) {
                insights += DashboardInsight(
                    kind = InsightKind.NEONATAL_HIGH,
                    severity = if (pct > NEONATAL_CRITICAL_PCT) InsightSeverity.CRITICAL else InsightSeverity.WARNING,
                    domain = InsightDomain.HEALTH,
                    count = input.repro.neonatalDeaths,
                    value = pct,
                    threshold = NEONATAL_WARN_PCT,
                )
            }
        }
        if (input.withdrawals.isNotEmpty()) {
            insights += DashboardInsight(
                kind = InsightKind.WITHDRAWAL_ACTIVE,
                severity = InsightSeverity.CRITICAL,
                domain = InsightDomain.HEALTH,
                count = input.withdrawals.size,
            )
        }
        val overdueVaccines = input.vaccinations.count { it.deletedAt == null && it.nextDueDate?.isBefore(today) == true }
        if (overdueVaccines > 0) {
            insights += DashboardInsight(
                kind = InsightKind.VACCINE_OVERDUE,
                severity = InsightSeverity.WARNING,
                domain = InsightDomain.HEALTH,
                count = overdueVaccines,
            )
        }
        val overdueQuarantines = input.quarantines.count { it.plannedEndDate?.isBefore(today) == true }
        if (overdueQuarantines > 0) {
            insights += DashboardInsight(
                kind = InsightKind.QUARANTINE_OVERDUE,
                severity = InsightSeverity.WARNING,
                domain = InsightDomain.HEALTH,
                count = overdueQuarantines,
            )
        }

        // ---- Reproduction ----
        val kindlingSoon = input.upcoming.count { c ->
            c.expectedKindlingDate?.let { !it.isBefore(today) && !it.isAfter(today.plusDays(KINDLING_PREP_DAYS)) } == true
        }
        if (kindlingSoon > 0) {
            insights += DashboardInsight(
                kind = InsightKind.KINDLING_SOON,
                severity = InsightSeverity.INFO,
                domain = InsightDomain.REPRODUCTION,
                count = kindlingSoon,
            )
        }
        input.repro.fertilityPercent?.let { pct ->
            if (input.repro.exposedEwes >= MIN_EWES_SAMPLE && pct < FERTILITY_WARN_PCT) {
                insights += DashboardInsight(
                    kind = InsightKind.FERTILITY_LOW,
                    severity = InsightSeverity.WARNING,
                    domain = InsightDomain.REPRODUCTION,
                    count = input.repro.exposedEwes,
                    value = pct,
                    threshold = FERTILITY_WARN_PCT,
                )
            }
        }

        // ---- Alimentation ----
        val lowCount = input.stocks.count { it.deletedAt == null && it.id in input.lowStockIds }
        if (lowCount > 0) {
            insights += DashboardInsight(
                kind = InsightKind.STOCK_LOW,
                severity = InsightSeverity.WARNING,
                domain = InsightDomain.NUTRITION,
                count = lowCount,
            )
        }
        val atRisk = forecasts.filter { it.daysOfCover != null && it.daysOfCover <= RUNOUT_WARN_DAYS }
        if (atRisk.isNotEmpty()) {
            val worst = atRisk.minByOrNull { it.daysOfCover!! }!!
            // CORRECTIF : ajout DIRECT via le constructeur (arguments nommés).
            // L'ancien `+= ... .let { insights[lastIndex] = it }` retournait Unit,
            // forçant la réassignation du val `insights` (erreur de compilation).
            insights += DashboardInsight(
                kind = InsightKind.STOCK_RUNOUT,
                severity = if (worst.daysOfCover!! <= RUNOUT_CRITICAL_DAYS) InsightSeverity.CRITICAL else InsightSeverity.WARNING,
                domain = InsightDomain.NUTRITION,
                count = atRisk.size,
                value = worst.daysOfCover,
                threshold = RUNOUT_WARN_DAYS,
                subjectId = worst.stockId,
            )
        }

        // ---- Croissance ----
        val losing = input.growth.watch.count { it.gmqKgPerDay < 0.0 }
        if (losing > 0) {
            insights += DashboardInsight(
                kind = InsightKind.WEIGHT_LOSS,
                severity = InsightSeverity.WARNING,
                domain = InsightDomain.GROWTH,
                count = losing,
            )
        }
        val lastWeighing = input.weighings.filter { it.deletedAt == null && it.animalId != null }
            .groupBy { it.animalId!! }.mapValues { (_, l) -> l.maxOf { it.weighingDate } }
        val stale = input.animals.count { a ->
            a.deletedAt == null && a.lifeStatus == LifeStatus.ALIVE &&
                    (a.category == AnimalCategory.GROWING || a.category == AnimalCategory.FATTENING ||
                            a.physiologicalStatus == PhysiologicalStatus.GROWING || a.physiologicalStatus == PhysiologicalStatus.FATTENING) &&
                    (lastWeighing[a.id]?.isBefore(today.minusDays(STALE_WEIGHING_DAYS)) ?: true)
        }
        if (stale > 0) {
            insights += DashboardInsight(
                kind = InsightKind.WEIGHING_STALE,
                severity = InsightSeverity.INFO,
                domain = InsightDomain.GROWTH,
                count = stale,
            )
        }
        if (pipeline.ready30 > 0) {
            insights += DashboardInsight(
                kind = InsightKind.COMMERCIAL_READY,
                severity = InsightSeverity.OPPORTUNITY,
                domain = InsightDomain.GROWTH,
                count = pipeline.ready30,
            )
        }

        // ---- Économie ----
        input.economics.margin?.let { m ->
            if (input.economics.expenses > 0.0 && m < 0.0) {
                insights += DashboardInsight(
                    kind = InsightKind.MARGIN_NEGATIVE,
                    severity = InsightSeverity.CRITICAL,
                    domain = InsightDomain.ECONOMICS,
                    value = m,
                )
            }
        }
        input.economics.feedCostSharePercent?.let { pct ->
            if (pct > FEED_SHARE_WARN_PCT) {
                insights += DashboardInsight(
                    kind = InsightKind.FEED_SHARE_HIGH,
                    severity = InsightSeverity.WARNING,
                    domain = InsightDomain.ECONOMICS,
                    value = pct,
                    threshold = FEED_SHARE_WARN_PCT,
                )
            }
        }

        // ---- Anomalies de données (honnêteté : signaler, jamais corriger silencieusement) ----
        val futureBirths = input.animals.count { it.deletedAt == null && it.birthDate?.isAfter(today) == true }
        if (futureBirths > 0) {
            insights += DashboardInsight(
                kind = InsightKind.BIRTH_FUTURE,
                severity = InsightSeverity.WARNING,
                domain = InsightDomain.DATA,
                count = futureBirths,
            )
        }
        val kindlingDate = input.kindlings.associate { it.id to it.kindlingDate }
        val deathBeforeBirth = input.lambs.count { l ->
            l.deletedAt == null && l.deathDate != null && kindlingDate[l.kindlingId]?.let { l.deathDate!!.isBefore(it) } == true
        }
        if (deathBeforeBirth > 0) {
            insights += DashboardInsight(
                kind = InsightKind.DEATH_BEFORE_BIRTH,
                severity = InsightSeverity.WARNING,
                domain = InsightDomain.DATA,
                count = deathBeforeBirth,
            )
        }

        return IntelligenceReport(
            insights = insights.sortedWith(compareBy({ it.severity.ordinal }, { -it.count })),
            agenda = agenda(input, forecasts, pipeline).sortedBy { it.date },
            stockForecasts = forecasts.sortedBy { it.daysOfCover ?: Double.MAX_VALUE },
            commercial = pipeline,
        )
    }

    /** Rupture estimée = quantité / consommation moyenne observée (kg tel quel des deux côtés : unités cohérentes). */
    fun stockForecasts(stocks: List<FeedStock>, distributions: List<FeedDistribution>, today: LocalDate): List<StockForecast> {
        val from = today.minusDays(CONSUMPTION_WINDOW_DAYS - 1)
        return stocks.filter { it.deletedAt == null }.map { stock ->
            val out = distributions.filter {
                it.deletedAt == null && it.feedStockId == stock.id &&
                        !it.distributionDate.isBefore(from) && !it.distributionDate.isAfter(today)
            }.sumOf { it.quantityKg }
            if (out <= 0.0) {
                StockForecast(stock.id, stock.quantityKg, null, null, null)
            } else {
                val avg = out / CONSUMPTION_WINDOW_DAYS.toDouble()
                val days = (stock.quantityKg / avg).coerceAtLeast(0.0)
                StockForecast(stock.id, stock.quantityKg, avg, days, today.plusDays(floor(days).toLong()))
            }
        }
    }

    /** Pipeline : GMQ des 2 dernières pesées → date d'atteinte de 45 kg (ESTIMÉ, horizon 60 j, pas d'extrapolation lointaine). */
    fun commercialPipeline(animals: List<Animal>, weighings: List<Weighing>, today: LocalDate): CommercialPipeline {
        val byAnimal = weighings.filter { it.deletedAt == null && it.animalId != null && it.weightKg > 0.0 }
            .groupBy { it.animalId!! }
        val items = animals.filter { it.deletedAt == null && it.lifeStatus == LifeStatus.ALIVE }.mapNotNull { a ->
            val points = byAnimal[a.id]?.map { it.toWeightPoint() } ?: return@mapNotNull null
            val date = GrowthMetrics.forecastCommercialWeightDate(
                points, COMMERCIAL_TARGET_KG, maxHorizonDays = AGENDA_HORIZON_DAYS.toInt(),
            ).valueOrNull() ?: return@mapNotNull null
            CommercialItem(a.id, date)
        }.sortedBy { it.date }
        return CommercialPipeline(
            items = items,
            ready30 = items.count { !it.date.isAfter(today.plusDays(30)) },
            ready60 = items.count { !it.date.isAfter(today.plusDays(60)) },
            sampleSize = items.size,
        )
    }

    private fun agenda(input: IntelligenceInput, forecasts: List<StockForecast>, pipeline: CommercialPipeline): List<AgendaItem> {
        val today = input.today
        val limit = today.plusDays(AGENDA_HORIZON_DAYS)
        val items = mutableListOf<AgendaItem>()
        input.upcoming.forEach { c ->
            c.expectedKindlingDate?.let { if (!it.isAfter(limit)) items += AgendaItem(AgendaKind.KINDLING, it, c.animalId) }
        }
        input.vaccinations.forEach { v ->
            if (v.deletedAt == null) {
                v.nextDueDate?.let { if (!it.isAfter(limit)) items += AgendaItem(AgendaKind.BOOSTER, it, v.animalId) }
            }
        }
        input.quarantines.forEach { q ->
            q.plannedEndDate?.let { if (!it.isAfter(limit)) items += AgendaItem(AgendaKind.QUARANTINE_END, it, q.animalId) }
        }
        input.withdrawals.forEach { t ->
            t.withdrawalMeatUntil?.let { if (!it.isAfter(limit)) items += AgendaItem(AgendaKind.WITHDRAWAL_MEAT, it, t.animalId) }
            t.withdrawalMilkUntil?.let { if (!it.isAfter(limit)) items += AgendaItem(AgendaKind.WITHDRAWAL_MILK, it, t.animalId) }
        }
        forecasts.forEach { f ->
            f.runOutDate?.let {
                if (!it.isAfter(limit) && f.daysOfCover != null && f.daysOfCover <= AGENDA_HORIZON_DAYS) {
                    items += AgendaItem(AgendaKind.STOCK_RUNOUT, it, f.stockId)
                }
            }
        }
        pipeline.items.forEach { if (!it.date.isAfter(limit)) items += AgendaItem(AgendaKind.COMMERCIAL, it.date, it.animalId) }
        return items
    }
}