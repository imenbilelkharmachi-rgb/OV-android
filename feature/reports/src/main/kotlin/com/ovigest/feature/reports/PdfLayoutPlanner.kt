package com.ovigest.feature.reports

/**
 * Mathématiques de mise en page PDF — PURES (testées JVM), séparées du rendu Android.
 * Le renderer mesure les hauteurs via StaticLayout puis délègue ici la découpe.
 */
object PdfLayoutPlanner {

    /** Largeurs de colonnes égales (le modèle de tableau n'a pas de pondération). */
    fun columnWidths(contentWidth: Float, columnCount: Int): List<Float> {
        if (columnCount <= 0 || contentWidth <= 0f) return emptyList()
        val width = contentWidth / columnCount
        return List(columnCount) { width }
    }

    /**
     * Nombre de lignes (à partir de [startIndex]) tenant dans [capacity] de hauteur restante.
     * La première ligne est TOUJOURS prise (même surdimensionnée : page dédiée, le canvas
     * du PDF clippe au bord de page — cas limite documenté). Capacité nulle/négative → 1.
     * Index hors plage → 0.
     */
    fun rowsFitting(rowHeights: List<Float>, startIndex: Int, capacity: Float): Int {
        if (startIndex !in rowHeights.indices) return 0
        if (capacity <= 0f) return 1
        var used = rowHeights[startIndex]
        var count = 1
        for (i in (startIndex + 1) until rowHeights.size) {
            val h = rowHeights[i]
            if (used + h > capacity) break
            used += h
            count++
        }
        return count
    }
}