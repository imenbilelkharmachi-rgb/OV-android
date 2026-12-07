package com.ovigest.feature.lambing

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.ovigest.core.common.result.AppResult
import com.ovigest.core.domain.model.Animal
import com.ovigest.core.domain.model.Kindling
import com.ovigest.core.domain.model.LambBirth
import com.ovigest.core.domain.model.LifeStatus
import com.ovigest.core.domain.model.Sex
import com.ovigest.core.domain.model.Vitality
import com.ovigest.core.domain.repository.AnimalFilter
import com.ovigest.core.domain.repository.FlockRepository
import com.ovigest.core.domain.repository.ReproductionRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import javax.inject.Inject
import com.ovigest.core.common.input.NumberInput

/**
 * Détail d'agnelage.
 * LOT 2 — bilan néonatal réactif + garde-fou décès ≥ mise bas.
 * LOT 3 — bilan de portée, sevrage de portée en un geste, édition des soins néonatals,
 *         garde-fou sevrage ≥ mise bas.
 * Chaque écriture passe par ReproductionRepository.updateLamb (transaction + changelog ;
 * pesée de sevrage idempotente, animal lié passé à DEAD le cas échéant).
 */
@HiltViewModel
class LambingDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val repository: ReproductionRepository,
    flockRepository: FlockRepository,
) : ViewModel() {
    val kindlingId: String = savedStateHandle.toRoute<LambingDetailRoute>().kindlingId

    val kindling: StateFlow<Kindling?> = repository.observeKindling(kindlingId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val lambs: StateFlow<List<LambBirth>> = repository.observeLambs(kindlingId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val codes: StateFlow<Map<String, String>> = flockRepository.observePedigreeLinks()
        .map { links -> links.associate { it.id to it.code } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    /** Bilan néonatal (lot 2) : recalculé à chaque correction de données, sync incluse. */
    val neonatal: StateFlow<NeonatalSummary> = lambs
        .map { LambingCareLogic.summarize(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), NeonatalSummary())

    /** Bilan de portée (lot 3) : sevrés, décès 0–7 j, poids et âge moyens. */
    val litter: StateFlow<LitterStats> = combine(kindling, lambs) { current, list ->
        if (current == null) LitterStats() else LambingAnalytics.litterStats(current, list)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LitterStats())

    /** Mères adoptives candidates : femelles vivantes, jamais la mère biologique. */
    val fosterCandidates: StateFlow<List<Animal>> = combine(
        flockRepository.observeAnimals(AnimalFilter(sex = Sex.FEMALE, lifeStatus = LifeStatus.ALIVE)),
        kindling,
    ) { mothers, current ->
        LambingCareLogic.fosterCandidates(mothers, current?.motherId)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy

    private val _errorKey = MutableStateFlow<String?>(null)
    val errorKey: StateFlow<String?> = _errorKey

    fun clearError() { _errorKey.value = null }

    /** Sevrage individuel : la pesée WEANING n'est créée qu'une fois (repository idempotent). */
    fun wean(lamb: LambBirth, date: LocalDate, weightText: String) {
        val birth = kindling.value?.kindlingDate
        if (birth == null) { _errorKey.value = "error_not_found"; return }
        if (LambingCareLogic.isWeaningBeforeBirth(birth, date)) {
            _errorKey.value = "lambing_error_weaning_before_birth"
            return
        }
        val weight = weightText.trim().replace(',', '.').toDoubleOrNull()
        if (weight == null || weight <= 0.0) { _errorKey.value = "error_weight_positive"; return }
        viewModelScope.launch {
            val result = repository.updateLamb(lamb.copy(weaningDate = date, weaningWeightKg = weight))
            if (result is AppResult.Failure) _errorKey.value = result.error.messageKey
        }
    }

    /**
     * LOT 3 — sevrage de portée : date commune, poids OPTIONNEL par agneau (vide = non pesé,
     * aucune valeur inventée). Les agneaux déjà sevrés ou décédés sont ignorés.
     * Chaque agneau est écrit via l'API existante (une transaction par agneau) : en cas d'échec,
     * les agneaux déjà traités restent sevrés et l'opération peut être relancée (idempotent).
     */
    fun weanLitter(date: LocalDate, weights: Map<String, String>) {
        val birth = kindling.value?.kindlingDate
        if (birth == null) { _errorKey.value = "error_not_found"; return }
        if (LambingCareLogic.isWeaningBeforeBirth(birth, date)) {
            _errorKey.value = "lambing_error_weaning_before_birth"
            return
        }
        val targets = LambingCareLogic.weanableLambs(lambs.value)
        if (targets.isEmpty()) { _errorKey.value = "lambing_error_no_weanable"; return }
        val parsed = HashMap<String, Double?>()
        targets.forEach { lamb ->
            val text = weights[lamb.id]?.trim().orEmpty()
            if (text.isEmpty()) {
                parsed[lamb.id] = null
            } else {
                val weight = com.ovigest.core.common.input.NumberInput.positive(text)
                if (weight == null) { _errorKey.value = "error_weight_positive"; return }
                parsed[lamb.id] = weight
            }
        }
        viewModelScope.launch {
            _busy.value = true
            try {
                targets.forEach { lamb ->
                    val result = repository.updateLamb(
                        lamb.copy(weaningDate = date, weaningWeightKg = parsed[lamb.id]),
                    )
                    if (result is AppResult.Failure) {
                        _errorKey.value = result.error.messageKey
                        return@launch
                    }
                }
            } finally {
                _busy.value = false
            }
        }
    }

    /** LOT 3 — édition post-naissance des soins néonatals (adoption gardée, agneau non vivant normalisé). */
    fun saveCare(
        lamb: LambBirth,
        vitality: Vitality?,
        colostrumReceived: Boolean?,
        adoption: Boolean,
        fosterMotherId: String?,
        artificialRearing: Boolean,
        notes: String,
    ) {
        val motherId = kindling.value?.motherId
        LambingCareLogic.fosterError(lamb.outcome, adoption, fosterMotherId, motherId)?.let { key ->
            _errorKey.value = key
            return
        }
        viewModelScope.launch {
            val updated = LambingCareLogic.applyCare(
                lamb, vitality, colostrumReceived, adoption, fosterMotherId, artificialRearing, notes,
            )
            val result = repository.updateLamb(updated)
            if (result is AppResult.Failure) _errorKey.value = result.error.messageKey
        }
    }

    /**
     * Mortalité néonatale : l'animal lié passe à DEAD (transactionnel, tombstone conservé).
     * LOT 2 — garde-fou : la date de décès ne peut pas précéder la mise bas.
     */
    fun recordDeath(lamb: LambBirth, date: LocalDate, cause: String?) {
        val birth = kindling.value?.kindlingDate
        if (birth == null) { _errorKey.value = "error_not_found"; return }
        if (LambingCareLogic.isDeathBeforeBirth(birth, date)) {
            _errorKey.value = "lambing_error_death_before_birth"
            return
        }
        viewModelScope.launch {
            val result = repository.updateLamb(lamb.copy(deathDate = date, deathCause = cause?.ifBlank { null }))
            if (result is AppResult.Failure) _errorKey.value = result.error.messageKey
        }
    }
}