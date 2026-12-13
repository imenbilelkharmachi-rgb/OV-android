package com.ovigest.feature.economics

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ovigest.core.common.id.newUuid
import com.ovigest.core.common.result.AppResult
import com.ovigest.core.common.time.AppClock
import com.ovigest.core.domain.model.*
import com.ovigest.core.domain.repository.AnimalFilter
import com.ovigest.core.domain.repository.CategoryTotal
import com.ovigest.core.domain.repository.DashboardDomainRepository
import com.ovigest.core.domain.repository.EconomicsRepository
import com.ovigest.core.domain.repository.FlockRepository
import com.ovigest.core.domain.repository.ProductionRepository
import com.ovigest.core.domain.repository.SettingsRepository
import com.ovigest.core.zootech.DashboardDomainMetrics
import com.ovigest.core.zootech.DateRange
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
    /** E5 — liste filtrée (EconomicsFilters activé). Les totaux portent sur [transactions]. */
    val filteredTransactions: List<FinancialTransaction> = emptyList(),
    val filter: EconomicsFilter = EconomicsFilter(),
    val partners: List<Partner> = emptyList(),
    /** E5 — flux cumulés par partenaire (historique complet, moteur E1 activé). */
    val partnerLedgers: List<PartnerLedger> = emptyList(),
    val animals: List<Pair<String, String>> = emptyList(),
    /** E5 — lots actifs (id → nom) pour la liaison et l'affichage des transactions. */
    val lots: List<Pair<String, String>> = emptyList(),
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
 * E5 — état de rentabilité de la PÉRIODE affichée (moteur EconomicsAnalytics activé).
 * [summary] null = pas encore calculé (jamais de valeurs inventées) ; chaque champ
 * nullable du moteur reste null quand non calculable (« — » à l'affichage).
 * [codes] : id animal → code (y compris animaux vendus, via les maillons pedigree) ;
 * [lotNames] : id lot → nom, pour les marges liées.
 */
data class ProfitabilityUiState(
    val loading: Boolean = true,
    val period: Period,
    val currencyCode: String = "TND",
    val codes: Map<String, String> = emptyMap(),
    val lotNames: Map<String, String> = emptyMap(),
    val summary: ProfitabilitySummary? = null,
)

/**
 * Module Économie : transactions CRUD (upsert + suppression logique), partenaires gardés,
 * vente animal transactionnelle, agrégats par période et par catégorie.
 * Marge et marge % CALCULÉES par EconomicsMetrics (moteur pur testé) ; devise active des réglages.
 *
 * E3/E4 (additif) : flux `planning` — budgets mensuels vs réel, trésorerie prévisionnelle
 * (ventes attendues), carnet de prix marché, tendance 12 mois. Persistance LOCALE au module
 * (EconomicsPreferences, pattern AdvicePreferences) : aucune écriture métier, aucun core touché.
 *
 * E5 (additif) : ACTIVE les moteurs purs jusque-là sans appelant UI —
 *  - `profitability` : EconomicsAnalytics.profitability sur la période (gain vif, coût/kg,
 *    planchers, prix réalisés, estimations /kg, marges liées) via des ports LECTURE SEULE
 *    existants (DashboardDomainRepository, ProductionRepository, FlockRepository) ;
 *  - ledger partenaires sur l'historique complet (EconomicsAnalytics.partnerLedgers) ;
 *  - filtres de liste (EconomicsFilters) sans toucher aux agrégats ;
 *  - liaison animal/lot + mode de paiement à la saisie (alimente les marges liées).
 * Aucune migration, aucune écriture supplémentaire, aucun autre module modifié.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class EconomicsViewModel @Inject constructor(
    private val repository: EconomicsRepository,
    private val flockRepository: FlockRepository,
    private val settingsRepository: SettingsRepository,
    private val dashboardDomainRepository: DashboardDomainRepository,
    private val productionRepository: ProductionRepository,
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

    // ---- E5 : filtres de liste + ledger partenaires (historique complet) ----
    private val filter = MutableStateFlow(EconomicsFilter())
    private val periodAndFilter = combine(period, filter) { p, f -> p to f }
    private val partnersWithLedgers = combine(
        repository.observePartners(),
        repository.observeTransactions(),
    ) { partners, all -> partners to EconomicsAnalytics.partnerLedgers(partners, all) }

    private data class Totals(val income: Double, val expenses: Double, val incomeCats: List<CategoryTotal>, val expenseCats: List<CategoryTotal>)
    private data class Refs(
        val partners: List<Partner>,
        val ledgers: List<PartnerLedger>,
        val animals: List<Pair<String, String>>,
        val codes: Map<String, String>,
        val currency: String,
        val lots: List<Pair<String, String>>,
    )

    private val refs = combine(
        partnersWithLedgers,
        flockRepository.observeAnimals(AnimalFilter(lifeStatus = LifeStatus.ALIVE)),
        flockRepository.observePedigreeLinks(),
        settingsRepository.observePreferences(),
        flockRepository.observeLots(),
    ) { partnersLedgers, animals, links, prefs, lots ->
        Refs(
            partners = partnersLedgers.first,
            ledgers = partnersLedgers.second,
            animals = animals.map { it.id to it.internalCode },
            codes = links.associate { it.id to it.code },
            currency = prefs.currencyCode,
            lots = lots.map { it.id to it.name },
        )
    }

    val state: StateFlow<EconomicsUiState> = combine(
        transactions,
        combine(income, expenses, incomeCats, expenseCats) { i, e, ic, ec -> Totals(i, e, ic, ec) },
        refs,
        periodAndFilter,
        _errorKey,
    ) { txs, totals, references, currentPeriodAndFilter, error ->
        val (currentPeriod, currentFilter) = currentPeriodAndFilter
        EconomicsUiState(
            period = currentPeriod, currencyCode = references.currency,
            transactions = txs,
            filteredTransactions = EconomicsFilters.apply(txs, currentFilter),
            filter = currentFilter,
            partners = references.partners, partnerLedgers = references.ledgers,
            animals = references.animals, lots = references.lots, codes = references.codes,
            income = totals.income, expenses = totals.expenses,
            margin = EconomicsMetrics.margin(totals.income, totals.expenses).valueOrNull(),
            marginPercent = EconomicsMetrics.marginPercent(totals.income, totals.expenses).valueOrNull(),
            incomeByCategory = totals.incomeCats, expensesByCategory = totals.expenseCats,
            errorKey = error,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), EconomicsUiState(Period(today.withDayOfMonth(1), today)))

    // ==================== E5 : rentabilité de la période (additif) ====================

    private data class ProfitRefs(
        val period: Period,
        val currency: String,
        val lotNames: Map<String, String>,
        val codes: Map<String, String>,
    )

    // Ports LECTURE SEULE existants : pesées globales (gain + estimation /kg), tontes
    // globales (jointure vente liée), lait et livraisons de la période.
    private val allWeighings = dashboardDomainRepository.observeAllWeighings()
    private val allShearings = productionRepository.observeAllShearings()
    private val milkInPeriod = period.flatMapLatest { productionRepository.observeMilkBetween(it.from, it.to) }
    private val deliveriesInPeriod = period.flatMapLatest { productionRepository.observeDeliveriesBetween(it.from, it.to) }

    private val profitRefs = combine(
        period,
        settingsRepository.observePreferences(),
        flockRepository.observeLots(),
        flockRepository.observePedigreeLinks(),
    ) { p, prefs, lots, links ->
        ProfitRefs(p, prefs.currencyCode, lots.associate { it.id to it.name }, links.associate { it.id to it.code })
    }

    val profitability: StateFlow<ProfitabilityUiState> = combine(
        transactions,
        combine(expenses, expenseCats) { e, ec -> e to ec },
        combine(allWeighings, allShearings) { w, s -> w to s },
        combine(milkInPeriod, deliveriesInPeriod) { m, d -> m to d },
        profitRefs,
    ) { txs, expenseData, productionData, milkData, references ->
        ProfitabilityUiState(
            loading = false,
            period = references.period,
            currencyCode = references.currency,
            codes = references.codes,
            lotNames = references.lotNames,
            summary = EconomicsAnalytics.profitability(
                periodTransactions = txs,
                expenses = expenseData.first,
                expenseByCategory = expenseData.second,
                weighings = productionData.first,
                allShearings = productionData.second,
                milkInPeriod = milkData.first,
                deliveriesInPeriod = milkData.second,
                range = DateRange(references.period.from, references.period.to),
            ),
        )
    }.stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(5_000),
        ProfitabilityUiState(period = Period(today.withDayOfMonth(1), today)),
    )

    /** E5 — filtres combinables de la LISTE (les agrégats restent sur la période complète). */
    fun setFilter(newFilter: EconomicsFilter) { filter.value = newFilter }

    fun resetFilter() { filter.value = EconomicsFilter() }

    // ==================== E3/E4 : planification (additif, inchangé) ====================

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

    // ==================== Existant (préservé) + saisie E5 ====================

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

    /**
     * Upsert de transaction. E5 : liaison animal/lot et mode de paiement SAISIS par le
     * dialogue (initialisés depuis la transaction éditée → préservés à l'édition).
     * Montant validé par EconomicsPlanning.parsePositive (fini + strictement positif,
     * garde NF-1 côté ViewModel, parsing unique réutilisé — plus de duplication).
     */
    fun saveTransaction(
        id: String?, type: TransactionType, category: TransactionCategory, date: LocalDate,
        amountText: String, label: String, partnerId: String?, notes: String,
        animalId: String? = null, lotId: String? = null, paymentMethod: String = "",
    ) {
        val amount = EconomicsPlanning.parsePositive(amountText)
        if (amount == null) { _errorKey.value = "error_amount_positive"; return }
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
                    partnerId = partnerId, animalId = animalId, lotId = lotId,
                    paymentMethod = paymentMethod.trim().ifBlank { null }, notes = notes.trim().ifBlank { null },
                    createdAt = existing?.createdAt ?: now, updatedAt = now, deletedAt = null,
                )
            )
        }
    }

    /** Suppression LOGIQUE (tombstone + changelog). */
    fun deleteTransaction(id: String) = launchResult { repository.deleteTransaction(id) }

    /** Vente rapide : animal SOLD + recette ANIMAL_SALE + événement (transactionnel, repository). */
    fun recordSale(animalId: String, date: LocalDate, amountText: String) {
        val amount = EconomicsPlanning.parsePositive(amountText)
        if (amount == null) { _errorKey.value = "error_amount_positive"; return }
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