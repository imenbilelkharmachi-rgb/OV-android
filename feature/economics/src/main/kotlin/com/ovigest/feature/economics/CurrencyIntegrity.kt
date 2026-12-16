package com.ovigest.feature.economics

import com.ovigest.core.domain.model.FinancialTransaction
import com.ovigest.core.domain.model.TransactionType
import com.ovigest.core.domain.repository.CategoryTotal
import com.ovigest.core.zootech.EconomicsMetrics
import com.ovigest.core.zootech.valueOrNull
import java.time.LocalDate

/** Flux d'UNE devise étrangère à la devise active sur la période (transactions actives, tous types). */
data class CurrencyFlow(
    val currency: String,
    val income: Double,
    val expenses: Double,
    val count: Int,
)

/**
 * Taux de change SAISI par l'éleveur (fait daté, jamais une cotation téléchargée) :
 * 1 unité de [currency] = [rate] unités de la devise active, relevé le [date].
 */
data class FxRateUi(
    val currency: String,
    val rate: Double,
    val date: LocalDate,
)

/** Détail TRANSPARENT d'une conversion : montants d'origine × taux saisi = montants convertis. */
data class ConversionLine(
    val flow: CurrencyFlow,
    val rate: FxRateUi,
    val convertedIncome: Double,
    val convertedExpenses: Double,
)

/**
 * Résultat de conversion de la période vers la devise active.
 * [convertedIncome] / [convertedExpenses] / [convertedMargin] restent null tant qu'un taux
 * manque : jamais un total PARTIEL présenté comme complet (pattern EconomicsPlanning).
 */
data class CurrencyConversion(
    val lines: List<ConversionLine>,
    val missingCurrencies: List<String>,
    val convertedIncome: Double?,
    val convertedExpenses: Double?,
    val convertedMargin: Double?,
) {
    val isComplete: Boolean get() = missingCurrencies.isEmpty()
}

/**
 * LOT E7 — intégrité multi-devises du module Économie (moteur PUR, testé JVM ;
 * pattern EconomicsAnalytics / EconomicsSettlements).
 *
 * Constat audité : les agrégats SQL historiques (EconomicsDao.observeTotal /
 * observeCategoryTotals) additionnent `amount` SANS filtrer `currency`. Or la devise
 * active est modifiable dans les Réglages et la synchronisation P2P peut fusionner des
 * transactions saisies sur un appareil réglé dans une autre devise : les totaux
 * mélangeaient alors silencieusement des TND et des EUR (marge, planchers, budget vs
 * réel, tendance 12 mois, ledger partenaires — tous faussés).
 *
 * Garanties d'honnêteté (alignées sur core/zootech) :
 * - supprimés logiques exclus partout (tombstones = sync, jamais les statistiques) ;
 * - les totaux du module portent sur la DEVISE ACTIVE uniquement (aucun mélange) ;
 * - les devises étrangères sont DÉTAILLÉES, jamais ignorées silencieusement ;
 * - conversion = taux SAISIS et DATÉS par l'éleveur (offline) : résultat ESTIMÉ,
 *   null tant qu'un taux manque — jamais de taux inventé, aucune écriture comptable ;
 * - une marge négative reste un résultat VALIDE (EconomicsMetrics.margin).
 *
 * Les agrégats sont calculés depuis la liste de transactions DÉJÀ observée pour la
 * période (source unique liste + totaux, cohérence par construction) ; le volume est
 * borné par la période d'affichage, comme le fait déjà la tendance 12 mois (E4).
 * Aucune signature de repository ni requête DAO existante n'est modifiée : les autres
 * modules conservent strictement leur comportement.
 */
internal object CurrencyIntegrity {

    /** Transactions actives (non supprimées logiquement) libellées dans [currency]. */
    fun active(transactions: List<FinancialTransaction>, currency: String): List<FinancialTransaction> =
        transactions.filter { it.deletedAt == null && it.currency == currency }

    /** Total d'un type (supprimés logiques exclus par défense — pattern EconomicsFilters). */
    fun total(transactions: List<FinancialTransaction>, type: TransactionType): Double =
        transactions.filter { it.deletedAt == null && it.type == type }.sumOf { it.amount }

    /**
     * Totaux par catégorie : miroir du DAO (ORDER BY total DESC), départage par nom
     * d'enum pour un ordre STABLE à égalité (déterminisme des tests et de l'UI).
     */
    fun categoryTotals(transactions: List<FinancialTransaction>, type: TransactionType): List<CategoryTotal> =
        transactions.filter { it.deletedAt == null && it.type == type }
            .groupBy { it.category }
            .map { (category, list) -> CategoryTotal(category, list.sumOf { it.amount }) }
            .sortedWith(compareByDescending<CategoryTotal> { it.total }.thenBy { it.category.name })

    /**
     * Flux des devises ÉTRANGÈRES à [activeCurrency] (vide si la période est mono-devise).
     * Tri : volume de transactions décroissant, puis code devise (stable).
     */
    fun foreignFlows(transactions: List<FinancialTransaction>, activeCurrency: String): List<CurrencyFlow> =
        transactions.filter { it.deletedAt == null && it.currency != activeCurrency }
            .groupBy { it.currency }
            .map { (currency, list) ->
                CurrencyFlow(
                    currency = currency,
                    income = list.filter { it.type == TransactionType.INCOME }.sumOf { it.amount },
                    expenses = list.filter { it.type == TransactionType.EXPENSE }.sumOf { it.amount },
                    count = list.size,
                )
            }
            .sortedWith(compareByDescending<CurrencyFlow> { it.count }.thenBy { it.currency })

    /** Taux strictement positif et fini (virgule ou point acceptés — convention app). */
    fun parseRate(text: String): Double? =
        text.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() && it > 0.0 }

    /**
     * Parsing défensif des taux persistés : code vide, taux non fini ou ≤ 0, date
     * illisible → entrée IGNORÉE, jamais crash (pattern budgets E3 / règlements E6).
     */
    fun parseRates(entries: Map<String, FxRateEntry>): Map<String, FxRateUi> =
        entries.mapNotNull { (currency, entry) ->
            if (currency.isBlank()) return@mapNotNull null
            val rate = entry.rate.takeIf { it.isFinite() && it > 0.0 } ?: return@mapNotNull null
            val date = runCatching { LocalDate.parse(entry.dateIso) }.getOrNull() ?: return@mapNotNull null
            currency to FxRateUi(currency, rate, date)
        }.toMap()

    /**
     * Conversion de la période vers [activeCurrency]. null = aucune transaction étrangère
     * active (période mono-devise : rien à convertir, section masquée).
     * Un taux saisi POUR la devise active est ignoré (pas d'auto-conversion 1:1 implicite).
     * Totaux convertis = totaux exacts de la devise active + Σ(flux étranger × taux saisi) ;
     * null si un taux manque. La marge convertie délègue à EconomicsMetrics.margin (gardée).
     */
    fun conversion(
        transactions: List<FinancialTransaction>,
        activeCurrency: String,
        rates: Map<String, FxRateUi>,
    ): CurrencyConversion? {
        val flows = foreignFlows(transactions, activeCurrency)
        if (flows.isEmpty()) return null
        val usable = rates.filterKeys { it != activeCurrency }
        val lines = flows.mapNotNull { flow ->
            usable[flow.currency]?.let { rate ->
                ConversionLine(
                    flow = flow,
                    rate = rate,
                    convertedIncome = flow.income * rate.rate,
                    convertedExpenses = flow.expenses * rate.rate,
                )
            }
        }
        val missing = flows.map { it.currency }.filter { it !in usable }
        val baseIncome = total(active(transactions, activeCurrency), TransactionType.INCOME)
        val baseExpenses = total(active(transactions, activeCurrency), TransactionType.EXPENSE)
        val income = if (missing.isEmpty()) baseIncome + lines.sumOf { it.convertedIncome } else null
        val expenses = if (missing.isEmpty()) baseExpenses + lines.sumOf { it.convertedExpenses } else null
        return CurrencyConversion(
            lines = lines,
            missingCurrencies = missing,
            convertedIncome = income,
            convertedExpenses = expenses,
            convertedMargin = if (income != null && expenses != null) {
                EconomicsMetrics.margin(income, expenses).valueOrNull()
            } else {
                null
            },
        )
    }
}