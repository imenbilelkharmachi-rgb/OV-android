package com.ovigest.feature.reports

/**
 * Rendu CSV PUR (aucune dépendance Android) — testé sur JVM.
 * Structure : titre, generatedAt, période, sections (clés/valeurs + tableaux).
 *
 * CORRECTIF — alignement sur la convention CSV du module (ReportsCsv / reports_hint) :
 * séparateur ';' (Excel français/Maghreb), fins de ligne CRLF (RFC 4180), BOM UTF-8 en tête
 * (l'arabe s'affiche correctement dans Excel). Les méta-clés sont localisées par l'appelant
 * (langue applicative active, arabe inclus). Échappement RFC 4180 (guillemets doublés).
 */
object ReportCsvRenderer {

    const val BOM: String = "\uFEFF"
    private const val SEP = ';'
    private const val EOL = "\r\n"

    fun render(document: ReportDocument, generatedAtLabel: String, periodLabel: String): String = buildString {
        append(BOM)
        append(csvCell(document.title)); append(EOL)
        append(csvCell(generatedAtLabel)); append(SEP)
        append(csvCell(document.generatedAtEpochMillis.toString())); append(EOL)
        val from = document.periodFrom
        val to = document.periodTo
        if (from != null && to != null) {
            append(csvCell(periodLabel)); append(SEP)
            append(csvCell(from)); append(SEP)
            append(csvCell(to)); append(EOL)
        }
        document.sections.forEach { section ->
            append(EOL)
            append(csvCell(section.title)); append(EOL)
            section.keyValues.forEach { (label, value) ->
                append(csvCell(label)); append(SEP); append(csvCell(value)); append(EOL)
            }
            section.table?.let { table ->
                append(table.headers.joinToString(SEP.toString()) { csvCell(it) }); append(EOL)
                table.rows.forEach { row ->
                    append(row.joinToString(SEP.toString()) { csvCell(it) }); append(EOL)
                }
            }
        }
    }

    /** RFC 4180 : guillemets doublés, cellule encapsulée si séparateur/guillemet/retour ligne. */
    fun csvCell(value: String): String =
        if (value.any { it == SEP || it == '"' || it == '\n' || it == '\r' }) {
            "\"" + value.replace("\"", "\"\"") + "\""
        } else {
            value
        }
}