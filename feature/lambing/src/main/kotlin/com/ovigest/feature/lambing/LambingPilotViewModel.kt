package com.ovigest.feature.lambing

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ovigest.core.common.input.NumberInput
import com.ovigest.core.common.result.AppResult
import com.ovigest.core.common.time.AppClock
import com.ovigest.core.domain.model.Kindling
import com.ovigest.core.domain.model.LambBirth
import com.ovigest.core.domain.model.LambOutcome
import com.ovigest.core.domain.model.LifeStatus
import com.ovigest.core.domain.repository.DashboardDomainRepository
import com.ovigest.core.domain.repository.FlockRepository
import com.ovigest.core.domain.repository.ReproductionRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject
import kotlin.math.floor

/**
 * LOT L5 — état du pilotage (onglets Brebis / Sevrage / Pertes).
 * [losses] null = pas encore calculé ; chaque champ nullable du moteur reste null
 * quand non calculable (« — » à l'affichage, jamais de valeur inventée).
 * [batchVersion] incrémenté après un sevrage groupé réussi : l'UI vide alors la
 * sélection et les poids saisis (pattern GrowthViewModel.sessionVersion).
 */
data class LambingPilotUiState(
    val loading: Boolean = true,
    val today: LocalDate = LocalDate.now(),
    val period: LambingPeriod = LambingPeriod.ALL,
    val codes: Map<String, String> = emptyMap(),
    val motherSort: MotherSort = MotherSort.WEANED,
    val mothers: List<MotherPerformance> = emptyList(),
    val weaningTargetAgeDays: Int = LambingPerformance.DEFAULT_WEANING_AGE_DAYS,
    val weaningTargetIsDefault: Boolean = true,
    val weaningLitters: List<WeaningLitter> = emptyList(),
    val weaningCounts: WeaningCounts = WeaningCounts(),
    val losses: LossSummary? = null,
    val busy: Boolean = false,
    val errorKey: String? = null,
    val messageKey: String? = null,
    val messageArgs: List<Any> = emptyList(),
    val batchVersion: Int = 0,
)

/**
 * LOT L5 — ViewModel de pilotage des agnelages (ADDITIF : LambingListViewModel et
 * l'onglet historique restent intacts).
 *
 * Lectures via les ports EXISTANTS (aucune écriture métier nouvelle, aucun core touché) :
 * - ReproductionRepository.observeKindlings + DashboardDomainRepository.observeAllLambs
 *   (mêmes sources que la liste historique : une seule source, aucune troncature) ;
 * - FlockRepository.observePedigreeLinks (codes, y compris brebis sorties) et
 *   observeAnimals (statut de vie pour le signal « à examiner ») ;
 * - LambingPreferences (âge cible de sevrage, DataStore local au module).
 *
 * Sevrage groupé : validation COMPLÈTE avant toute écriture (date ≥ mise bas de chaque
 * portée, poids finis > 0 ou vides), puis une écriture idempotente PAR agneau via
 * ReproductionRepository.updateLamb (pesée WEANING créée une seule fois, transaction +
 * changelog). Échec partiel honnête : les agneaux déjà sevrés le restent, le message
 * affiche le compte réel, l'opération est relançable (pattern weanLitter / saveSession).
 */
@HiltViewModel
class LambingPilotViewModel @Inject constructor(
    private val repository: ReproductionRepository,
    private val domainRepository: DashboardDomainRepository,
    private val flockRepository: FlockRepository,
    private val preferences: LambingPreferences,
    private val clock: AppClock,
) : ViewModel() {

    private val period = MutableStateFlow(LambingPeriod.ALL)
    private val motherSort = MutableStateFlow(MotherSort.WEANED)

    private data class Local(
        val busy: Boolean = false,
        val errorKey: String? = null,
        val messageKey: String? = null,
        val messageArgs: List<Any> = emptyList(),
        val batchVersion: Int = 0,
    )
    private val local = MutableStateFlow(Local())

    private data class Data(
        val kindlings: List<Kindling>,
        val lambs: List<LambBirth>,
        val codes: Map<String, String>,
    )
    private data class Refs(
        val aliveIds: Set<String>,
        val targetAgeDays: Int,
        val targetIsDefault: Boolean,
    )
    private data class Selection(val period: LambingPeriod, val sort: MotherSort)

    val state: StateFlow<LambingPilotUiState> = combine(
        combine(
            repository.observeKindlings(),
            domainRepository.observeAllLambs(),
            flockRepository.observePedigreeLinks(),
        ) { kindlings, lambs, links ->
            Data(kindlings, lambs, links.associate { it.id to it.code })
        },
        combine(
            flockRepository.observeAnimals(),
            preferences.snapshot,
        ) { animals, snap ->
            val stored = snap.weaningTargetAgeDays
                ?.takeIf { it in LambingPerformance.MIN_WEANING_AGE_DAYS..LambingPerformance.MAX_WEANING_AGE_DAYS }
            Refs(
                aliveIds = animals
                    .filter { it.deletedAt == null && it.lifeStatus == LifeStatus.ALIVE }
                    .map { it.id }
                    .toSet(),
                targetAgeDays = stored ?: LambingPerformance.DEFAULT_WEANING_AGE_DAYS,
                targetIsDefault = stored == null,
            )
        },
        combine(period, motherSort) { p, s -> Selection(p, s) },
        local,
    ) { data, refs, selection, loc ->
        val today = LocalDate.ofInstant(clock.now(), ZoneId.systemDefault())
        // Réutilisation des helpers éprouvés de la liste (aucune duplication de filtrage).
        val byKindling = LambingAnalytics.groupLambs(data.lambs)
        val range = LambingAnalytics.range(selection.period, today)
        val litters = LambingPerformance.weaningPlan(data.kindlings, byKindling, today, refs.targetAgeDays)
        LambingPilotUiState(
            loading = false,
            today = today,
            period = selection.period,
            codes = data.codes,
            motherSort = selection.sort,
            mothers = LambingPerformance.mothers(
                kindlings = data.kindlings,
                lambsByKindling = byKindling,
                aliveIds = refs.aliveIds,
                today = today,
                weaningTargetAgeDays = refs.targetAgeDays,
                range = range,
                sort = selection.sort,
            ),
            weaningTargetAgeDays = refs.targetAgeDays,
            weaningTargetIsDefault = refs.targetIsDefault,
            weaningLitters = litters,
            weaningCounts = LambingPerformance.weaningCounts(litters),
            losses = LambingPerformance.losses(data.kindlings, byKindling, range),
            busy = loc.busy,
            errorKey = loc.errorKey,
            messageKey = loc.messageKey,
            messageArgs = loc.messageArgs,
            batchVersion = loc.batchVersion,
        )
    }.stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(5_000),
        LambingPilotUiState(today = LocalDate.ofInstant(clock.now(), ZoneId.systemDefault())),
    )

    fun setPeriod(value: LambingPeriod) { period.value = value }
    fun setMotherSort(value: MotherSort) { motherSort.value = value }
    fun clearError() { local.update { it.copy(errorKey = null) } }
    fun clearMessage() { local.update { it.copy(messageKey = null, messageArgs = emptyList()) } }

    private fun fail(key: String) { local.update { it.copy(errorKey = key, busy = false) } }

    /** Âge cible : texte vide = retour au défaut ; sinon entier fini dans [14, 240]. */
    fun setWeaningTargetAge(text: String) {
        if (text.isBlank()) {
            viewModelScope.launch { preferences.setWeaningTargetAge(null) }
            return
        }
        val value = NumberInput.inRange(
            text,
            LambingPerformance.MIN_WEANING_AGE_DAYS.toDouble(),
            LambingPerformance.MAX_WEANING_AGE_DAYS.toDouble(),
        )
        val days = value?.takeIf { it == floor(it) }?.toInt()
        if (days == null) { fail("lambing_error_age_invalid"); return }
        viewModelScope.launch { preferences.setWeaningTargetAge(days) }
    }

    /**
     * LOT L5 — sevrage groupé multi-portées. Validation complète AVANT toute écriture ;
     * poids vide = non pesé (aucune valeur inventée, pesée WEANING non créée).
     * Les agneaux devenus non sevrables entre-temps (sync) sont ignorés honnêtement.
     */
    fun weanBatch(date: LocalDate, selectedIds: Set<String>, weightsText: Map<String, String>) {
        if (local.value.busy) return
        val today = LocalDate.ofInstant(clock.now(), ZoneId.systemDefault())
        if (date.isAfter(today)) { fail("error_date_future"); return }
        val rows = state.value.weaningLitters.flatMap { it.rows }.filter { it.lambId in selectedIds }
        if (rows.isEmpty()) { fail("lambing_error_no_selection"); return }
        if (rows.any { date.isBefore(it.birthDate) }) { fail("lambing_error_weaning_before_birth"); return }
        val parsed = HashMap<String, Double?>()
        rows.forEach { row ->
            val text = weightsText[row.lambId]?.trim().orEmpty()
            if (text.isEmpty()) {
                parsed[row.lambId] = null
            } else {
                val weight = NumberInput.positive(text)
                if (weight == null) { fail("error_weight_positive"); return }
                parsed[row.lambId] = weight
            }
        }
        viewModelScope.launch {
            local.update { it.copy(busy = true, errorKey = null, messageKey = null) }
            var saved = 0
            try {
                // Relecture fraîche (état réel au moment d'écrire, sync incluse).
                val lambs = domainRepository.observeAllLambs().first().associateBy { it.id }
                for (row in rows) {
                    val lamb = lambs[row.lambId] ?: continue
                    if (lamb.deletedAt != null ||
                        lamb.outcome != LambOutcome.LIVE ||
                        lamb.deathDate != null ||
                        lamb.weaningDate != null
                    ) continue
                    val result = repository.updateLamb(
                        lamb.copy(weaningDate = date, weaningWeightKg = parsed[row.lambId]),
                    )
                    if (result is AppResult.Failure) {
                        local.update {
                            it.copy(
                                errorKey = result.error.messageKey,
                                messageKey = "lambing_batch_weaned",
                                messageArgs = listOf(saved),
                                batchVersion = it.batchVersion + 1,
                            )
                        }
                        return@launch
                    }
                    saved++
                }
                local.update {
                    it.copy(
                        messageKey = "lambing_batch_weaned",
                        messageArgs = listOf(saved),
                        errorKey = if (saved == 0) "lambing_error_no_weanable" else it.errorKey,
                        batchVersion = it.batchVersion + 1,
                    )
                }
            } finally {
                local.update { it.copy(busy = false) }
            }
        }
    }
}