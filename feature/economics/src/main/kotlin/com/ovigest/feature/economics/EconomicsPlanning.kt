package com.ovigest.feature.economics

import com.ovigest.core.domain.model.TransactionCategory
import com.ovigest.core.domain.repository.CategoryTotal
import java.time.LocalDate
import java.time.YearMonth

/** Ligne budget vs réel (mois en cours). budget null = pas d'enveloppe saisie (« — »). */
data class BudgetRow(
    val category: TransactionCategory,
    val monthlyBudget: Double?,
    val spent: Double,
    val remaining: Double?,
    val usagePercent: Double?,
    val overBudget: Boolean,
)

/** Mois projeté : flux attendus et solde cumulé (ESTIMÉ, jamais persisté). */
data class CashMonth(
    val month: YearMonth,
    val expectedIncome: Double,
    val plannedExpense: Double,
    val balance: Double,
)

/** Statistique du carnet de prix par (produit, unité), regroupement insensible à la casse. */
data class PriceStat(
    val product: String,
    val unit: String,
    val count: Int,
    val latestPrice: Double,
    val latestDate: LocalDate,
    val meanPrice: Double,
)

/** Flux mensuel historique (recettes / dépenses) — tendance 12 mois (E4). */
data class MonthFlow(val month: YearMonth, val income: Double, val expense: Double)

/** Modèles UI parsés (dates ISO validées côté ViewModel, entrées invalides ignorées). */
data class ExpectedSaleUi(val id: String, val date: LocalDate, val label: String, val amount: Double)
data class PriceEntryUi(val id: String, val date: LocalDate, val product: String, val unit: String, val price: Double)

/**
 * E3 — logique PURE de planification (pattern LambingAnalytics / ProductionAnalytics).
 *
 * Garanties d'honnêteté (alignées sur core/zootech) :
 * - aucune projection sans trésorerie de départ SAISIE et au moins une enveloppe budgétaire ;
 * - un budget non saisi reste null (« — »), jamais une enveloppe supposée ;
 * - les ventes attendues sont des entrées de PLANIFICATION : aucune recette n'est créée ;
 * - un solde projeté négatif est un résultat VALIDE et affiché (creux de trésorerie).
 *
 * E6 : la projection intègre aussi les RÈGLEMENTS attendus (créances/dettes non réglées,
 * EconomicsSettlements.scheduledFlows) — paramètre ADDITIF à défaut vide : le comportement
 * historique (et ses tests) est strictement préservé quand aucun suivi n'est saisi.
 */
internal object EconomicsPlanning {

    const val PROJECTION_MONTHS = 6

    /** Montant strictement positif (virgule ou point acceptés — convention app). */
    fun parsePositive(text: String): Double? =
        text.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() && it > 0.0 }

    /** Montant ≥ 0 (trésorerie disponible : zéro est une valeur réelle). */
    fun parseNonNegative(text: String): Double? =
        text.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0.0 }

    /**
     * Budget vs réel du mois en cours. Catégories incluses : enveloppe saisie OU dépense réelle.
     * Tri : dépassements d'abord, puis taux d'utilisation décroissant (sans enveloppe en dernier).
     */
    fun budgetRows(
        budgets: Map<TransactionCategory, Double>,
        actual: List<CategoryTotal>,
    ): List<BudgetRow> {
        val spentByCategory = actual.associate { it.category to it.total }
        val categories = (budgets.keys + spentByCategory.keys).distinct()
        return categories.map { category ->
            val budget = budgets[category]?.takeIf { it > 0.0 }
            val spent = spentByCategory[category] ?: 0.0
            BudgetRow(
                category = category,
                monthlyBudget = budget,
                spent = spent,
                remaining = budget?.let { it - spent },
                usagePercent = budget?.let { spent / it * 100.0 },
                overBudget = budget != null && spent > budget,
            )
        }.sortedWith(
            compareByDescending<BudgetRow> { it.overBudget }
                .thenByDescending { it.usagePercent ?: -1.0 }
                .thenBy { it.category.name },
        )
    }

    /**
     * Projection de trésorerie — STRICTEMENT gardée :
     * - trésorerie de départ saisie (≥ 0) ET au moins une enveloppe mensuelle, sinon null
     *   (l'UI affiche « données insuffisantes », jamais un solde inventé) ;
     * - horizon 6 mois à partir du mois SUIVANT (le mois courant, déjà entamé, est piloté
     *   par Budget vs réel) ;
     * - chaque mois : solde += ventes attendues du mois + créances à encaisser du mois
     *   − total des enveloppes − dettes à payer du mois.
     * Les ventes attendues sont optionnelles. Un solde négatif est un résultat valide.
     *
     * E6 — [scheduledSettlements] : flux signés (créance > 0, dette < 0) datés à l'échéance.
     * Convention CONSERVATRICE documentée : un règlement échu ou daté du mois courant est
     * appliqué au PREMIER mois projeté (l'argent en retard est attendu au plus tôt, jamais
     * ignoré) ; au-delà de l'horizon, il est hors projection (comme les ventes attendues).
     */
    fun cashFlowProjection(
        today: LocalDate,
        cashOnHand: Double?,
        budgets: Map<TransactionCategory, Double>,
        expectedSales: List<Pair<LocalDate, Double>>,
        scheduledSettlements: List<Pair<LocalDate, Double>> = emptyList(),
    ): List<CashMonth>? {
        if (cashOnHand == null || cashOnHand < 0.0) return null
        val monthlyExpense = budgets.values.sum()
        if (budgets.isEmpty() || monthlyExpense <= 0.0) return null
        var balance = cashOnHand
        val start = YearMonth.from(today).plusMonths(1)
        val startDay = start.atDay(1)
        val flows = scheduledSettlements.map { (date, amount) ->
            (if (date.isBefore(startDay)) startDay else date) to amount
        }
        return (0 until PROJECTION_MONTHS).map { offset ->
            val month = start.plusMonths(offset.toLong())
            val salesIncome = expectedSales
                .filter { YearMonth.from(it.first) == month }
                .sumOf { it.second }
            val monthFlows = flows.filter { YearMonth.from(it.first) == month }
            val settlementIncome = monthFlows.filter { it.second > 0.0 }.sumOf { it.second }
            val settlementExpense = monthFlows.filter { it.second < 0.0 }.sumOf { -it.second }
            val income = salesIncome + settlementIncome
            val expense = monthlyExpense + settlementExpense
            balance += income - expense
            CashMonth(month, income, expense, balance)
        }
    }

    /**
     * Carnet de prix : regroupement (produit, unité) insensible à la casse/espaces.
     * Le libellé affiché est celui du relevé le PLUS RÉCENT ; moyenne arithmétique simple
     * (un prix marché n'est pas pondéré par des volumes — contrairement au TB/TP lait).
     */
    fun priceStats(entries: List<PriceEntryUi>): List<PriceStat> =
        entries.groupBy { it.product.trim().lowercase() to it.unit.trim().lowercase() }
            .map { (_, list) ->
                val latest = list.maxByOrNull { it.date }!!
                PriceStat(
                    product = latest.product.trim(),
                    unit = latest.unit.trim(),
                    count = list.size,
                    latestPrice = latest.price,
                    latestDate = latest.date,
                    meanPrice = list.map { it.price }.average(),
                )
            }
            .sortedWith(compareByDescending<PriceStat> { it.latestDate }.thenBy { it.product })
}