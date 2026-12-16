package com.ovigest.feature.growth

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ovigest.core.common.id.newUuid
import com.ovigest.core.common.result.AppResult
import com.ovigest.core.common.time.AppClock
import com.ovigest.core.domain.model.Animal
import com.ovigest.core.domain.model.BodyConditionScore
import com.ovigest.core.domain.model.Breed
import com.ovigest.core.domain.model.FeedDistribution
import com.ovigest.core.domain.model.FeedStock
import com.ovigest.core.domain.model.Feedstuff
import com.ovigest.core.domain.model.GrowthTarget
import com.ovigest.core.domain.model.LifeStatus
import com.ovigest.core.domain.model.Lot
import com.ovigest.core.domain.model.PregnancyCheck
import com.ovigest.core.domain.model.Sex
import com.ovigest.core.domain.model.Weighing
import com.ovigest.core.domain.model.WeightKind
import com.ovigest.core.domain.model.WeightStage
import com.ovigest.core.domain.repository.AnimalFilter
import com.ovigest.core.domain.repository.BodyConditionRepository
import com.ovigest.core.domain.repository.BreedRepository
import com.ovigest.core.domain.repository.DashboardDomainRepository
import com.ovigest.core.domain.repository.FlockRepository
import com.ovigest.core.domain.repository.GrowthRepository
import com.ovigest.core.domain.repository.NutritionRepository
import com.ovigest.core.domain.repository.ReproductionRepository
import com.ovigest.core.domain.usecase.AddWeighingUseCase
import com.ovigest.core.zootech.BcsAnimalSnapshot
import com.ovigest.core.zootech.BcsGroupSummary
import com.ovigest.core.zootech.BodyConditionMetrics
import com.ovigest.core.zootech.GirthModel
import com.ovigest.core.zootech.GrowthMetrics
import com.ovigest.core.zootech.GrowthSummary
import com.ovigest.core.zootech.ValueKind
import com.ovigest.core.zootech.WeightEstimation
import com.ovigest.core.zootech.WeightPoint
import com.ovigest.core.zootech.ZootechResult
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
    // ---- LOT G4 : état corporel (NEC) ----
    val bcsHerd: BcsGroupSummary? = null,
    val bcsAnimalSnapshot: BcsAnimalSnapshot? = null,
    val bcsAnimalHistory: List<BodyConditionScore> = emptyList(),
    val bcsLotSummary: BcsGroupSummary? = null,
    val bcsSessionDate: LocalDate = LocalDate.now(),
    val bcsSessionExisting: Map<String, Double> = emptyMap(),
    val bcsSessionVersion: Int = 0,
    // ---- Retour utilisateur ----
    val busy: Boolean = false,
    val errorKey: String? = null,
    val messageKey: String? = null,
    val messageArgs: List<Any> = emptyList(),
)

/**
 * LOT G5 — état de la barymétrie (flux ADDITIF, séparé de l'état principal).
 * [model] : modèle documenté choisi (défaut moteur FAT_TAILED) ; [calibrationFactor]
 * borné par le moteur (1,0 = non étalonné) ; [calibrated] = un étalonnage daté existe.
 * [lastMeasuredKg]/[lastMeasuredDate] : dernière pesée MESURÉE de l'animal sélectionné
 * (repère honnête pour l'étalonnage, jamais une estimation).
 */
data class BarymetryUiState(
    val model: GirthModel = GirthModel.FAT_TAILED,
    val calibrationFactor: Double = 1.0,
    val calibrationDate: LocalDate? = null,
    val calibrationRefKg: Double? = null,
    val calibrationGirthCm: Double? = null,
    val lastMeasuredKg: Double? = null,
    val lastMeasuredDate: LocalDate? = null,
) {
    val calibrated: Boolean get() = calibrationDate != null
}

/**
 * LOT G1/G2/G3 — ViewModel Croissance.
 *
 * 1. Quatre onglets : Animal (historique conservé), Lot (session + pilotage), État corporel
 *    (G4), Objectifs (CRUD).
 * 2. Sélections animal/lot persistées via SavedStateHandle (survit à la mort du process).
 * 3. Pesées lues via DashboardDomainRepository.observeAllWeighings (lecture existante,
 *    sans limite, même source que le tableau de bord) puis filtrées : une seule source,
 *    des statistiques exactes, aucun flux par animal à multiplier.
 * 4. Session de lot : une écriture transactionnelle PAR animal via AddWeighingUseCase
 *    (changelog + tombstone individuels) ; échec partiel honnête et relançable (pattern saveSession).
 * 5. Éditions (G3) via GrowthRepository.saveWeighing / saveTarget / deleteTarget.
 *
 * LOT G4 (additif, aucune signature existante modifiée) :
 *  - NEC lues via BodyConditionRepository.observeAllScores (UNE seule lecture, même pattern
 *    que les pesées) puis filtrées en mémoire : troupeau, animal sélectionné, lot sélectionné ;
 *  - cibles par stade via le moteur pur BodyConditionMetrics ; fin de gestation dérivée des
 *    diagnostics positifs réels (observeUpcomingKindlings, fenêtre ≤ 42 j, même convention
 *    que le calculateur de besoins Nutrition) ;
 *  - saisie individuelle + session de lot (une écriture transactionnelle PAR animal, échec
 *    partiel honnête et relançable), édition et suppression logique via BodyConditionRepository.
 *
 * LOT G5 (additif, aucune signature existante modifiée) :
 *  - flux `barymetry` : modèle + étalonnage persistés LOCALEMENT (GrowthPreferences,
 *    pattern LambingPreferences) + dernière pesée mesurée de l'animal sélectionné ;
 *  - étalonnage gardé par le moteur pur WeightEstimation (facteur borné 0,70–1,40,
 *    plage de PT validée par modèle, jamais d'extrapolation) ;
 *  - saveEstimatedWeighing : MÊME pipeline d'écriture que les pesées manuelles
 *    (AddWeighingUseCase : validation + changelog + événement), kind ESTIMATED forcé,
 *    note de traçabilité fournie par l'UI. Aucune duplication du chemin d'écriture.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class GrowthViewModel @Inject constructor(
    private val savedStateHandle: SavedStateHandle,
    private val growthRepository: GrowthRepository,
    private val flockRepository: FlockRepository,
    private val bodyConditionRepository: BodyConditionRepository,
    private val reproductionRepository: ReproductionRepository,
    breedRepository: BreedRepository,
    nutritionRepository: NutritionRepository,
    domainRepository: DashboardDomainRepository,
    private val addWeighingUseCase: AddWeighingUseCase,
    private val preferences: GrowthPreferences,
    private val clock: AppClock,
) : ViewModel() {

    private val initToday = LocalDate.ofInstant(clock.now(), ZoneId.systemDefault())
    private val selectedAnimal = savedStateHandle.getStateFlow<String?>(KEY_ANIMAL, null)
    private val selectedLot = savedStateHandle.getStateFlow<String?>(KEY_LOT, null)
    private val sessionDate = MutableStateFlow(initToday)
    private val sessionStage = MutableStateFlow(WeightStage.GROWTH)
    private val sessionKind = MutableStateFlow(WeightKind.MEASURED)

    private data class Local(
        val busy: Boolean = false,
        val errorKey: String? = null,
        val messageKey: String? = null,
        val messageArgs: List<Any> = emptyList(),
        val sessionVersion: Int = 0,
        val bcsSessionDate: LocalDate,
        val bcsSessionVersion: Int = 0,
    )
    private val local = MutableStateFlow(Local(bcsSessionDate = initToday))

    private val lotAnimals = selectedLot.flatMapLatest { id ->
        if (id == null) flowOf(emptyList())
        else flockRepository.observeAnimals(AnimalFilter(lotId = id, lifeStatus = LifeStatus.ALIVE))
    }
    private val allWeighings = domainRepository.observeAllWeighings()
    private val allTargets = growthRepository.observeAllTargets()

    // ---- LOT G4 : NEC (une seule lecture) + fin de gestation (diagnostics positifs réels) ----
    private val allBcsScores = bodyConditionRepository.observeAllScores()
    // Bornes fixées à l'initialisation (pattern ProductionViewModel) : une borne ANCIENNE est
    // conservatrice (elle inclut plus de diagnostics, jamais moins) ; le filtre ≤ 42 j est
    // réappliqué à CHAQUE émission avec le jour courant (fraîcheur du stade).
    private val upcomingKindlings = reproductionRepository.observeUpcomingKindlings(initToday, initToday.plusDays(LATE_GESTATION_DAYS))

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
        val bcsScores: List<BodyConditionScore>,
        val upcoming: List<PregnancyCheck>,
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
        combine(allWeighings, allTargets, lotAnimals, allBcsScores, upcomingKindlings) { weighings, targets, members, bcs, upcoming ->
            GrowthData(weighings, targets, members, bcs, upcoming)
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

        // ---- LOT G4 : état corporel (NEC) ----
        val aliveAnimals = refs.animals.filter { it.deletedAt == null && it.lifeStatus == LifeStatus.ALIVE }
        val lateGestationIds = data.upcoming
            .filter { check ->
                check.deletedAt == null &&
                    check.expectedKindlingDate != null &&
                    !check.expectedKindlingDate!!.isBefore(today) &&
                    !check.expectedKindlingDate!!.isAfter(today.plusDays(LATE_GESTATION_DAYS))
            }
            .mapNotNull { it.animalId }
            .toSet()
        val bcsHerd = BodyConditionMetrics.summarize(aliveAnimals, data.bcsScores, today, lateGestationIds)
        val animalBcs = data.bcsScores.filter { it.animalId == selection.animalId }
        val bcsAnimalSnapshot = animal?.let {
            BodyConditionMetrics.animalSnapshot(it, animalBcs, today, it.id in lateGestationIds)
        }
        val bcsAnimalHistory = animalBcs
            .filter { it.deletedAt == null }
            .sortedWith(compareByDescending<BodyConditionScore> { it.scoreDate }.thenByDescending { it.createdAt }.thenByDescending { it.id })
        val lotBcs = data.bcsScores.filter { it.animalId in memberIds }
        val bcsLotSummary = if (selection.lotId != null)
            BodyConditionMetrics.summarize(data.lotAnimals, lotBcs, today, lateGestationIds) else null
        val bcsSessionExisting = BodyConditionLogic.recordedByAnimal(lotBcs, loc.bcsSessionDate)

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
            bcsHerd = bcsHerd,
            bcsAnimalSnapshot = bcsAnimalSnapshot,
            bcsAnimalHistory = bcsAnimalHistory,
            bcsLotSummary = bcsLotSummary,
            bcsSessionDate = loc.bcsSessionDate,
            bcsSessionExisting = bcsSessionExisting,
            bcsSessionVersion = loc.bcsSessionVersion,
            busy = loc.busy, errorKey = loc.errorKey,
            messageKey = loc.messageKey, messageArgs = loc.messageArgs,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), GrowthUiState())

    // ==================== LOT G5 : barymétrie (additif) ====================

    /**
     * Flux barymétrie : préférences locales + dernière pesée MESURÉE de l'animal
     * sélectionné. Résolution défensive (pattern EconomicsViewModel.planning) :
     * modèle inconnu → défaut moteur ; facteur corrompu/hors bornes → 1,0 ;
     * date ISO invalide → null. Aucune valeur inventée n'est jamais appliquée.
     */
    val barymetry: StateFlow<BarymetryUiState> = combine(
        preferences.snapshot,
        selectedAnimal,
        allWeighings,
    ) { snap, animalId, weighings ->
        val model = snap.girthModel
            ?.let { name -> runCatching { GirthModel.valueOf(name) }.getOrNull() }
            ?: GirthModel.FAT_TAILED
        val factor = snap.calibrationFactor?.takeIf {
            it.isFinite() &&
                it >= WeightEstimation.MIN_CALIBRATION_FACTOR &&
                it <= WeightEstimation.MAX_CALIBRATION_FACTOR
        } ?: 1.0
        val calibrationDate = snap.calibrationDateIso
            ?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        val lastMeasured = weighings
            .filter {
                it.deletedAt == null && it.animalId == animalId &&
                    it.kind == WeightKind.MEASURED && it.weightKg > 0.0
            }
            .sortedWith(compareBy({ it.weighingDate }, { it.createdAt }))
            .lastOrNull()
        BarymetryUiState(
            model = model,
            calibrationFactor = factor,
            calibrationDate = calibrationDate,
            calibrationRefKg = snap.calibrationRefKg?.takeIf { it.isFinite() && it > 0.0 },
            calibrationGirthCm = snap.calibrationGirthCm?.takeIf { it.isFinite() && it > 0.0 },
            lastMeasuredKg = lastMeasured?.weightKg,
            lastMeasuredDate = lastMeasured?.weighingDate,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), BarymetryUiState())

    /** Choix du modèle documenté (persisté localement, applicable aux prochaines estimations). */
    fun setGirthModel(model: GirthModel) {
        viewModelScope.launch { preferences.setGirthModel(model.name) }
    }

    /**
     * Étalonnage : facteur = poids réel / estimation BRUTE du modèle courant.
     * Gardes PRÉCISES : PT invalide → erreur de saisie ; PT hors plage validée →
     * erreur de plage ; facteur hors [0,70 ; 1,40] → erreur d'étalonnage (le moteur
     * refuse, rien n'est persisté). La référence (kg, cm, date) est tracée.
     */
    fun calibrateBarymetry(girthText: String, measuredText: String) {
        val girth = BarymetryLogic.parseGirth(girthText)
        if (girth == null) { fail("growth_error_girth_invalid"); return }
        val measured = BarymetryLogic.parseMeasuredWeight(measuredText)
        if (measured == null) { fail("error_weight_positive"); return }
        val model = barymetry.value.model
        if (girth < model.minGirthCm || girth > model.maxGirthCm) { fail("growth_error_girth_range"); return }
        val result = WeightEstimation.calibrationFactor(measured, girth, model)
        if (result !is ZootechResult.Calculated) { fail("growth_error_calibration_range"); return }
        val factor = result.value
        viewModelScope.launch {
            val day = LocalDate.ofInstant(clock.now(), ZoneId.systemDefault())
            preferences.setCalibration(factor, day.toString(), measured, girth)
            local.update { it.copy(messageKey = "growth_barymetry_calibrated", messageArgs = emptyList()) }
        }
    }

    /** Retour au modèle source non étalonné (le choix du modèle est conservé). */
    fun resetBarymetryCalibration() {
        viewModelScope.launch {
            preferences.clearCalibration()
            local.update { it.copy(messageKey = "growth_barymetry_calibration_reset", messageArgs = emptyList()) }
        }
    }

    /**
     * Enregistrement d'une pesée ESTIMÉE (barymétrie) : MÊME use case transactionnel
     * que les pesées manuelles (validation + changelog + événement), kind ESTIMATED
     * forcé, note de traçabilité (méthode + PT + modèle) fournie par l'UI.
     * Poids déjà arrondi au 0,1 kg par BarymetryLogic (précision honnête du modèle).
     */
    fun saveEstimatedWeighing(date: LocalDate, weightKg: Double, stage: WeightStage, notes: String) {
        val animalId = selectedAnimal.value
        if (animalId == null) { fail("error_weighing_target"); return }
        val today = LocalDate.ofInstant(clock.now(), ZoneId.systemDefault())
        if (date.isAfter(today)) { fail("error_date_future"); return }
        if (!weightKg.isFinite() || weightKg <= 0.0) { fail("error_weight_positive"); return }
        viewModelScope.launch {
            val now = clock.now()
            when (val result = addWeighingUseCase(
                Weighing(newUuid(), animalId, null, date, weightKg, WeightKind.ESTIMATED, stage, notes.trim().ifBlank { null }, now, now, null),
            )) {
                is AppResult.Failure -> fail(result.error.messageKey)
                is AppResult.Success -> local.update { it.copy(messageKey = "growth_barymetry_saved", messageArgs = emptyList()) }
            }
        }
    }

    // ==================== Sélections & session ====================
    fun select(id: String?) { savedStateHandle[KEY_ANIMAL] = id }
    fun selectLot(id: String?) { savedStateHandle[KEY_LOT] = id }
    fun setSessionDate(date: LocalDate) { sessionDate.value = date }
    fun setSessionStage(stage: WeightStage) { sessionStage.value = stage }
    fun setSessionKind(kind: WeightKind) { sessionKind.value = kind }
    fun setBcsSessionDate(date: LocalDate) { local.update { it.copy(bcsSessionDate = date) } }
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

    // ==================== LOT G4 : état corporel (NEC) ====================

    /** Écriture NEC avec message de succès (même garde d'erreur que launchResult). */
    private fun launchBcsResult(messageKey: String, block: suspend () -> AppResult<*>) {
        viewModelScope.launch {
            when (val result = block()) {
                is AppResult.Failure -> fail(result.error.messageKey)
                is AppResult.Success -> local.update { it.copy(messageKey = messageKey, messageArgs = emptyList()) }
            }
        }
    }

    /** Note individuelle sur l'animal sélectionné (lot de l'animal tracé si renseigné). */
    fun addBcs(date: LocalDate, scoreText: String, notes: String) {
        val animalId = selectedAnimal.value
        if (animalId == null) { fail("growth_error_bcs_no_animal"); return }
        val today = LocalDate.ofInstant(clock.now(), ZoneId.systemDefault())
        if (date.isAfter(today)) { fail("error_date_future"); return }
        val score = BodyConditionLogic.parseScore(scoreText)
        if (score == null) { fail("growth_error_bcs_invalid"); return }
        launchBcsResult("growth_bcs_saved") {
            val now = clock.now()
            val animal = flockRepository.getAnimal(animalId)
            bodyConditionRepository.addScore(
                BodyConditionScore(
                    id = newUuid(), animalId = animalId, lotId = animal?.lotId,
                    scoreDate = date, score = score, notes = notes.trim().ifBlank { null },
                    createdAt = now, updatedAt = now, deletedAt = null,
                ),
            )
        }
    }

    /** G4 — édition : upsert (createdAt préservé côté repository, changelog UPDATE). */
    fun saveBcs(existing: BodyConditionScore, date: LocalDate, scoreText: String, notes: String) {
        val today = LocalDate.ofInstant(clock.now(), ZoneId.systemDefault())
        if (date.isAfter(today)) { fail("error_date_future"); return }
        val score = BodyConditionLogic.parseScore(scoreText)
        if (score == null) { fail("growth_error_bcs_invalid"); return }
        launchBcsResult("growth_bcs_saved") {
            bodyConditionRepository.saveScore(
                existing.copy(scoreDate = date, score = score, notes = notes.trim().ifBlank { null }),
            )
        }
    }

    fun deleteBcs(id: String) = launchResult { bodyConditionRepository.deleteScore(id) }

    /**
     * Session de notation du lot : une écriture transactionnelle PAR animal (gardes + changelog
     * + événement côté repository). Échec partiel honnête et relançable (pattern saveSession) :
     * les notes enregistrées restent valides, le message affiche le compte réel.
     */
    fun saveBcsSession(inputs: Map<String, String>) {
        if (local.value.busy) return
        val lotId = selectedLot.value
        if (lotId == null) { fail("growth_error_no_lot"); return }
        val date = local.value.bcsSessionDate
        val today = LocalDate.ofInstant(clock.now(), ZoneId.systemDefault())
        if (date.isAfter(today)) { fail("error_date_future"); return }
        val draft = BodyConditionLogic.buildDraft(inputs)
        if (draft.invalidAnimalIds.isNotEmpty()) { fail("growth_error_bcs_session_invalid"); return }
        if (draft.scoresByAnimal.isEmpty()) { fail("growth_error_bcs_session_empty"); return }
        viewModelScope.launch {
            local.update { it.copy(busy = true, errorKey = null, messageKey = null) }
            var saved = 0
            try {
                draft.scoresByAnimal.forEach { (animalId, score) ->
                    val now = clock.now()
                    val result = bodyConditionRepository.addScore(
                        BodyConditionScore(
                            id = newUuid(), animalId = animalId, lotId = lotId,
                            scoreDate = date, score = score, notes = null,
                            createdAt = now, updatedAt = now, deletedAt = null,
                        ),
                    )
                    if (result is AppResult.Failure) {
                        local.update {
                            it.copy(
                                errorKey = result.error.messageKey,
                                messageKey = "growth_bcs_session_saved",
                                messageArgs = listOf(saved),
                            )
                        }
                        return@launch
                    }
                    saved++
                }
                local.update {
                    it.copy(
                        messageKey = "growth_bcs_session_saved",
                        messageArgs = listOf(saved),
                        bcsSessionVersion = it.bcsSessionVersion + 1,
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

        /** Fin de gestation = 6 dernières semaines avant mise bas (même convention que Nutrition). */
        const val LATE_GESTATION_DAYS = 42L
    }
}