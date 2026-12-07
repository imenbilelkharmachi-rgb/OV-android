package com.ovigest.feature.growth

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ovigest.core.common.id.newUuid
import com.ovigest.core.common.result.AppResult
import com.ovigest.core.common.time.AppClock
import com.ovigest.core.domain.model.Animal
import com.ovigest.core.domain.model.Breed
import com.ovigest.core.domain.model.FeedDistribution
import com.ovigest.core.domain.model.FeedStock
import com.ovigest.core.domain.model.Feedstuff
import com.ovigest.core.domain.model.GrowthTarget
import com.ovigest.core.domain.model.LifeStatus
import com.ovigest.core.domain.model.Lot
import com.ovigest.core.domain.model.Sex
import com.ovigest.core.domain.model.Weighing
import com.ovigest.core.domain.model.WeightKind
import com.ovigest.core.domain.model.WeightStage
import com.ovigest.core.domain.repository.AnimalFilter
import com.ovigest.core.domain.repository.BreedRepository
import com.ovigest.core.domain.repository.DashboardDomainRepository
import com.ovigest.core.domain.repository.FlockRepository
import com.ovigest.core.domain.repository.GrowthRepository
import com.ovigest.core.domain.repository.NutritionRepository
import com.ovigest.core.domain.usecase.AddWeighingUseCase
import com.ovigest.core.zootech.GrowthMetrics
import com.ovigest.core.zootech.GrowthSummary
import com.ovigest.core.zootech.ValueKind
import com.ovigest.core.zootech.WeightPoint
import com.ovigest.core.zootech.toWeightPoint
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import javax.inject.Inject

data class GrowthUiState(
    val today: LocalDate = LocalDate.now(),
    // ---- Onglet Animal ----
    val animals: List<Animal> = emptyList(),
    val codes: Map<String, String> = emptyMap(),
    val selectedId: String? = null,
    val animal: Animal? = null,
    val weighings: List<Weighing> = emptyList(),
    val summary: GrowthSummary = GrowthSummary(),
    val commercialTargetKg: Double = GrowthMetrics.DEFAULT_COMMERCIAL_WEIGHT_KG,
    val commercialTargetIsDefault: Boolean = true,
    val targets: List<GrowthTarget> = emptyList(),
    val targetProgress: TargetProgress? = null,
    val requiredGmqKgPerDay: Double? = null,
    val requiredGmqTargetDate: LocalDate? = null,
    val targetCurve: List<WeightPoint> = emptyList(),
    val stageMarkers: List<WeightPoint> = emptyList(),
    val breeds: List<Breed> = emptyList(),
    // ---- Onglet Lot ----
    val lots: List<Lot> = emptyList(),
    val selectedLotId: String? = null,
    val lot: Lot? = null,
    val lotAnimals: List<Animal> = emptyList(),
    val lotSummary: LotSummary? = null,
    val lotFcr: LotFcr? = null,
    // ---- Onglet Objectifs ----
    val allTargets: List<GrowthTarget> = emptyList(),
    // ---- Session de lot ----
    val sessionDate: LocalDate = LocalDate.now(),
    val sessionStage: WeightStage = WeightStage.GROWTH,
    val sessionKind: WeightKind = WeightKind.MEASURED,
    val sessionExisting: Map<String, Double> = emptyMap(),
    val sessionVersion: Int = 0,
    // ---- Retour utilisateur ----
    val busy: Boolean = false,
    val errorKey: String? = null,
    val messageKey: String? = null,
    val messageArgs: List<Any> = emptyList(),
)

/**
 * LOT G1/G2/G3 — ViewModel Croissance.
 *
 * 1. Trois onglets : Animal (historique conservé), Lot (session + pilotage), Objectifs (CRUD).
 * 2. Sélections animal/lot persistées via SavedStateHandle (survit à la mort du process).
 * 3. Pesées lues via DashboardDomainRepository.observeAllWeighings (lecture existante,
 *    sans limite, même source que le tableau de bord) puis filtrées : une seule source,
 *    des statistiques exactes, aucun flux par animal à multiplier.
 * 4. Session de lot : une écriture transactionnelle PAR animal via AddWeighingUseCase
 *    (changelog + tombstone individuels) ; échec partiel honnête et relançable (pattern saveSession).
 * 5. Éditions (G3) via GrowthRepository.saveWeighing / saveTarget / deleteTarget.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class GrowthViewModel @Inject constructor(
    private val savedStateHandle: SavedStateHandle,
    private val growthRepository: GrowthRepository,
    private val flockRepository: FlockRepository,
    breedRepository: BreedRepository,
    nutritionRepository: NutritionRepository,
    domainRepository: DashboardDomainRepository,
    private val addWeighingUseCase: AddWeighingUseCase,
    private val clock: AppClock,
) : ViewModel() {

    private val selectedAnimal = savedStateHandle.getStateFlow<String?>(KEY_ANIMAL, null)
    private val selectedLot = savedStateHandle.getStateFlow<String?>(KEY_LOT, null)
    private val sessionDate = MutableStateFlow(LocalDate.ofInstant(clock.now(), ZoneId.systemDefault()))
    private val sessionStage = MutableStateFlow(WeightStage.GROWTH)
    private val sessionKind = MutableStateFlow(WeightKind.MEASURED)

    private data class Local(
        val busy: Boolean = false,
        val errorKey: String? = null,
        val messageKey: String? = null,
        val messageArgs: List<Any> = emptyList(),
        val sessionVersion: Int = 0,
    )
    private val local = MutableStateFlow(Local())

    private val lotAnimals = selectedLot.flatMapLatest { id ->
        if (id == null) flowOf(emptyList())
        else flockRepository.observeAnimals(AnimalFilter(lotId = id, lifeStatus = LifeStatus.ALIVE))
    }
    private val allWeighings = domainRepository.observeAllWeighings()
    private val allTargets = growthRepository.observeAllTargets()

    private data class Refs(
        val animals: List<Animal>,
        val codes: Map<String, String>,
        val lots: List<Lot>,
        val breeds: List<Breed>,
    )
    private data class GrowthData(
        val weighings: List<Weighing>,
        val targets: List<GrowthTarget>,
        val lotAnimals: List<Animal>,
    )
    private data class NutritionData(
        val distributions: List<FeedDistribution>,
        val stocks: List<FeedStock>,
        val feedstuffs: List<Feedstuff>,
    )
    private data class Selection(
        val animalId: String?,
        val lotId: String?,
        val sessionDate: LocalDate,
        val sessionStage: WeightStage,
        val sessionKind: WeightKind,
    )

    val state: StateFlow<GrowthUiState> = combine(
        combine(
            flockRepository.observeAnimals(),
            flockRepository.observePedigreeLinks(),
            flockRepository.observeLots(),
            breedRepository.observeBreeds(),
        ) { animals, links, lots, breeds ->
            Refs(animals, links.associate { it.id to it.code }, lots, breeds)
        },
        combine(allWeighings, allTargets, lotAnimals) { weighings, targets, members ->
            GrowthData(weighings, targets, members)
        },
        combine(
            nutritionRepository.observeDistributions(),
            nutritionRepository.observeStocks(),
            nutritionRepository.observeFeedstuffs(),
        ) { distributions, stocks, feedstuffs -> NutritionData(distributions, stocks, feedstuffs) },
        combine(selectedAnimal, selectedLot, sessionDate, sessionStage, sessionKind) { animalId, lotId, date, stage, kind ->
            Selection(animalId, lotId, date, stage, kind)
        },
        local,
    ) { refs, data, nutrition, selection, loc ->
        val today = LocalDate.ofInstant(clock.now(), ZoneId.systemDefault())

        // ---- Animal ----
        val animal = refs.animals.firstOrNull { it.id == selection.animalId }
        val animalWeighings = data.weighings.filter { it.animalId != null && it.animalId == selection.animalId }
        val applicable = if (animal == null) emptyList()
        else GrowthAnalytics.applicableTargets(data.targets, animal.breedId, animal.sex)
        val userTarget = GrowthAnalytics.commercialTargetKg(applicable)
        val commercialTarget = userTarget ?: GrowthMetrics.DEFAULT_COMMERCIAL_WEIGHT_KG
        val ordered = animalWeighings.filter { it.weightKg > 0.0 }
            .groupBy { it.weighingDate }.toSortedMap().values.map { it.last() }
        val latest = ordered.lastOrNull()
        val birth = animal?.birthDate
        val ageAtWeighing = if (birth != null && latest != null)
            ChronoUnit.DAYS.between(birth, latest.weighingDate).toInt() else null
        val progress = GrowthAnalytics.targetProgress(ageAtWeighing, latest?.weightKg, applicable)
        val maxTarget = applicable.maxByOrNull { it.ageDays }
        val requiredDate = if (birth != null && maxTarget != null)
            birth.plusDays(maxTarget.ageDays.toLong()) else null
        val requiredGmq = if (latest != null && maxTarget != null && requiredDate != null)
            GrowthAnalytics.requiredGmqKgPerDay(
                latest.weightKg, maxTarget.targetWeightKg,
                ChronoUnit.DAYS.between(latest.weighingDate, requiredDate).toInt(),
            ) else null
        val targetCurve = if (birth != null) {
            applicable.sortedBy { it.ageDays }.distinctBy { it.ageDays }
                .map { WeightPoint(birth.plusDays(it.ageDays.toLong()), it.targetWeightKg, ValueKind.CALCULATED) }
        } else emptyList()

        // ---- Lot ----
        val lot = refs.lots.firstOrNull { it.id == selection.lotId }
        val memberIds = data.lotAnimals.map { it.id }.toSet()
        val lotWeighings = data.weighings.filter { it.animalId != null && it.animalId in memberIds }
        val lotSummary = if (selection.lotId != null)
            GrowthAnalytics.lotSummary(data.lotAnimals, lotWeighings, data.targets, today) else null
        val lotFcr = if (selection.lotId != null)
            GrowthAnalytics.lotFeedConversion(
                lotWeighings,
                nutrition.distributions.filter { it.lotId == selection.lotId },
                nutrition.stocks,
                nutrition.feedstuffs,
            ) else null

        GrowthUiState(
            today = today,
            animals = refs.animals, codes = refs.codes, breeds = refs.breeds, lots = refs.lots,
            selectedId = animal?.id, animal = animal,
            weighings = animalWeighings,
            summary = GrowthMetrics.summarize(
                animalWeighings.map { it.toWeightPoint() },
                commercialTargetKg = commercialTarget,
            ),
            commercialTargetKg = commercialTarget,
            commercialTargetIsDefault = userTarget == null,
            targets = applicable,
            targetProgress = progress,
            requiredGmqKgPerDay = requiredGmq,
            requiredGmqTargetDate = requiredDate,
            targetCurve = targetCurve,
            stageMarkers = animalWeighings
                .filter { it.stage == WeightStage.BIRTH || it.stage == WeightStage.WEANING }
                .map { it.toWeightPoint() },
            selectedLotId = lot?.id, lot = lot, lotAnimals = data.lotAnimals,
            lotSummary = lotSummary, lotFcr = lotFcr,
            allTargets = data.targets,
            sessionDate = selection.sessionDate,
            sessionStage = selection.sessionStage,
            sessionKind = selection.sessionKind,
            sessionExisting = GrowthSessionLogic.recordedByAnimal(lotWeighings, selection.sessionDate),
            sessionVersion = loc.sessionVersion,
            busy = loc.busy, errorKey = loc.errorKey,
            messageKey = loc.messageKey, messageArgs = loc.messageArgs,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), GrowthUiState())

    // ==================== Sélections & session ====================
    fun select(id: String?) { savedStateHandle[KEY_ANIMAL] = id }
    fun selectLot(id: String?) { savedStateHandle[KEY_LOT] = id }
    fun setSessionDate(date: LocalDate) { sessionDate.value = date }
    fun setSessionStage(stage: WeightStage) { sessionStage.value = stage }
    fun setSessionKind(kind: WeightKind) { sessionKind.value = kind }
    fun clearError() { local.update { it.copy(errorKey = null) } }
    fun clearMessage() { local.update { it.copy(messageKey = null, messageArgs = emptyList()) } }

    private fun fail(key: String) { local.update { it.copy(errorKey = key, busy = false) } }
    private fun launchResult(block: suspend () -> AppResult<*>) {
        viewModelScope.launch {
            val result = block()
            if (result is AppResult.Failure) fail(result.error.messageKey)
        }
    }

    // ==================== Pesées individuelles ====================
    fun addWeighing(date: LocalDate, weightText: String, kind: WeightKind, stage: WeightStage, notes: String) {
        val animalId = selectedAnimal.value
        if (animalId == null) { fail("error_weighing_target"); return }
        val weight = GrowthSessionLogic.parseWeight(weightText)
        if (weight == null) { fail("error_weight_positive"); return }
        launchResult {
            val now = clock.now()
            addWeighingUseCase(
                Weighing(newUuid(), animalId, null, date, weight, kind, stage, notes.trim().ifBlank { null }, now, now, null),
            )
        }
    }

    /** G3 — édition : upsert via le repository (createdAt préservé, changelog UPDATE). */
    fun saveWeighing(existing: Weighing, date: LocalDate, weightText: String, kind: WeightKind, stage: WeightStage, notes: String) {
        val today = LocalDate.ofInstant(clock.now(), ZoneId.systemDefault())
        if (date.isAfter(today)) { fail("error_date_future"); return }
        val weight = GrowthSessionLogic.parseWeight(weightText)
        if (weight == null) { fail("error_weight_positive"); return }
        launchResult {
            growthRepository.saveWeighing(
                existing.copy(
                    weighingDate = date, weightKg = weight, kind = kind, stage = stage,
                    notes = notes.trim().ifBlank { null },
                ),
            )
        }
    }

    fun deleteWeighing(id: String) = launchResult { growthRepository.deleteWeighing(id) }

    // ==================== Objectifs (G3) ====================
    fun addTarget(ageText: String, weightText: String, breedId: String?, sex: Sex?) {
        val age = ageText.trim().toIntOrNull()
        val weight = GrowthSessionLogic.parseWeight(weightText)
        if (age == null || age < 0 || weight == null) { fail("error_target_invalid"); return }
        launchResult {
            val now = clock.now()
            growthRepository.addTarget(GrowthTarget(newUuid(), breedId, sex, age, weight, null, now, now, null))
        }
    }

    fun saveTarget(existing: GrowthTarget, ageText: String, weightText: String, breedId: String?, sex: Sex?) {
        val age = ageText.trim().toIntOrNull()
        val weight = GrowthSessionLogic.parseWeight(weightText)
        if (age == null || age < 0 || weight == null) { fail("error_target_invalid"); return }
        launchResult {
            growthRepository.saveTarget(
                existing.copy(breedId = breedId, sex = sex, ageDays = age, targetWeightKg = weight),
            )
        }
    }

    fun deleteTarget(id: String) = launchResult { growthRepository.deleteTarget(id) }

    // ==================== Session de lot (G1) ====================
    /**
     * Une écriture transactionnelle PAR animal (AddWeighingUseCase : validation + changelog
     * + événement). Échec partiel : les pesées enregistrées restent valides, le message
     * affiche le compte réel, l'opération est relançable (pattern ProductionViewModel.saveSession).
     */
    fun saveSession(inputs: Map<String, String>) {
        if (local.value.busy) return
        val lotId = selectedLot.value
        if (lotId == null) { fail("growth_error_no_lot"); return }
        val date = sessionDate.value
        val today = LocalDate.ofInstant(clock.now(), ZoneId.systemDefault())
        if (date.isAfter(today)) { fail("error_date_future"); return }
        val draft = GrowthSessionLogic.buildDraft(inputs)
        if (draft.invalidAnimalIds.isNotEmpty()) { fail("growth_error_session_invalid"); return }
        if (draft.weightsByAnimal.isEmpty()) { fail("growth_error_session_empty"); return }
        val stage = sessionStage.value
        val kind = sessionKind.value
        viewModelScope.launch {
            local.update { it.copy(busy = true, errorKey = null, messageKey = null) }
            var saved = 0
            try {
                draft.weightsByAnimal.forEach { (animalId, kg) ->
                    val now = clock.now()
                    val result = addWeighingUseCase(
                        Weighing(newUuid(), animalId, lotId, date, kg, kind, stage, null, now, now, null),
                    )
                    if (result is AppResult.Failure) {
                        local.update {
                            it.copy(
                                errorKey = result.error.messageKey,
                                messageKey = "growth_session_saved",
                                messageArgs = listOf(saved),
                            )
                        }
                        return@launch
                    }
                    saved++
                }
                local.update {
                    it.copy(
                        messageKey = "growth_session_saved",
                        messageArgs = listOf(saved),
                        sessionVersion = it.sessionVersion + 1,
                    )
                }
            } finally {
                local.update { it.copy(busy = false) }
            }
        }
    }

    private companion object {
        const val KEY_ANIMAL = "growth_selected_animal"
        const val KEY_LOT = "growth_selected_lot"
    }
}