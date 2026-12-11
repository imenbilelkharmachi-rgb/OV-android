package com.ovigest.feature.reports

import android.content.Context
import com.ovigest.core.common.format.Formatters
import com.ovigest.core.designsystem.R as DS
import com.ovigest.core.designsystem.component.administrationRouteLabel
import com.ovigest.core.designsystem.component.categoryLabel
import com.ovigest.core.designsystem.component.healthRecordTypeLabel
import com.ovigest.core.designsystem.component.kindlingEaseLabel
import com.ovigest.core.designsystem.component.lifeStatusLabel
import com.ovigest.core.designsystem.component.lotPurposeLabel
import com.ovigest.core.designsystem.component.quarantineStatusLabel
import com.ovigest.core.designsystem.component.sexLabel
import com.ovigest.core.designsystem.component.transactionCategoryLabel
import com.ovigest.core.designsystem.component.transactionTypeLabel
import com.ovigest.core.designsystem.component.weightKindLabel
import com.ovigest.core.designsystem.component.weightStageLabel
import com.ovigest.core.designsystem.component.woolQualityLabel
import com.ovigest.core.domain.model.Animal
import com.ovigest.core.domain.model.Breed
import com.ovigest.core.domain.model.CoprologyTest
import com.ovigest.core.domain.model.FarmCountry
import com.ovigest.core.domain.model.FarmProfile
import com.ovigest.core.domain.model.FeedDistribution
import com.ovigest.core.domain.model.FeedStock
import com.ovigest.core.domain.model.FeedStockMovement
import com.ovigest.core.domain.model.Feedstuff
import com.ovigest.core.domain.model.FinancialTransaction
import com.ovigest.core.domain.model.HealthRecord
import com.ovigest.core.domain.model.Kindling
import com.ovigest.core.domain.model.LambBirth
import com.ovigest.core.domain.model.Lot
import com.ovigest.core.domain.model.Mating
import com.ovigest.core.domain.model.MilkDelivery
import com.ovigest.core.domain.model.MilkRecord
import com.ovigest.core.domain.model.Partner
import com.ovigest.core.domain.model.PregnancyCheck
import com.ovigest.core.domain.model.Quarantine
import com.ovigest.core.domain.model.Ration
import com.ovigest.core.domain.model.RationIngredient
import com.ovigest.core.domain.model.ShearingRecord
import com.ovigest.core.domain.model.TaskDomain
import com.ovigest.core.domain.model.TaskOccurrence
import com.ovigest.core.domain.model.TaskPlan
import com.ovigest.core.domain.model.TaskStatus
import com.ovigest.core.domain.model.TaskTemplate
import com.ovigest.core.domain.model.TaskWorker
import com.ovigest.core.domain.model.TransactionType
import com.ovigest.core.domain.model.Treatment
import com.ovigest.core.domain.model.Vaccination
import com.ovigest.core.domain.model.Weighing
import com.ovigest.core.domain.model.WorkerRole
import com.ovigest.core.zootech.DashboardDomainMetrics
import com.ovigest.core.zootech.DateRange
import com.ovigest.core.zootech.EconomicsSummary
import com.ovigest.core.zootech.FlockMetrics
import com.ovigest.core.zootech.FlockStructure
import com.ovigest.core.zootech.GrowthMetrics
import com.ovigest.core.zootech.HealthSummary
import com.ovigest.core.zootech.HerdGrowthSummary
import com.ovigest.core.zootech.HerdRequirements
import com.ovigest.core.zootech.MilkSummary
import com.ovigest.core.zootech.ReproductionSummary
import com.ovigest.core.zootech.WoolSummary
import com.ovigest.core.zootech.toWeightPoint
import com.ovigest.core.zootech.valueOrNull
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/**
 * ADAPTATEUR de composition des rapports professionnels (pattern DossierMapper).
 * SEUL fichier qui lit les champs des modèles métier pour produire un [ReportDocument]
 * indépendant du format. Tous les calculs délèguent aux moteurs PURS éprouvés
 * (FlockMetrics, DashboardDomainMetrics, GrowthMetrics, DossierReadiness, SanitaryRegister,
 * ReportInsights) ; tous les libellés proviennent du design system (fr/en/ar) ou des
 * chaînes du module ; toutes les valeurs sont localisées (Formatters).
 *
 * CENTRE DE RAPPORTS : chaque type historique est enrichi (indicateurs, comparaisons,
 * graphiques, analyses) SANS perdre ses sections d'origine ; six types « destinataire »
 * ajoutés. La confidentialité est appliquée par construction : chaque builder ne reçoit
 * que les données autorisées pour son audience.
 *
 * CORRECTIF COMPILATION — valueOrNull() est une fonction d'extension TOP-LEVEL publique
 * de com.ovigest.core.zootech (ZootechResult.kt) : depuis un autre package, elle exige
 * un import explicite (même pattern que toWeightPoint). Les erreurs de division /
 * comparaison sur « days » étaient des cascades du type d'erreur, corrigées par cet import.
 */
class ReportDocumentBuilder(
    private val context: Context,
    private val locale: Locale,
) {
    private fun s(res: Int, vararg args: Any): String = context.getString(res, *args)
    private fun date(d: LocalDate?): String = d?.let { Formatters.date(it, locale) } ?: DASH
    private fun num(v: Double?, decimals: Int = 1): String = v?.let { Formatters.number(it, locale, decimals) } ?: DASH
    private fun pct(v: Double?): String = v?.let { Formatters.number(it, locale, 1) + " %" } ?: DASH
    private fun int(v: Int?): String = v?.toString() ?: DASH
    private fun money(v: Double?, currency: String): String = v?.let { Formatters.money(it, currency, locale) } ?: DASH
    private fun text(v: String?): String = v?.takeIf { it.isNotBlank() } ?: DASH
    private fun kg(v: Double?, decimals: Int = 1): String = v?.let { num(it, decimals) + " kg" } ?: DASH

    private fun kv(label: String, value: String) = ReportKeyValue(label, value)
    private fun section(
        title: String,
        keyValues: List<ReportKeyValue> = emptyList(),
        table: ReportTable? = null,
        paragraphs: List<String> = emptyList(),
        kpis: List<ReportKpi> = emptyList(),
        chart: ReportChart? = null,
        photos: List<ReportPhoto> = emptyList(),
        callouts: List<ReportCallout> = emptyList(),
        keepTogether: Boolean = false,
    ) = ReportSection(title, keyValues, table, paragraphs, kpis, chart, photos, callouts, keepTogether)

    private fun table(
        title: String,
        headers: List<String>,
        rows: List<List<String>>,
        weights: List<Float> = emptyList(),
        numericColumns: Set<Int> = emptySet(),
    ) = ReportTable(title, headers, rows, weights, numericColumns)

    private fun kpi(label: String, value: String, hint: String? = null, delta: Double? = null, higherIsBetter: Boolean = true) =
        ReportKpi(label, value, hint, delta, higherIsBetter)

    private fun document(
        title: String, subtitle: String?, generatedAt: Long, range: DateRange?,
        sections: List<ReportSection>, reference: String, audienceLabel: String,
        coverNotes: String? = null, signature: ReportSignature? = null,
    ) = ReportDocument(
        title = title, generatedAtEpochMillis = generatedAt,
        periodFrom = range?.from?.toString(), periodTo = range?.to?.toString(),
        sections = sections, subtitle = subtitle, reference = reference,
        audienceLabel = audienceLabel, coverNotes = coverNotes, signature = signature,
    )

    private fun deltaOf(current: Double, previous: Double?, enabled: Boolean): Double? =
        if (!enabled || previous == null) null else ReportInsights.delta(current, previous)

    private fun cmpKv(label: String, current: Double, previous: Double?, enabled: Boolean, fmt: (Double) -> String): ReportKeyValue {
        val d = deltaOf(current, previous, enabled)
        val suffix = d?.let { "  (" + (if (it >= 0) "+" else "") + Formatters.number(it, locale, 1) + " %)" } ?: ""
        return kv(label, fmt(current) + suffix)
    }

    private fun insightRes(key: String): Int = when (key) {
        "insight_neonatal_high" -> R.string.insight_neonatal_high
        "insight_fertility_low" -> R.string.insight_fertility_low
        "insight_gmq_watch" -> R.string.insight_gmq_watch
        "insight_margin_negative" -> R.string.insight_margin_negative
        "insight_feed_cost_high" -> R.string.insight_feed_cost_high
        "insight_withdrawals_active" -> R.string.insight_withdrawals_active
        "insight_quarantine_active" -> R.string.insight_quarantine_active
        "insight_vaccinations_due" -> R.string.insight_vaccinations_due
        "insight_low_stocks" -> R.string.insight_low_stocks
        "insight_stock_days_left" -> R.string.insight_stock_days_left
        "insight_overdue_tasks" -> R.string.insight_overdue_tasks
        else -> R.string.insight_generic
    }

    private fun severityTitle(sev: CalloutSeverity): String = when (sev) {
        CalloutSeverity.INFO -> s(R.string.reports_sev_info)
        CalloutSeverity.WARNING -> s(R.string.reports_sev_warning)
        CalloutSeverity.CRITICAL -> s(R.string.reports_sev_critical)
    }

    private fun insightsSection(insights: List<ReportInsights.Insight>): ReportSection? =
        if (insights.isEmpty()) null
        else section(
            s(R.string.reports_sec_insights),
            callouts = insights.map { i ->
                val res = insightRes(i.messageKey)
                val message = if (i.args.isEmpty()) s(res) else s(res, *i.args.toTypedArray())
                ReportCallout(i.severity, severityTitle(i.severity), message)
            },
        )

    private fun monthsOf(range: DateRange): List<YearMonth> {
        val start = YearMonth.from(range.from)
        val end = YearMonth.from(range.to)
        val count = (ChronoUnit.MONTHS.between(start, end).toInt() + 1).coerceIn(1, 12)
        return (0 until count).map { end.minusMonths((count - 1 - it).toLong()) }
    }

    private fun monthLabel(m: YearMonth): String =
        DateTimeFormatter.ofPattern("MMM yy", locale).format(m.atDay(1))

    private fun ageLabel(birth: LocalDate?, today: LocalDate): String {
        val days = birth?.let { FlockMetrics.ageDays(it, today).valueOrNull() } ?: return DASH
        val months = days / 30
        return if (months < 24) s(R.string.reports_age_months, months) else s(R.string.reports_age_years, num(days / 365.25, 1))
    }

    private fun countryLabel(country: FarmCountry): Int = when (country) {
        FarmCountry.TUNISIA -> DS.string.country_tunisia
        FarmCountry.ALGERIA -> DS.string.country_algeria
        FarmCountry.MOROCCO -> DS.string.country_morocco
        FarmCountry.OTHER -> DS.string.country_other
    }

    private fun saleStatusLabel(status: SaleStatus): String = when (status) {
        SaleStatus.READY -> s(R.string.reports_sale_ready)
        SaleStatus.WITHDRAWAL -> s(R.string.reports_sale_withdrawal)
        SaleStatus.QUARANTINE -> s(R.string.reports_sale_quarantine)
        SaleStatus.NOT_ALIVE -> s(R.string.reports_sale_not_alive)
    }

    private fun readinessCallout(readiness: SaleReadiness): ReportCallout = when (readiness.status) {
        SaleStatus.READY -> ReportCallout(CalloutSeverity.INFO, s(R.string.reports_sale_ready), s(R.string.reports_buyer_ready_msg))
        SaleStatus.WITHDRAWAL -> ReportCallout(
            CalloutSeverity.WARNING, s(R.string.reports_sale_withdrawal),
            s(R.string.reports_buyer_withdrawal_msg, date(readiness.meatUntil), date(readiness.milkUntil)),
        )
        SaleStatus.QUARANTINE -> ReportCallout(CalloutSeverity.WARNING, s(R.string.reports_sale_quarantine), s(R.string.reports_buyer_quarantine_msg))
        SaleStatus.NOT_ALIVE -> ReportCallout(CalloutSeverity.CRITICAL, s(R.string.reports_sale_not_alive), s(R.string.reports_buyer_not_alive_msg))
    }

    private fun workerRoleLabel(role: WorkerRole): Int = when (role) {
        WorkerRole.SHEPHERD -> R.string.reports_role_shepherd
        WorkerRole.FEEDING -> R.string.reports_role_feeding
        WorkerRole.HEALTH -> R.string.reports_role_health
        WorkerRole.MAINTENANCE -> R.string.reports_role_maintenance
        WorkerRole.VERSATILE -> R.string.reports_role_versatile
        WorkerRole.OTHER -> R.string.reports_role_other
    }

    private fun taskDomainLabel(domain: TaskDomain): Int = when (domain) {
        TaskDomain.FLOCK -> R.string.reports_domain_flock
        TaskDomain.HEALTH -> R.string.reports_domain_health
        TaskDomain.REPRODUCTION -> R.string.reports_domain_reproduction
        TaskDomain.NUTRITION -> R.string.reports_domain_nutrition
        TaskDomain.GROWTH -> R.string.reports_domain_growth
        TaskDomain.PRODUCTION -> R.string.reports_domain_production
        TaskDomain.ECONOMICS -> R.string.reports_domain_economics
        TaskDomain.INFRASTRUCTURE -> R.string.reports_domain_infrastructure
        TaskDomain.GENERAL -> R.string.reports_domain_general
    }

    private fun taskStatusLabel(status: TaskStatus): Int = when (status) {
        TaskStatus.PLANNED -> R.string.reports_task_planned
        TaskStatus.IN_PROGRESS -> R.string.reports_task_in_progress
        TaskStatus.DONE -> R.string.reports_task_done
        TaskStatus.SKIPPED -> R.string.reports_task_skipped
    }

    // ── Zootechnique : structure + reproduction + croissance, indicateurs et analyses ──
    fun zootech(
        generatedAt: Long, today: LocalDate, range: DateRange,
        animals: List<Animal>, matings: List<Mating>, kindlings: List<Kindling>,
        lambs: List<LambBirth>, weighings: List<Weighing>,
        previousRepro: ReproductionSummary?, previousGrowth: HerdGrowthSummary?,
        insights: List<ReportInsights.Insight>, options: ReportOptions,
        reference: String, audienceLabel: String, signature: ReportSignature?,
    ): ReportDocument {
        val structure = FlockMetrics.summarize(animals, today)
        val repro = DashboardDomainMetrics.summarizeReproduction(matings, kindlings, lambs, range)
        val growth = DashboardDomainMetrics.summarizeHerdGrowth(weighings, range)
        val cmp = options.includeComparisons
        val months = monthsOf(range)
        val labels = months.map(::monthLabel)
        val birthsSeries = DashboardDomainMetrics.monthlySeries(
            kindlings.filter { it.deletedAt == null }, months, { it.kindlingDate }, { it.bornAliveCount.toDouble() },
        )
        val weightSeries = DashboardDomainMetrics.monthlySeries(
            weighings.filter { it.deletedAt == null && it.weightKg > 0 }, months, { it.weighingDate }, { it.weightKg },
        )
        val weightCounts = months.associateWith { m ->
            weighings.count { it.deletedAt == null && it.weightKg > 0 && YearMonth.from(it.weighingDate) == m }
        }
        val meanWeights = weightSeries.map { p ->
            val n = weightCounts[p.month] ?: 0
            if (n > 0) p.value / n else 0.0
        }
        val sections = buildList {
            add(
                section(
                    s(DS.string.module_flock),
                    kpis = listOf(
                        kpi(s(DS.string.total), int(structure.total)),
                        kpi(s(DS.string.report_flock_alive), int(structure.alive)),
                        kpi(s(DS.string.category_breeding_ewe), int(structure.breedingEwes)),
                        kpi(s(DS.string.category_ram), int(structure.rams)),
                    ),
                    keyValues = listOf(kv(s(DS.string.average), num(structure.meanAgeDays, 0))),
                    chart = if (options.includeCharts && structure.byCategory.isNotEmpty()) {
                        val top = structure.byCategory.entries.sortedByDescending { it.value }.take(6)
                        ReportChart(
                            ChartKind.DONUT, s(R.string.reports_chart_categories),
                            top.map { s(categoryLabel(it.key)) },
                            listOf(ReportSeries(s(DS.string.col_count), top.map { it.value.toDouble() })),
                        )
                    } else null,
                ),
            )
            add(
                section(
                    s(DS.string.report_life_statuses),
                    table = table(
                        s(DS.string.report_life_statuses),
                        listOf(s(DS.string.life_status), s(DS.string.col_count)),
                        structure.byStatus.entries.sortedByDescending { it.value }.map { (st, n) -> listOf(s(lifeStatusLabel(st)), int(n)) },
                        weights = listOf(3f, 1f), numericColumns = setOf(1),
                    ),
                ),
            )
            add(
                section(
                    s(DS.string.tab_repro),
                    kpis = listOf(
                        kpi(s(DS.string.matings), int(repro.exposedEwes)),
                        kpi(s(DS.string.report_births_period), int(repro.kindlingCount), delta = deltaOf(repro.kindlingCount.toDouble(), previousRepro?.kindlingCount?.toDouble(), cmp)),
                        kpi(s(DS.string.kindling_born_alive), int(repro.bornAlive), delta = deltaOf(repro.bornAlive.toDouble(), previousRepro?.bornAlive?.toDouble(), cmp)),
                        kpi(s(DS.string.report_fertility), pct(repro.fertilityPercent)),
                        kpi(s(DS.string.report_prolificacy), num(repro.prolificacy, 2)),
                        kpi(s(DS.string.lamb_weaned), int(repro.weanedCount)),
                        kpi(s(DS.string.kindling_stillborn), int(repro.stillborn), higherIsBetter = false),
                    ),
                    chart = if (options.includeCharts) {
                        ReportChart(ChartKind.BAR, s(R.string.reports_chart_births), labels, listOf(ReportSeries(s(DS.string.kindling_born_alive), birthsSeries.map { it.value })))
                    } else null,
                ),
            )
            add(
                section(
                    s(DS.string.module_growth),
                    kpis = listOf(
                        kpi(s(DS.string.col_count), int(growth.weighingCount)),
                        kpi(s(DS.string.latest_weight), kg(growth.meanLatestWeightKg)),
                        kpi(s(DS.string.gmq_overall), num(growth.meanGmqKgPerDay, 3), hint = s(R.string.reports_gmq_unit), delta = deltaOf(growth.meanGmqKgPerDay ?: 0.0, previousGrowth?.meanGmqKgPerDay, cmp && growth.meanGmqKgPerDay != null)),
                    ),
                    chart = if (options.includeCharts && weighings.isNotEmpty()) {
                        ReportChart(ChartKind.LINE, s(R.string.reports_chart_weights), labels, listOf(ReportSeries(s(DS.string.weight_kg), meanWeights)), "kg")
                    } else null,
                ),
            )
            if (growth.best.isNotEmpty()) {
                add(
                    section(
                        s(R.string.reports_sec_gmq_best),
                        table = table(
                            s(R.string.reports_sec_gmq_best),
                            listOf(s(DS.string.col_animal), s(DS.string.gmq_overall)),
                            growth.best.map { row -> listOf(row.animalId, num(row.gmqKgPerDay, 3)) },
                            weights = listOf(3f, 1f), numericColumns = setOf(1),
                        ),
                    ),
                )
            }
            insightsSection(insights)?.let { add(it) }
        }
        return document(s(DS.string.report_zootech), s(R.string.reports_subtitle_zootech), generatedAt, range, sections, reference, audienceLabel, signature = signature)
    }

    // ── Sanitaire : synthèse + délais actifs + quarantaines + rappels + soins ──────────
    fun health(
        generatedAt: Long, range: DateRange,
        records: List<HealthRecord>, treatments: List<Treatment>, coprology: List<CoprologyTest>,
        vaccinations: List<Vaccination>, activeWithdrawals: List<Treatment>,
        activeQuarantines: List<Quarantine>, dueVaccinations: List<Vaccination>,
        vaccineNames: Map<String, String>, animalCodes: Map<String, String>,
        previous: HealthSummary?, insights: List<ReportInsights.Insight>, options: ReportOptions,
        reference: String, audienceLabel: String, signature: ReportSignature?,
    ): ReportDocument {
        val summary = DashboardDomainMetrics.summarizeHealth(records, treatments, coprology, vaccinations, range)
        val treatmentsIn = treatments.filter { it.deletedAt == null && range.contains(it.startDate) }
        val cmp = options.includeComparisons
        val months = monthsOf(range)
        val treatSeries = DashboardDomainMetrics.monthlySeries(treatmentsIn, months, { it.startDate }, { 1.0 })
        val sections = buildList {
            add(
                section(
                    s(DS.string.report_health),
                    kpis = listOf(
                        kpi(s(DS.string.report_treatments_period), int(summary.treatmentCount), delta = deltaOf(summary.treatmentCount.toDouble(), previous?.treatmentCount?.toDouble(), cmp), higherIsBetter = false),
                        kpi(s(DS.string.report_records_period), int(summary.recordCount)),
                        kpi(s(DS.string.report_coprology_period), int(summary.coprologyCount)),
                        kpi(s(DS.string.health_tab_vaccines), int(summary.vaccinationCount)),
                    ),
                    chart = if (options.includeCharts && treatmentsIn.isNotEmpty()) {
                        ReportChart(ChartKind.BAR, s(R.string.reports_chart_treatments), months.map(::monthLabel), listOf(ReportSeries(s(DS.string.health_tab_treatments), treatSeries.map { it.value })))
                    } else null,
                ),
            )
            add(
                section(
                    s(DS.string.report_active_withdrawals),
                    table = table(
                        s(DS.string.report_active_withdrawals),
                        listOf(s(DS.string.col_animal), s(DS.string.treatment_medication), s(DS.string.withdrawal_meat), s(DS.string.withdrawal_milk)),
                        activeWithdrawals.map { t -> listOf(text(animalCodes[t.animalId]), text(t.medicationName), date(t.withdrawalMeatUntil), date(t.withdrawalMilkUntil)) },
                        weights = listOf(1.2f, 2f, 1.2f, 1.2f),
                    ),
                ),
            )
            add(
                section(
                    s(DS.string.report_active_quarantines),
                    table = table(
                        s(DS.string.report_active_quarantines),
                        listOf(s(DS.string.col_animal), s(DS.string.quarantine_start), s(DS.string.quarantine_planned_end), s(DS.string.reason)),
                        activeQuarantines.map { q -> listOf(text(animalCodes[q.animalId]), date(q.startDate), date(q.plannedEndDate), text(q.reason)) },
                        weights = listOf(1.2f, 1.2f, 1.2f, 2f),
                    ),
                ),
            )
            add(
                section(
                    s(DS.string.vaccination_due_title),
                    table = table(
                        s(DS.string.vaccination_due_title),
                        listOf(s(DS.string.col_animal), s(DS.string.vaccination_vaccine), s(DS.string.vaccination_next_due)),
                        dueVaccinations.map { v -> listOf(text(animalCodes[v.animalId]), text(vaccineNames[v.vaccineId]), date(v.nextDueDate)) },
                        weights = listOf(1.2f, 2f, 1.2f),
                    ),
                ),
            )
            add(
                section(
                    s(DS.string.health_tab_treatments),
                    table = table(
                        s(DS.string.health_tab_treatments),
                        listOf(s(DS.string.col_date), s(DS.string.col_animal), s(DS.string.treatment_medication), s(DS.string.treatment_dose), s(DS.string.treatment_route)),
                        treatmentsIn.sortedBy { it.startDate }.map { t ->
                            listOf(
                                date(t.startDate), text(animalCodes[t.animalId]), text(t.medicationName),
                                text(t.doseAmount?.let { "$it ${t.doseUnit.orEmpty()}".trim() }),
                                t.route?.let { s(administrationRouteLabel(it)) } ?: DASH,
                            )
                        },
                        weights = listOf(1.1f, 1f, 1.8f, 1.1f, 1.2f),
                    ),
                ),
            )
            if (summary.topMedications.isNotEmpty()) {
                add(
                    section(
                        s(R.string.reports_sec_top_medications),
                        table = table(
                            s(R.string.reports_sec_top_medications),
                            listOf(s(DS.string.treatment_medication), s(DS.string.col_count)),
                            summary.topMedications.map { listOf(it.name, int(it.count)) },
                            weights = listOf(3f, 1f), numericColumns = setOf(1),
                        ),
                    ),
                )
            }
            insightsSection(insights)?.let { add(it) }
        }
        return document(s(DS.string.report_health), s(R.string.reports_subtitle_health), generatedAt, range, sections, reference, audienceLabel, signature = signature)
    }

    // ── Économique : synthèse + ventilation + transactions ─────────────────────────────
    fun economics(
        generatedAt: Long, range: DateRange, currency: String,
        transactions: List<FinancialTransaction>, partners: List<Partner>, aliveHeads: Int,
        previous: EconomicsSummary?, insights: List<ReportInsights.Insight>, options: ReportOptions,
        reference: String, audienceLabel: String, signature: ReportSignature?,
    ): ReportDocument {
        val summary = DashboardDomainMetrics.summarizeEconomics(transactions, range, aliveHeads)
        val partnerNames = partners.associate { it.id to it.name }
        val inRange = transactions.filter { it.deletedAt == null && range.contains(it.transactionDate) }
        val cmp = options.includeComparisons
        val months = monthsOf(range)
        val labels = months.map(::monthLabel)
        val incomeSeries = DashboardDomainMetrics.monthlySeries(
            inRange.filter { it.type == TransactionType.INCOME }, months, { it.transactionDate }, { it.amount },
        )
        val expenseSeries = DashboardDomainMetrics.monthlySeries(
            inRange.filter { it.type == TransactionType.EXPENSE }, months, { it.transactionDate }, { it.amount },
        )
        val sections = buildList {
            add(
                section(
                    s(DS.string.econ_tab_summary),
                    kpis = listOf(
                        kpi(s(DS.string.econ_income), money(summary.income, currency), delta = deltaOf(summary.income, previous?.income, cmp)),
                        kpi(s(DS.string.econ_expense), money(summary.expenses, currency), delta = deltaOf(summary.expenses, previous?.expenses, cmp), higherIsBetter = false),
                        kpi(s(DS.string.econ_margin), money(summary.margin, currency), delta = deltaOf(summary.margin ?: 0.0, previous?.margin, cmp && summary.margin != null)),
                        kpi(s(DS.string.margin_percent), pct(summary.marginPercent)),
                        kpi(s(DS.string.sale_animal_action), int(summary.salesCount)),
                    ),
                    keyValues = listOf(
                        cmpKv(s(DS.string.econ_income), summary.income, previous?.income, cmp) { money(it, currency) },
                        cmpKv(s(DS.string.econ_expense), summary.expenses, previous?.expenses, cmp) { money(it, currency) },
                    ),
                    chart = if (options.includeCharts && inRange.isNotEmpty()) {
                        ReportChart(
                            ChartKind.BAR, s(R.string.reports_chart_cashflow), labels,
                            listOf(
                                ReportSeries(s(DS.string.econ_income), incomeSeries.map { it.value }),
                                ReportSeries(s(DS.string.econ_expense), expenseSeries.map { it.value }),
                            ),
                            currency,
                        )
                    } else null,
                ),
            )
            add(
                section(
                    s(DS.string.econ_breakdown_expense),
                    chart = if (options.includeCharts && summary.expenseByCategory.isNotEmpty()) {
                        ReportChart(
                            ChartKind.DONUT, s(DS.string.econ_breakdown_expense),
                            summary.expenseByCategory.take(6).map { s(transactionCategoryLabel(it.category)) },
                            listOf(ReportSeries(s(DS.string.col_amount), summary.expenseByCategory.take(6).map { it.total })),
                            currency,
                        )
                    } else null,
                    table = table(
                        s(DS.string.econ_breakdown_expense),
                        listOf(s(DS.string.col_category), s(DS.string.col_amount)),
                        summary.expenseByCategory.map { c -> listOf(s(transactionCategoryLabel(c.category)), money(c.total, currency)) },
                        weights = listOf(2.5f, 1.5f), numericColumns = setOf(1),
                    ),
                ),
            )
            add(
                section(
                    s(DS.string.report_transactions_section),
                    table = table(
                        s(DS.string.report_transactions_section),
                        listOf(s(DS.string.col_date), s(DS.string.col_type), s(DS.string.col_category), s(DS.string.col_amount), s(DS.string.col_label), s(DS.string.partner_name)),
                        inRange.sortedBy { it.transactionDate }.map { t ->
                            listOf(
                                date(t.transactionDate), s(transactionTypeLabel(t.type)), s(transactionCategoryLabel(t.category)),
                                money(t.amount, t.currency), text(t.label), text(t.partnerId?.let { partnerNames[it] }),
                            )
                        },
                        weights = listOf(1.1f, 0.9f, 1.2f, 1.2f, 1.8f, 1.2f), numericColumns = setOf(3),
                    ),
                ),
            )
            insightsSection(insights)?.let { add(it) }
        }
        return document(s(DS.string.report_economics), s(R.string.reports_subtitle_economics), generatedAt, range, sections, reference, audienceLabel, signature = signature)
    }

    // ── Production : laine + lait + livraisons ─────────────────────────────────────────
    fun production(
        generatedAt: Long, range: DateRange, currency: String,
        shearings: List<ShearingRecord>, milk: List<MilkRecord>, deliveries: List<MilkDelivery>,
        partners: List<Partner>, animalCodes: Map<String, String>,
        options: ReportOptions, reference: String, audienceLabel: String, signature: ReportSignature?,
    ): ReportDocument {
        val summary = DashboardDomainMetrics.summarizeProduction(shearings, milk, range)
        val partnerNames = partners.associate { it.id to it.name }
        val months = monthsOf(range)
        val milkSeries = DashboardDomainMetrics.monthlySeries(
            milk.filter { it.deletedAt == null }, months, { it.recordDate }, { it.quantityLiters },
        )
        val sections = listOf(
            section(
                s(DS.string.report_wool_section),
                kpis = listOf(
                    kpi(s(DS.string.wool_total), kg(summary.wool?.totalKg)),
                    kpi(s(DS.string.wool_average), kg(summary.wool?.averageKg, 2)),
                    kpi(s(DS.string.wool_count), int(summary.wool?.count)),
                ),
                table = table(
                    s(DS.string.report_wool_section),
                    listOf(s(DS.string.col_date), s(DS.string.col_animal), s(DS.string.fleece_weight), s(DS.string.wool_quality)),
                    shearings.filter { it.deletedAt == null }.sortedBy { it.shearingDate }.map { sh ->
                        listOf(date(sh.shearingDate), text(animalCodes[sh.animalId]), num(sh.fleeceWeightKg, 2), s(woolQualityLabel(sh.quality)))
                    },
                    weights = listOf(1.2f, 1.2f, 1f, 1.2f), numericColumns = setOf(2),
                ),
            ),
            section(
                s(DS.string.report_milk_section),
                kpis = listOf(
                    kpi(s(DS.string.milk_total), summary.milk?.let { num(it.totalLiters, 1) + " L" } ?: DASH),
                    kpi(s(DS.string.milk_recorded_days), int(summary.milk?.recordedDays)),
                    kpi(s(DS.string.milk_avg_recorded_day), summary.milk?.let { num(it.averagePerRecordedDayLiters, 2) + " L" } ?: DASH),
                ),
                chart = if (options.includeCharts && milk.isNotEmpty()) {
                    ReportChart(ChartKind.LINE, s(R.string.reports_chart_milk), months.map(::monthLabel), listOf(ReportSeries(s(DS.string.milk_quantity), milkSeries.map { it.value })), "L")
                } else null,
                table = table(
                    s(DS.string.report_milk_section),
                    listOf(s(DS.string.col_date), s(DS.string.col_animal), s(DS.string.milk_quantity), s(DS.string.milk_fat), s(DS.string.milk_protein)),
                    milk.filter { it.deletedAt == null }.sortedBy { it.recordDate }.map { m ->
                        listOf(date(m.recordDate), text(animalCodes[m.animalId]), num(m.quantityLiters, 2), num(m.fatPct, 1), num(m.proteinPct, 1))
                    },
                    weights = listOf(1.2f, 1.2f, 1f, 1f, 1f), numericColumns = setOf(2, 3, 4),
                ),
            ),
            section(
                s(R.string.reports_sec_deliveries),
                keyValues = listOf(kv(s(DS.string.col_amount), money(deliveries.filter { it.deletedAt == null }.sumOf { it.amount }, currency))),
                table = table(
                    s(R.string.reports_sec_deliveries),
                    listOf(s(DS.string.col_date), s(DS.string.col_quantity), s(DS.string.col_amount), s(DS.string.partner_name)),
                    deliveries.filter { it.deletedAt == null }.sortedBy { it.deliveryDate }.map { d ->
                        listOf(date(d.deliveryDate), num(d.liters, 1), money(d.amount, d.currency), text(d.partnerId?.let { partnerNames[it] }))
                    },
                    weights = listOf(1.2f, 1f, 1.3f, 1.6f), numericColumns = setOf(1, 2),
                ),
            ),
        )
        return document(s(DS.string.report_production), s(R.string.reports_subtitle_production), generatedAt, range, sections, reference, audienceLabel, signature = signature)
    }

    // ── Passeport animal : identité + croissance + aptitude vente + sanitaire + repro ──
    fun animalDossier(
        generatedAt: Long, today: LocalDate, animal: Animal,
        breedName: String?, lotName: String?, motherCode: String?, fatherCode: String?,
        weighings: List<Weighing>, treatments: List<Treatment>, records: List<HealthRecord>,
        vaccinations: List<Vaccination>, coprology: List<CoprologyTest>, quarantines: List<Quarantine>,
        matings: List<Mating>, kindlings: List<Kindling>, checks: List<PregnancyCheck>,
        vaccineNames: Map<String, String>, photos: List<ReportPhoto>, options: ReportOptions,
        reference: String, audienceLabel: String, signature: ReportSignature?,
    ): ReportDocument {
        val growth = GrowthMetrics.summarize(weighings.map { it.toWeightPoint() })
        val readiness = DossierReadiness.evaluate(animal.lifeStatus, treatments, quarantines, today)
        val sections = buildList {
            add(
                section(
                    s(DS.string.tab_identity),
                    keyValues = listOf(
                        kv(s(DS.string.internal_code), text(animal.internalCode)),
                        kv(s(DS.string.ear_tag), text(animal.earTag)),
                        kv(s(DS.string.sex), s(sexLabel(animal.sex))),
                        kv(s(DS.string.category), s(categoryLabel(animal.category))),
                        kv(s(DS.string.life_status), s(lifeStatusLabel(animal.lifeStatus))),
                        kv(s(DS.string.breed), text(breedName)),
                        kv(s(DS.string.lot), text(lotName)),
                        kv(s(DS.string.birth_date), date(animal.birthDate)),
                        kv(s(R.string.reports_col_age), ageLabel(animal.birthDate, today)),
                        kv(s(DS.string.birth_weight), kg(animal.birthWeightKg, 2)),
                        kv(s(DS.string.mother), text(motherCode)),
                        kv(s(DS.string.father), text(fatherCode)),
                        kv(s(DS.string.notes), text(animal.notes)),
                    ),
                    photos = if (options.includePhotos) photos else emptyList(),
                ),
            )
            add(
                section(
                    s(DS.string.module_growth),
                    kpis = listOf(
                        kpi(s(DS.string.latest_weight), kg(growth.latestWeightKg)),
                        kpi(s(DS.string.gmq_overall), num(growth.overallGmqKgPerDay, 3), hint = s(R.string.reports_gmq_unit)),
                        kpi(s(DS.string.gmq_recent), num(growth.recentGmqKgPerDay, 3), hint = s(R.string.reports_gmq_unit)),
                        kpi(s(DS.string.commercial_forecast), date(growth.commercialDate)),
                    ),
                    chart = if (options.includeCharts && weighings.size >= 2) {
                        val pts = weighings.sortedBy { it.weighingDate }
                        ReportChart(
                            ChartKind.LINE, s(R.string.reports_chart_weight_curve),
                            pts.map { Formatters.date(it.weighingDate, locale) },
                            listOf(ReportSeries(s(DS.string.weight_kg), pts.map { it.weightKg })), "kg",
                        )
                    } else null,
                    table = table(
                        s(DS.string.tab_weights),
                        listOf(s(DS.string.col_date), s(DS.string.col_weight), s(DS.string.weighing_stage), s(DS.string.col_type)),
                        weighings.sortedBy { it.weighingDate }.map { w ->
                            listOf(date(w.weighingDate), num(w.weightKg, 1), s(weightStageLabel(w.stage)), s(weightKindLabel(w.kind)))
                        },
                        weights = listOf(1.3f, 1f, 1.3f, 1.2f), numericColumns = setOf(1),
                    ),
                ),
            )
            add(
                section(
                    s(R.string.reports_sec_sale_readiness),
                    callouts = listOf(readinessCallout(readiness)),
                    keyValues = listOf(
                        kv(s(DS.string.withdrawal_meat), date(readiness.meatUntil)),
                        kv(s(DS.string.withdrawal_milk), date(readiness.milkUntil)),
                    ),
                ),
            )
            add(
                section(
                    s(DS.string.health_tab_treatments),
                    table = table(
                        s(DS.string.health_tab_treatments),
                        listOf(s(DS.string.col_date), s(DS.string.treatment_medication), s(DS.string.treatment_dose), s(DS.string.treatment_route), s(DS.string.withdrawal_meat), s(DS.string.withdrawal_milk)),
                        treatments.sortedBy { it.startDate }.map { t ->
                            listOf(
                                date(t.startDate), text(t.medicationName),
                                text(t.doseAmount?.let { "$it ${t.doseUnit.orEmpty()}".trim() }),
                                t.route?.let { s(administrationRouteLabel(it)) } ?: DASH,
                                date(t.withdrawalMeatUntil), date(t.withdrawalMilkUntil),
                            )
                        },
                        weights = listOf(1.1f, 1.6f, 1f, 1.1f, 1.1f, 1.1f),
                    ),
                ),
            )
            add(
                section(
                    s(DS.string.health_tab_vaccines),
                    table = table(
                        s(DS.string.health_tab_vaccines),
                        listOf(s(DS.string.col_date), s(DS.string.vaccination_vaccine), s(DS.string.vaccination_batch), s(DS.string.vaccination_next_due)),
                        vaccinations.sortedBy { it.vaccinationDate }.map { v ->
                            listOf(date(v.vaccinationDate), text(vaccineNames[v.vaccineId]), text(v.batchNumber), date(v.nextDueDate))
                        },
                        weights = listOf(1.1f, 1.8f, 1.1f, 1.1f),
                    ),
                ),
            )
            add(
                section(
                    s(DS.string.health_tab_records),
                    table = table(
                        s(DS.string.health_tab_records),
                        listOf(s(DS.string.col_date), s(DS.string.record_type), s(DS.string.record_diagnosis), s(DS.string.record_vet)),
                        records.sortedBy { it.recordDate }.map { r ->
                            listOf(date(r.recordDate), s(healthRecordTypeLabel(r.type)), text(r.diagnosis ?: r.symptoms.joinToString(", ")), text(r.veterinarian))
                        },
                        weights = listOf(1.1f, 1.1f, 2f, 1.2f),
                    ),
                ),
            )
            add(
                section(
                    s(DS.string.health_tab_coprology),
                    table = table(
                        s(DS.string.health_tab_coprology),
                        listOf(s(DS.string.col_date), s(DS.string.coprology_epg), s(DS.string.coprology_famacha), s(DS.string.coprology_method)),
                        coprology.sortedBy { it.testDate }.map { c -> listOf(date(c.testDate), int(c.epg), int(c.famachaScore), text(c.method)) },
                        weights = listOf(1.2f, 1f, 1f, 1.6f), numericColumns = setOf(1, 2),
                    ),
                ),
            )
            add(
                section(
                    s(DS.string.health_tab_quarantine),
                    table = table(
                        s(DS.string.health_tab_quarantine),
                        listOf(s(DS.string.quarantine_start), s(DS.string.quarantine_planned_end), s(DS.string.reason), s(DS.string.col_type)),
                        quarantines.sortedBy { it.startDate }.map { q ->
                            listOf(date(q.startDate), date(q.plannedEndDate), text(q.reason), s(quarantineStatusLabel(q.status)))
                        },
                        weights = listOf(1.1f, 1.1f, 2f, 1f),
                    ),
                ),
            )
            if (matings.isNotEmpty() || kindlings.isNotEmpty() || checks.isNotEmpty()) {
                add(
                    section(
                        s(DS.string.tab_repro),
                        table = table(
                            s(DS.string.kindlings),
                            listOf(s(DS.string.kindling_date), s(DS.string.kindling_ease), s(DS.string.kindling_born_alive), s(DS.string.kindling_stillborn)),
                            kindlings.sortedBy { it.kindlingDate }.map { k ->
                                listOf(date(k.kindlingDate), s(kindlingEaseLabel(k.ease)), int(k.bornAliveCount), int(k.stillbornCount))
                            },
                            weights = listOf(1.3f, 1.3f, 1f, 1f), numericColumns = setOf(2, 3),
                        ),
                    ),
                )
            }
        }
        return document(
            s(DS.string.animal_detail_title) + " — " + animal.internalCode,
            s(R.string.reports_subtitle_dossier), generatedAt, null, sections, reference, audienceLabel, signature = signature,
        )
    }

    // ── Registre d'élevage : fusion chronologique complète des actes sanitaires ────────
    fun sanitaryRegister(
        generatedAt: Long, range: DateRange, rows: List<RegisterRow>,
        animalCodes: Map<String, String>, vaccineNames: Map<String, String>,
        reference: String, audienceLabel: String, signature: ReportSignature?,
    ): ReportDocument {
        val counts = rows.groupingBy { it.kind }.eachCount()
        val regTable = table(
            s(R.string.reports_sec_register),
            listOf(
                s(DS.string.col_date), s(DS.string.col_animal), s(R.string.reports_col_act),
                s(DS.string.notes), s(DS.string.treatment_prescriber), s(R.string.reports_col_withdrawal_end),
            ),
            rows.map { row ->
                val act = when (row.kind) {
                    RegisterKind.TREATMENT -> s(R.string.reports_kind_treatment) + " — " + row.label
                    RegisterKind.RECORD -> s(R.string.reports_kind_record) + " — " + (row.recordType?.let { s(healthRecordTypeLabel(it)) } ?: "")
                    RegisterKind.VACCINATION -> s(R.string.reports_kind_vaccination) + " — " + (vaccineNames[row.vaccineId] ?: row.vaccineId.orEmpty())
                    RegisterKind.COPROLOGY -> s(R.string.reports_kind_coprology)
                    RegisterKind.QUARANTINE -> s(R.string.reports_kind_quarantine)
                }
                val detail = buildList {
                    if (row.detail.isNotBlank()) add(row.detail)
                    row.route?.let { add(s(administrationRouteLabel(it))) }
                    row.durationDays?.let { add(s(R.string.reports_days_short, it)) }
                    row.batch?.let { add(it) }
                }.joinToString(" · ")
                listOf(
                    date(row.date), text(animalCodes[row.animalId]), act,
                    text(detail.ifBlank { null }), text(row.actor), date(row.withdrawalEnd),
                )
            },
            weights = listOf(1f, 0.9f, 1.9f, 1.7f, 1.1f, 1f),
        )
        val sections = listOf(
            section(
                s(R.string.reports_sec_register),
                paragraphs = listOf(s(R.string.reports_register_intro)),
                kpis = RegisterKind.entries.map { kind -> kpi(registerKindLabel(kind), int(counts[kind] ?: 0)) },
                table = regTable,
            ),
        )
        return document(s(R.string.reports_type_register), s(R.string.reports_subtitle_register), generatedAt, range, sections, reference, audienceLabel, signature = signature)
    }

    private fun registerKindLabel(kind: RegisterKind): String = when (kind) {
        RegisterKind.TREATMENT -> s(R.string.reports_kind_treatment)
        RegisterKind.RECORD -> s(R.string.reports_kind_record)
        RegisterKind.VACCINATION -> s(R.string.reports_kind_vaccination)
        RegisterKind.COPROLOGY -> s(R.string.reports_kind_coprology)
        RegisterKind.QUARANTINE -> s(R.string.reports_kind_quarantine)
    }

    // ── Inventaire du cheptel : structure + races + lots + liste individuelle ──────────
    fun flockInventory(
        generatedAt: Long, today: LocalDate,
        animals: List<Animal>, breeds: List<Breed>, lots: List<Lot>,
        lotFilterName: String?, options: ReportOptions,
        reference: String, audienceLabel: String, signature: ReportSignature?,
    ): ReportDocument {
        val structure = FlockMetrics.summarize(animals, today)
        val breedNames = breeds.associate { it.id to it.name }
        val lotNames = lots.associate { it.id to it.name }
        val active = animals.filter { it.deletedAt == null }
        val sections = listOf(
            section(
                s(DS.string.module_flock),
                kpis = listOf(
                    kpi(s(DS.string.total), int(structure.total)),
                    kpi(s(DS.string.report_flock_alive), int(structure.alive)),
                    kpi(s(DS.string.category_breeding_ewe), int(structure.breedingEwes)),
                    kpi(s(DS.string.category_ram), int(structure.rams)),
                ),
                chart = if (options.includeCharts && structure.byCategory.isNotEmpty()) {
                    val top = structure.byCategory.entries.sortedByDescending { it.value }.take(6)
                    ReportChart(
                        ChartKind.DONUT, s(R.string.reports_chart_categories),
                        top.map { s(categoryLabel(it.key)) },
                        listOf(ReportSeries(s(DS.string.col_count), top.map { it.value.toDouble() })),
                    )
                } else null,
            ),
            section(
                s(DS.string.breed),
                table = table(
                    s(DS.string.breed),
                    listOf(s(DS.string.breed), s(DS.string.col_count), s(DS.string.report_flock_alive), s(DS.string.sex_female), s(DS.string.sex_male)),
                    structure.byBreed.map { g ->
                        listOf(text(g.breedId?.let { breedNames[it] }), int(g.total), int(g.alive), int(g.females), int(g.males))
                    },
                    weights = listOf(2f, 1f, 1f, 1f, 1f), numericColumns = setOf(1, 2, 3, 4),
                ),
            ),
            section(
                s(DS.string.tab_lots),
                table = table(
                    s(DS.string.tab_lots),
                    listOf(s(DS.string.lot_name), s(DS.string.purpose), s(DS.string.capacity), s(DS.string.col_count)),
                    lots.map { lot ->
                        listOf(text(lot.name), s(lotPurposeLabel(lot.purpose)), int(lot.capacity), int(active.count { it.lotId == lot.id }))
                    },
                    weights = listOf(2f, 1.4f, 1f, 1f), numericColumns = setOf(2, 3),
                ),
            ),
            section(
                s(DS.string.tab_animals),
                table = table(
                    s(DS.string.tab_animals),
                    listOf(s(DS.string.internal_code), s(DS.string.ear_tag), s(DS.string.sex), s(DS.string.category), s(DS.string.life_status), s(DS.string.breed), s(DS.string.lot), s(DS.string.birth_date)),
                    active.sortedBy { it.internalCode }.map { a ->
                        listOf(
                            text(a.internalCode), text(a.earTag), s(sexLabel(a.sex)), s(categoryLabel(a.category)),
                            s(lifeStatusLabel(a.lifeStatus)), text(a.breedId?.let { breedNames[it] }),
                            text(a.lotId?.let { lotNames[it] }), date(a.birthDate),
                        )
                    },
                    weights = listOf(1f, 1f, 0.8f, 1.2f, 1f, 1.2f, 1.1f, 1.1f),
                ),
            ),
        )
        return document(
            s(R.string.reports_type_inventory),
            lotFilterName?.let { s(R.string.reports_lot_filter, it) } ?: s(R.string.reports_subtitle_inventory),
            generatedAt, null, sections, reference, audienceLabel, signature = signature,
        )
    }

    // ── Activité du personnel : tâches réalisées, en cours, retards + interventions ────
    fun staffActivity(
        generatedAt: Long, today: LocalDate, range: DateRange,
        workers: List<TaskWorker>, plans: List<TaskPlan>, templates: List<TaskTemplate>,
        occurrences: List<TaskOccurrence>, treatmentsIn: List<Treatment>,
        animalCodes: Map<String, String>, insights: List<ReportInsights.Insight>, options: ReportOptions,
        reference: String, audienceLabel: String, signature: ReportSignature?,
    ): ReportDocument {
        val workerNames = workers.associate { it.id to it.name }
        val templateTitles = templates.associate { it.id to it.title }
        val planById = plans.associateBy { it.id }
        fun titleOf(o: TaskOccurrence): String {
            val plan = planById[o.planId] ?: return DASH
            return plan.titleOverride?.takeIf { it.isNotBlank() }
                ?: plan.templateId?.let { templateTitles[it] }
                ?: s(taskDomainLabel(plan.domain))
        }
        fun workerOf(o: TaskOccurrence): String =
            text((o.assigneeId ?: planById[o.planId]?.assigneeId)?.let { workerNames[it] })
        val active = occurrences.filter { it.deletedAt == null && range.contains(it.dueDate) }
        val done = active.filter { it.status == TaskStatus.DONE }
        val open = active.filter { it.isOpen }
        val overdue = open.filter { it.isOverdue(today) }
        val total = active.size
        val completion = if (total > 0) done.size.toDouble() / total * 100.0 else null
        val sections = buildList {
            add(
                section(
                    s(R.string.reports_sec_activity_summary),
                    kpis = listOf(
                        kpi(s(R.string.reports_task_done), int(done.size)),
                        kpi(s(R.string.reports_task_planned), int(open.size)),
                        kpi(s(R.string.reports_sec_tasks_overdue), int(overdue.size), higherIsBetter = false),
                        kpi(s(R.string.reports_completion_rate), pct(completion)),
                    ),
                ),
            )
            add(
                section(
                    s(R.string.reports_sec_workers),
                    table = table(
                        s(R.string.reports_sec_workers),
                        listOf(s(DS.string.name), s(R.string.reports_col_role), s(R.string.reports_col_tasks_done)),
                        workers.filter { it.deletedAt == null && it.active }.map { w ->
                            listOf(w.name, s(workerRoleLabel(w.role)), int(done.count { (it.assigneeId ?: planById[it.planId]?.assigneeId) == w.id }))
                        },
                        weights = listOf(2f, 1.5f, 1f), numericColumns = setOf(2),
                    ),
                ),
            )
            add(
                section(
                    s(R.string.reports_sec_tasks_done),
                    table = table(
                        s(R.string.reports_sec_tasks_done),
                        listOf(s(DS.string.task_done_on), s(DS.string.task_title), s(R.string.reports_col_worker), s(DS.string.notes)),
                        done.sortedBy { it.dueDate }.map { o ->
                            listOf(date(o.dueDate), titleOf(o), workerOf(o), text(o.notes))
                        },
                        weights = listOf(1.1f, 2.2f, 1.3f, 1.6f),
                    ),
                ),
            )
            add(
                section(
                    s(R.string.reports_sec_tasks_open),
                    table = table(
                        s(R.string.reports_sec_tasks_open),
                        listOf(s(DS.string.task_due), s(DS.string.task_title), s(R.string.reports_col_worker), s(R.string.reports_col_status)),
                        open.sortedBy { it.dueDate }.map { o ->
                            listOf(date(o.dueDate), titleOf(o), workerOf(o), s(taskStatusLabel(o.status)) + (if (o.isOverdue(today)) " (!)" else ""))
                        },
                        weights = listOf(1.1f, 2.2f, 1.3f, 1.2f),
                    ),
                ),
            )
            if (treatmentsIn.isNotEmpty()) {
                add(
                    section(
                        s(R.string.reports_sec_interventions),
                        table = table(
                            s(R.string.reports_sec_interventions),
                            listOf(s(DS.string.col_date), s(DS.string.col_animal), s(DS.string.treatment_medication), s(DS.string.treatment_dose), s(R.string.reports_col_withdrawal_end)),
                            treatmentsIn.sortedBy { it.startDate }.map { t ->
                                listOf(
                                    date(t.startDate), text(animalCodes[t.animalId]), text(t.medicationName),
                                    text(t.doseAmount?.let { "$it ${t.doseUnit.orEmpty()}".trim() }),
                                    date(listOfNotNull(t.withdrawalMeatUntil, t.withdrawalMilkUntil).maxOrNull()),
                                )
                            },
                            weights = listOf(1.1f, 1f, 1.7f, 1.1f, 1.1f),
                        ),
                    ),
                )
            }
            insightsSection(insights)?.let { add(it) }
        }
        return document(s(R.string.reports_type_staff), s(R.string.reports_subtitle_staff), generatedAt, range, sections, reference, audienceLabel, signature = signature)
    }

    // ── Fiche acheteur : identité, croissance, aptitude commerciale, photos, contact ───
    fun buyerSheet(
        generatedAt: Long, today: LocalDate, animal: Animal, breedName: String?,
        motherCode: String?, fatherCode: String?, weighings: List<Weighing>,
        readiness: SaleReadiness, vaccinationCount: Int, lastVaccination: LocalDate?,
        photos: List<ReportPhoto>, farmName: String?, ownerName: String?, options: ReportOptions,
        reference: String, audienceLabel: String, signature: ReportSignature?,
    ): ReportDocument {
        val growth = GrowthMetrics.summarize(weighings.map { it.toWeightPoint() })
        val sections = buildList {
            add(
                section(
                    s(DS.string.tab_identity),
                    keyValues = listOf(
                        kv(s(DS.string.ear_tag), text(animal.earTag ?: animal.internalCode)),
                        kv(s(DS.string.breed), text(breedName)),
                        kv(s(DS.string.sex), s(sexLabel(animal.sex))),
                        kv(s(DS.string.category), s(categoryLabel(animal.category))),
                        kv(s(DS.string.birth_date), date(animal.birthDate)),
                        kv(s(R.string.reports_col_age), ageLabel(animal.birthDate, today)),
                        kv(s(DS.string.birth_weight), kg(animal.birthWeightKg, 2)),
                        kv(s(DS.string.mother), text(motherCode)),
                        kv(s(DS.string.father), text(fatherCode)),
                    ),
                    photos = if (options.includePhotos) photos else emptyList(),
                ),
            )
            add(
                section(
                    s(DS.string.module_growth),
                    kpis = listOf(
                        kpi(s(DS.string.latest_weight), kg(growth.latestWeightKg)),
                        kpi(s(DS.string.gmq_overall), num(growth.overallGmqKgPerDay, 3), hint = s(R.string.reports_gmq_unit)),
                        kpi(s(DS.string.commercial_forecast), date(growth.commercialDate)),
                    ),
                    chart = if (options.includeCharts && weighings.size >= 2) {
                        val pts = weighings.sortedBy { it.weighingDate }
                        ReportChart(
                            ChartKind.LINE, s(R.string.reports_chart_weight_curve),
                            pts.map { Formatters.date(it.weighingDate, locale) },
                            listOf(ReportSeries(s(DS.string.weight_kg), pts.map { it.weightKg })), "kg",
                        )
                    } else null,
                    table = table(
                        s(DS.string.tab_weights),
                        listOf(s(DS.string.col_date), s(DS.string.col_weight), s(DS.string.weighing_stage)),
                        weighings.sortedBy { it.weighingDate }.map { w ->
                            listOf(date(w.weighingDate), num(w.weightKg, 1), s(weightStageLabel(w.stage)))
                        },
                        weights = listOf(1.4f, 1f, 1.4f), numericColumns = setOf(1),
                    ),
                ),
            )
            add(
                section(
                    s(R.string.reports_sec_sale_readiness),
                    callouts = listOf(readinessCallout(readiness)),
                    keyValues = listOf(
                        kv(s(DS.string.withdrawal_meat), date(readiness.meatUntil)),
                        kv(s(DS.string.withdrawal_milk), date(readiness.milkUntil)),
                        kv(s(R.string.reports_vaccinations_count), int(vaccinationCount)),
                        kv(s(R.string.reports_last_vaccination), date(lastVaccination)),
                    ),
                ),
            )
            add(
                section(
                    s(R.string.reports_sec_contact),
                    keyValues = listOf(
                        kv(s(DS.string.onboarding_farm_name), text(farmName)),
                        kv(s(DS.string.onboarding_owner), text(ownerName)),
                    ),
                    paragraphs = listOf(s(R.string.reports_buyer_contact_note)),
                ),
            )
        }
        return document(
            s(R.string.reports_type_buyer_sheet) + " — " + (animal.earTag ?: animal.internalCode),
            s(R.string.reports_subtitle_buyer), generatedAt, null, sections, reference, audienceLabel,
            coverNotes = s(R.string.reports_buyer_cover_note), signature = signature,
        )
    }

    // ── Revue fournisseur : stocks, consommations, besoins, achats (sans marges) ──────
    fun supplierReview(
        generatedAt: Long, range: DateRange, currency: String,
        stocks: List<FeedStock>, feedstuffs: List<Feedstuff>, distributions: List<FeedDistribution>,
        movementsIn: List<Pair<FeedStockMovement, String>>, purchases: List<FinancialTransaction>,
        partners: List<Partner>, requirements: HerdRequirements?,
        insights: List<ReportInsights.Insight>, options: ReportOptions,
        reference: String, audienceLabel: String, signature: ReportSignature?,
    ): ReportDocument {
        val feedNames = feedstuffs.associate { it.id to it.name }
        val partnerNames = partners.associate { it.id to it.name }
        val stockFeed = stocks.associate { it.id to it.feedstuffId }
        val activeStocks = stocks.filter { it.deletedAt == null }
        val stockTotal = activeStocks.sumOf { it.quantityKg }
        val consumedByFeed = distributions.filter { it.deletedAt == null && range.contains(it.distributionDate) }
            .groupBy { it.feedStockId?.let { sid -> stockFeed[sid] } }
            .map { (feedId, list) -> (feedId?.let { feedNames[it] } ?: DASH) to list.sumOf { it.quantityKg } }
            .sortedByDescending { it.second }
        val projectionDays = 30
        val dailyDm = requirements?.dailyDmKg
        val projection = dailyDm?.let { it * projectionDays }
        val gap = projection?.let { (it - stockTotal).coerceAtLeast(0.0) }
        val sections = buildList {
            add(
                section(
                    s(R.string.reports_sec_needs),
                    kpis = listOf(
                        kpi(s(R.string.reports_stock_total), kg(stockTotal)),
                        kpi(s(R.string.reports_daily_dm), kg(dailyDm), hint = requirements?.let { s(R.string.reports_sample_hint, it.sampleSize, it.eligibleCount) }),
                        kpi(s(R.string.reports_projection_30d), kg(projection)),
                        kpi(s(R.string.reports_gap_30d), kg(gap), higherIsBetter = false),
                    ),
                    callouts = listOfNotNull(
                        gap?.let {
                            if (it > 0.0) ReportCallout(CalloutSeverity.WARNING, s(R.string.reports_sev_warning), s(R.string.reports_supplier_gap, num(it, 0)))
                            else ReportCallout(CalloutSeverity.INFO, s(R.string.reports_sev_info), s(R.string.reports_supplier_stock_ok))
                        },
                    ),
                    paragraphs = listOf(s(DS.string.needs_disclaimer)),
                ),
            )
            add(
                section(
                    s(R.string.reports_sec_stock),
                    table = table(
                        s(R.string.reports_sec_stock),
                        listOf(s(DS.string.stock_feed), s(DS.string.stock_quantity), s(DS.string.stock_threshold), s(R.string.reports_col_status)),
                        activeStocks.map { st ->
                            val low = st.minThresholdKg?.let { st.quantityKg < it } == true
                            listOf(
                                text(feedNames[st.feedstuffId]), num(st.quantityKg, 1), num(st.minThresholdKg, 1),
                                if (low) s(DS.string.stock_low) else s(R.string.reports_stock_ok),
                            )
                        },
                        weights = listOf(2.2f, 1.2f, 1.2f, 1f), numericColumns = setOf(1, 2),
                    ),
                ),
            )
            add(
                section(
                    s(R.string.reports_sec_consumption),
                    table = table(
                        s(R.string.reports_sec_consumption),
                        listOf(s(DS.string.feed_name), s(R.string.reports_col_consumed_kg)),
                        consumedByFeed.map { (name, qty) -> listOf(name, num(qty, 1)) },
                        weights = listOf(3f, 1.4f), numericColumns = setOf(1),
                    ),
                ),
            )
            add(
                section(
                    s(R.string.reports_sec_movements_in),
                    table = table(
                        s(R.string.reports_sec_movements_in),
                        listOf(s(DS.string.col_date), s(DS.string.feed_name), s(R.string.reports_col_consumed_kg), s(DS.string.col_amount)),
                        movementsIn.sortedBy { it.first.movementDate }.map { (m, feedName) ->
                            listOf(
                                date(m.movementDate), text(feedName), num(m.quantityKg, 1),
                                m.unitCost?.let { money(it * m.quantityKg, currency) } ?: DASH,
                            )
                        },
                        weights = listOf(1.2f, 2f, 1.2f, 1.3f), numericColumns = setOf(2, 3),
                    ),
                ),
            )
            add(
                section(
                    s(R.string.reports_sec_purchases_feed),
                    table = table(
                        s(R.string.reports_sec_purchases_feed),
                        listOf(s(DS.string.col_date), s(DS.string.col_label), s(DS.string.partner_name), s(DS.string.col_amount)),
                        purchases.sortedBy { it.transactionDate }.map { t ->
                            listOf(date(t.transactionDate), text(t.label), text(t.partnerId?.let { partnerNames[it] }), money(t.amount, t.currency))
                        },
                        weights = listOf(1.1f, 2f, 1.4f, 1.3f), numericColumns = setOf(3),
                    ),
                ),
            )
            insightsSection(insights)?.let { add(it) }
        }
        return document(s(R.string.reports_type_supplier), s(R.string.reports_subtitle_supplier), generatedAt, range, sections, reference, audienceLabel, signature = signature)
    }

    // ── Catalogue commercial : cartes illustrées des animaux disponibles ───────────────
    fun farmCatalog(
        generatedAt: Long, today: LocalDate, farmName: String?, ownerName: String?,
        animals: List<Animal>, breeds: List<Breed>, latestWeights: Map<String, Double>,
        readiness: Map<String, SaleReadiness>, photosByAnimal: Map<String, List<ReportPhoto>>,
        options: ReportOptions, reference: String, audienceLabel: String,
    ): ReportDocument {
        val breedNames = breeds.associate { it.id to it.name }
        val cards = animals.map { a ->
            val r = readiness[a.id]
            section(
                a.earTag?.takeIf { it.isNotBlank() } ?: a.internalCode,
                kpis = listOf(
                    kpi(s(DS.string.latest_weight), kg(latestWeights[a.id] ?: a.birthWeightKg)),
                    kpi(s(R.string.reports_col_age), ageLabel(a.birthDate, today)),
                ),
                keyValues = listOf(
                    kv(s(DS.string.breed), text(a.breedId?.let { breedNames[it] })),
                    kv(s(DS.string.sex), s(sexLabel(a.sex))),
                    kv(s(DS.string.category), s(categoryLabel(a.category))),
                    kv(s(R.string.reports_sec_sale_readiness), r?.let { saleStatusLabel(it.status) } ?: DASH),
                ),
                photos = if (options.includePhotos) photosByAnimal[a.id].orEmpty().take(1) else emptyList(),
                keepTogether = true,
            )
        }
        val contact = section(
            s(R.string.reports_sec_contact),
            keyValues = listOf(
                kv(s(DS.string.onboarding_farm_name), text(farmName)),
                kv(s(DS.string.onboarding_owner), text(ownerName)),
            ),
            paragraphs = listOf(s(R.string.reports_catalog_contact_note)),
        )
        return document(
            s(R.string.reports_type_catalog),
            s(R.string.reports_subtitle_catalog, animals.size),
            generatedAt, null, cards + contact, reference, audienceLabel,
            coverNotes = s(R.string.reports_catalog_intro, farmName ?: "OVIGEST PRO"),
        )
    }

    // ── Présentation publique : identité, structure, atouts de production, photos ──────
    fun farmOverview(
        generatedAt: Long, today: LocalDate, farm: FarmProfile?,
        structure: FlockStructure, breedNames: Map<String, String>,
        repro: ReproductionSummary, wool: WoolSummary?, milk: MilkSummary?,
        photos: List<ReportPhoto>, options: ReportOptions, reference: String, audienceLabel: String,
    ): ReportDocument {
        val sections = buildList {
            add(
                section(
                    s(R.string.reports_sec_farm_identity),
                    keyValues = listOf(
                        kv(s(DS.string.onboarding_farm_name), text(farm?.name)),
                        kv(s(DS.string.onboarding_owner), text(farm?.ownerName)),
                        kv(s(DS.string.onboarding_country), farm?.let { s(countryLabel(it.country)) } ?: DASH),
                    ),
                    photos = if (options.includePhotos) photos else emptyList(),
                ),
            )
            add(
                section(
                    s(R.string.reports_sec_herd_structure),
                    kpis = listOf(
                        kpi(s(DS.string.total), int(structure.total)),
                        kpi(s(DS.string.report_flock_alive), int(structure.alive)),
                        kpi(s(DS.string.category_breeding_ewe), int(structure.breedingEwes)),
                        kpi(s(DS.string.category_ram), int(structure.rams)),
                    ),
                    chart = if (options.includeCharts && structure.byBreed.isNotEmpty()) {
                        val top = structure.byBreed.take(6)
                        ReportChart(
                            ChartKind.DONUT, s(DS.string.breed),
                            top.map { text(it.breedId?.let { id -> breedNames[id] }) },
                            listOf(ReportSeries(s(DS.string.col_count), top.map { it.total.toDouble() })),
                        )
                    } else null,
                    table = table(
                        s(DS.string.report_categories),
                        listOf(s(DS.string.category), s(DS.string.col_count)),
                        structure.byCategory.entries.sortedByDescending { it.value }.map { (cat, n) -> listOf(s(categoryLabel(cat)), int(n)) },
                        weights = listOf(3f, 1f), numericColumns = setOf(1),
                    ),
                ),
            )
            add(
                section(
                    s(R.string.reports_sec_repro_highlights),
                    kpis = listOf(
                        kpi(s(DS.string.kindling_born_alive), int(repro.bornAlive)),
                        kpi(s(DS.string.report_fertility), pct(repro.fertilityPercent)),
                        kpi(s(DS.string.report_prolificacy), num(repro.prolificacy, 2)),
                    ),
                ),
            )
            add(
                section(
                    s(R.string.reports_sec_production_highlights),
                    kpis = listOf(
                        kpi(s(DS.string.wool_total), kg(wool?.totalKg)),
                        kpi(s(DS.string.milk_total), milk?.let { num(it.totalLiters, 1) + " L" } ?: DASH),
                    ),
                ),
            )
        }
        return document(
            s(R.string.reports_type_overview),
            s(R.string.reports_subtitle_overview), generatedAt,
            DateRange(today.withDayOfYear(1), today), sections, reference, audienceLabel,
            coverNotes = s(R.string.reports_overview_intro, farm?.name ?: "OVIGEST PRO"),
        )
    }

    // ── Nutrition : stocks, distributions, besoins estimés, rations ────────────────────
    fun nutrition(
        generatedAt: Long, range: DateRange,
        stocks: List<FeedStock>, feedstuffs: List<Feedstuff>, distributions: List<FeedDistribution>,
        requirements: HerdRequirements?, rations: List<Pair<Ration, List<RationIngredient>>>,
        lowStockIds: Set<String>, insights: List<ReportInsights.Insight>, includeRations: Boolean,
        options: ReportOptions, reference: String, audienceLabel: String, signature: ReportSignature?,
    ): ReportDocument {
        val feedNames = feedstuffs.associate { it.id to it.name }
        val activeStocks = stocks.filter { it.deletedAt == null }
        val distIn = distributions.filter { it.deletedAt == null && range.contains(it.distributionDate) }
        val months = monthsOf(range)
        val distSeries = DashboardDomainMetrics.monthlySeries(distIn, months, { it.distributionDate }, { it.quantityKg })
        val sections = buildList {
            add(
                section(
                    s(R.string.reports_sec_stock),
                    kpis = listOf(
                        kpi(s(R.string.reports_stock_total), kg(activeStocks.sumOf { it.quantityKg })),
                        kpi(s(DS.string.stock_low), int(activeStocks.count { it.id in lowStockIds }), higherIsBetter = false),
                        kpi(s(R.string.reports_col_consumed_kg), kg(distIn.sumOf { it.quantityKg })),
                    ),
                    chart = if (options.includeCharts && distIn.isNotEmpty()) {
                        ReportChart(ChartKind.BAR, s(R.string.reports_chart_distributions), months.map(::monthLabel), listOf(ReportSeries(s(R.string.reports_col_consumed_kg), distSeries.map { it.value })), "kg")
                    } else null,
                    table = table(
                        s(R.string.reports_sec_stock),
                        listOf(s(DS.string.stock_feed), s(DS.string.stock_quantity), s(DS.string.stock_threshold), s(R.string.reports_col_status)),
                        activeStocks.map { st ->
                            listOf(
                                text(feedNames[st.feedstuffId]), num(st.quantityKg, 1), num(st.minThresholdKg, 1),
                                if (st.id in lowStockIds) s(DS.string.stock_low) else s(R.string.reports_stock_ok),
                            )
                        },
                        weights = listOf(2.2f, 1.2f, 1.2f, 1f), numericColumns = setOf(1, 2),
                    ),
                ),
            )
            add(
                section(
                    s(DS.string.needs_title),
                    kpis = listOf(
                        kpi(s(DS.string.needs_dm), kg(requirements?.dailyDmKg)),
                        kpi(s(DS.string.needs_me), requirements?.let { num(it.dailyMeMj, 1) + " MJ" } ?: DASH),
                    ),
                    keyValues = listOf(
                        kv(s(R.string.reports_sample_label), requirements?.let { s(R.string.reports_sample_hint, it.sampleSize, it.eligibleCount) } ?: DASH),
                    ),
                    paragraphs = listOf(s(DS.string.needs_disclaimer)),
                ),
            )
            if (includeRations) {
                rations.forEach { (ration, ingredients) ->
                    add(
                        section(
                            s(DS.string.ration_name) + " — " + ration.name,
                            table = table(
                                s(DS.string.ration_ingredients),
                                listOf(s(DS.string.feed_name), s(R.string.reports_col_kg_day_head)),
                                ingredients.map { ing -> listOf(text(feedNames[ing.feedstuffId]), num(ing.quantityKgPerDay, 2)) },
                                weights = listOf(3f, 1.4f), numericColumns = setOf(1),
                            ),
                        ),
                    )
                }
            }
            insightsSection(insights)?.let { add(it) }
        }
        return document(s(R.string.reports_type_nutrition), s(R.string.reports_subtitle_nutrition), generatedAt, range, sections, reference, audienceLabel, signature = signature)
    }

    private companion object {
        const val DASH = "—"
    }
}