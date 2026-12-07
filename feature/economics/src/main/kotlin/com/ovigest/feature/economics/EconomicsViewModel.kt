package com.ovigest.feature.economics

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ovigest.core.common.id.newUuid
import com.ovigest.core.common.result.AppResult
import com.ovigest.core.common.time.AppClock
import com.ovigest.core.domain.model.*
import com.ovigest.core.domain.repository.AnimalFilter
import com.ovigest.core.domain.repository.CategoryTotal
import com.ovigest.core.domain.repository.EconomicsRepository
import com.ovigest.core.domain.repository.FlockRepository
import com.ovigest.core.domain.repository.SettingsRepository
import com.ovigest.core.zootech.DashboardDomainMetrics
import com.ovigest.core.zootech.EconomicsMetrics
import com.ovigest.core.zootech.valueOrNull
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject

data class Period(val from: LocalDate, val to: LocalDate)

data class EconomicsUiState(
    val period: Period,
    val currencyCode: String = "TND",
    val transactions: List<FinancialTransaction> = emptyList(),
    val partners: List<Partner> = emptyList(),
    val animals: List<Pair<String, String>> = emptyList(),
    val codes: Map<String, String> = emptyMap(),
    val income: Double = 0.0,
    val expenses: Double = 0.0,
    val margin: Double? = null,
    val marginPercent: Double? = null,
    val incomeByCategory: List<CategoryTotal> = emptyList(),
    val expensesByCategory: List<CategoryTotal> = emptyList(),
    val errorKey: String? = null,
)

/**
 * E3/E4 — état de planification (flux ADDITIF, séparé de l'état historique).
 * [budgetRows] porte sur le MOIS EN COURS (enveloppes mensuelles), indépendamment
 * de la période d'affichage des transactions. [trend] = 12 mois glissants (E4).
 * [projection] null = données insuffisantes (jamais de solde inventé).
 */
data class PlanningUiState(
    val loading: Boolean = true,
    val today: LocalDate = LocalDate.now(),
    val currencyCode: String = "TND",
    val budgets: Map<TransactionCategory, Double> = emptyMap(),
    val budgetRows: List<BudgetRow> = emptyList(),
    val monthlyBudgetTotal: Double? = null,
    val cashOnHand: Double? = null,
    val expectedSales: List<ExpectedSaleUi> = emptyList(),
    val projection: List<CashMonth>? = null,
    val prices: List<PriceEntryUi> = emptyList(),
    val priceStats: List<PriceStat> = emptyList(),
    val trend: List<MonthFlow> = emptyList(),
    val errorKey: String? = null,
)

/**
 * Module Économie : transactions CRUD (upsert + suppression logique), partenaires gardés,
 * vente animal transactionnelle, agrégats par période et par catégorie.
 * Marge et marge % CALCULÉES par EconomicsMetrics (moteur pur testé) ; devise active des réglages.
 *
 * E3/E4 (additif) : flux `planning` — budgets mensuels vs réel, trésorerie prévisionnelle
 * (ventes attendues), carnet de prix marché, tendance 12 mois. Persistance LOCALE au module
 * (EconomicsPreferences, pattern AdvicePreferences) : aucune écriture métier, aucun core touché.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class EconomicsViewModel @Inject constructor(
    private val repository: EconomicsRepository,
    flockRepository: FlockRepository,
    private val settingsRepository: SettingsRepository,
    private val preferences: EconomicsPreferences,
    private val clock: AppClock,
) : ViewModel() {
    private val today = LocalDate.ofInstant(clock.now(), ZoneId.systemDefault())
    private val period = MutableStateFlow(Period(today.withDayOfMonth(1), today))
    private val _errorKey = MutableStateFlow<String?>(null)
    private val transactions = period.flatMapLatest { repository.observeTransactionsBetween(it.from, it.to) }
    private val income = period.flatMapLatest { repository.observeTotal(TransactionType.INCOME, it.from, it.to) }
    private val expenses = period.flatMapLatest { repository.observeTotal(TransactionType.EXPENSE, it.from, it.to) }
    private val incomeCats = period.flatMapLatest { repository.observeCategoryTotals(TransactionType.INCOME, it.from, it.to) }
    private val expenseCats = period.flatMapLatest { repository.observeCategoryTotals(TransactionType.EXPENSE, it.from, it.to) }

    private data class Totals(val income: Double, val expenses: Double, val incomeCats: List<CategoryTotal>, val expenseCats: List<CategoryTotal>)
    private data class Refs(val partners: List<Partner>, val animals: List<Pair<String, String>>, val codes: Map<String, String>, val currency: String)

    val state: StateFlow<EconomicsUiState> = combine(
        transactions,
        combine(income, expenses, incomeCats, expenseCats) { i, e, ic, ec -> Totals(i, e, ic, ec) },
        combine(
            repository.observePartners(),
            flockRepository.observeAnimals(AnimalFilter(lifeStatus = LifeStatus.ALIVE)),
            flockRepository.observePedigreeLinks(),
            settingsRepository.observePreferences(),
        ) { partners, animals, links, prefs ->
            Refs(partners, animals.map { it.id to it.internalCode }, links.associate { it.id to it.code }, prefs.currencyCode)
        },
        period,
        _errorKey,
    ) { txs, totals, refs, currentPeriod, error ->
        EconomicsUiState(
            period = currentPeriod, currencyCode = refs.currency,
            transactions = txs, partners = refs.partners, animals = refs.animals, codes = refs.codes,
            income = totals.income, expenses = totals.expenses,
            margin = EconomicsMetrics.margin(totals.income, totals.expenses).valueOrNull(),
            marginPercent = EconomicsMetrics.marginPercent(totals.income, totals.expenses).valueOrNull(),
            incomeByCategory = totals.incomeCats, expensesByCategory = totals.expenseCats,
            errorKey = error,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), EconomicsUiState(Period(today.withDayOfMonth(1), today)))

    // ==================== E3/E4 : planification (additif) ====================

    private val _planningError = MutableStateFlow<String?>(null)
    private val trendFrom = today.minusMonths(11).withDayOfMonth(1)
    private val trendTransactions = repository.observeTransactionsBetween(trendFrom, today)
    private val currentMonthExpenses = repository.observeCategoryTotals(
        TransactionType.EXPENSE, today.withDayOfMonth(1), today,
    )

    val planning: StateFlow<PlanningUiState> = combine(
        preferences.snapshot,
        currentMonthExpenses,
        trendTransactions,
        settingsRepository.observePreferences(),
        _planningError,
    ) { snap, actual, txs, prefs, error ->
        // Résolution défensive : catégorie inconnue ou date invalide → entrée ignorée.
        val budgets = snap.budgetsByCategory.mapNotNull { (name, amount) ->
            runCatching { TransactionCategory.valueOf(name) }.getOrNull()?.let { it to amount }
        }.toMap()
        val sales = snap.expectedSales.mapNotNull { entry ->
            runCatching { LocalDate.parse(entry.dateIso) }.getOrNull()?.let {
                ExpectedSaleUi(entry.id, it, entry.label, entry.amount)
            }
        }.sortedBy { it.date }
        val prices = snap.prices.mapNotNull { entry ->
            runCatching { LocalDate.parse(entry.dateIso) }.getOrNull()?.let {
                PriceEntryUi(entry.id, it, entry.product, entry.unit, entry.price)
            }
        }.sortedByDescending { it.date }
        val months = DashboardDomainMetrics.lastMonths(12, today)
        val incomeSeries = DashboardDomainMetrics.monthlySeries(
            txs.filter { it.type == TransactionType.INCOME }, months, { it.transactionDate }, { it.amount },
        )
        val expenseSeries = DashboardDomainMetrics.monthlySeries(
            txs.filter { it.type == TransactionType.EXPENSE }, months, { it.transactionDate }, { it.amount },
        )
        PlanningUiState(
            loading = false,
            today = today,
            currencyCode = prefs.currencyCode,
            budgets = budgets,
            budgetRows = EconomicsPlanning.budgetRows(budgets, actual),
            monthlyBudgetTotal = budgets.values.sum().takeIf { budgets.isNotEmpty() },
            cashOnHand = snap.cashOnHand,
            expectedSales = sales,
            projection = EconomicsPlanning.cashFlowProjection(
                today, snap.cashOnHand, budgets, sales.map { it.date to it.amount },
            ),
            prices = prices,
            priceStats = EconomicsPlanning.priceStats(prices),
            trend = months.mapIndexed { i, m -> MonthFlow(m, incomeSeries[i].value, expenseSeries[i].value) },
            errorKey = error,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PlanningUiState(today = today))

    fun clearPlanningError() { _planningError.value = null }

    /** Enveloppe mensuelle : texte vide = retrait de l'enveloppe (jamais un budget à 0 inventé). */
    fun setBudget(category: TransactionCategory, amountText: String) {
        val amount = if (amountText.isBlank()) null else EconomicsPlanning.parsePositive(amountText)
        if (amountText.isNotBlank() && amount == null) { _planningError.value = "economics_error_amount"; return }
        viewModelScope.launch { preferences.setBudget(category.name, amount) }
    }

    /** Trésorerie de départ : texte vide = effacer (projection désactivée). Zéro autorisé. */
    fun setCashOnHand(amountText: String) {
        val amount = if (amountText.isBlank()) null else EconomicsPlanning.parseNonNegative(amountText)
        if (amountText.isNotBlank() && amount == null) { _planningError.value = "economics_error_amount"; return }
        viewModelScope.launch { preferences.setCashOnHand(amount) }
    }

    fun addExpectedSale(date: LocalDate, label: String, amountText: String) {
        if (date.isBefore(today)) { _planningError.value = "economics_error_sale_past"; return }
        if (label.isBlank()) { _planningError.value = "economics_error_label"; return }
        val amount = EconomicsPlanning.parsePositive(amountText)
        if (amount == null) { _planningError.value = "economics_error_amount"; return }
        viewModelScope.launch { preferences.addExpectedSale(date.toString(), label.trim(), amount) }
    }

    fun deleteExpectedSale(id: String) { viewModelScope.launch { preferences.deleteExpectedSale(id) } }

    fun addPrice(date: LocalDate, product: String, unit: String, priceText: String) {
        if (date.isAfter(today)) { _planningError.value = "economics_error_price_future"; return }
        if (product.isBlank() || unit.isBlank()) { _planningError.value = "economics_error_label"; return }
        val price = EconomicsPlanning.parsePositive(priceText)
        if (price == null) { _planningError.value = "economics_error_amount"; return }
        viewModelScope.launch { preferences.addPrice(date.toString(), product.trim(), unit.trim(), price) }
    }

    fun deletePrice(id: String) { viewModelScope.launch { preferences.deletePrice(id) } }

    // ==================== Existant (inchangé) ====================

    fun clearError() { _errorKey.value = null }

    fun setPeriod(from: LocalDate, to: LocalDate) {
        if (to.isBefore(from)) { _errorKey.value = "error_date_range"; return }
        period.value = Period(from, to)
    }

    fun setMonth() = setPeriod(today.withDayOfMonth(1), today)
    fun setLast30Days() = setPeriod(today.minusDays(29), today)
    fun setYear() = setPeriod(today.withDayOfYear(1), today)

    private fun launchResult(block: suspend () -> AppResult<*>) {
        viewModelScope.launch {
            val result = block()
            if (result is AppResult.Failure) _errorKey.value = result.error.messageKey
        }
    }

    fun saveTransaction(
        id: String?, type: TransactionType, category: TransactionCategory, date: LocalDate,
        amountText: String, label: String, partnerId: String?, notes: String,
    ) {
        val amount = amountText.trim().replace(',', '.').toDoubleOrNull()
        if (amount == null || amount <= 0.0) { _errorKey.value = "error_amount_positive"; return }
        if (label.isBlank()) { _errorKey.value = "error_label_required"; return }
        launchResult {
            val now = clock.now()
            val existing = id?.let { txId ->
                state.value.transactions.firstOrNull { it.id == txId }
                    ?: repository.observeTransactions().first().firstOrNull { it.id == txId }
            }
            repository.saveTransaction(
                FinancialTransaction(
                    id = id ?: newUuid(), type = type, category = category, transactionDate = date,
                    amount = amount, currency = existing?.currency ?: state.value.currencyCode, label = label.trim(),
                    partnerId = partnerId, animalId = existing?.animalId, lotId = existing?.lotId,
                    paymentMethod = existing?.paymentMethod, notes = notes.trim().ifBlank { null },
                    createdAt = existing?.createdAt ?: now, updatedAt = now, deletedAt = null,
                )
            )
        }
    }

    /** Suppression LOGIQUE (tombstone + changelog). */
    fun deleteTransaction(id: String) = launchResult { repository.deleteTransaction(id) }

    /** Vente rapide : animal SOLD + recette ANIMAL_SALE + événement (transactionnel, repository). */
    fun recordSale(animalId: String, date: LocalDate, amountText: String) {
        val amount = amountText.trim().replace(',', '.').toDoubleOrNull()
        if (amount == null || amount <= 0.0) { _errorKey.value = "error_amount_positive"; return }
        launchResult {
            val now = clock.now()
            val code = state.value.codes[animalId] ?: animalId
            repository.recordAnimalSale(
                animalId,
                FinancialTransaction(
                    id = newUuid(), type = TransactionType.INCOME, category = TransactionCategory.ANIMAL_SALE,
                    transactionDate = date, amount = amount, currency = state.value.currencyCode,
                    label = code, createdAt = now, updatedAt = now,
                )
            )
        }
    }

    fun savePartner(id: String?, name: String, type: PartnerType, phone: String, address: String) {
        if (name.isBlank()) { _errorKey.value = "error_label_required"; return }
        launchResult {
            val now = clock.now()
            val existing = id?.let { pId -> state.value.partners.firstOrNull { it.id == pId } }
            repository.savePartner(
                Partner(id ?: newUuid(), name.trim(), type, phone.trim().ifBlank { null },
                    address.trim().ifBlank { null }, existing?.notes, existing?.createdAt ?: now, now, null)
            )
        }
    }

    /** Suppression LOGIQUE refusée par le repository si des transactions référencent le partenaire. */
    fun deletePartner(id: String) = launchResult { repository.deletePartner(id) }
}