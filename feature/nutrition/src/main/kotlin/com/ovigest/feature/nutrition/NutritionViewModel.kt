package com.ovigest.feature.nutrition

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ovigest.core.common.concurrent.DefaultDispatcher
import com.ovigest.core.common.id.newUuid
import com.ovigest.core.common.input.NumberInput
import com.ovigest.core.common.result.AppResult
import com.ovigest.core.common.time.AppClock
import com.ovigest.core.domain.model.*
import com.ovigest.core.domain.repository.AnimalFilter
import com.ovigest.core.domain.repository.EconomicsRepository
import com.ovigest.core.domain.repository.FlockRepository
import com.ovigest.core.domain.repository.GrowthRepository
import com.ovigest.core.domain.repository.NutritionRepository
import com.ovigest.core.domain.repository.ReproductionRepository
import com.ovigest.core.domain.repository.SettingsRepository
import com.ovigest.core.zootech.NutrientRequirements
import com.ovigest.core.zootech.NutritionRequirements
import com.ovigest.core.zootech.RequirementsInput
import com.ovigest.core.zootech.UndefinedReason
import com.ovigest.core.zootech.ZootechResult
import com.ovigest.core.zootech.valueOrNull
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject

data class NutritionUiState(
    val feedstuffs: List<Feedstuff> = emptyList(),
    val stocks: List<FeedStock> = emptyList(),
    val lowStockIds: Set<String> = emptySet(),
    val rations: List<Ration> = emptyList(),
    val distributions: List<FeedDistribution> = emptyList(),
    val movements: List<FeedStockMovement> = emptyList(),
    val selectedStockId: String? = null,
    val codes: Map<String, String> = emptyMap(),
    val animals: List<Pair<String, String>> = emptyList(),
    val lots: List<Lot> = emptyList(),
    val locations: List<FarmLocation> = emptyList(),
    val errorKey: String? = null,
    // ---- LOT N2 : autonomie, valorisation, achats, distribution par effectif ----
    val currencyCode: String = "TND",
    val partners: List<Partner> = emptyList(),
    val autonomies: Map<String, StockAutonomy> = emptyMap(),
    val consumptionSummary: ConsumptionSummary? = null,
    val lotHeadCounts: Map<String, Int> = emptyMap(),
)

/** Formulaire du calculateur de besoins (valeurs en texte : virgule ou point acceptés). */
data class RequirementsForm(
    val weightText: String = "50",
    val sex: Sex = Sex.FEMALE,
    val status: PhysiologicalStatus = PhysiologicalStatus.OPEN,
    val lateGestation: Boolean = false,
    val litterText: String = "",
    val milkText: String = "",
    val gainText: String = "",
    val flushing: Boolean = false,
    val ramSeason: Boolean = false,
)

data class RequirementsState(
    val form: RequirementsForm = RequirementsForm(),
    val result: ZootechResult<NutrientRequirements> = ZootechResult.Undefined(UndefinedReason.INVALID_INPUT),
)

/**
 * LOT N2 — brouillon de distribution de ration par effectif (aperçu avant confirmation).
 * [selectedStocks] : aliment → stock choisi (vide = sélection automatique du plus rempli).
 */
data class BatchDistributionDraft(
    val rationId: String,
    val rationName: String,
    val ingredients: List<BatchIngredient>,
    val selectedStocks: Map<String, String> = emptyMap(),
    val lotId: String? = null,
    val animalId: String? = null,
    val headCountText: String = "1",
    val date: LocalDate,
    val busy: Boolean = false,
)

/**
 * LOT N3 — configuration de l'optimiseur de ration (état LOCAL, aucune persistance).
 * [excludedFeedIds] : aliments décochés (vide = tous inclus) ; [capsText] : maximum
 * kg/j/tête par aliment (texte vide = pas de plafond ; « 0 » = aliment interdit) ;
 * part fourragère minimale désactivable.
 */
data class OptimizerConfig(
    val excludedFeedIds: Set<String> = emptySet(),
    val capsText: Map<String, String> = emptyMap(),
    val forageEnabled: Boolean = true,
    val foragePercentText: String = "30",
)

/**
 * LOT N3 — formulaire du bilan d'alimentation (ration × effectif × horizon).
 * [ingredients] chargés depuis le repository à la sélection de la ration.
 */
data class BudgetForm(
    val rationId: String? = null,
    val lotId: String? = null,
    val headCountText: String = "1",
    val daysText: String = "90",
    val ingredients: List<RationIngredient> = emptyList(),
)

/**
 * Module Nutrition : écritures via NutritionRepository (transactions, mouvements tracés,
 * alertes seuil dédupliquées). Calculs de besoins/évaluation délégués au moteur zootechnique pur.
 *
 * LOT N2 — valeur professionnelle ajoutée :
 * - achats d'aliments comptabilisés (mouvement IN valorisé + dépense FEED optionnelle,
 *   transactionnel via le repository — pattern completeTask) ;
 * - distribution d'une ration à un lot/animal en UNE opération atomique (quantités ×
 *   effectif, stocks décrémentés, mouvements OUT valorisés) ;
 * - autonomie des stocks depuis la consommation OUT tracée (30 j) et synthèse de
 *   consommation valorisée (NutritionPlanning, pur, testé) ;
 * - préremplissage des besoins depuis la reproduction (portée du diagnostic, fin de
 *   gestation si mise bas prévue ≤ 42 j) en plus de la dernière pesée.
 *
 * LOT N3 — valeur professionnelle ajoutée (AUCUNE signature existante modifiée) :
 * - optimiseur de ration AU MOINDRE COÛT (RationOptimizer, pur, testé) : profil animal
 *   dédié, aliments candidats, plafonds optionnels, part fourragère minimale gardée ;
 *   résultat recalculé hors thread principal (mapLatest + Dispatchers.Default, annulable) ;
 *   la proposition s'enregistre via saveRation (écriture atomique existante) ;
 * - bilan d'alimentation sur horizon (FeedBudget, pur, testé) : besoins, couverture,
 *   ruptures, quantités à acheter et coûts — active seasonalDryMatterNeedKg du moteur ;
 * - suggestion de réapprovisionnement des stocks depuis l'autonomie N2 (FeedBudget).
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class NutritionViewModel @Inject constructor(
    private val repository: NutritionRepository,
    private val growthRepository: GrowthRepository,
    private val flockRepository: FlockRepository,
    private val reproductionRepository: ReproductionRepository,
    economicsRepository: EconomicsRepository,
    settingsRepository: SettingsRepository,
    private val clock: AppClock,
    @DefaultDispatcher private val defaultDispatcher: CoroutineDispatcher,
) : ViewModel() {

    private companion object {
        /** Fin de gestation = 6 dernières semaines avant la mise bas prévue (modèle de besoins). */
        const val LATE_GESTATION_DAYS = 42L
    }

    private val _errorKey = MutableStateFlow<String?>(null)
    private val selectedStock = MutableStateFlow<String?>(null)
    private val movements = selectedStock.flatMapLatest { id ->
        if (id == null) flowOf(emptyList()) else repository.observeMovements(id)
    }

    /** Fenêtre d'observation de la consommation (figée à l'ouverture du module, 30 j). */
    private val windowStart: LocalDate =
        clock.now().atZone(ZoneId.systemDefault()).toLocalDate().minusDays(NutritionPlanning.CONSUMPTION_WINDOW_DAYS - 1)
    private val outMovements = repository.observeOutMovementsSince(windowStart)

    private data class CoreData(
        val feedstuffs: List<Feedstuff>,
        val stocks: List<FeedStock>,
        val lowStockIds: Set<String>,
        val rations: List<Ration>,
        val distributions: List<FeedDistribution>,
    )

    private data class ReferenceData(
        val codes: Map<String, String>,
        val animals: List<Pair<String, String>>,
        val lots: List<Lot>,
        val locations: List<FarmLocation>,
        val lotHeadCounts: Map<String, Int>,
    )

    private data class Controls(
        val movements: List<FeedStockMovement>,
        val selectedStockId: String?,
        val errorKey: String?,
        val currencyCode: String,
        val partners: List<Partner>,
    )

    val state: StateFlow<NutritionUiState> = combine(
        combine(
            repository.observeFeedstuffs(),
            repository.observeStocks(),
            repository.observeLowStocks(),
            repository.observeRations(),
            repository.observeDistributions(),
        ) { feeds, stocks, low, rations, distributions ->
            CoreData(feeds, stocks, low.map { it.id }.toSet(), rations, distributions)
        },
        combine(
            flockRepository.observePedigreeLinks(),
            flockRepository.observeAnimals(AnimalFilter(lifeStatus = LifeStatus.ALIVE)),
            flockRepository.observeLots(),
            flockRepository.observeLocations(),
        ) { links, animals, lots, locations ->
            ReferenceData(
                links.associate { it.id to it.code },
                animals.map { it.id to it.internalCode },
                lots,
                locations,
                animals.mapNotNull { it.lotId }.groupingBy { it }.eachCount(),
            )
        },
        outMovements,
        combine(
            movements,
            selectedStock,
            _errorKey,
            settingsRepository.observePreferences(),
            economicsRepository.observePartners(),
        ) { currentMovements, selected, error, prefs, partners ->
            Controls(currentMovements, selected, error, prefs.currencyCode, partners)
        },
    ) { core, refs, out, controls ->
        buildState(core, refs, out, controls)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), NutritionUiState())

    private fun buildState(
        core: CoreData,
        refs: ReferenceData,
        out: List<FeedStockMovement>,
        controls: Controls,
    ): NutritionUiState {
        val today = clock.now().atZone(ZoneId.systemDefault()).toLocalDate()
        return NutritionUiState(
            feedstuffs = core.feedstuffs, stocks = core.stocks, lowStockIds = core.lowStockIds,
            rations = core.rations, distributions = core.distributions,
            movements = controls.movements, selectedStockId = controls.selectedStockId,
            codes = refs.codes, animals = refs.animals, lots = refs.lots, locations = refs.locations,
            errorKey = controls.errorKey,
            currencyCode = controls.currencyCode,
            partners = controls.partners,
            autonomies = NutritionPlanning.stockAutonomies(core.stocks, out, today).associateBy { it.stockId },
            consumptionSummary = NutritionPlanning.consumptionSummary(core.distributions, core.stocks, core.feedstuffs, today),
            lotHeadCounts = refs.lotHeadCounts,
        )
    }

    // ---- Calculateur de besoins (modèle indicatif, résultat ESTIMATED) ----

    private val _form = MutableStateFlow(RequirementsForm())
    val requirements: StateFlow<RequirementsState> = _form
        .map { form -> RequirementsState(form, form.toResult()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), RequirementsState())

    fun updateForm(transform: (RequirementsForm) -> RequirementsForm) = _form.update(transform)

    /**
     * Préremplit poids (dernière pesée, sinon poids naissance), sexe et statut depuis un animal.
     * LOT N2 — reproduction → nutrition : dernier diagnostic POSITIF → portée estimée
     * (simple 1 / double 2 / multiple 3) + fin de gestation si la mise bas prévue est
     * dans ≤ 42 jours (6 dernières semaines, cohérent avec le modèle de besoins).
     */
    fun prefillFromAnimal(animalId: String) {
        viewModelScope.launch {
            val animal = flockRepository.getAnimal(animalId) ?: return@launch
            val weight = growthRepository.latestWeighing(animalId)?.weightKg ?: animal.birthWeightKg
            val positiveCheck = reproductionRepository.observePregnancyChecks(animalId).first()
                .filter {
                    it.deletedAt == null &&
                        (it.result == PregnancyResult.SINGLE || it.result == PregnancyResult.DOUBLE || it.result == PregnancyResult.MULTIPLE)
                }
                .maxByOrNull { it.checkDate }
            val litter = when (positiveCheck?.result) {
                PregnancyResult.SINGLE -> 1
                PregnancyResult.DOUBLE -> 2
                PregnancyResult.MULTIPLE -> 3
                else -> null
            }
            val today = clock.now().atZone(ZoneId.systemDefault()).toLocalDate()
            val expected = positiveCheck?.expectedKindlingDate
            val late = expected != null && !expected.isBefore(today) && !expected.isAfter(today.plusDays(LATE_GESTATION_DAYS))
            _form.update {
                it.copy(
                    weightText = weight?.toString() ?: it.weightText,
                    sex = animal.sex,
                    status = animal.physiologicalStatus,
                    litterText = litter?.toString() ?: it.litterText,
                    lateGestation = if (animal.physiologicalStatus == PhysiologicalStatus.PREGNANT) late else it.lateGestation,
                )
            }
        }
    }

    private fun RequirementsForm.toResult(): ZootechResult<NutrientRequirements> {
        val invalid = ZootechResult.Undefined(UndefinedReason.INVALID_INPUT)
        val weight = weightText.trim().replace(',', '.').toDoubleOrNull() ?: return invalid
        val litter = litterText.trim().toIntOrNull()
        if (litterText.isNotBlank() && litter == null) return invalid
        val milk = milkText.trim().replace(',', '.').toDoubleOrNull()
        if (milkText.isNotBlank() && milk == null) return invalid
        val gain = gainText.trim().replace(',', '.').toDoubleOrNull()
        if (gainText.isNotBlank() && gain == null) return invalid
        return NutritionRequirements.estimate(
            RequirementsInput(
                weightKg = weight, sex = sex, physiologicalStatus = status,
                lateGestation = lateGestation, litterSize = litter,
                milkYieldKgPerDay = milk, targetDailyGainKg = gain,
                flushing = flushing, matingSeasonRam = ramSeason,
            )
        )
    }

    fun clearError() { _errorKey.value = null }
    fun selectStock(id: String?) { selectedStock.value = id }

    private fun launchResult(block: suspend () -> AppResult<*>) {
        viewModelScope.launch {
            val result = block()
            if (result is AppResult.Failure) _errorKey.value = result.error.messageKey
        }
    }

    // ---- Aliments ----

    fun saveFeedstuff(
        id: String?, name: String, category: FeedCategory,
        dmText: String, meText: String, cpText: String,
        ndfText: String, caText: String, pText: String, priceText: String,
    ) {
        if (name.isBlank()) { _errorKey.value = "error_feed_name_required"; return }
        fun parse(t: String) = t.trim().replace(',', '.').toDoubleOrNull()
        val dm = parse(dmText); val me = parse(meText); val cp = parse(cpText)
        val ndf = parse(ndfText); val ca = parse(caText); val p = parse(pText); val price = parse(priceText)
        if (dm == null || me == null || cp == null ||
            (ndfText.isNotBlank() && ndf == null) || (caText.isNotBlank() && ca == null) ||
            (pText.isNotBlank() && p == null) || (priceText.isNotBlank() && price == null)
        ) { _errorKey.value = "error_feed_values_invalid"; return }
        val existing = state.value.feedstuffs.firstOrNull { it.id == id }
        launchResult {
            val now = clock.now()
            repository.saveFeedstuff(
                Feedstuff(
                    id = id ?: newUuid(), name = name.trim(), category = category,
                    dryMatterPct = dm, energyMeMjPerKgDm = me, crudeProteinPctDm = cp,
                    fiberNdfPctDm = ndf, calciumPctDm = ca, phosphorusPctDm = p,
                    pricePerKgAsFed = price, isPreloaded = existing?.isPreloaded ?: false,
                    notes = existing?.notes, createdAt = existing?.createdAt ?: now, updatedAt = now, deletedAt = null,
                )
            )
        }
    }

    /** Suppression LOGIQUE refusée par le repository si l'aliment est encore utilisé. */
    fun deleteFeedstuff(id: String) = launchResult { repository.deleteFeedstuff(id) }

    // ---- Stocks & mouvements ----

    fun saveStock(id: String?, feedstuffId: String, locationId: String?, qtyText: String, thresholdText: String) {
        val qty = NumberInput.nonNegative(qtyText)
        if (qty == null) { _errorKey.value = "error_stock_quantity_invalid"; return }
        val threshold = thresholdText.trim().replace(',', '.').toDoubleOrNull()
        if (thresholdText.isNotBlank() && threshold == null) { _errorKey.value = "error_threshold_invalid"; return }
        val existing = state.value.stocks.firstOrNull { it.id == id }
        launchResult {
            val now = clock.now()
            repository.saveStock(
                FeedStock(
                    id = id ?: newUuid(), feedstuffId = feedstuffId, locationId = locationId,
                    quantityKg = qty, minThresholdKg = threshold, notes = existing?.notes,
                    createdAt = existing?.createdAt ?: now, updatedAt = now, deletedAt = null,
                )
            )
        }
    }

    fun deleteStock(id: String) = launchResult { repository.deleteStock(id) }

    /** Mouvement transactionnel : quantité mise à jour + alerte seuil dédupliquée par le repository. */
    fun recordMovement(stockId: String, type: StockMovementType, qtyText: String, date: LocalDate) {
        val qty = NumberInput.nonNegative(qtyText)
        if (qty == null) { _errorKey.value = "error_quantity_positive"; return }
        launchResult {
            val now = clock.now()
            repository.recordStockMovement(
                FeedStockMovement(
                    id = newUuid(), feedStockId = stockId, type = type, quantityKg = qty,
                    movementDate = date, unitCost = null, transactionId = null, notes = null,
                    createdAt = now, updatedAt = now, deletedAt = null,
                )
            )
        }
    }

    /**
     * LOT N2 — ACHAT d'aliment : entrée de stock valorisée + dépense FEED optionnelle
     * (devise active des réglages). Le repository recalcule le montant et garantit
     * l'atomicité mouvement + dépense + événement.
     */
    fun recordPurchase(
        stockId: String,
        qtyText: String,
        unitCostText: String,
        date: LocalDate,
        partnerId: String?,
        recordExpense: Boolean,
    ) {
        val qty = NumberInput.positive(qtyText)
        if (qty == null) { _errorKey.value = "error_quantity_positive"; return }
        val unitCost = if (unitCostText.isBlank()) null else NumberInput.nonNegative(unitCostText)
        if (unitCostText.isNotBlank() && unitCost == null) { _errorKey.value = "error_cost_invalid"; return }
        launchResult {
            repository.recordFeedPurchase(
                stockId = stockId, quantityKg = qty, unitCost = unitCost, date = date,
                partnerId = partnerId, recordExpense = recordExpense,
                currency = state.value.currencyCode, label = null,
            )
        }
    }

    // ---- Rations ----

    /** Ingrédients actuels d'une ration (préremplissage de l'éditeur). */
    suspend fun ingredientsOf(rationId: String): List<RationIngredient> = repository.rationIngredients(rationId)

    /**
     * Enregistrement : le repository remplace ATOMIQUEMENT les ingrédients
     * (tombstones + changelog). De nouveaux UUID sont générés à chaque sauvegarde
     * pour éviter toute collision avec les lignes soft-supprimées.
     */
    fun saveRation(
        id: String?, name: String,
        targetCategory: AnimalCategory?, targetPhysio: PhysiologicalStatus?,
        ingredients: List<Pair<String, Double>>,
    ) {
        if (name.isBlank()) { _errorKey.value = "error_ration_name_required"; return }
        if (ingredients.any { it.second <= 0.0 }) { _errorKey.value = "error_ingredient_positive"; return }
        val existing = state.value.rations.firstOrNull { it.id == id }
        launchResult {
            val now = clock.now()
            val ration = Ration(
                id = id ?: newUuid(), name = name.trim(),
                targetCategory = targetCategory, targetPhysiologicalStatus = targetPhysio,
                notes = existing?.notes, createdAt = existing?.createdAt ?: now, updatedAt = now, deletedAt = null,
            )
            val entities = ingredients.map { (feedId, qty) ->
                RationIngredient(newUuid(), ration.id, feedId, qty, now, now, null)
            }
            repository.saveRation(ration, entities)
        }
    }

    fun deleteRation(id: String) = launchResult { repository.deleteRation(id) }

    // ---- LOT N2 : distribution de ration par effectif (aperçu puis confirmation atomique) ----

    private val _batch = MutableStateFlow<BatchDistributionDraft?>(null)
    val batch: StateFlow<BatchDistributionDraft?> = _batch.asStateFlow()

    /** Ouvre l'aperçu : ingrédients chargés, stocks présélectionnés (le plus rempli par aliment). */
    fun openBatch(rationId: String) {
        viewModelScope.launch {
            val ration = state.value.rations.firstOrNull { it.id == rationId } ?: return@launch
            val ingredients = repository.rationIngredients(rationId)
            if (ingredients.isEmpty()) { _errorKey.value = "error_ration_empty_ingredients"; return@launch }
            val stocks = state.value.stocks
            _batch.value = BatchDistributionDraft(
                rationId = rationId,
                rationName = ration.name,
                ingredients = ingredients.map { BatchIngredient(it.feedstuffId, it.quantityKgPerDay) },
                selectedStocks = ingredients.mapNotNull { ing ->
                    NutritionPlanning.bestStockFor(ing.feedstuffId, stocks)?.id?.let { ing.feedstuffId to it }
                }.toMap(),
                date = clock.now().atZone(ZoneId.systemDefault()).toLocalDate(),
            )
        }
    }

    fun updateBatch(transform: (BatchDistributionDraft) -> BatchDistributionDraft) {
        _batch.update { draft -> draft?.let(transform) }
    }

    /** Sélection du lot : effectif prérempli avec le nombre d'animaux VIVANTS du lot. */
    fun selectBatchLot(lotId: String?) {
        _batch.update { draft ->
            draft?.copy(
                lotId = lotId,
                headCountText = lotId?.let { state.value.lotHeadCounts[it] }?.takeIf { it > 0 }?.toString()
                    ?: draft.headCountText,
            )
        }
    }

    fun selectBatchStock(feedstuffId: String, stockId: String?) {
        _batch.update { draft ->
            draft?.copy(
                selectedStocks = if (stockId == null) draft.selectedStocks - feedstuffId else draft.selectedStocks + (feedstuffId to stockId),
            )
        }
    }

    fun closeBatch() { _batch.value = null }

    /** Confirmation : UNE écriture transactionnelle (distributions + stocks + mouvements + événement). */
    fun confirmBatch() {
        val draft = _batch.value ?: return
        if (draft.busy) return
        val headCount = draft.headCountText.trim().toIntOrNull()
        if (headCount == null || headCount < 1) { _errorKey.value = "error_head_count_invalid"; return }
        if (draft.lotId == null && draft.animalId == null) { _errorKey.value = "error_distribution_target"; return }
        viewModelScope.launch {
            _batch.update { it?.copy(busy = true) }
            val result = repository.distributeRation(
                rationId = draft.rationId, lotId = draft.lotId, animalId = draft.animalId,
                headCount = headCount, date = draft.date, stockByFeedstuff = draft.selectedStocks,
            )
            when (result) {
                is AppResult.Success -> _batch.value = null
                is AppResult.Failure -> {
                    _errorKey.value = result.error.messageKey
                    _batch.update { it?.copy(busy = false) }
                }
            }
        }
    }

    // ---- Distributions ----

    /** Distribution transactionnelle : sortie de stock + mouvement OUT tracé + alerte éventuelle. */
    fun recordDistribution(rationId: String?, stockId: String?, lotId: String?, animalId: String?, date: LocalDate, qtyText: String) {
        val qty = NumberInput.nonNegative(qtyText)
        if (qty == null || qty <= 0.0) { _errorKey.value = "error_quantity_positive"; return }
        if (lotId == null && animalId == null) { _errorKey.value = "error_distribution_target"; return }
        launchResult {
            val now = clock.now()
            repository.recordDistribution(
                FeedDistribution(
                    id = newUuid(), rationId = rationId, feedStockId = stockId,
                    lotId = lotId, animalId = animalId, distributionDate = date,
                    quantityKg = qty, notes = null, createdAt = now, updatedAt = now, deletedAt = null,
                )
            )
        }
    }

    // ==================== LOT N3 : optimiseur de ration au moindre coût ====================

    private val _optimizerForm = MutableStateFlow(RequirementsForm())
    val optimizerForm: StateFlow<RequirementsForm> = _optimizerForm.asStateFlow()

    fun updateOptimizerForm(transform: (RequirementsForm) -> RequirementsForm) = _optimizerForm.update(transform)

    private val _optimizerConfig = MutableStateFlow(OptimizerConfig())
    val optimizerConfig: StateFlow<OptimizerConfig> = _optimizerConfig.asStateFlow()

    fun toggleOptimizerFeed(feedstuffId: String) {
        _optimizerConfig.update { config ->
            config.copy(
                excludedFeedIds = if (feedstuffId in config.excludedFeedIds) {
                    config.excludedFeedIds - feedstuffId
                } else {
                    config.excludedFeedIds + feedstuffId
                },
            )
        }
    }

    /** Plafond optionnel par aliment : texte vide = retrait du plafond ; « 0 » = aliment interdit. */
    fun setOptimizerCap(feedstuffId: String, text: String) {
        _optimizerConfig.update { config ->
            config.copy(
                capsText = if (text.isBlank()) config.capsText - feedstuffId else config.capsText + (feedstuffId to text),
            )
        }
    }

    fun setForageEnabled(enabled: Boolean) {
        _optimizerConfig.update { it.copy(forageEnabled = enabled) }
    }

    fun setForagePercent(text: String) {
        _optimizerConfig.update { it.copy(foragePercentText = text) }
    }

    /**
     * Résultat de l'optimisation, RECALCULÉ à chaque changement (aliments, profil, config)
     * sur [defaultDispatcher] via mapLatest : la dernière demande annule la précédente
     * (pattern GeneticsViewModel — jamais de calcul sur le thread principal).
     */
    val optimizerResult: StateFlow<OptimizerResult> = combine(
        state.map { it.feedstuffs }.distinctUntilChanged(),
        _optimizerForm,
        _optimizerConfig,
    ) { feedstuffs, form, config -> Triple(feedstuffs, form, config) }
        .mapLatest { (feedstuffs, form, config) -> computeOptimizerResult(feedstuffs, form, config) }
        .flowOn(defaultDispatcher)
        .stateIn(
            viewModelScope, SharingStarted.WhileSubscribed(5_000),
            OptimizerResult.Undefined(UndefinedReason.INSUFFICIENT_DATA),
        )

    private fun computeOptimizerResult(
        feedstuffs: List<Feedstuff>,
        form: RequirementsForm,
        config: OptimizerConfig,
    ): OptimizerResult {
        val requirements = form.toResult().valueOrNull()
            ?: return OptimizerResult.Undefined(UndefinedReason.INVALID_INPUT)
        // Plafonds : décimaux ≥ 0 (0 = interdit) ; saisie invalide ignorée (jamais de plafond inventé).
        val caps = config.capsText.mapNotNull { (id, text) ->
            NumberInput.decimal(text)?.takeIf { it >= 0.0 }?.let { id to it }
        }.toMap()
        // Part fourragère : saisie invalide → valeur par défaut documentée (30 %), jamais une contrainte surprise.
        val forage = if (!config.forageEnabled) {
            null
        } else {
            NumberInput.inRange(config.foragePercentText, 0.0, RationOptimizer.FORAGE_MIN_PERCENT_MAX)
                ?: RationOptimizer.DEFAULT_FORAGE_MIN_PERCENT
        }
        return RationOptimizer.formulate(feedstuffs, requirements, config.excludedFeedIds, caps, forage)
    }

    // ==================== LOT N3 : bilan d'alimentation sur horizon ====================

    private val _budgetForm = MutableStateFlow(BudgetForm())
    val budgetForm: StateFlow<BudgetForm> = _budgetForm.asStateFlow()

    fun updateBudgetForm(transform: (BudgetForm) -> BudgetForm) = _budgetForm.update(transform)

    /** Sélection de la ration : ingrédients chargés depuis le repository (lecture seule). */
    fun selectBudgetRation(rationId: String?) {
        viewModelScope.launch {
            val ingredients = rationId?.let { repository.rationIngredients(it) } ?: emptyList()
            _budgetForm.update { it.copy(rationId = rationId, ingredients = ingredients) }
        }
    }

    /** Sélection du lot : effectif prérempli avec le nombre d'animaux VIVANTS du lot (pattern N2). */
    fun selectBudgetLot(lotId: String?) {
        _budgetForm.update { form ->
            form.copy(
                lotId = lotId,
                headCountText = lotId?.let { state.value.lotHeadCounts[it] }?.takeIf { it > 0 }?.toString()
                    ?: form.headCountText,
            )
        }
    }

    private data class BudgetRefs(val stocks: List<FeedStock>, val feedstuffs: List<Feedstuff>)

    /** Bilan PUR recalculé à chaque changement (formulaire ou stocks/aliments). null = entrées invalides. */
    val budget: StateFlow<FeedBudgetSummary?> = combine(
        _budgetForm,
        state.map { BudgetRefs(it.stocks, it.feedstuffs) }.distinctUntilChanged(),
    ) { form, refs ->
        val headCount = form.headCountText.trim().toIntOrNull()
        val days = form.daysText.trim().toIntOrNull()
        if (headCount == null || days == null) {
            null
        } else {
            FeedBudget.compute(
                ingredients = form.ingredients,
                headCount = headCount,
                days = days,
                today = clock.now().atZone(ZoneId.systemDefault()).toLocalDate(),
                feedstuffs = refs.feedstuffs,
                stocks = refs.stocks,
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}