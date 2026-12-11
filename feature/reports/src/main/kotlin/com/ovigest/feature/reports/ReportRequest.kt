package com.ovigest.feature.reports

import com.ovigest.core.zootech.DateRange
import kotlinx.serialization.Serializable
import java.time.LocalDate

/** Options de composition d'un rapport (modèle réutilisable : dupliqué depuis la bibliothèque). */
@Serializable
data class ReportOptions(
    val includeCharts: Boolean = true,
    val includePhotos: Boolean = true,
    val includeInsights: Boolean = true,
    val includeComparisons: Boolean = true,
    val confidential: Boolean = false,
    val recipientName: String? = null,
    val signerName: String? = null,
)

/**
 * Demande de génération complète et SÉRIALISABLE : conservée dans la bibliothèque,
 * elle permet la duplication à l'identique (nouvel instantané, mêmes réglages).
 * Les dates CUSTOM sont stockées en ISO-8601 (contrat stable, indépendant de la langue).
 */
@Serializable
data class ReportRequest(
    val type: ReportType,
    val audience: ReportAudience,
    val period: ReportPeriod = ReportPeriod.MONTH,
    val customFromIso: String? = null,
    val customToIso: String? = null,
    val animalId: String? = null,
    val lotId: String? = null,
    val options: ReportOptions = ReportOptions(),
) {
    fun range(today: LocalDate): DateRange? = ReportPeriod.range(
        period, today,
        customFromIso?.let { runCatching { LocalDate.parse(it) }.getOrNull() },
        customToIso?.let { runCatching { LocalDate.parse(it) }.getOrNull() },
    )

    fun needsAnimal(): Boolean = type == ReportType.ANIMAL_DOSSIER || type == ReportType.BUYER_SHEET

    fun supportsLot(): Boolean = type == ReportType.FLOCK_INVENTORY || type == ReportType.FARM_CATALOG

    /** Les instantanés (inventaire, catalogue, fiche, présentation) ignorent la période. */
    fun usesPeriod(): Boolean = type !in setOf(
        ReportType.ANIMAL_DOSSIER, ReportType.BUYER_SHEET, ReportType.FLOCK_INVENTORY,
        ReportType.FARM_CATALOG, ReportType.FARM_OVERVIEW,
    )
}