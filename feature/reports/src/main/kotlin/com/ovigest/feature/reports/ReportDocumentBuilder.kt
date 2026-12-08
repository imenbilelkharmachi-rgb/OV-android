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
import com.ovigest.core.domain.model.ShearingRecord
import com.ovigest.core.domain.model.Treatment
import com.ovigest.core.domain.model.Vaccination
import com.ovigest.core.domain.model.Weighing
import com.ovigest.core.zootech.DashboardDomainMetrics
import com.ovigest.core.zootech.DateRange
import com.ovigest.core.zootech.FlockMetrics
import com.ovigest.core.zootech.GrowthMetrics
import com.ovigest.core.zootech.toWeightPoint
import java.time.LocalDate
import java.util.Locale

/**
 * ADAPTATEUR de composition des rapports professionnels (pattern DossierMapper).
 * SEUL fichier qui lit les champs des modèles métier pour produire un [ReportDocument]
 * indépendant du format (CSV/JSON/PDF partagent ce modèle).
 *
 * - Tous les calculs délèguent aux moteurs PURS éprouvés (FlockMetrics, DashboardDomainMetrics,
 *   GrowthMetrics, DossierReadiness, SanitaryRegister) : aucune formule réimplémentée.
 * - Tous les libellés proviennent du design system (fr/en/ar) + EnumLabels : aucune chaîne codée.
 * - Les valeurs sont localisées (Formatters) pour un document lisible ; les exports CSV plats
 *   « rapides » (ReportsCsv) restent invariants pour le comptable.
 *
 * CORRECTIF COMPILATION — le helper [s] accepte des arguments de formatage (vararg) :
 * les chaînes à placeholder (ex. reports_days_short « %1$d j ») passent par
 * context.getString(res, *args) ; les appels simples s(res) restent inchangés.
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

    private fun kv(label: String, value: String) = ReportKeyValue(label, value)
    private fun section(title: String, keyValues: List<ReportKeyValue> = emptyList(), table: ReportTable? = null) =
        ReportSection(title, keyValues, table)
    private fun table(title: String, headers: List<String>, rows: List<List<String>>) =
        ReportTable(title, headers, rows)

    private fun doc(title: String, generatedAt: Long, range: DateRange?, sections: List<ReportSection>) =
        ReportDocument(title, generatedAt, range?.from?.toString(), range?.to?.toString(), sections)

    // ── Zootechnique : structure + reproduction + croissance ─────────────────────────────
    fun zootech(
        generatedAt: Long, today: LocalDate, range: DateRange,
        animals: List<Animal>, matings: List<Mating>, kindlings: List<Kindling>,
        lambs: List<LambBirth>, weighings: List<Weighing>,
    ): ReportDocument {
        val structure = FlockMetrics.summarize(animals, today)
        val repro = DashboardDomainMetrics.summarizeReproduction(matings, kindlings, lambs, range)
        val growth = DashboardDomainMetrics.summarizeHerdGrowth(weighings, range)
        val sections = listOf(
            section(
                s(DS.string.module_flock),
                listOf(
                    kv(s(DS.string.total), int(structure.total)),
                    kv(s(DS.string.report_flock_alive), int(structure.alive)),
                    kv(s(DS.string.category_breeding_ewe), int(structure.breedingEwes)),
                    kv(s(DS.string.category_ram), int(structure.rams)),
                    kv(s(DS.string.average), num(structure.meanAgeDays, 0)),
                ),
            ),
            section(
                s(DS.string.report_categories),
                table = table(
                    s(DS.string.report_categories),
                    listOf(s(DS.string.category), s(DS.string.col_count)),
                    structure.byCategory.entries.sortedByDescending { it.value }.map { (cat, n) ->
                        listOf(s(categoryLabel(cat)), int(n))
                    },
                ),
            ),
            section(
                s(DS.string.report_life_statuses),
                table = table(
                    s(DS.string.report_life_statuses),
                    listOf(s(DS.string.life_status), s(DS.string.col_count)),
                    structure.byStatus.entries.sortedByDescending { it.value }.map { (st, n) ->
                        listOf(s(lifeStatusLabel(st)), int(n))
                    },
                ),
            ),
            section(
                s(DS.string.tab_repro),
                listOf(
                    kv(s(DS.string.matings), int(repro.exposedEwes)),
                    kv(s(DS.string.report_births_period), int(repro.kindlingCount)),
                    kv(s(DS.string.kindling_born_alive), int(repro.bornAlive)),
                    kv(s(DS.string.report_fertility), pct(repro.fertilityPercent)),
                    kv(s(DS.string.report_prolificacy), num(repro.prolificacy, 2)),
                    kv(s(DS.string.lamb_weaned), int(repro.weanedCount)),
                    kv(s(DS.string.kindling_stillborn), int(repro.stillborn)),
                ),
            ),
            section(
                s(DS.string.module_growth),
                listOf(
                    kv(s(DS.string.col_count), int(growth.weighingCount)),
                    kv(s(DS.string.latest_weight), num(growth.meanLatestWeightKg, 1)),
                    kv(s(DS.string.gmq_overall), num(growth.meanGmqKgPerDay, 3)),
                    kv(s(DS.string.col_animal), int(growth.gmqSample)),
                ),
            ),
        )
        return doc(s(DS.string.report_zootech), generatedAt, range, sections)
    }

    // ── Sanitaire : synthèse + délais actifs + quarantaines + rappels + soins ────────────
    fun health(
        generatedAt: Long, range: DateRange,
        records: List<HealthRecord>, treatments: List<Treatment>, coprology: List<CoprologyTest>,
        vaccinations: List<Vaccination>, activeWithdrawals: List<Treatment>,
        activeQuarantines: List<Quarantine>, dueVaccinations: List<Vaccination>,
        vaccineNames: Map<String, String>, animalCodes: Map<String, String>,
    ): ReportDocument {
        val summary = DashboardDomainMetrics.summarizeHealth(records, treatments, coprology, vaccinations, range)
        val treatmentsIn = treatments.filter { it.deletedAt == null && range.contains(it.startDate) }
        val sections = listOf(
            section(
                s(DS.string.report_health),
                listOf(
                    kv(s(DS.string.report_treatments_period), int(summary.treatmentCount)),
                    kv(s(DS.string.report_records_period), int(summary.recordCount)),
                    kv(s(DS.string.report_coprology_period), int(summary.coprologyCount)),
                    kv(s(DS.string.health_tab_vaccines), int(summary.vaccinationCount)),
                ),
            ),
            section(
                s(DS.string.report_active_withdrawals),
                table = table(
                    s(DS.string.report_active_withdrawals),
                    listOf(s(DS.string.col_animal), s(DS.string.treatment_medication), s(DS.string.withdrawal_meat), s(DS.string.withdrawal_milk)),
                    activeWithdrawals.map { t ->
                        listOf(text(animalCodes[t.animalId]), text(t.medicationName), date(t.withdrawalMeatUntil), date(t.withdrawalMilkUntil))
                    },
                ),
            ),
            section(
                s(DS.string.report_active_quarantines),
                table = table(
                    s(DS.string.report_active_quarantines),
                    listOf(s(DS.string.col_animal), s(DS.string.quarantine_start), s(DS.string.quarantine_planned_end), s(DS.string.reason)),
                    activeQuarantines.map { q ->
                        listOf(text(animalCodes[q.animalId]), date(q.startDate), date(q.plannedEndDate), text(q.reason))
                    },
                ),
            ),
            section(
                s(DS.string.vaccination_due_title),
                table = table(
                    s(DS.string.vaccination_due_title),
                    listOf(s(DS.string.col_animal), s(DS.string.vaccination_vaccine), s(DS.string.vaccination_next_due)),
                    dueVaccinations.map { v ->
                        listOf(text(animalCodes[v.animalId]), text(vaccineNames[v.vaccineId]), date(v.nextDueDate))
                    },
                ),
            ),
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
                ),
            ),
        )
        return doc(s(DS.string.report_health), generatedAt, range, sections)
    }

    // ── Économique : synthèse + ventilation + transactions ───────────────────────────────
    fun economics(
        generatedAt: Long, range: DateRange, currency: String,
        transactions: List<FinancialTransaction>, partners: List<Partner>, aliveHeads: Int,
    ): ReportDocument {
        val summary = DashboardDomainMetrics.summarizeEconomics(transactions, range, aliveHeads)
        val partnerNames = partners.associate { it.id to it.name }
        val inRange = transactions.filter { it.deletedAt == null && range.contains(it.transactionDate) }
        val sections = listOf(
            section(
                s(DS.string.econ_tab_summary),
                listOf(
                    kv(s(DS.string.econ_income), money(summary.income, currency)),
                    kv(s(DS.string.econ_expense), money(summary.expenses, currency)),
                    kv(s(DS.string.econ_margin), money(summary.margin, currency)),
                    kv(s(DS.string.margin_percent), pct(summary.marginPercent)),
                    kv(s(DS.string.sale_animal_action), int(summary.salesCount)),
                ),
            ),
            section(
                s(DS.string.econ_breakdown_expense),
                table = table(
                    s(DS.string.econ_breakdown_expense),
                    listOf(s(DS.string.col_category), s(DS.string.col_amount)),
                    summary.expenseByCategory.map { c -> listOf(s(transactionCategoryLabel(c.category)), money(c.total, currency)) },
                ),
            ),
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
                ),
            ),
        )
        return doc(s(DS.string.report_economics), generatedAt, range, sections)
    }

    // ── Production : laine + lait + livraisons ───────────────────────────────────────────
    fun production(
        generatedAt: Long, range: DateRange, currency: String,
        shearings: List<ShearingRecord>, milk: List<MilkRecord>, deliveries: List<MilkDelivery>,
        partners: List<Partner>, animalCodes: Map<String, String>,
    ): ReportDocument {
        val summary = DashboardDomainMetrics.summarizeProduction(shearings, milk, range)
        val partnerNames = partners.associate { it.id to it.name }
        val sections = listOf(
            section(
                s(DS.string.report_wool_section),
                listOf(
                    kv(s(DS.string.wool_total), num(summary.wool?.totalKg, 1)),
                    kv(s(DS.string.wool_average), num(summary.wool?.averageKg, 2)),
                    kv(s(DS.string.wool_count), int(summary.wool?.count)),
                ),
                table(
                    s(DS.string.report_wool_section),
                    listOf(s(DS.string.col_date), s(DS.string.col_animal), s(DS.string.fleece_weight), s(DS.string.wool_quality)),
                    shearings.sortedBy { it.shearingDate }.map { sh ->
                        listOf(date(sh.shearingDate), text(animalCodes[sh.animalId]), num(sh.fleeceWeightKg, 2), s(woolQualityLabel(sh.quality)))
                    },
                ),
            ),
            section(
                s(DS.string.report_milk_section),
                listOf(
                    kv(s(DS.string.milk_total), num(summary.milk?.totalLiters, 1)),
                    kv(s(DS.string.milk_recorded_days), int(summary.milk?.recordedDays)),
                    kv(s(DS.string.milk_avg_recorded_day), num(summary.milk?.averagePerRecordedDayLiters, 2)),
                ),
                table(
                    s(DS.string.report_milk_section),
                    listOf(s(DS.string.col_date), s(DS.string.col_animal), s(DS.string.milk_quantity), s(DS.string.milk_fat), s(DS.string.milk_protein)),
                    milk.sortedBy { it.recordDate }.map { m ->
                        listOf(date(m.recordDate), text(animalCodes[m.animalId]), num(m.quantityLiters, 2), num(m.fatPct, 1), num(m.proteinPct, 1))
                    },
                ),
            ),
            section(
                s(R.string.reports_sec_deliveries),
                table = table(
                    s(R.string.reports_sec_deliveries),
                    listOf(s(DS.string.col_date), s(DS.string.col_quantity), s(DS.string.col_amount), s(DS.string.partner_name)),
                    deliveries.sortedBy { it.deliveryDate }.map { d ->
                        listOf(date(d.deliveryDate), num(d.liters, 1), money(d.amount, d.currency), text(d.partnerId?.let { partnerNames[it] }))
                    },
                ),
            ),
        )
        return doc(s(DS.string.report_production), generatedAt, range, sections)
    }

    // ── Passeport animal : identité + croissance + aptitude vente + sanitaire + repro ────
    fun animalDossier(
        generatedAt: Long, today: LocalDate, animal: Animal,
        breedName: String?, lotName: String?, motherCode: String?, fatherCode: String?,
        weighings: List<Weighing>, treatments: List<Treatment>, records: List<HealthRecord>,
        vaccinations: List<Vaccination>, coprology: List<CoprologyTest>, quarantines: List<Quarantine>,
        matings: List<Mating>, kindlings: List<Kindling>, checks: List<PregnancyCheck>,
        vaccineNames: Map<String, String>,
    ): ReportDocument {
        val growth = GrowthMetrics.summarize(weighings.map { it.toWeightPoint() })
        val readiness = DossierReadiness.evaluate(animal.lifeStatus, treatments, quarantines, today)
        val saleLabel = when (readiness.status) {
            SaleStatus.READY -> s(R.string.reports_sale_ready)
            SaleStatus.WITHDRAWAL -> s(R.string.reports_sale_withdrawal)
            SaleStatus.QUARANTINE -> s(R.string.reports_sale_quarantine)
            SaleStatus.NOT_ALIVE -> s(R.string.reports_sale_not_alive)
        }
        val sections = buildList {
            add(
                section(
                    s(DS.string.tab_identity),
                    listOf(
                        kv(s(DS.string.internal_code), text(animal.internalCode)),
                        kv(s(DS.string.ear_tag), text(animal.earTag)),
                        kv(s(DS.string.sex), s(sexLabel(animal.sex))),
                        kv(s(DS.string.category), s(categoryLabel(animal.category))),
                        kv(s(DS.string.life_status), s(lifeStatusLabel(animal.lifeStatus))),
                        kv(s(DS.string.breed), text(breedName)),
                        kv(s(DS.string.lot), text(lotName)),
                        kv(s(DS.string.birth_date), date(animal.birthDate)),
                        kv(s(DS.string.birth_weight), num(animal.birthWeightKg, 2)),
                        kv(s(DS.string.mother), text(motherCode)),
                        kv(s(DS.string.father), text(fatherCode)),
                        kv(s(DS.string.notes), text(animal.notes)),
                    ),
                ),
            )
            add(
                section(
                    s(DS.string.module_growth),
                    listOf(
                        kv(s(DS.string.latest_weight), num(growth.latestWeightKg, 1)),
                        kv(s(DS.string.gmq_overall), num(growth.overallGmqKgPerDay, 3)),
                        kv(s(DS.string.gmq_recent), num(growth.recentGmqKgPerDay, 3)),
                        kv(s(DS.string.commercial_forecast), date(growth.commercialDate)),
                    ),
                    table(
                        s(DS.string.tab_weights),
                        listOf(s(DS.string.col_date), s(DS.string.col_weight), s(DS.string.weighing_stage), s(DS.string.col_type)),
                        weighings.sortedBy { it.weighingDate }.map { w ->
                            listOf(date(w.weighingDate), num(w.weightKg, 1), s(weightStageLabel(w.stage)), s(weightKindLabel(w.kind)))
                        },
                    ),
                ),
            )
            add(
                section(
                    s(R.string.reports_sec_sale_readiness),
                    listOf(
                        kv(s(DS.string.life_status), saleLabel),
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
                    ),
                ),
            )
            add(
                section(
                    s(DS.string.health_tab_coprology),
                    table = table(
                        s(DS.string.health_tab_coprology),
                        listOf(s(DS.string.col_date), s(DS.string.coprology_epg), s(DS.string.coprology_famacha), s(DS.string.coprology_method)),
                        coprology.sortedBy { it.testDate }.map { c ->
                            listOf(date(c.testDate), int(c.epg), int(c.famachaScore), text(c.method))
                        },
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
                        ),
                    ),
                )
            }
        }
        return doc(s(DS.string.animal_detail_title) + " — " + animal.internalCode, generatedAt, null, sections)
    }

    // ── Registre d'élevage : fusion chronologique complète des actes sanitaires ──────────
    fun sanitaryRegister(
        generatedAt: Long, range: DateRange, rows: List<RegisterRow>,
        animalCodes: Map<String, String>, vaccineNames: Map<String, String>,
    ): ReportDocument {
        val table = table(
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
        )
        return doc(s(R.string.reports_sec_register), generatedAt, range, listOf(section(s(R.string.reports_sec_register), table = table)))
    }

    // ── Inventaire du cheptel : structure + races + lots + liste individuelle ────────────
    fun flockInventory(
        generatedAt: Long, today: LocalDate,
        animals: List<Animal>, breeds: List<Breed>, lots: List<Lot>,
    ): ReportDocument {
        val structure = FlockMetrics.summarize(animals, today)
        val breedNames = breeds.associate { it.id to it.name }
        val lotNames = lots.associate { it.id to it.name }
        val active = animals.filter { it.deletedAt == null }
        val sections = listOf(
            section(
                s(DS.string.module_flock),
                listOf(
                    kv(s(DS.string.total), int(structure.total)),
                    kv(s(DS.string.report_flock_alive), int(structure.alive)),
                    kv(s(DS.string.category_breeding_ewe), int(structure.breedingEwes)),
                    kv(s(DS.string.category_ram), int(structure.rams)),
                ),
            ),
            section(
                s(DS.string.breed),
                table = table(
                    s(DS.string.breed),
                    listOf(s(DS.string.breed), s(DS.string.col_count), s(DS.string.report_flock_alive), s(DS.string.sex_female), s(DS.string.sex_male)),
                    structure.byBreed.map { g ->
                        listOf(text(g.breedId?.let { breedNames[it] }), int(g.total), int(g.alive), int(g.females), int(g.males))
                    },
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
                ),
            ),
        )
        return doc(s(R.string.reports_type_inventory), generatedAt, null, sections)
    }

    private companion object {
        const val DASH = "—"
    }
}