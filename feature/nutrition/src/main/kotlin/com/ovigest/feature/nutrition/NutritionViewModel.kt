package com.ovigest.feature.nutrition

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ovigest.core.common.id.newUuid
import com.ovigest.core.common.result.AppResult
import com.ovigest.core.common.time.AppClock
import com.ovigest.core.domain.model.*
import com.ovigest.core.domain.repository.AnimalFilter
import com.ovigest.core.domain.repository.FlockRepository
import com.ovigest.core.domain.repository.GrowthRepository
import com.ovigest.core.domain.repository.NutritionRepository
import com.ovigest.core.zootech.NutrientRequirements
import com.ovigest.core.zootech.NutritionRequirements
import com.ovigest.core.zootech.RequirementsInput
import com.ovigest.core.zootech.UndefinedReason
import com.ovigest.core.zootech.ZootechResult
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import javax.inject.Inject
import com.ovigest.core.common.input.NumberInput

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
 * Module Nutrition : écritures via NutritionRepository (transactions, mouvements tracés,
 * alertes seuil dédupliquées). Calculs de besoins/évaluation délégués au moteur zootechnique pur.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class NutritionViewModel @Inject constructor(
    private val repository: NutritionRepository,
    private val growthRepository: GrowthRepository,
    private val flockRepository: FlockRepository,
    private val clock: AppClock,
) : ViewModel() {

    private val _errorKey = MutableStateFlow<String?>(null)
    private val selectedStock = MutableStateFlow<String?>(null)
    private val movements = selectedStock.flatMapLatest { id ->
        if (id == null) flowOf(emptyList()) else repository.observeMovements(id)
    }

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
            ReferenceData(links.associate { it.id to it.code }, animals.map { it.id to it.internalCode }, lots, locations)
        },
        movements,
        selectedStock,
        _errorKey,
    ) { core, refs, currentMovements, selected, error ->
        NutritionUiState(
            feedstuffs = core.feedstuffs, stocks = core.stocks, lowStockIds = core.lowStockIds,
            rations = core.rations, distributions = core.distributions,
            movements = currentMovements, selectedStockId = selected,
            codes = refs.codes, animals = refs.animals, lots = refs.lots, locations = refs.locations,
            errorKey = error,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), NutritionUiState())

    // ---- Calculateur de besoins (modèle indicatif, résultat ESTIMATED) ----

    private val _form = MutableStateFlow(RequirementsForm())
    val requirements: StateFlow<RequirementsState> = _form
        .map { form -> RequirementsState(form, form.toResult()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), RequirementsState())

    fun updateForm(transform: (RequirementsForm) -> RequirementsForm) = _form.update(transform)

    /** Préremplit poids (dernière pesée, sinon poids naissance), sexe et statut depuis un animal. */
    fun prefillFromAnimal(animalId: String) {
        viewModelScope.launch {
            val animal = flockRepository.getAnimal(animalId) ?: return@launch
            val weight = growthRepository.latestWeighing(animalId)?.weightKg ?: animal.birthWeightKg
            _form.update {
                it.copy(
                    weightText = weight?.toString() ?: it.weightText,
                    sex = animal.sex,
                    status = animal.physiologicalStatus,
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
        val qty = com.ovigest.core.common.input.NumberInput.nonNegative(qtyText)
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
        val qty = com.ovigest.core.common.input.NumberInput.nonNegative(qtyText)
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

    // ---- Distributions ----

    /** Distribution transactionnelle : sortie de stock + mouvement OUT tracé + alerte éventuelle. */
    fun recordDistribution(rationId: String?, stockId: String?, lotId: String?, animalId: String?, date: LocalDate, qtyText: String) {
        val qty = com.ovigest.core.common.input.NumberInput.nonNegative(qtyText)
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
}