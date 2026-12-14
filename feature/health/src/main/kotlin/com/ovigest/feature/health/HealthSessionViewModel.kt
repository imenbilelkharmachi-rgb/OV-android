package com.ovigest.feature.health

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ovigest.core.common.id.newUuid
import com.ovigest.core.common.result.AppResult
import com.ovigest.core.common.time.AppClock
import com.ovigest.core.domain.model.AdministrationRoute
import com.ovigest.core.domain.model.Animal
import com.ovigest.core.domain.model.FinancialTransaction
import com.ovigest.core.domain.model.LifeStatus
import com.ovigest.core.domain.model.Lot
import com.ovigest.core.domain.model.TransactionCategory
import com.ovigest.core.domain.model.TransactionType
import com.ovigest.core.domain.model.Treatment
import com.ovigest.core.domain.model.Vaccination
import com.ovigest.core.domain.repository.EconomicsRepository
import com.ovigest.core.domain.repository.FlockRepository
import com.ovigest.core.domain.repository.HealthRepository
import com.ovigest.core.domain.repository.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject

/** Formulaire de session : mêmes champs que la saisie unitaire existante + coût optionnel (H4). */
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
    /** LOT H4 — coût TOTAL de l'intervention pour le lot (vide = non comptabilisé). */
    val costText: String = "",
)

/** LOT H4 — formulaire de session de vaccination par lot (moteur H3 enfin branché). */
data class VaccinationSessionForm(
    val vaccineId: String? = null,
    val date: LocalDate,
    val batch: String = "",
    val administeredBy: String = "",
    val notes: String = "",
)

data class HealthSessionUiState(
    val busy: Boolean = false,
    val report: BatchReport? = null,
    val block: HealthSessionLogic.Block? = null,
    /** LOT H4 — coût saisi mais invalide (message dédié dans le dialogue). */
    val costInvalid: Boolean = false,
    /** LOT H4 — montant de la dépense vétérinaire effectivement comptabilisée (null = aucune). */
    val expenseSavedAmount: Double? = null,
    /** LOT H4 — clé d'erreur si la dépense n'a pas pu être enregistrée (soins conservés). */
    val expenseErrorKey: String? = null,
)

/**
 * LOT H3 — ViewModel DÉDIÉ aux sessions par lot.
 *
 * Choix d'architecture conservé : un ViewModel additif plutôt qu'une modification de
 * HealthViewModel, afin de ne toucher AUCUNE logique des 5 onglets historiques.
 *
 * LOT H4 (additif) :
 *  1. SESSION DE VACCINATION par lot : branche runVaccinationSession / planVaccinations
 *     (moteur pur H3 jusque-là sans appelant). Déduplication animal + vaccin + date,
 *     rappel calculé par le repository, échec partiel honnête et relançable.
 *  2. COÛT DES SOINS COMPTABILISÉ : si un coût total valide est saisi et qu'au moins un
 *     soin est écrit, une dépense VETERINARY liée au LOT est enregistrée via
 *     EconomicsRepository (devise active des réglages). Pattern Production/Nutrition :
 *     la comptabilité réutilise le port existant, aucune duplication de logique.
 *     Échec de la dépense = signalé honnêtement, les soins restent valides (la dépense
 *     peut être saisie dans Économie ; même philosophie que deleteDelivery qui conserve
 *     l'historique financier).
 *  3. Devise active exposée dans [Refs] pour le libellé du champ coût.
 */
@HiltViewModel
class HealthSessionViewModel @Inject constructor(
    private val repository: HealthRepository,
    private val flockRepository: FlockRepository,
    private val economicsRepository: EconomicsRepository,
    settingsRepository: SettingsRepository,
    private val clock: AppClock,
) : ViewModel() {

    data class Refs(
        val animals: List<Animal> = emptyList(),
        val codes: Map<String, String> = emptyMap(),
        val lots: List<Lot> = emptyList(),
        val currency: String = "TND",
    )

    val refs: StateFlow<Refs> = combine(
        flockRepository.observeAnimals(),
        flockRepository.observePedigreeLinks(),
        flockRepository.observeLots(),
        settingsRepository.observePreferences(),
    ) { animals, links, lots, prefs ->
        Refs(animals, links.associate { it.id to it.code }, lots, prefs.currencyCode)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), Refs())

    private val _session = MutableStateFlow(HealthSessionUiState())
    val session: StateFlow<HealthSessionUiState> = _session.asStateFlow()

    fun clearSession() {
        _session.value = HealthSessionUiState()
    }

    /**
     * Session de traitements par lot. Parsing identique à la saisie unitaire existante
     * (durée et délais d'attente entiers) ; les dates de fin sont calculées par le repository.
     * LOT H4 : coût total optionnel → dépense VETERINARY liée au lot (voir KDoc classe).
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
        if (HealthSessionCost.isInvalid(form.costText)) {
            _session.update { it.copy(costInvalid = true) }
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
            _session.update {
                it.copy(
                    busy = true, block = null, report = null, costInvalid = false,
                    expenseSavedAmount = null, expenseErrorKey = null,
                )
            }
            val report = runTreatmentSession(
                template = template,
                lotAnimals = members,
                existing = existing,
                now = clock.now(),
                newId = { newUuid() },
            ) { treatment -> repository.recordTreatment(treatment) }

            // LOT H4 — comptabilisation UNIQUE pour le lot (jamais par animal : pas de double compte).
            var expenseAmount: Double? = null
            var expenseError: String? = null
            val cost = HealthSessionCost.parseOptionalCost(form.costText)
            if (report.written > 0 && cost != null && cost > 0.0) {
                val txNow = clock.now()
                val txResult = economicsRepository.saveTransaction(
                    FinancialTransaction(
                        id = newUuid(),
                        type = TransactionType.EXPENSE,
                        category = TransactionCategory.VETERINARY,
                        transactionDate = form.start,
                        amount = cost,
                        currency = refs.value.currency,
                        label = form.name.trim(),
                        partnerId = null,
                        animalId = null,
                        lotId = lotId,
                        paymentMethod = null,
                        notes = null,
                        createdAt = txNow,
                        updatedAt = txNow,
                        deletedAt = null,
                    ),
                )
                if (txResult is AppResult.Failure) {
                    expenseError = txResult.error.messageKey
                } else {
                    expenseAmount = cost
                }
            }
            _session.update {
                it.copy(
                    busy = false, report = report,
                    expenseSavedAmount = expenseAmount, expenseErrorKey = expenseError,
                )
            }
        }
    }

    /**
     * LOT H4 — session de VACCINATION par lot (moteur H3 branché).
     *
     * Déduplication : animal + vaccin + date (planVaccinations). Les vaccinations
     * existantes sont lues PAR animal du lot (lectures bornées, pattern ReproductionViewModel) :
     * une revaccination déjà saisie ce jour-là est ignorée, l'opération est relançable.
     * Le rappel (nextDueDate) est CALCULÉ par le repository depuis le vaccin.
     */
    fun startVaccinationSession(lotId: String, form: VaccinationSessionForm) {
        if (_session.value.busy) return

        val vaccineId = form.vaccineId
        if (vaccineId == null) {
            _session.update { it.copy(block = HealthSessionLogic.Block.EMPTY_VACCINE) }
            return
        }

        val now = clock.now()
        val today = now.atZone(ZoneId.systemDefault()).toLocalDate()
        val template = Vaccination(
            id = newUuid(),
            animalId = "",
            vaccineId = vaccineId,
            vaccinationDate = form.date,
            batchNumber = form.batch.trim().ifBlank { null },
            nextDueDate = null,
            administeredBy = form.administeredBy.trim().ifBlank { null },
            notes = form.notes.trim().ifBlank { null },
            createdAt = now,
            updatedAt = now,
            deletedAt = null,
        )

        val block = HealthSessionLogic.validateVaccination(template, today)
        if (block != null) {
            _session.update { it.copy(block = block) }
            return
        }

        val members = refs.value.animals.filter { it.lotId == lotId }
        val eligible = members.filter { it.deletedAt == null && it.lifeStatus == LifeStatus.ALIVE }
        if (eligible.isEmpty()) {
            _session.update { it.copy(block = HealthSessionLogic.Block.NO_ANIMALS) }
            return
        }

        viewModelScope.launch {
            _session.update {
                it.copy(
                    busy = true, block = null, report = null, costInvalid = false,
                    expenseSavedAmount = null, expenseErrorKey = null,
                )
            }
            val existing = eligible.flatMap { animal ->
                repository.observeVaccinations(animal.id).first()
            }
            val report = runVaccinationSession(
                template = template,
                lotAnimals = members,
                existing = existing,
                now = clock.now(),
                newId = { newUuid() },
            ) { vaccination -> repository.addVaccination(vaccination) }
            _session.update { it.copy(busy = false, report = report) }
        }
    }
}