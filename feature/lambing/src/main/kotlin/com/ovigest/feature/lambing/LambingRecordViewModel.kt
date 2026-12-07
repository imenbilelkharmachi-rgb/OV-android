package com.ovigest.feature.lambing

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ovigest.core.common.id.newUuid
import com.ovigest.core.common.result.AppResult
import com.ovigest.core.common.time.AppClock
import com.ovigest.core.domain.model.Animal
import com.ovigest.core.domain.model.Kindling
import com.ovigest.core.domain.model.KindlingEase
import com.ovigest.core.domain.model.LambOutcome
import com.ovigest.core.domain.model.LifeStatus
import com.ovigest.core.domain.model.Mating
import com.ovigest.core.domain.model.Sex
import com.ovigest.core.domain.model.Vitality
import com.ovigest.core.domain.repository.AnimalFilter
import com.ovigest.core.domain.repository.FlockRepository
import com.ovigest.core.domain.repository.KindlingDraft
import com.ovigest.core.domain.repository.LambDraft
import com.ovigest.core.domain.repository.ReproductionRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject

/**
 * Ligne de saisie d'un agneau. [key] est une identité STABLE : l'état d'ouverture de la
 * section néonatale survit au retrait d'une autre ligne (aucun décalage d'index).
 * Un champ non renseigné reste null : « inconnu » n'est jamais transformé en « non ».
 */
data class LambDraftUi(
    val key: String = newUuid(),
    val sex: Sex = Sex.UNKNOWN,
    val outcome: LambOutcome = LambOutcome.LIVE,
    val weightText: String = "",
    val vitality: Vitality? = null,
    val colostrumReceived: Boolean? = null,
    val adoption: Boolean = false,
    val fosterMotherId: String? = null,
    val artificialRearing: Boolean = false,
    val notes: String = "",
)

data class LambingRecordState(
    val mothers: List<Animal> = emptyList(),
    val rams: List<Animal> = emptyList(),
    val fosterCandidates: List<Animal> = emptyList(),
    val codes: Map<String, String> = emptyMap(),
    val motherId: String? = null,
    val date: LocalDate,
    val ease: KindlingEase = KindlingEase.NORMAL,
    val notes: String = "",
    val matings: List<Mating> = emptyList(),
    val matingId: String? = null,
    val fatherId: String? = null,
    val matingTouched: Boolean = false,
    val selectedMating: Mating? = null,
    val effectiveFatherId: String? = null,
    val warnings: List<RecordWarning> = emptyList(),
    val lambs: List<LambDraftUi> = listOf(LambDraftUi()),
    val saving: Boolean = false,
    val saved: Boolean = false,
    val errorKey: String? = null,
)

/**
 * LOT 1 — chaîne reproduction → agnelage : saillie proposée, père déduit et TRANSMIS.
 * LOT 2 — néonatalogie : soins saisis par agneau, agneaux non vivants normalisés.
 * LOT 4 — stepper du nombre d'agneaux (identité stable des lignes).
 * Toutes les écritures restent dans ReproductionRepository.recordKindling
 * (transaction + changelog + tombstones, une version par agneau).
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class LambingRecordViewModel @Inject constructor(
    private val repository: ReproductionRepository,
    flockRepository: FlockRepository,
    private val clock: AppClock,
) : ViewModel() {

    private val _state = MutableStateFlow(
        LambingRecordState(date = LocalDate.ofInstant(clock.now(), ZoneId.systemDefault())),
    )

    private val motherId = _state.map { it.motherId }.distinctUntilChanged()
    private val kindlingDate = _state.map { it.date }.distinctUntilChanged()

    private data class MotherRepro(val matings: List<Mating>, val kindlings: List<Kindling>)

    private val repro = motherId.flatMapLatest { id ->
        if (id == null) {
            flowOf(MotherRepro(emptyList(), emptyList()))
        } else {
            combine(
                repository.observeMatingsForEwe(id),
                repository.observeKindlingsForMother(id),
            ) { matings, kindlings -> MotherRepro(matings, kindlings) }
        }
    }

    init {
        // Réconciliation réactive : candidates recalculées à chaque changement de mère, de date
        // ou de données (sync incluse). Sélection invalide → suggestion, sauf choix explicite.
        viewModelScope.launch {
            combine(repro, kindlingDate) { data, date ->
                LambingRecordLogic.candidateMatings(data.matings, data.kindlings, date)
            }.collect { candidates ->
                _state.update { s ->
                    val valid = s.matingId != null && candidates.any { it.id == s.matingId }
                    when {
                        valid -> s.copy(matings = candidates)
                        s.matingTouched -> s.copy(matings = candidates, matingId = null)
                        else -> s.copy(
                            matings = candidates,
                            matingId = LambingRecordLogic.suggestMating(candidates, s.date),
                        )
                    }
                }
            }
        }
    }

    val state: StateFlow<LambingRecordState> = combine(
        _state,
        flockRepository.observeAnimals(AnimalFilter(sex = Sex.FEMALE, lifeStatus = LifeStatus.ALIVE)),
        flockRepository.observeAnimals(AnimalFilter(sex = Sex.MALE, lifeStatus = LifeStatus.ALIVE)),
        repro,
        flockRepository.observePedigreeLinks(),
    ) { s, mothers, rams, data, links ->
        val selected = s.matings.firstOrNull { it.id == s.matingId }
        s.copy(
            mothers = mothers,
            rams = rams,
            fosterCandidates = LambingCareLogic.fosterCandidates(mothers, s.motherId),
            codes = links.associate { it.id to it.code },
            selectedMating = selected,
            effectiveFatherId = selected?.ramId ?: s.fatherId,
            warnings = LambingRecordLogic.warnings(
                mother = mothers.firstOrNull { it.id == s.motherId },
                kindlings = data.kindlings,
                date = s.date,
                mating = selected,
            ),
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), _state.value)

    fun setMother(id: String?) = _state.update {
        it.copy(
            motherId = id, matingId = null, fatherId = null, matingTouched = false, errorKey = null,
            // Une mère adoptive ne peut pas être la mère biologique : sélection invalidée.
            lambs = it.lambs.map { lamb ->
                if (lamb.fosterMotherId != null && lamb.fosterMotherId == id) lamb.copy(fosterMotherId = null) else lamb
            },
        )
    }

    fun setDate(date: LocalDate) = _state.update { it.copy(date = date) }
    fun setEase(ease: KindlingEase) = _state.update { it.copy(ease = ease) }
    fun setNotes(notes: String) = _state.update { it.copy(notes = notes) }

    /** Choix explicite de saillie (null = aucune) : désactive la suggestion automatique. */
    fun selectMating(id: String?) = _state.update {
        it.copy(matingId = id, matingTouched = true, errorKey = null)
    }

    fun setFather(id: String?) = _state.update { it.copy(fatherId = id) }

    fun addLamb() = _state.update { it.copy(lambs = it.lambs + LambDraftUi(), errorKey = null) }

    fun removeLamb(index: Int) = _state.update {
        it.copy(lambs = it.lambs.filterIndexed { i, _ -> i != index }, errorKey = null)
    }

    /** LOT 4 — stepper : ajuste le nombre de lignes en préservant les saisies existantes. */
    fun setLambCount(count: Int) = _state.update { s ->
        val target = count.coerceIn(MIN_LAMBS, MAX_LAMBS)
        val lambs = when {
            target == s.lambs.size -> s.lambs
            target > s.lambs.size -> s.lambs + List(target - s.lambs.size) { LambDraftUi() }
            else -> s.lambs.take(target)
        }
        s.copy(lambs = lambs, errorKey = null)
    }

    fun updateLamb(index: Int, transform: (LambDraftUi) -> LambDraftUi) = _state.update {
        it.copy(lambs = it.lambs.mapIndexed { i, draft -> if (i == index) transform(draft) else draft }, errorKey = null)
    }

    /** Issue non vivante : aucun soin néonatal n'a de sens (normalisation immédiate). */
    fun setOutcome(index: Int, outcome: LambOutcome) = updateLamb(index) { ui ->
        if (outcome == LambOutcome.LIVE) ui.copy(outcome = outcome)
        else ui.copy(
            outcome = outcome, vitality = null, colostrumReceived = null,
            adoption = false, fosterMotherId = null, artificialRearing = false,
        )
    }

    fun setAdoption(index: Int, enabled: Boolean) = updateLamb(index) {
        it.copy(adoption = enabled, fosterMotherId = if (enabled) it.fosterMotherId else null)
    }

    fun clearError() = _state.update { it.copy(errorKey = null) }

    fun submit() {
        val current = _state.value
        if (current.saving || current.saved) return
        val motherId = current.motherId
        if (motherId == null) { _state.update { it.copy(errorKey = "error_animal_not_found") }; return }
        if (current.lambs.isEmpty()) { _state.update { it.copy(errorKey = "error_lambs_required") }; return }

        val drafts = mutableListOf<LambDraft>()
        current.lambs.forEach { ui ->
            val weight = ui.weightText.trim().replace(',', '.').toDoubleOrNull()
            if (ui.weightText.isNotBlank() && (weight == null || weight <= 0.0)) {
                _state.update { it.copy(errorKey = "error_weight_positive") }
                return
            }
            LambingCareLogic.fosterError(ui, motherId)?.let { key ->
                _state.update { it.copy(errorKey = key) }
                return
            }
            drafts += LambingCareLogic.toDraft(ui, weight)
        }

        // LOT 1 — le père n'est plus perdu : déduit de la saillie, sinon saisi manuellement.
        val selected = current.matings.firstOrNull { it.id == current.matingId }
        val fatherId = selected?.ramId ?: current.fatherId

        viewModelScope.launch {
            _state.update { it.copy(saving = true, errorKey = null) }
            val draft = KindlingDraft(
                motherId = motherId,
                fatherId = fatherId,
                matingId = current.matingId,
                kindlingDate = current.date,
                ease = current.ease,
                notes = current.notes.trim().ifBlank { null },
                lambs = drafts,
            )
            when (val result = repository.recordKindling(draft)) {
                is AppResult.Success -> _state.update { it.copy(saving = false, saved = true) }
                is AppResult.Failure -> _state.update { it.copy(saving = false, errorKey = result.error.messageKey) }
            }
        }
    }

    companion object {
        const val MIN_LAMBS = 1
        const val MAX_LAMBS = 12
    }
}