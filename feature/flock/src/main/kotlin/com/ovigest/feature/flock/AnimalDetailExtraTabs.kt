package com.ovigest.feature.flock

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.ovigest.core.common.format.Formatters
import com.ovigest.core.designsystem.R
import com.ovigest.core.designsystem.component.EmptyText
import com.ovigest.core.designsystem.component.InfoRow
import com.ovigest.core.designsystem.component.SectionTitle
import com.ovigest.core.designsystem.component.quarantineStatusLabel
import com.ovigest.core.designsystem.component.transactionCategoryLabel
import com.ovigest.core.designsystem.component.woolQualityLabel
import com.ovigest.core.domain.model.AnimalExit
import com.ovigest.core.domain.model.CommMedia
import com.ovigest.core.domain.model.CommMediaKind
import com.ovigest.core.domain.model.CoprologyTest
import com.ovigest.core.domain.model.HeatObservation
import com.ovigest.core.domain.model.LifeStatus
import com.ovigest.core.domain.model.Quarantine
import com.ovigest.core.domain.model.TransactionType
import com.ovigest.feature.flock.R as FlockR
import java.time.ZoneId
import java.util.Locale

/**
 * LOT FICHE 360 — contenus additifs de la fiche animal.
 *
 * Onglets NEUFS (Économie, Production) + sections greffées sur les onglets EXISTANTS
 * (chaleurs, coprologie, quarantaine, médias, sorties). Tous les calculs déléguent au
 * moteur pur AnimalFicheAnalytics ; les libellés réutilisent EnumLabels (source unique)
 * et les chaînes existantes du design system — aucun composant générique dupliqué.
 */

// ==================== Onglet Économie ====================

@Composable
fun AnimalEconomicsTabContent(ui: AnimalEconomicsUi, locale: Locale) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp)) {
        item {
            SectionTitle(stringResource(R.string.module_economics))
            InfoRow(stringResource(R.string.econ_income), Formatters.money(ui.summary.income, ui.currencyCode, locale))
            InfoRow(stringResource(R.string.econ_expense), Formatters.money(ui.summary.expenses, ui.currencyCode, locale))
            InfoRow(stringResource(R.string.econ_margin), Formatters.money(ui.summary.margin, ui.currencyCode, locale))
            InfoRow(
                stringResource(FlockR.string.flock_econ_purchase),
                ui.summary.purchaseCost?.let { Formatters.money(it, ui.currencyCode, locale) },
            )
            InfoRow(
                stringResource(FlockR.string.flock_econ_sale),
                ui.summary.saleProceeds?.let { Formatters.money(it, ui.currencyCode, locale) },
            )
            InfoRow(
                stringResource(FlockR.string.flock_econ_sale_date),
                ui.summary.lastSaleDate?.let { Formatters.date(it, locale) },
            )
            InfoRow(stringResource(FlockR.string.flock_econ_count), ui.summary.transactionCount.toString())
            InfoRow(
                stringResource(FlockR.string.flock_econ_first),
                ui.summary.firstTransactionDate?.let { Formatters.date(it, locale) },
            )
            InfoRow(
                stringResource(FlockR.string.flock_econ_last),
                ui.summary.lastTransactionDate?.let { Formatters.date(it, locale) },
            )
        }
        if (ui.summary.incomeByCategory.isNotEmpty()) {
            item { SectionTitle(stringResource(R.string.econ_breakdown_income)) }
            items(ui.summary.incomeByCategory, key = { "income_" + it.category.name }) { total ->
                InfoRow(
                    stringResource(transactionCategoryLabel(total.category)),
                    Formatters.money(total.total, ui.currencyCode, locale),
                )
            }
        }
        if (ui.summary.expensesByCategory.isNotEmpty()) {
            item { SectionTitle(stringResource(R.string.econ_breakdown_expense)) }
            items(ui.summary.expensesByCategory, key = { "expense_" + it.category.name }) { total ->
                InfoRow(
                    stringResource(transactionCategoryLabel(total.category)),
                    Formatters.money(total.total, ui.currencyCode, locale),
                )
            }
        }
        item { SectionTitle(stringResource(R.string.econ_tab_transactions)) }
        if (ui.transactions.isEmpty()) {
            item { EmptyText(stringResource(FlockR.string.flock_econ_empty)) }
            item { EmptyText(stringResource(FlockR.string.flock_econ_linked_hint)) }
        }
        items(ui.transactions, key = { it.id }) { tx ->
            ElevatedCard(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(tx.label, style = MaterialTheme.typography.titleMedium, maxLines = 1)
                        Text(
                            buildString {
                                append(Formatters.date(tx.transactionDate, locale))
                                append(" · ")
                                append(stringResource(transactionCategoryLabel(tx.category)))
                                tx.partnerId?.let { partnerId ->
                                    ui.partnerNames[partnerId]?.let { name ->
                                        append(" · ")
                                        append(name)
                                    }
                                }
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        val extras = listOfNotNull(tx.paymentMethod, tx.notes).joinToString(" · ")
                        if (extras.isNotBlank()) {
                            Text(extras, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    val income = tx.type == TransactionType.INCOME
                    Text(
                        (if (income) "+" else "−") + Formatters.money(tx.amount, ui.currencyCode, locale),
                        color = if (income) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
            }
        }
    }
}

// ==================== Onglet Production ====================

@Composable
fun AnimalProductionTabContent(ui: AnimalProductionSummary, locale: Locale) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp)) {
        item {
            SectionTitle(stringResource(R.string.production_tab_wool))
            InfoRow(stringResource(R.string.wool_total), Formatters.number(ui.woolTotalKg, locale, 2) + " kg")
            InfoRow(stringResource(R.string.wool_count), ui.shearings.size.toString())
            InfoRow(stringResource(R.string.wool_average), ui.woolAverageKg?.let { Formatters.number(it, locale, 2) + " kg" })
        }
        if (ui.shearings.isEmpty()) {
            item { EmptyText(stringResource(R.string.shearing_empty)) }
        }
        items(ui.shearings, key = { it.id }) { shearing ->
            ElevatedCard(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(Formatters.date(shearing.shearingDate, locale), style = MaterialTheme.typography.titleMedium)
                        Text(
                            buildString {
                                append(Formatters.number(shearing.fleeceWeightKg, locale, 2))
                                append(" kg · ")
                                append(stringResource(woolQualityLabel(shearing.quality)))
                                shearing.stapleLengthCm?.let {
                                    append(" · ")
                                    append(Formatters.number(it, locale, 1))
                                    append(" cm")
                                }
                            },
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        shearing.notes?.let {
                            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    val sold = shearing.saleTransactionId != null
                    Text(
                        stringResource(if (sold) FlockR.string.flock_wool_sold else FlockR.string.flock_wool_not_sold),
                        color = if (sold) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
            }
        }
        item {
            SectionTitle(stringResource(R.string.production_tab_milk))
            InfoRow(stringResource(R.string.milk_total), Formatters.number(ui.milkTotalLiters, locale, 2) + " L")
            InfoRow(stringResource(R.string.milk_recorded_days), ui.milkRecordedDays.toString())
            InfoRow(
                stringResource(R.string.milk_avg_recorded_day),
                ui.milkAvgPerRecordedDay?.let { Formatters.number(it, locale, 2) + " L" },
            )
        }
        if (ui.milk.isEmpty()) {
            item { EmptyText(stringResource(R.string.milk_empty)) }
        }
        items(ui.milk, key = { it.id }) { record ->
            ElevatedCard(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                Column(Modifier.padding(12.dp)) {
                    Text(Formatters.date(record.recordDate, locale), style = MaterialTheme.typography.titleMedium)
                    Text(
                        buildString {
                            append(Formatters.number(record.quantityLiters, locale, 2))
                            append(" L")
                            record.fatPct?.let {
                                append(" · ")
                                append(stringResource(R.string.milk_fat))
                                append(" ")
                                append(Formatters.number(it, locale, 1))
                                append(" %")
                            }
                            record.proteinPct?.let {
                                append(" · ")
                                append(stringResource(R.string.milk_protein))
                                append(" ")
                                append(Formatters.number(it, locale, 1))
                                append(" %")
                            }
                        },
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        }
    }
}

// ==================== Sections greffées sur les onglets existants ====================

/** Onglet Reproduction : chaleurs observées (port global existant, filtré par brebis). */
fun LazyListScope.animalHeatsSection(heats: List<HeatObservation>, locale: Locale) {
    item { SectionTitle(stringResource(R.string.repro_tab_heats)) }
    if (heats.isEmpty()) {
        item { EmptyText(stringResource(R.string.heat_empty)) }
    } else {
        items(heats, key = { it.id }) { heat ->
            InfoRow(Formatters.date(heat.observedDate, locale), heat.notes)
        }
    }
}

/** Onglet Santé : coprologie (OPG / FAMACHA) — données déjà collectées, enfin affichées. */
fun LazyListScope.animalCoprologySection(tests: List<CoprologyTest>, locale: Locale) {
    item { SectionTitle(stringResource(R.string.health_tab_coprology)) }
    if (tests.isEmpty()) {
        item { EmptyText(stringResource(R.string.coprology_empty)) }
    } else {
        items(tests, key = { it.id }) { test ->
            InfoRow(
                Formatters.date(test.testDate, locale),
                buildString {
                    val parts = mutableListOf<String>()
                    test.epg?.let { parts.add(stringResource(R.string.coprology_epg) + " " + it) }
                    test.famachaScore?.let { parts.add(stringResource(R.string.coprology_famacha) + " " + it) }
                    test.method?.let { parts.add(it) }
                    append(parts.joinToString(" · ").ifBlank { "—" })
                },
            )
        }
    }
}

/** Onglet Santé : quarantaines de l'animal (statut, fin prévue / réelle, motif). */
fun LazyListScope.animalQuarantineSection(quarantines: List<Quarantine>, locale: Locale) {
    item { SectionTitle(stringResource(R.string.health_tab_quarantine)) }
    if (quarantines.isEmpty()) {
        item { EmptyText(stringResource(R.string.quarantine_empty)) }
    } else {
        items(quarantines, key = { it.id }) { quarantine ->
            InfoRow(
                Formatters.date(quarantine.startDate, locale) +
                    (quarantine.plannedEndDate?.let { " → " + Formatters.date(it, locale) } ?: ""),
                buildString {
                    append(stringResource(quarantineStatusLabel(quarantine.status)))
                    quarantine.actualEndDate?.let {
                        append(" · ")
                        append(Formatters.date(it, locale))
                    }
                    quarantine.reason?.let {
                        append(" · ")
                        append(it)
                    }
                },
            )
        }
    }
}

/** Onglet Documents : inventaire des médias du journal Communication liés à l'animal. */
fun LazyListScope.animalMediaSection(media: List<CommMedia>, locale: Locale) {
    item { SectionTitle(stringResource(FlockR.string.flock_media_section)) }
    if (media.isEmpty()) {
        item { EmptyText(stringResource(FlockR.string.flock_media_empty)) }
    } else {
        items(media, key = { it.id }) { item ->
            ElevatedCard(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                Column(Modifier.padding(12.dp)) {
                    Text(item.fileName, style = MaterialTheme.typography.titleMedium, maxLines = 1)
                    Text(
                        buildString {
                            append(stringResource(mediaKindLabel(item.kind)))
                            append(" · ")
                            append(item.sizeBytes / 1024)
                            append(" Ko · ")
                            append(Formatters.date(item.createdAt.atZone(ZoneId.systemDefault()).toLocalDate(), locale))
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    item.caption?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

/**
 * Onglet Historique : sortie NON COMMERCIALE active (date + notes).
 * Le badge reprend le statut de vie de l'animal (lifeStatusLabel, source unique) :
 * aucune nouvelle table de libellés ExitKind/ExitCause n'est dupliquée ici — le registre
 * complet (nature/cause/annulation) reste dans l'onglet Sorties du module.
 */
fun LazyListScope.animalExitSection(exits: List<AnimalExit>, lifeStatus: LifeStatus, locale: Locale) {
    item { SectionTitle(stringResource(FlockR.string.flock_exit_section)) }
    if (exits.isEmpty()) {
        item { EmptyText(stringResource(FlockR.string.flock_exit_none)) }
    } else {
        items(exits, key = { it.id }) { exit ->
            ElevatedCard(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    LifeStatusBadge(lifeStatus)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            stringResource(FlockR.string.flock_exit_date) + " " + Formatters.date(exit.exitDate, locale),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        exit.notes?.let {
                            Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

@StringRes
private fun mediaKindLabel(kind: CommMediaKind): Int = when (kind) {
    CommMediaKind.PHOTO -> FlockR.string.flock_media_kind_photo
    CommMediaKind.VIDEO -> FlockR.string.flock_media_kind_video
    CommMediaKind.AUDIO -> FlockR.string.flock_media_kind_audio
    CommMediaKind.DOCUMENT -> FlockR.string.flock_media_kind_document
}