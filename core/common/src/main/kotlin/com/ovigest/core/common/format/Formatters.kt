package com.ovigest.core.common.format

import java.text.NumberFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Currency
import java.util.Locale

/**
 * Formats localisés (dates, nombres, montants).
 * La devise pilote le nombre de décimales (TND = 3, DZD/MAD/EUR/USD = 2).
 * En cas de code devise inconnu, repli sur un nombre simple + code (jamais de crash).
 */
object Formatters {
    fun money(amount: Double, currencyCode: String, locale: Locale): String = try {
        val format = NumberFormat.getCurrencyInstance(locale)
        val currency = Currency.getInstance(currencyCode)
        format.currency = currency
        format.minimumFractionDigits = currency.defaultFractionDigits
        format.maximumFractionDigits = currency.defaultFractionDigits
        format.format(amount)
    } catch (_: IllegalArgumentException) {
        number(amount, locale, 2) + " " + currencyCode
    }

    fun number(value: Double, locale: Locale, decimals: Int = 2): String {
        val format = NumberFormat.getNumberInstance(locale)
        format.minimumFractionDigits = decimals
        format.maximumFractionDigits = decimals
        return format.format(value)
    }

    fun date(date: LocalDate, locale: Locale): String =
        DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale).format(date)
}