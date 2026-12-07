package com.ovigest.feature.health

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ovigest.core.common.id.newUuid
import com.ovigest.core.common.time.AppClock
import com.ovigest.core.domain.model.AdministrationRoute
import com.ovigest.core.domain.model.Animal
import com.ovigest.core.domain.model.LifeStatus
import com.ovigest.core.domain.model.Lot
import com.ovigest.core.domain.model.Treatment
import com.ovigest.core.domain.repository.FlockRepository
import com.ovigest.core.domain.repository.HealthRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject

/** Formulaire de session : mêmes champs que la saisie unitaire existante. */
data class TreatmentSessionForm(
    val medicationId: String? = null,
    val name: String = "",
    val doseText: String = "",
    val unit: String = "",
    val route: AdministrationRoute? = null,
    val start: LocalDate,
    val durationText: String = "",
    val meatText: String = "",
    val milkText: String = "",
    val prescriber: String = "",
    val notes: String = "",
)

data class HealthSessionUiState(
    val busy: Boolean = false,
    val report: BatchReport? = null,
    val block: HealthSessionLogic.Block? = null,
)

/**
 * LOT H3 — ViewModel DÉDIÉ aux sessions par lot.
 *
 * Choix d'architecture : un ViewModel additif plutôt qu'une modification de HealthViewModel,
 * afin de ne toucher AUCUNE logique existante (zéro régression sur les 5 onglets historiques).
 * Il lit lui-même les référentiels via FlockRepository (méthodes vérifiées) et reçoit la liste
 * des soins existants depuis l'écran pour la déduplication.
 */
@HiltViewModel
class HealthSessionViewModel @Inject constructor(
    private val repository: HealthRepository,
    private val flockRepository: FlockRepository,
    private val clock: AppClock,
) : ViewModel() {

    data class Refs(
        val animals: List<Animal> = emptyList(),
        val codes: Map<String, String> = emptyMap(),
        val lots: List<Lot> = emptyList(),
    )

    val refs: StateFlow<Refs> = combine(
        flockRepository.observeAnimals(),
        flockRepository.observePedigreeLinks(),
        flockRepository.observeLots(),
    ) { animals, links, lots ->
        Refs(animals, links.associate { it.id to it.code }, lots)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), Refs())

    private val _session = MutableStateFlow(HealthSessionUiState())
    val session: StateFlow<HealthSessionUiState> = _session.asStateFlow()

    fun clearSession() {
        _session.value = HealthSessionUiState()
    }

    /**
     * Session de traitements par lot. Parsing identique à la saisie unitaire existante
     * (durée et délais d'attente entiers) ; les dates de fin sont calculées par le repository.
     */
    fun startTreatmentSession(lotId: String, existing: List<Treatment>, form: TreatmentSessionForm) {
        if (_session.value.busy) return

        val duration = form.durationText.trim().toIntOrNull()
        val meat = form.meatText.trim().toIntOrNull()
        val milk = form.milkText.trim().toIntOrNull()
        if (form.durationText.isNotBlank() && duration == null) {
            _session.update { it.copy(block = HealthSessionLogic.Block.INVALID_DURATION) }
            return
        }
        if ((form.meatText.isNotBlank() && meat == null) || (form.milkText.isNotBlank() && milk == null)) {
            _session.update { it.copy(block = HealthSessionLogic.Block.INVALID_WITHDRAWAL) }
            return
        }

        val now = clock.now()
        val today = now.atZone(ZoneId.systemDefault()).toLocalDate()
        val template = Treatment(
            newUuid(), "", null, form.medicationId, form.name.trim(),
            form.doseText.trim().replace(',', '.').toDoubleOrNull(),
            form.unit.trim().ifBlank { null },
            form.route, form.start, duration, meat, milk,
            null, null,
            form.prescriber.trim().ifBlank { null },
            null,
            form.notes.trim().ifBlank { null },
            now, now, null,
        )

        val block = HealthSessionLogic.validateTreatment(template, today)
        if (block != null) {
            _session.update { it.copy(block = block) }
            return
        }

        val members = refs.value.animals.filter { it.lotId == lotId }
        if (members.none { it.deletedAt == null && it.lifeStatus == LifeStatus.ALIVE }) {
            _session.update { it.copy(block = HealthSessionLogic.Block.NO_ANIMALS) }
            return
        }

        viewModelScope.launch {
            _session.update { it.copy(busy = true, block = null, report = null) }
            val report = runTreatmentSession(
                template = template,
                lotAnimals = members,
                existing = existing,
                now = clock.now(),
                newId = { newUuid() },
            ) { treatment -> repository.recordTreatment(treatment) }
            _session.update { it.copy(busy = false, report = report) }
        }
    }
}