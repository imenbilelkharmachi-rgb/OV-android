package com.ovigest.feature.reports

import kotlinx.serialization.Serializable

/**
 * Document de rapport indépendant du format : CSV, JSON et PDF partagent ce modèle.
 * LOT RAPPORTS : le PDF est implémenté via android.graphics.pdf.PdfDocument (framework,
 * aucune dépendance externe). Le contrat JSON reste STRICTEMENT identique (additif).
 */
@Serializable
data class ReportKeyValue(val label: String, val value: String)

@Serializable
data class ReportTable(val title: String, val headers: List<String>, val rows: List<List<String>>)

@Serializable
data class ReportSection(
    val title: String,
    val keyValues: List<ReportKeyValue> = emptyList(),
    val table: ReportTable? = null,
)

@Serializable
data class ReportDocument(
    val title: String,
    val generatedAtEpochMillis: Long,
    val periodFrom: String?,
    val periodTo: String?,
    val sections: List<ReportSection>,
)

/**
 * LOT RAPPORTS — trois types professionnels ajoutés :
 * - ANIMAL_DOSSIER : passeport de traçabilité + aptitude à la vente (délais d'attente, quarantaine) ;
 * - SANITARY_REGISTER : registre d'élevage chronologique (soins, vaccinations, observations,
 *   coprologie, quarantaines) — format audit/cession ;
 * - FLOCK_INVENTORY : instantané du cheptel (structure, races, lots, liste individuelle).
 * Les quatre types historiques conservent leurs sections d'origine (enrichies).
 */
enum class ReportType {
    ZOOTECH, HEALTH, ECONOMICS, PRODUCTION,
    ANIMAL_DOSSIER, SANITARY_REGISTER, FLOCK_INVENTORY,
}

/** Formats supportés. PDF : rendu natif paginé, RTL arabe inclus. */
enum class ReportFormat(val extension: String, val mimeType: String) {
    CSV("csv", "text/csv"),
    JSON("json", "application/json"),
    PDF("pdf", "application/pdf"),
}