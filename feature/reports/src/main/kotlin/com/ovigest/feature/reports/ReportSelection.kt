package com.ovigest.feature.reports

import com.ovigest.core.zootech.DateRange
import java.time.LocalDate

/**
 * Période d'un rapport professionnel — PUR (testé JVM).
 * MONTH / LAST_30 / QUARTER / YEAR sont bornées à « aujourd'hui » (période EN COURS).
 * CUSTOM exige deux dates cohérentes (fin >= début) ; sinon null → error_date_range.
 * Réutilise DateRange du moteur zootechnique (aucune duplication de la notion de période).
 */
enum class ReportPeriod {
    MONTH, LAST_30, QUARTER, YEAR, CUSTOM;

    companion object {
        fun range(
            period: ReportPeriod,
            today: LocalDate,
            customFrom: LocalDate?,
            customTo: LocalDate?,
        ): DateRange? = when (period) {
            MONTH -> DateRange(today.withDayOfMonth(1), today)
            LAST_30 -> DateRange(today.minusDays(29), today)
            QUARTER -> {
                val firstMonth = ((today.monthValue - 1) / 3) * 3 + 1
                DateRange(today.withMonth(firstMonth).withDayOfMonth(1), today)
            }
            YEAR -> DateRange(today.withDayOfYear(1), today)
            CUSTOM ->
                if (customFrom != null && customTo != null && !customTo.isBefore(customFrom)) {
                    DateRange(customFrom, customTo)
                } else {
                    null
                }
        }
    }
}