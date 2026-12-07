package com.ovigest.core.database.repository

import com.ovigest.core.common.id.newUuid
import com.ovigest.core.common.result.AppResult
import com.ovigest.core.common.result.appResultOf
import com.ovigest.core.common.time.AppClock
import com.ovigest.core.domain.model.FinancialTransaction
import com.ovigest.core.domain.model.LifeStatus
import com.ovigest.core.domain.model.TaskAnimalRef
import com.ovigest.core.domain.model.TaskCampaignRef
import com.ovigest.core.domain.model.TaskLotRef
import com.ovigest.core.domain.model.TaskStockRef
import com.ovigest.core.domain.model.TaskWeighingRef
import com.ovigest.core.domain.model.TransactionCategory
import com.ovigest.core.domain.model.TransactionType
import com.ovigest.core.domain.repository.AnimalFilter
import com.ovigest.core.domain.repository.DashboardDomainRepository
import com.ovigest.core.domain.repository.EconomicsRepository
import com.ovigest.core.domain.repository.FlockRepository
import com.ovigest.core.domain.repository.NutritionRepository
import com.ovigest.core.domain.repository.ReproductionRepository
import com.ovigest.core.domain.repository.SettingsRepository
import com.ovigest.core.domain.repository.TaskFarmSignals
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.time.LocalDate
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
 */
@Singleton
class TaskFarmAdapter @Inject constructor(
    flockRepository: FlockRepository,
    nutritionRepository: NutritionRepository,
    reproductionRepository: ReproductionRepository,
    dashboardRepository: DashboardDomainRepository,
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
}