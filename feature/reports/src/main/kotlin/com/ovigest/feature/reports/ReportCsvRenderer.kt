package com.ovigest.feature.reports

/**
 * Rendu CSV PUR (aucune dépendance Android) — extrait de ReportExporter pour être testé sur JVM.
 * Structure STRICTEMENT identique à l'historique : titre, generatedAt, période, sections.
 * CORRECTIF i18n : les méta-clés ("generatedAt"/"period" codées en anglais) sont désormais
 * localisées via [generatedAtLabel]/[periodLabel] (langue applicative active, arabe inclus).
 * BOM UTF-8 en tête : Excel affiche correctement l'arabe. Échappement RFC 4180.
 */
object ReportCsvRenderer {

    const val BOM: String = "\uFEFF"

    fun render(document: ReportDocument, generatedAtLabel: String, periodLabel: String): String = buildString {
        append(BOM)
        appendLine(csvCell(document.title))
        appendLine("${csvCell(generatedAtLabel)},${csvCell(document.generatedAtEpochMillis.toString())}")
        val from = document.periodFrom
        val to = document.periodTo
        if (from != null && to != null) {
            appendLine("${csvCell(periodLabel)},${csvCell(from)},${csvCell(to)}")
        }
        document.sections.forEach { section ->
            appendLine()
            appendLine(csvCell(section.title))
            section.keyValues.forEach { (label, value) -> appendLine("${csvCell(label)},${csvCell(value)}") }
            section.table?.let { table ->
                appendLine(table.headers.joinToString(",") { csvCell(it) })
                table.rows.forEach { row -> appendLine(row.joinToString(",") { csvCell(it) }) }
            }
        }
    }

    /** RFC 4180 : guillemets doublés, cellule encapsulée si virgule/guillemet/retour ligne. */
    fun csvCell(value: String): String =
        if (value.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) {
            "\"" + value.replace("\"", "\"\"") + "\""
        } else {
            value
        }
}