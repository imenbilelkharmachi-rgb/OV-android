package com.ovigest.feature.reports

import kotlinx.serialization.Serializable

/**
 * Document de rapport indépendant du format : CSV, JSON et PDF partagent ce modèle.
 * CENTRE DE RAPPORTS — enrichissements STRICTEMENT additifs (champs optionnels avec
 * défauts) : le contrat JSON historique est préservé, les constructeurs existants
 * (modules et tests) restent source-compatibles. Le PDF exploite tous les blocs ;
 * le CSV reste plat (sections clés/valeurs + tableaux) ; le JSON sérialise tout.
 */
@Serializable
data class ReportKeyValue(val label: String, val value: String)

@Serializable
data class ReportTable(
    val title: String,
    val headers: List<String>,
    val rows: List<List<String>>,
    /** Pondérations relatives des colonnes (vide = largeurs égales). */
    val weights: List<Float> = emptyList(),
    /** Indices des colonnes numériques : alignées côté opposé à la lecture. */
    val numericColumns: Set<Int> = emptySet(),
)

/** Indicateur clé rendu en carte : valeur, précision et tendance vs période précédente. */
@Serializable
data class ReportKpi(
    val label: String,
    val value: String,
    val hint: String? = null,
    val deltaPercent: Double? = null,
    val higherIsBetter: Boolean = true,
)

@Serializable
enum class ChartKind { BAR, LINE, DONUT }

@Serializable
data class ReportSeries(val name: String, val values: List<Double>)

/** Graphique natif du PDF (barres groupées, courbes, anneau de répartition). */
@Serializable
data class ReportChart(
    val kind: ChartKind,
    val title: String,
    val labels: List<String>,
    val series: List<ReportSeries>,
    val unit: String? = null,
)

/** Photo embarquée. [relativePath] est relatif à filesDir (résolu par PrivateStorage). */
@Serializable
data class ReportPhoto(val relativePath: String, val caption: String? = null)

@Serializable
enum class CalloutSeverity { INFO, WARNING, CRITICAL }

/** Encadré d'analyse : anomalie, point d'attention ou recommandation. */
@Serializable
data class ReportCallout(val severity: CalloutSeverity, val title: String, val message: String)

/** Bloc de signatures professionnelles (établi par / reçu par). */
@Serializable
data class ReportSignature(val establishedByName: String?, val receivedByName: String?)

@Serializable
data class ReportSection(
    val title: String,
    val keyValues: List<ReportKeyValue> = emptyList(),
    val table: ReportTable? = null,
    val paragraphs: List<String> = emptyList(),
    val kpis: List<ReportKpi> = emptyList(),
    val chart: ReportChart? = null,
    val photos: List<ReportPhoto> = emptyList(),
    val callouts: List<ReportCallout> = emptyList(),
    /** Garde la section entière sur une page quand elle tient (cartes de catalogue). */
    val keepTogether: Boolean = false,
    val pageBreakBefore: Boolean = false,
)

@Serializable
data class ReportDocument(
    val title: String,
    val generatedAtEpochMillis: Long,
    val periodFrom: String?,
    val periodTo: String?,
    val sections: List<ReportSection>,
    val subtitle: String? = null,
    val reference: String? = null,
    val audienceLabel: String? = null,
    val coverNotes: String? = null,
    val tableOfContents: Boolean = true,
    val signature: ReportSignature? = null,
)

/**
 * Types professionnels. Les sept types historiques conservent leurs sections d'origine
 * (enrichies : indicateurs, graphiques, analyses). Six types « destinataire » ajoutés :
 * activité du personnel, fiche acheteur, revue fournisseur, catalogue commercial,
 * présentation publique de l'exploitation et bilan nutrition.
 */
enum class ReportType {
    ZOOTECH, HEALTH, ECONOMICS, PRODUCTION,
    ANIMAL_DOSSIER, SANITARY_REGISTER, FLOCK_INVENTORY,
    STAFF_ACTIVITY, BUYER_SHEET, SUPPLIER_REVIEW, FARM_CATALOG, FARM_OVERVIEW, NUTRITION,
}

/** Formats supportés. PDF : rendu natif paginé professionnel, RTL arabe inclus. */
enum class ReportFormat(val extension: String, val mimeType: String) {
    CSV("csv", "text/csv"),
    JSON("json", "application/json"),
    PDF("pdf", "application/pdf"),
}