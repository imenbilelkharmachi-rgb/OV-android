package com.ovigest.feature.genetics

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ovigest.core.common.concurrent.DefaultDispatcher
import com.ovigest.core.common.id.newUuid
import com.ovigest.core.common.result.AppResult
import com.ovigest.core.common.time.AppClock
import com.ovigest.core.domain.model.Animal
import com.ovigest.core.domain.model.Breed
import com.ovigest.core.domain.model.LifeStatus
import com.ovigest.core.domain.model.Lot
import com.ovigest.core.domain.model.PedigreeLink
import com.ovigest.core.domain.model.Sex
import com.ovigest.core.domain.repository.BreedRepository
import com.ovigest.core.domain.repository.FlockRepository
import com.ovigest.core.zootech.GeneticsMetrics
import com.ovigest.core.zootech.HerdGenetics
import com.ovigest.core.zootech.HerdGeneticsSummary
import com.ovigest.core.zootech.MatingPlan
import com.ovigest.core.zootech.MatingRiskAssessment
import com.ovigest.core.zootech.PedigreeAnimal
import com.ovigest.core.zootech.PedigreeIssue
import com.ovigest.core.zootech.SireRanking
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * État du module Génétique (LOT GÉNÉTIQUE 2).
 * Champs LOT 1 CONSERVÉS à l'identique (races, pedigree, couple, évaluation) ; champs additifs :
 * synthèse du troupeau, audit d'intégrité, classement de béliers, plan de lutte, complétude.
 */
data class GeneticsUiState(
    val breeds: List<Breed> = emptyList(),
    /** Nombre d'animaux actifs par race (information de gestion avant suppression). */
    val breedAnimalCounts: Map<String, Int> = emptyMap(),
    val pedigree: Map<String, PedigreeAnimal> = emptyMap(),
    /** Codes lisibles de TOUS les animaux (y compris supprimés logiquement : lignées intactes). */
    val codes: Map<String, String> = emptyMap(),
    val sires: List<Pair<String, String>> = emptyList(),
    val dams: List<Pair<String, String>> = emptyList(),
    val lots: List<Lot> = emptyList(),
    val selectedAnimalId: String? = null,
    /** F de Wright de l'animal sélectionné (calculé hors thread principal, null si indisponible). */
    val selectedAnimalInbreeding: Double? = null,
    /** Complétude du pedigree de l'animal sélectionné, par génération (1..3). */
    val selectedAnimalCompleteness: List<Double> = emptyList(),
    val sireId: String? = null,
    val damId: String? = null,
    val assessment: MatingRiskAssessment? = null,
    /** Béliers vivants classés pour la brebis sélectionnée (F attendu croissant). */
    val sireRanking: List<SireRanking> = emptyList(),
    val herd: HerdGeneticsSummary? = null,
    val auditIssues: List<PedigreeIssue> = emptyList(),
    val planLotId: String? = null,
    val planCapacity: Int? = null,
    val planExcludePregnant: Boolean = true,
    /** Nombre de brebis éligibles dans le périmètre courant du plan (aperçu avant calcul). */
    val planEweCount: Int = 0,
    val plan: MatingPlan? = null,
    val errorKey: String? = null,
)

/**
 * ViewModel Génétique.
 *
 * Performance : TOUTES les analyses (solveur de Wright sur le pedigree complet, synthèse
 * du troupeau, audit, classement, plan) sont calculées dans un flux [mapLatest] exécuté sur
 * [DefaultDispatcher] — jamais sur le thread principal — et la dernière demande annule la
 * précédente (pas d'engorgement quand Room émet en rafale).
 *
 * Fraîcheur : l'évaluation d'accouplement demandée est RECALCULÉE automatiquement quand la
 * généalogie change (plus d'instantané figé). Les écritures restent dans les repositories
 * (transaction + changelog + tombstones) : aucune régression de synchronisation.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class GeneticsViewModel @Inject constructor(
    private val breedRepository: BreedRepository,
    flockRepository: FlockRepository,
    private val clock: AppClock,
    @DefaultDispatcher private val defaultDispatcher: CoroutineDispatcher,
) : ViewModel() {

    /** État local (sélections, demandes de calcul, erreur) — combiné aux flux Room. */
    private data class Local(
        val selectedAnimalId: String? = null,
        val sireId: String? = null,
        val damId: String? = null,
        val assessmentRequested: Boolean = false,
        val planLotId: String? = null,
        val planCapacity: Int? = null,
        val planExcludePregnant: Boolean = true,
        val planRequested: Boolean = false,
        val errorKey: String? = null,
    )

    private val local = MutableStateFlow(Local())

    private data class Raw(
        val breeds: List<Breed>,
        val animals: List<Animal>,
        val links: List<PedigreeLink>,
        val lots: List<Lot>,
        val local: Local,
    )

    val state: StateFlow<GeneticsUiState> = combine(
        breedRepository.observeBreeds(),
        flockRepository.observeAnimals(),
        flockRepository.observePedigreeLinks(),
        flockRepository.observeLots(),
        local,
    ) { breeds, animals, links, lots, loc -> Raw(breeds, animals, links, lots, loc) }
        .mapLatest { raw -> buildState(raw) }
        .flowOn(defaultDispatcher)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), GeneticsUiState())

    /** Analyse complète — fonction pure exécutée sur Dispatchers.Default (annulable). */
    private fun buildState(raw: Raw): GeneticsUiState {
        val loc = raw.local
        val pedigree = raw.links.associate { it.id to PedigreeAnimal(it.id, it.fatherId, it.motherId) }
        val codes = raw.links.associate { it.id to it.code }
        val alive = raw.animals.filter { it.deletedAt == null && it.lifeStatus == LifeStatus.ALIVE }
        val aliveIds = alive.mapTo(mutableSetOf()) { it.id }
        val sires = alive.filter { it.sex == Sex.MALE }.map { it.id to it.internalCode }
        val dams = alive.filter { it.sex == Sex.FEMALE }.map { it.id to it.internalCode }

        val herd = HerdGenetics.herdSummary(pedigree, aliveIds)
        val auditIssues = HerdGenetics.audit(pedigree, raw.animals)

        // Classement des béliers pour la brebis choisie ; à F égal, tri par code lisible.
        val ranking = if (loc.damId != null) {
            HerdGenetics.rankSires(loc.damId, sires.map { it.first }, pedigree)
                .sortedWith(
                    compareBy(
                        { it.assessment.offspringInbreedingCoefficient ?: Double.MAX_VALUE },
                        { codes[it.sireId] ?: it.sireId },
                    ),
                )
        } else {
            emptyList()
        }

        // Évaluation du couple : réutilise le classement quand possible (même solveur),
        // repli sur l'évaluation unitaire si le bélier choisi n'est plus dans la liste vive.
        val assessment = if (loc.assessmentRequested && loc.sireId != null && loc.damId != null) {
            ranking.firstOrNull { it.sireId == loc.sireId }?.assessment
                ?: GeneticsMetrics.assessMatingRisk(loc.sireId, loc.damId, pedigree)
        } else {
            null
        }

        val planScope = HerdGenetics.eweScope(raw.animals, loc.planLotId, loc.planExcludePregnant)
        val plan = if (loc.planRequested) {
            HerdGenetics.matingPlan(planScope.map { it.id }, sires.map { it.first }, pedigree, loc.planCapacity)
        } else {
            null
        }

        val breedCounts = raw.animals
            .filter { it.deletedAt == null }
            .mapNotNull { it.breedId }
            .groupingBy { it }
            .eachCount()

        return GeneticsUiState(
            breeds = raw.breeds,
            breedAnimalCounts = breedCounts,
            pedigree = pedigree,
            codes = codes,
            sires = sires,
            dams = dams,
            lots = raw.lots,
            selectedAnimalId = loc.selectedAnimalId,
            selectedAnimalInbreeding = loc.selectedAnimalId?.let { herd.coefficients[it] },
            selectedAnimalCompleteness = loc.selectedAnimalId?.let {
                HerdGenetics.completenessByGeneration(it, pedigree)
            } ?: emptyList(),
            sireId = loc.sireId,
            damId = loc.damId,
            assessment = assessment,
            sireRanking = ranking,
            herd = herd,
            auditIssues = auditIssues,
            planLotId = loc.planLotId,
            planCapacity = loc.planCapacity,
            planExcludePregnant = loc.planExcludePregnant,
            planEweCount = planScope.size,
            plan = plan,
            errorKey = loc.errorKey,
        )
    }

    fun selectAnimal(id: String?) = local.update { it.copy(selectedAnimalId = id) }

    fun selectSire(id: String?) = local.update { it.copy(sireId = id, assessmentRequested = false) }

    fun selectDam(id: String?) = local.update { it.copy(damId = id, assessmentRequested = false) }

    fun clearError() = local.update { it.copy(errorKey = null) }

    /**
     * Évaluation d'accouplement : consanguinité attendue du produit (Wright), seuils 6,25 % / 12,5 %.
     * Le résultat reste FRAIS : recalculé automatiquement si la généalogie évolue ensuite.
     */
    fun assess() = local.update { it.copy(assessmentRequested = it.sireId != null && it.damId != null) }

    // ---- Plan de lutte ----

    fun selectPlanLot(id: String?) = local.update { it.copy(planLotId = id, planRequested = false) }

    fun setPlanCapacity(capacity: Int?) = local.update { it.copy(planCapacity = capacity, planRequested = false) }

    fun setPlanExcludePregnant(exclude: Boolean) =
        local.update { it.copy(planExcludePregnant = exclude, planRequested = false) }

    fun requestPlan() = local.update { it.copy(planRequested = true) }

    // ---- Races (comportement LOT 1 conservé ; notes éditables en plus) ----

    fun saveBreed(id: String?, name: String, origin: String, gestationDays: Int, notes: String? = null) {
        viewModelScope.launch {
            val now = clock.now()
            val existing = id?.let { breedRepository.getBreed(it) }
            val breed = Breed(
                id = id ?: newUuid(),
                name = name.trim(),
                origin = origin.trim().ifBlank { null },
                gestationLengthDays = gestationDays,
                notes = notes?.trim()?.ifBlank { null },
                isPreloaded = existing?.isPreloaded ?: false,
                createdAt = existing?.createdAt ?: now,
                updatedAt = now,
            )
            val result = breedRepository.saveBreed(breed)
            if (result is AppResult.Failure) local.update { it.copy(errorKey = result.error.messageKey) }
        }
    }

    /** Suppression LOGIQUE (tombstone) : la race reste synchronisable. */
    fun deleteBreed(id: String) {
        viewModelScope.launch {
            val result = breedRepository.deleteBreed(id)
            if (result is AppResult.Failure) local.update { it.copy(errorKey = result.error.messageKey) }
        }
    }
}