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
    /** E6 — nombre de règlements attendus (créances/dettes non réglées) intégrés à la projection. */
    val settlementFlowCount: Int = 0,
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
 * E6 — état du suivi des règlements (créances / dettes). [summary] null = pas encore
 * calculé ; les KPI portent sur TOUT le suivi, [filteredRows] sur la liste filtrée.
 * [transactionsById] : transactions référencées par un suivi (libellés liés ; une
 * transaction supprimée logiquement en disparaît → l'UI l'indique honnêtement).
 * [linkableTransactions] : transactions actives à partenaire, sans suivi, récentes (borné).
 */
data class SettlementsUiState(
    val loading: Boolean = true,
    val today: LocalDate = LocalDate.now(),
    val currencyCode: String = "TND",
    val rows: List<SettlementRow> = emptyList(),
    val filteredRows: List<SettlementRow> = emptyList(),
    val filter: SettlementFilter = SettlementFilter(),
    val summary: SettlementSummary? = null,
    val partners: List<Partner> = emptyList(),
    val partnerNames: Map<String, String> = emptyMap(),
    val transactionsById: Map<String, FinancialTransaction> = emptyMap(),
    val linkableTransactions: List<FinancialTransaction> = emptyList(),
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
 *
 * E5 (additif) : ACTIVE les moteurs purs jusque-là sans appelant UI —
 *  - `profitability` : EconomicsAnalytics.profitability sur la période (gain vif, coût/kg,
 *    planchers, prix réalisés, estimations /kg, marges liées) via des ports LECTURE SEULE
 *    existants (DashboardDomainRepository, ProductionRepository, FlockRepository) ;
 *  - ledger partenaires sur l'historique complet (EconomicsAnalytics.partnerLedgers) ;
 *  - filtres de liste (EconomicsFilters) sans toucher aux agrégats ;
 *  - liaison animal/lot + mode de paiement à la saisie (alimente les marges liées).
 * Aucune migration, aucune écriture supplémentaire, aucun autre module modifié.
 *
 * E6 (additif) : SUIVI DES RÈGLEMENTS — créances clients / dettes fournisseurs.
 *  - flux `settlements` : moteur pur EconomicsSettlements (statuts, balance âgée, soldes
 *    partenaires, filtres) sur des artefacts LOCAUX (EconomicsPreferences, même contrat
 *    que budgets/ventes attendues : aucune transaction métier créée ni modifiée) ;
 *  - la projection de trésorerie E3 intègre les règlements attendus (EconomicsPlanning,
 *    paramètre additif — comportement historique préservé sans suivi) ;
 *  - rentabilité E5 : part de l'alimentation dans les charges + revenu par tête
 *    (EconomicsMetrics.feedCostSharePercent / revenuePerHead activés, lectures seules).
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
        /** E6 — effectif vivant actuel (dénominateur du revenu par tête, convention indicative). */
        val aliveHeads: Int,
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
        flockRepository.observeAnimals(AnimalFilter(lifeStatus = LifeStatus.ALIVE)),
    ) { p, prefs, lots, links, animals ->
        ProfitRefs(
            p, prefs.currencyCode, lots.associate { it.id to it.name }, links.associate { it.id to it.code },
            aliveHeads = animals.count { it.deletedAt == null },
        )
    }

    val profitability: StateFlow<ProfitabilityUiState> = combine(
        transactions,
        combine(income, expenses, expenseCats) { i, e, ec -> Triple(i, e, ec) },
        combine(allWeighings, allShearings) { w, s -> w to s },
        combine(milkInPeriod, deliveriesInPeriod) { m, d -> m to d },
        profitRefs,
    ) { txs, moneyData, productionData, milkData, references ->
        ProfitabilityUiState(
            loading = false,
            period = references.period,
            currencyCode = references.currency,
            codes = references.codes,
            lotNames = references.lotNames,
            summary = EconomicsAnalytics.profitability(
                periodTransactions = txs,
                expenses = moneyData.second,
                expenseByCategory = moneyData.third,
                weighings = productionData.first,
                allShearings = productionData.second,
                milkInPeriod = milkData.first,
                deliveriesInPeriod = milkData.second,
                range = DateRange(references.period.from, references.period.to),
                income = moneyData.first,
                aliveHeads = references.aliveHeads,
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
        // E6 : règlements attendus (créances/dettes non réglées) — même parsing défensif
        // que le flux `settlements` (source unique EconomicsSettlements.rows).
        val settlementFlows = EconomicsSettlements.scheduledFlows(EconomicsSettlements.rows(snap.settlements, today))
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
                scheduledSettlements = settlementFlows,
            ),
            settlementFlowCount = settlementFlows.size,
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

    // ==================== E6 : suivi des règlements (créances / dettes, additif) ====================

    private val settlementsFilter = MutableStateFlow(SettlementFilter())
    private val _settlementsError = MutableStateFlow<String?>(null)

    private data class SettlementRefs(
        val partners: List<Partner>,
        val transactions: List<FinancialTransaction>,
        val currency: String,
        val filter: SettlementFilter,
        val error: String?,
    )

    private val settlementsRefs = combine(
        repository.observePartners(),
        repository.observeTransactions(),
        settingsRepository.observePreferences(),
        combine(settlementsFilter, _settlementsError) { f, e -> f to e },
    ) { partners, allTx, prefs, filterAndError ->
        SettlementRefs(partners, allTx, prefs.currencyCode, filterAndError.first, filterAndError.second)
    }

    val settlements: StateFlow<SettlementsUiState> = combine(
        preferences.snapshot,
        settlementsRefs,
    ) { snap, refs ->
        // Date du jour dérivée de l'horloge à CHAQUE émission (pattern HealthViewModel H4) :
        // les statuts (retard / à échoir) restent frais sans recréer le ViewModel.
        val currentDay = LocalDate.ofInstant(clock.now(), ZoneId.systemDefault())
        val rows = EconomicsSettlements.rows(snap.settlements, currentDay)
        val linkedIds = rows.mapNotNull { it.transactionId }.toSet()
        SettlementsUiState(
            loading = false,
            today = currentDay,
            currencyCode = refs.currency,
            rows = rows,
            filteredRows = EconomicsSettlements.apply(rows, refs.filter),
            filter = refs.filter,
            summary = EconomicsSettlements.summarize(rows),
            partners = refs.partners.filter { it.deletedAt == null },
            partnerNames = refs.partners.associate { it.id to it.name },
            transactionsById = refs.transactions.filter { it.id in linkedIds }.associateBy { it.id },
            linkableTransactions = refs.transactions
                .filter { it.deletedAt == null && it.partnerId != null && it.id !in linkedIds }
                .sortedByDescending { it.transactionDate }
                .take(LINKABLE_TRANSACTIONS_LIMIT),
            errorKey = refs.error,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SettlementsUiState(today = today))

    fun clearSettlementsError() { _settlementsError.value = null }

    /** Filtres combinables de la LISTE (les encours portent toujours sur tout le suivi). */
    fun setSettlementFilter(newFilter: SettlementFilter) { settlementsFilter.value = newFilter }

    fun resetSettlementFilter() { settlementsFilter.value = SettlementFilter() }

    /** Traduction des résultats d'écriture gardés (atomiques côté DataStore). */
    private fun handleSettlementResult(result: SettlementWriteResult, limitKey: String) {
        val key = when (result) {
            SettlementWriteResult.OK -> null
            SettlementWriteResult.NOT_FOUND -> "error_not_found"
            SettlementWriteResult.LIMIT -> limitKey
            SettlementWriteResult.EXCEEDS -> "economics_error_payment_exceeds"
            SettlementWriteResult.EXISTS -> "economics_error_settlement_exists"
            SettlementWriteResult.TOTAL_BELOW_PAID -> "economics_error_total_below_paid"
        }
        if (key != null) _settlementsError.value = key
    }

    /**
     * Création d'un suivi. Partenaire obligatoire et existant ; libellé obligatoire ;
     * montant fini > 0 (parsing unique EconomicsPlanning.parsePositive) ; liaison
     * transaction optionnelle mais UNIQUE et cohérente avec le partenaire (garde ViewModel
     * + garde atomique DataStore). Aucune transaction n'est créée ni modifiée.
     */
    fun addSettlement(
        direction: SettlementDirection, partnerId: String?, transactionId: String?,
        label: String, amountText: String, dueDate: LocalDate, notes: String,
    ) {
        val current = settlements.value
        if (partnerId == null || current.partners.none { it.id == partnerId }) {
            _settlementsError.value = "economics_error_partner_required"; return
        }
        if (label.isBlank()) { _settlementsError.value = "economics_error_label"; return }
        val amount = EconomicsPlanning.parsePositive(amountText)
        if (amount == null) { _settlementsError.value = "economics_error_amount"; return }
        if (transactionId != null) {
            val tx = current.linkableTransactions.firstOrNull { it.id == transactionId }
            if (tx == null || tx.partnerId != partnerId) { _settlementsError.value = "error_not_found"; return }
            if (current.rows.any { it.transactionId == transactionId }) {
                _settlementsError.value = "economics_error_settlement_exists"; return
            }
        }
        viewModelScope.launch {
            val createdDay = LocalDate.ofInstant(clock.now(), ZoneId.systemDefault())
            handleSettlementResult(
                preferences.addSettlement(
                    SettlementEntry(
                        id = newUuid(), direction = direction.name, partnerId = partnerId,
                        transactionId = transactionId, label = label.trim(), totalAmount = amount,
                        dueDateIso = dueDate.toString(), createdDateIso = createdDay.toString(),
                        notes = notes.trim().ifBlank { null },
                    ),
                ),
                limitKey = "economics_error_settlement_limit",
            )
        }
    }

    /**
     * Édition d'un suivi : libellé, total, échéance, notes (sens/partenaire/liaison figés à
     * la création — un changement de sens serait un autre suivi). Le total ne peut pas
     * descendre sous les règlements déjà enregistrés (garde ViewModel + garde atomique).
     */
    fun updateSettlement(id: String, label: String, amountText: String, dueDate: LocalDate, notes: String) {
        val row = settlements.value.rows.firstOrNull { it.id == id }
        if (row == null) { _settlementsError.value = "error_not_found"; return }
        if (label.isBlank()) { _settlementsError.value = "economics_error_label"; return }
        val amount = EconomicsPlanning.parsePositive(amountText)
        if (amount == null) { _settlementsError.value = "economics_error_amount"; return }
        if (amount + EconomicsSettlements.EPS < row.paidAmount) {
            _settlementsError.value = "economics_error_total_below_paid"; return
        }
        viewModelScope.launch {
            handleSettlementResult(
                preferences.updateSettlement(
                    SettlementEntry(
                        id = row.id, direction = row.direction.name, partnerId = row.partnerId,
                        transactionId = row.transactionId, label = label.trim(), totalAmount = amount,
                        dueDateIso = dueDate.toString(), createdDateIso = row.createdDate?.toString(),
                        notes = notes.trim().ifBlank { null },
                        payments = row.payments.map {
                            SettlementPaymentEntry(it.id, it.date.toString(), it.amount, it.method, it.note)
                        },
                    ),
                ),
                limitKey = "economics_error_settlement_limit",
            )
        }
    }

    /**
     * Règlement (encaissement / paiement) : fait daté ≤ aujourd'hui, montant fini > 0 et
     * ≤ restant dû (validation pure EconomicsSettlements.validatePayment + garde atomique).
     * Aucune transaction comptable n'est créée : la recette/dépense d'origine existe déjà.
     */
    fun recordPayment(settlementId: String, date: LocalDate, amountText: String, method: String, note: String) {
        val current = settlements.value
        val row = current.rows.firstOrNull { it.id == settlementId }
        if (row == null) { _settlementsError.value = "error_not_found"; return }
        val error = EconomicsSettlements.validatePayment(amountText, row.remainingAmount, date, current.today)
        if (error != null) { _settlementsError.value = error; return }
        val amount = EconomicsPlanning.parsePositive(amountText)!!
        viewModelScope.launch {
            handleSettlementResult(
                preferences.addPayment(
                    settlementId,
                    SettlementPaymentEntry(
                        id = newUuid(), dateIso = date.toString(), amount = amount,
                        method = method.trim().ifBlank { null }, note = note.trim().ifBlank { null },
                    ),
                ),
                limitKey = "economics_error_payment_limit",
            )
        }
    }

    /** Retrait d'un règlement (le restant dû est recalculé ; aucune transaction touchée). */
    fun deletePayment(settlementId: String, paymentId: String) {
        viewModelScope.launch { preferences.deletePayment(settlementId, paymentId) }
    }

    /** Suppression du suivi UNIQUEMENT : la transaction liée n'est jamais touchée. */
    fun deleteSettlement(id: String) {
        viewModelScope.launch { preferences.deleteSettlement(id) }
    }

    private companion object {
        /** Bornage du sélecteur de liaison (transactions récentes éligibles, documenté UI). */
        const val LINKABLE_TRANSACTIONS_LIMIT = 100
    }
}