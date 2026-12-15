package com.ovigest.core.database.repository

import com.ovigest.core.common.id.newUuid
import com.ovigest.core.common.result.AppResult
import com.ovigest.core.common.result.appResultOf
import com.ovigest.core.common.time.AppClock
import com.ovigest.core.domain.model.FinancialTransaction
import com.ovigest.core.domain.model.LifeStatus
import com.ovigest.core.domain.model.MaintenanceStatus
import com.ovigest.core.domain.model.TaskAnimalRef
import com.ovigest.core.domain.model.TaskCampaignRef
import com.ovigest.core.domain.model.TaskKindlingRef
import com.ovigest.core.domain.model.TaskLotRef
import com.ovigest.core.domain.model.TaskMaintenanceRef
import com.ovigest.core.domain.model.TaskQuarantineRef
import com.ovigest.core.domain.model.TaskStockRef
import com.ovigest.core.domain.model.TaskVaccinationRef
import com.ovigest.core.domain.model.TaskWeighingRef
import com.ovigest.core.domain.model.TaskWithdrawalRef
import com.ovigest.core.domain.model.TransactionCategory
import com.ovigest.core.domain.model.TransactionType
import com.ovigest.core.domain.repository.AnimalFilter
import com.ovigest.core.domain.repository.DashboardDomainRepository
import com.ovigest.core.domain.repository.EconomicsRepository
import com.ovigest.core.domain.repository.FlockRepository
import com.ovigest.core.domain.repository.HealthRepository
import com.ovigest.core.domain.repository.InfrastructureRepository
import com.ovigest.core.domain.repository.NutritionRepository
import com.ovigest.core.domain.repository.ReproductionRepository
import com.ovigest.core.domain.repository.SettingsRepository
import com.ovigest.core.domain.repository.TaskFarmSignals
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

/**
 * ADAPTATEUR — unique point de contact du module assistant avec les modules historiques.
 *
 * Lecture seule, réactive, SANS limite (mêmes sources que le tableau de bord) :
 * aucune donnée n'est dupliquée, aucun calcul métier n'est réimplémenté.
 * Les tombstones sont exclus ici, une seule fois, pour tout le module.
 *
 * Contrats RÉELS consommés (vérifiés dans core:domain) :
 *  - FlockRepository.observeAnimals(AnimalFilter) / observeLots()  (AnimalFilter = package repository)
 *  - NutritionRepository.observeStocks() + observeFeedstuffs()     (nom du stock = nom de l'aliment)
 *  - ReproductionRepository.observeCampaigns()                     (MatingCampaign.startDate/endDate)
 *  - DashboardDomainRepository.observeAllWeighings()               (Weighing.weighingDate)
 *  - EconomicsRepository.addTransaction(FinancialTransaction)      (transactionDate + currency + label)
 *  - SettingsRepository.observePreferences()                       (devise réelle de l'exploitation)
 *
 * LOT TA-INTELLIGENCE (additif) — cinq signaux santé / reproduction / infrastructures :
 *  - HealthRepository.observeVaccinationsDue / observeVaccines     (rappels, nom du vaccin) ;
 *  - HealthRepository.observeActiveWithdrawals                     (délais d'attente viande/lait) ;
 *  - HealthRepository.observeActiveQuarantines                     (libérations à planifier) ;
 *  - ReproductionRepository.observeUpcomingKindlings               (agnelages CONFIRMÉS, pas estimés) ;
 *  - InfrastructureRepository.observeTasks(PLANNED)                (maintenance planifiée).
 * Chaque projection ne retient que les animaux VIVANTS non supprimés (code lisible joint) :
 * aucune tâche ne peut être suggérée pour un animal vendu, mort ou supprimé.
 *
 * Fraîcheur des bornes de dates : les flux paramétrés par « aujourd'hui » sont enveloppés dans
 * [flow] pour RÉÉVALUER l'horloge à chaque souscription (le StateFlow du ViewModel se re-souscrit
 * via WhileSubscribed). L'horizon de souscription [SIGNAL_HORIZON_DAYS] est LARGE : le moteur de
 * suggestions applique ensuite ses propres fenêtres, plus courtes, avec la date du jour fraîche.
 * Pour les délais d'attente, la requête à la date de souscription fournit un SUR-ENSEMBLE
 * (les attentes expirent avec le temps) ; le moteur filtre avec la date courante → résultat exact.
 */
@Singleton
class TaskFarmAdapter @Inject constructor(
    flockRepository: FlockRepository,
    nutritionRepository: NutritionRepository,
    reproductionRepository: ReproductionRepository,
    dashboardRepository: DashboardDomainRepository,
    private val healthRepository: HealthRepository,
    private val infrastructureRepository: InfrastructureRepository,
    private val economicsRepository: EconomicsRepository,
    private val settingsRepository: SettingsRepository,
    private val clock: AppClock,
) : TaskFarmSignals {

    private val animalsFlow: Flow<List<TaskAnimalRef>> =
        flockRepository.observeAnimals(AnimalFilter()).map { list ->
            list.filter { it.deletedAt == null }.map {
                TaskAnimalRef(it.id, it.internalCode, it.lotId, it.lifeStatus == LifeStatus.ALIVE)
            }
        }

    private val lotsFlow: Flow<List<TaskLotRef>> =
        flockRepository.observeLots().map { list ->
            list.filter { it.deletedAt == null }.map { TaskLotRef(it.id, it.name) }
        }

    private val stocksFlow: Flow<List<TaskStockRef>> =
        combine(
            nutritionRepository.observeStocks(),
            nutritionRepository.observeFeedstuffs(),
        ) { stocks, feedstuffs ->
            val names = feedstuffs.associate { it.id to it.name }
            stocks.filter { it.deletedAt == null }.map {
                TaskStockRef(it.id, names[it.feedstuffId] ?: it.feedstuffId, it.quantityKg, it.minThresholdKg)
            }
        }

    private val campaignsFlow: Flow<List<TaskCampaignRef>> =
        reproductionRepository.observeCampaigns().map { list ->
            list.filter { it.deletedAt == null }.map { TaskCampaignRef(it.id, it.name, it.startDate, it.endDate) }
        }

    private val weighingsFlow: Flow<List<TaskWeighingRef>> =
        dashboardRepository.observeAllWeighings().map { list ->
            list.filter { it.deletedAt == null }.map { TaskWeighingRef(it.animalId, it.weighingDate, it.weightKg) }
        }

    override fun animals(): Flow<List<TaskAnimalRef>> = animalsFlow
    override fun lots(): Flow<List<TaskLotRef>> = lotsFlow
    override fun stocks(): Flow<List<TaskStockRef>> = stocksFlow
    override fun campaigns(): Flow<List<TaskCampaignRef>> = campaignsFlow
    override fun weighings(): Flow<List<TaskWeighingRef>> = weighingsFlow

    // ==================== LOT TA-INTELLIGENCE : signaux additifs ====================

    /** Codes lisibles des animaux VIVANTS non supprimés (jointure unique pour tous les signaux). */
    private val aliveCodesFlow: Flow<Map<String, String>> =
        animalsFlow.map { refs -> refs.filter { it.alive }.associate { it.id to it.code } }

    private val vaccinationsFlow: Flow<List<TaskVaccinationRef>> = flow {
        val horizon = today().plusDays(SIGNAL_HORIZON_DAYS)
        emitAll(
            combine(
                healthRepository.observeVaccinationsDue(horizon),
                healthRepository.observeVaccines(),
                aliveCodesFlow,
            ) { doses, vaccines, codes ->
                val names = vaccines.associate { it.id to it.name }
                doses.mapNotNull { dose ->
                    val code = codes[dose.animalId] ?: return@mapNotNull null
                    val due = dose.nextDueDate ?: return@mapNotNull null
                    TaskVaccinationRef(
                        id = dose.id,
                        animalId = dose.animalId,
                        animalCode = code,
                        vaccineId = dose.vaccineId,
                        vaccineName = names[dose.vaccineId] ?: dose.vaccineId,
                        nextDueDate = due,
                    )
                }
            },
        )
    }

    private val withdrawalsFlow: Flow<List<TaskWithdrawalRef>> = flow {
        val day = today()
        emitAll(
            combine(
                healthRepository.observeActiveWithdrawals(day),
                aliveCodesFlow,
            ) { treatments, codes ->
                treatments.mapNotNull { treatment ->
                    val code = codes[treatment.animalId] ?: return@mapNotNull null
                    TaskWithdrawalRef(
                        id = treatment.id,
                        animalId = treatment.animalId,
                        animalCode = code,
                        medicationId = treatment.medicationId,
                        medicationName = treatment.medicationName,
                        meatUntil = treatment.withdrawalMeatUntil,
                        milkUntil = treatment.withdrawalMilkUntil,
                    )
                }
            },
        )
    }

    private val quarantinesFlow: Flow<List<TaskQuarantineRef>> =
        combine(
            healthRepository.observeActiveQuarantines(),
            aliveCodesFlow,
        ) { quarantines, codes ->
            quarantines.mapNotNull { quarantine ->
                val code = codes[quarantine.animalId] ?: return@mapNotNull null
                TaskQuarantineRef(
                    id = quarantine.id,
                    animalId = quarantine.animalId,
                    animalCode = code,
                    startDate = quarantine.startDate,
                    plannedEndDate = quarantine.plannedEndDate,
                )
            }
        }

    private val kindlingsFlow: Flow<List<TaskKindlingRef>> = flow {
        val day = today()
        emitAll(
            combine(
                reproductionRepository.observeUpcomingKindlings(day, day.plusDays(SIGNAL_HORIZON_DAYS)),
                aliveCodesFlow,
            ) { checks, codes ->
                checks.mapNotNull { check ->
                    val code = codes[check.animalId] ?: return@mapNotNull null
                    val expected = check.expectedKindlingDate ?: return@mapNotNull null
                    TaskKindlingRef(
                        id = check.id,
                        animalId = check.animalId,
                        animalCode = code,
                        expectedDate = expected,
                    )
                }
            },
        )
    }

    private val maintenanceFlow: Flow<List<TaskMaintenanceRef>> =
        infrastructureRepository.observeTasks(MaintenanceStatus.PLANNED).map { tasks ->
            tasks.filter { it.deletedAt == null }.map {
                TaskMaintenanceRef(it.id, it.title, it.dueDate)
            }
        }

    override fun vaccinations(): Flow<List<TaskVaccinationRef>> = vaccinationsFlow
    override fun withdrawals(): Flow<List<TaskWithdrawalRef>> = withdrawalsFlow
    override fun quarantines(): Flow<List<TaskQuarantineRef>> = quarantinesFlow
    override fun kindlings(): Flow<List<TaskKindlingRef>> = kindlingsFlow
    override fun maintenance(): Flow<List<TaskMaintenanceRef>> = maintenanceFlow

    private fun today(): LocalDate = LocalDate.ofInstant(clock.now(), ZoneId.systemDefault())

    override suspend fun recordExpense(amount: Double, label: String, date: LocalDate): AppResult<String> =
        appResultOf {
            val now = clock.now()
            val currency = settingsRepository.observePreferences().first().currencyCode
            val transaction = FinancialTransaction(
                id = newUuid(),
                type = TransactionType.EXPENSE,
                category = TransactionCategory.MAINTENANCE,
                transactionDate = date,
                amount = amount,
                currency = currency,
                label = label,
                partnerId = null,
                animalId = null,
                lotId = null,
                paymentMethod = null,
                notes = null,
                createdAt = now,
                updatedAt = now,
                deletedAt = null,
            )
            when (val result = economicsRepository.addTransaction(transaction)) {
                is AppResult.Success -> result.data.id
                is AppResult.Failure -> throw com.ovigest.core.common.result.AppException(result.error)
            }
        }

    private companion object {
        /** Horizon LARGE de souscription des requêtes bornées ; le moteur affine avec la date fraîche. */
        const val SIGNAL_HORIZON_DAYS = 60L
    }
}