package com.ovigest.feature.reports

import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow

/**
 * Mathématiques de mise en page PDF — PURES (testées JVM), séparées du rendu Android.
 * Le renderer mesure les hauteurs via StaticLayout puis délègue ici la découpe.
 * CENTRE DE RAPPORTS : colonnes pondérées, grilles d'indicateurs, sommaire paginé,
 * axes de graphiques « ronds » et fractions d'anneau — ajoutés sans toucher l'existant.
 */
object PdfLayoutPlanner {

    /** Largeurs de colonnes égales (le modèle de tableau historique n'a pas de pondération). */
    fun columnWidths(contentWidth: Float, columnCount: Int): List<Float> {
        if (columnCount <= 0 || contentWidth <= 0f) return emptyList()
        val width = contentWidth / columnCount
        return List(columnCount) { width }
    }

    /** Largeurs pondérées ; pondérations invalides/absentes → repli sur largeurs égales. */
    fun columnWidths(contentWidth: Float, weights: List<Float>, columnCount: Int): List<Float> {
        if (columnCount <= 0 || contentWidth <= 0f) return emptyList()
        if (weights.size != columnCount || weights.any { it <= 0f }) return columnWidths(contentWidth, columnCount)
        val total = weights.sum()
        return weights.map { contentWidth * it / total }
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

    /** Nombre de colonnes d'une grille (cartes KPI, photos) tenant dans [contentWidth]. */
    fun gridColumns(contentWidth: Float, minItemWidth: Float, gap: Float): Int {
        if (contentWidth <= 0f || minItemWidth <= 0f) return 1
        return (((contentWidth + gap) / (minItemWidth + gap)).toInt()).coerceAtLeast(1)
    }

    /** Pages de sommaire pour [entryCount] sections à [rowsPerPage] lignes par page. */
    fun tocPages(entryCount: Int, rowsPerPage: Int): Int {
        if (entryCount <= 0 || rowsPerPage <= 0) return 0
        return (entryCount + rowsPerPage - 1) / rowsPerPage
    }

    /** Borne d'axe « ronde » (1/2/5 × 10^k) ≥ maxValue ; maxValue ≤ 0 → 1.0. */
    fun niceAxisMax(maxValue: Double): Double {
        if (maxValue <= 0.0 || !maxValue.isFinite()) return 1.0
        val magnitude = 10.0.pow(floor(log10(maxValue)))
        val normalized = maxValue / magnitude
        val step = when {
            normalized <= 1.0 -> 1.0
            normalized <= 2.0 -> 2.0
            normalized <= 5.0 -> 5.0
            else -> 10.0
        }
        return step * magnitude
    }

    /** Fractions d'anneau : valeurs négatives ignorées ; somme nulle → liste vide. */
    fun donutFractions(values: List<Double>): List<Double> {
        val clean = values.map { if (it.isFinite() && it > 0.0) it else 0.0 }
        val total = clean.sum()
        if (total <= 0.0) return emptyList()
        return clean.map { it / total }
    }
}