package com.ovigest.feature.dashboard

import com.ovigest.core.common.result.AppResult
import com.ovigest.core.common.time.AppClock
import com.ovigest.core.domain.model.Animal
import com.ovigest.core.domain.model.AnimalCategory
import com.ovigest.core.domain.model.AnimalLotHistory
import com.ovigest.core.domain.model.AnimalName
import com.ovigest.core.domain.model.AppLanguage
import com.ovigest.core.domain.model.AppPreferences
import com.ovigest.core.domain.model.Breed
import com.ovigest.core.domain.model.CoprologyTest
import com.ovigest.core.domain.model.FarmCountry
import com.ovigest.core.domain.model.FarmLocation
import com.ovigest.core.domain.model.FarmProfile
import com.ovigest.core.domain.model.FeedDistribution
import com.ovigest.core.domain.model.FeedStock
import com.ovigest.core.domain.model.FeedStockMovement
import com.ovigest.core.domain.model.Feedstuff
import com.ovigest.core.domain.model.FinancialTransaction
import com.ovigest.core.domain.model.HealthRecord
import com.ovigest.core.domain.model.HeatObservation
import com.ovigest.core.domain.model.Kindling
import com.ovigest.core.domain.model.LambBirth
import com.ovigest.core.domain.model.LifeStatus
import com.ovigest.core.domain.model.Lot
import com.ovigest.core.domain.model.Mating
import com.ovigest.core.domain.model.MatingCampaign
import com.ovigest.core.domain.model.Medication
import com.ovigest.core.domain.model.MilkDelivery
import com.ovigest.core.domain.model.MilkRecord
import com.ovigest.core.domain.model.Partner
import com.ovigest.core.domain.model.PedigreeLink
import com.ovigest.core.domain.model.PregnancyCheck
import com.ovigest.core.domain.model.PregnancyResult
import com.ovigest.core.domain.model.Quarantine
import com.ovigest.core.domain.model.Ration
import com.ovigest.core.domain.model.RationIngredient
import com.ovigest.core.domain.model.Sex
import com.ovigest.core.domain.model.ShearingRecord
import com.ovigest.core.domain.model.ThemeMode
import com.ovigest.core.domain.model.TransactionCategory
import com.ovigest.core.domain.model.TransactionType
import com.ovigest.core.domain.model.Treatment
import com.ovigest.core.domain.model.Vaccine
import com.ovigest.core.domain.model.Vaccination
import com.ovigest.core.domain.model.Weighing
import com.ovigest.core.domain.repository.AnimalFilter
import com.ovigest.core.domain.repository.BreedRepository
import com.ovigest.core.domain.repository.CategoryTotal
import com.ovigest.core.domain.repository.DashboardDomainRepository
import com.ovigest.core.domain.repository.DashboardRepository
import com.ovigest.core.domain.repository.EconomicsRepository
import com.ovigest.core.domain.repository.FlockRepository
import com.ovigest.core.domain.repository.HealthRepository
import com.ovigest.core.domain.repository.KindlingDraft
import com.ovigest.core.domain.repository.KindlingResult
import com.ovigest.core.domain.repository.NutritionRepository
import com.ovigest.core.domain.repository.ProductionRepository
import com.ovigest.core.domain.repository.ReproductionRepository
import com.ovigest.core.domain.repository.SettingsRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

/**
 * Tests JVM du ViewModel Centre de pilotage (fakes fidèles aux contrats, pattern feature/infrastructure).
 * Le ViewModel est en LECTURE SEULE : les méthodes d'écriture non utilisées lèvent une erreur
 * explicite (jamais appelées) ; les observateurs utilisés sont adossés à des MutableStateFlow.
 *
 * L'horloge est pilotée par le scheduler de test (base + currentTime) : on fait réellement
 * avancer le temps jusqu'au minuit suivant pour vérifier le RÉ-ANCRAGE des fenêtres
 * (délais d'attente sanitaire, rappels vaccinaux, agnelages) — le correctif de fraîcheur.
 * Exécution : ./gradlew :feature:dashboard:testDebugUnitTest
 */
@OptIn(ExperimentalCoroutinesApi::class)
class DashboardViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val base: Long = Instant.parse("2026-06-15T10:00:00Z").toEpochMilli()
    private val today: LocalDate = LocalDate.of(2026, 6, 15)
    private val tomorrow: LocalDate = LocalDate.of(2026, 6, 16)
    private val now: Instant = Instant.EPOCH

    @Before fun setUp() { Dispatchers.setMain(dispatcher) }
    @After fun tearDown() { Dispatchers.resetMain() }

    private class Fakes {
        val breed = FakeBreedRepository()
        val flock = FakeFlockRepository()
        val dash = FakeDashboardRepository()
        val domain = FakeDashboardDomainRepository()
        val repro = FakeReproductionRepository()
        val health = FakeHealthRepository()
        val nutrition = FakeNutritionRepository()
        val econ = FakeEconomicsRepository()
        val production = FakeProductionRepository()
        val settings = FakeSettingsRepository()
    }

    private class FakeStore(initial: String? = null) : DashboardPeriodStore {
        val flow = MutableStateFlow<String?>(initial)
        var last: String? = null
        override val preset: Flow<String?> = flow
        override suspend fun setPreset(name: String) { last = name; flow.value = name }
    }

    private fun animal(id: String, sex: Sex = Sex.FEMALE) =
        Animal(id = id, internalCode = id, sex = sex, createdAt = now, updatedAt = now)

    private fun income(id: String, amount: Double, date: LocalDate = today) =
        FinancialTransaction(
            id = id, type = TransactionType.INCOME, category = TransactionCategory.ANIMAL_SALE,
            transactionDate = date, amount = amount, currency = "TND", label = id,
            createdAt = now, updatedAt = now,
        )

    private fun treatment(id: String, meatUntil: LocalDate) =
        Treatment(
            id = id, animalId = "e1", medicationName = "Med", startDate = today,
            withdrawalMeatUntil = meatUntil, createdAt = now, updatedAt = now,
        )

    private fun check(id: String, expected: LocalDate) =
        PregnancyCheck(
            id = id, animalId = "e1", checkDate = today, result = PregnancyResult.SINGLE,
            expectedKindlingDate = expected, createdAt = now, updatedAt = now,
        )

    private fun vm(f: Fakes, store: DashboardPeriodStore, clock: AppClock, dispatcher: CoroutineDispatcher) =
        DashboardViewModel(
            flockRepository = f.flock, breedRepository = f.breed, dashboardRepository = f.dash,
            domainRepository = f.domain, reproductionRepository = f.repro, healthRepository = f.health,
            nutritionRepository = f.nutrition, economicsRepository = f.econ, productionRepository = f.production,
            settingsRepository = f.settings, clock = clock, defaultDispatcher = dispatcher, preferences = store,
        )

    @Test
    fun `state builds off main and aggregates the herd`() = runTest(dispatcher) {
        val f = Fakes()
        f.flock.animals.value = listOf(animal("e1"), animal("r1", Sex.MALE))
        f.econ.transactions.value = listOf(income("s1", 100.0))
        val clock = AppClock { Instant.ofEpochMilli(base + testScheduler.currentTime) }
        val viewModel = vm(f, FakeStore(), clock, dispatcher)
        backgroundScope.launch { viewModel.state.collect {} }
        advanceUntilIdle()
        val state = viewModel.state.value
        assertEquals(false, state.loading)
        assertEquals(2, state.structure!!.total)
        assertEquals(100.0, state.economics!!.income, 0.0)
        assertEquals(today, state.today)
    }

    @Test
    fun `withdrawal window is re-anchored at midnight`() = runTest(dispatcher) {
        val f = Fakes()
        f.flock.animals.value = listOf(animal("e1"))
        f.health.allTreatments.value = listOf(treatment("t1", meatUntil = today))
        val clock = AppClock { Instant.ofEpochMilli(base + testScheduler.currentTime) }
        val viewModel = vm(f, FakeStore(), clock, dispatcher)
        backgroundScope.launch { viewModel.state.collect {} }
        advanceUntilIdle()
        // Aujourd'hui : le délai d'attente viande est actif.
        assertEquals(1, viewModel.state.value.withdrawalsCount)
        assertEquals(today, f.health.withdrawalArg)
        // 10:00 → 00:00 le lendemain = 14 h ; on avance d'une seconde de plus.
        advanceTimeBy(14L * 3_600_000L + 1_000L)
        advanceUntilIdle()
        // Le lendemain : le délai (terminé la veille) n'est plus actif, la requête a été ré-ancrée.
        assertEquals(0, viewModel.state.value.withdrawalsCount)
        assertEquals(tomorrow, f.health.withdrawalArg)
        assertEquals(tomorrow, viewModel.state.value.today)
    }

    @Test
    fun `upcoming kindling window is re-anchored at midnight`() = runTest(dispatcher) {
        val f = Fakes()
        f.flock.animals.value = listOf(animal("e1"))
        f.repro.allChecks.value = listOf(check("c1", expected = today.plusDays(100)))
        val clock = AppClock { Instant.ofEpochMilli(base + testScheduler.currentTime) }
        val viewModel = vm(f, FakeStore(), clock, dispatcher)
        backgroundScope.launch { viewModel.state.collect {} }
        advanceUntilIdle()
        assertEquals(today to today.plusDays(120), f.repro.upcomingArgs)
        assertEquals(1, viewModel.state.value.upcomingCount)
        advanceTimeBy(14L * 3_600_000L + 1_000L)
        advanceUntilIdle()
        assertEquals(tomorrow to tomorrow.plusDays(120), f.repro.upcomingArgs)
        assertEquals(1, viewModel.state.value.upcomingCount)
    }

    @Test
    fun `persisted preset is restored on start`() = runTest(dispatcher) {
        val f = Fakes()
        val store = FakeStore("YEAR")
        val clock = AppClock { Instant.ofEpochMilli(base + testScheduler.currentTime) }
        val viewModel = vm(f, store, clock, dispatcher)
        backgroundScope.launch { viewModel.state.collect {} }
        advanceUntilIdle()
        assertEquals(DashboardPeriod.Preset.YEAR, viewModel.state.value.period!!.preset)
        assertEquals(LocalDate.of(2026, 1, 1), viewModel.state.value.period!!.from)
    }

    @Test
    fun `choosing a preset persists it`() = runTest(dispatcher) {
        val f = Fakes()
        val store = FakeStore()
        val clock = AppClock { Instant.ofEpochMilli(base + testScheduler.currentTime) }
        val viewModel = vm(f, store, clock, dispatcher)
        backgroundScope.launch { viewModel.state.collect {} }
        advanceUntilIdle()
        viewModel.setPreset(DashboardPeriod.Preset.DAYS30)
        advanceUntilIdle()
        assertEquals("DAYS30", store.last)
        assertEquals(DashboardPeriod.Preset.DAYS30, viewModel.state.value.period!!.preset)
        assertEquals(today.minusDays(29), viewModel.state.value.period!!.from)
    }

    @Test
    fun `custom period is not persisted`() = runTest(dispatcher) {
        val f = Fakes()
        val store = FakeStore("MONTH")
        val clock = AppClock { Instant.ofEpochMilli(base + testScheduler.currentTime) }
        val viewModel = vm(f, store, clock, dispatcher)
        backgroundScope.launch { viewModel.state.collect {} }
        advanceUntilIdle()
        viewModel.setCustomPeriod(LocalDate.of(2026, 2, 1), LocalDate.of(2026, 3, 1))
        advanceUntilIdle()
        assertNull(store.last)
        assertEquals(DashboardPeriod.Preset.CUSTOM, viewModel.state.value.period!!.preset)
    }

    // ==================== Fakes fidèles aux contrats (lecture seule) ====================

    private class FakeBreedRepository : BreedRepository {
        val breeds = MutableStateFlow<List<Breed>>(emptyList())
        override fun observeBreeds(): Flow<List<Breed>> = breeds
        override fun searchBreeds(query: String): Flow<List<Breed>> = flowOf(emptyList())
        override suspend fun getBreed(id: String): Breed? = null
        override suspend fun saveBreed(breed: Breed): AppResult<Breed> = error("unused in read-only dashboard tests")
        override suspend fun deleteBreed(id: String): AppResult<Unit> = error("unused in read-only dashboard tests")
    }

    private class FakeFlockRepository : FlockRepository {
        val animals = MutableStateFlow<List<Animal>>(emptyList())
        val links = MutableStateFlow<List<PedigreeLink>>(emptyList())
        val lots = MutableStateFlow<List<Lot>>(emptyList())
        override fun observeAnimals(filter: AnimalFilter): Flow<List<Animal>> = animals
        override fun observeAnimal(id: String): Flow<Animal?> = flowOf(null)
        override suspend fun getAnimal(id: String): Animal? = null
        override suspend fun saveAnimal(animal: Animal): AppResult<Animal> = error("unused in read-only dashboard tests")
        override suspend fun deleteAnimal(id: String): AppResult<Unit> = error("unused in read-only dashboard tests")
        override fun observePedigreeLinks(): Flow<List<PedigreeLink>> = links
        override fun observeNames(animalId: String): Flow<List<AnimalName>> = flowOf(emptyList())
        override suspend fun addName(name: AnimalName): AppResult<AnimalName> = error("unused in read-only dashboard tests")
        override fun observeLots(): Flow<List<Lot>> = lots
        override suspend fun saveLot(lot: Lot): AppResult<Lot> = error("unused in read-only dashboard tests")
        override suspend fun deleteLot(id: String): AppResult<Unit> = error("unused in read-only dashboard tests")
        override fun observeLocations(): Flow<List<FarmLocation>> = flowOf(emptyList())
        override suspend fun saveLocation(location: FarmLocation): AppResult<FarmLocation> = error("unused in read-only dashboard tests")
        override suspend fun transferAnimal(animalId: String, toLotId: String?, reason: String?): AppResult<Unit> = error("unused in read-only dashboard tests")
        override fun observeLotHistory(animalId: String): Flow<List<AnimalLotHistory>> = flowOf(emptyList())
    }

    private class FakeDashboardRepository : DashboardRepository {
        val alertCount = MutableStateFlow<Int>(0)
        val lotCount = MutableStateFlow<Int>(0)
        override fun observeLifeStatusCounts(): Flow<Map<LifeStatus, Int>> = flowOf(emptyMap())
        override fun observeCategoryCounts(): Flow<Map<AnimalCategory, Int>> = flowOf(emptyMap())
        override fun observeAliveCount(): Flow<Int> = flowOf(0)
        override fun observeLotCount(): Flow<Int> = lotCount
        override fun observeActiveAlertCount(): Flow<Int> = alertCount
        override fun observeIncome(from: LocalDate, to: LocalDate): Flow<Double> = flowOf(0.0)
        override fun observeExpenses(from: LocalDate, to: LocalDate): Flow<Double> = flowOf(0.0)
    }

    private class FakeDashboardDomainRepository : DashboardDomainRepository {
        val lambs = MutableStateFlow<List<LambBirth>>(emptyList())
        val weighings = MutableStateFlow<List<Weighing>>(emptyList())
        val treatments = MutableStateFlow<List<Treatment>>(emptyList())
        val records = MutableStateFlow<List<HealthRecord>>(emptyList())
        val coprology = MutableStateFlow<List<CoprologyTest>>(emptyList())
        val vaccinations = MutableStateFlow<List<Vaccination>>(emptyList())
        override fun observeAllLambs(): Flow<List<LambBirth>> = lambs
        override fun observeAllWeighings(): Flow<List<Weighing>> = weighings
        override fun observeAllTreatments(): Flow<List<Treatment>> = treatments
        override fun observeAllRecords(): Flow<List<HealthRecord>> = records
        override fun observeAllCoprology(): Flow<List<CoprologyTest>> = coprology
        override fun observeAllVaccinations(): Flow<List<Vaccination>> = vaccinations
    }

    private class FakeReproductionRepository : ReproductionRepository {
        val matings = MutableStateFlow<List<Mating>>(emptyList())
        val kindlings = MutableStateFlow<List<Kindling>>(emptyList())
        val allChecks = MutableStateFlow<List<PregnancyCheck>>(emptyList())
        var upcomingArgs: Pair<LocalDate, LocalDate>? = null
        override fun observeCampaigns(): Flow<List<MatingCampaign>> = flowOf(emptyList())
        override suspend fun saveCampaign(campaign: MatingCampaign): AppResult<MatingCampaign> = error("unused in read-only dashboard tests")
        override fun observeMatings(): Flow<List<Mating>> = matings
        override fun observeMatingsForEwe(eweId: String): Flow<List<Mating>> = flowOf(emptyList())
        override suspend fun saveMating(mating: Mating): AppResult<Mating> = error("unused in read-only dashboard tests")
        override suspend fun deleteMating(id: String): AppResult<Unit> = error("unused in read-only dashboard tests")
        override suspend fun addPregnancyCheck(check: PregnancyCheck): AppResult<PregnancyCheck> = error("unused in read-only dashboard tests")
        override fun observePregnancyChecks(animalId: String): Flow<List<PregnancyCheck>> = flowOf(emptyList())
        override fun observePregnancyChecksBetween(from: LocalDate, to: LocalDate): Flow<List<PregnancyCheck>> = flowOf(emptyList())
        override fun observeUpcomingKindlings(from: LocalDate, to: LocalDate): Flow<List<PregnancyCheck>> {
            upcomingArgs = from to to
            return allChecks.map { list -> list.filter { c -> c.expectedKindlingDate?.let { !it.isBefore(from) && !it.isAfter(to) } == true } }
        }
        override suspend fun recordKindling(draft: KindlingDraft): AppResult<KindlingResult> = error("unused in read-only dashboard tests")
        override fun observeKindlings(): Flow<List<Kindling>> = kindlings
        override fun observeKindlingsForMother(motherId: String): Flow<List<Kindling>> = flowOf(emptyList())
        override fun observeKindling(id: String): Flow<Kindling?> = flowOf(null)
        override fun observeLambs(kindlingId: String): Flow<List<LambBirth>> = flowOf(emptyList())
        override suspend fun updateLamb(lamb: LambBirth): AppResult<LambBirth> = error("unused in read-only dashboard tests")
        override fun observeHeats(): Flow<List<HeatObservation>> = flowOf(emptyList())
        override suspend fun addHeat(heat: HeatObservation): AppResult<HeatObservation> = error("unused in read-only dashboard tests")
        override suspend fun deleteHeat(id: String): AppResult<Unit> = error("unused in read-only dashboard tests")
    }

    private class FakeHealthRepository : HealthRepository {
        val quarantines = MutableStateFlow<List<Quarantine>>(emptyList())
        val allTreatments = MutableStateFlow<List<Treatment>>(emptyList())
        val allVaccinations = MutableStateFlow<List<Vaccination>>(emptyList())
        var withdrawalArg: LocalDate? = null
        var vaccineDueArg: LocalDate? = null
        override fun observeRecords(animalId: String): Flow<List<HealthRecord>> = flowOf(emptyList())
        override fun observeRecentRecords(limit: Int): Flow<List<HealthRecord>> = flowOf(emptyList())
        override suspend fun addRecord(record: HealthRecord): AppResult<HealthRecord> = error("unused in read-only dashboard tests")
        override suspend fun recordTreatment(treatment: Treatment): AppResult<Treatment> = error("unused in read-only dashboard tests")
        override suspend fun deleteTreatment(id: String): AppResult<Unit> = error("unused in read-only dashboard tests")
        override fun observeTreatments(animalId: String): Flow<List<Treatment>> = flowOf(emptyList())
        override fun observeRecentTreatments(limit: Int): Flow<List<Treatment>> = flowOf(emptyList())
        override fun observeActiveWithdrawals(today: LocalDate): Flow<List<Treatment>> {
            withdrawalArg = today
            return allTreatments.map { list ->
                list.filter { t ->
                    (t.withdrawalMeatUntil?.let { !it.isBefore(today) } == true) ||
                        (t.withdrawalMilkUntil?.let { !it.isBefore(today) } == true)
                }
            }
        }
        override fun observeMedications(): Flow<List<Medication>> = flowOf(emptyList())
        override suspend fun saveMedication(medication: Medication): AppResult<Medication> = error("unused in read-only dashboard tests")
        override fun observeVaccines(): Flow<List<Vaccine>> = flowOf(emptyList())
        override suspend fun addVaccine(vaccine: Vaccine): AppResult<Vaccine> = error("unused in read-only dashboard tests")
        override suspend fun addVaccination(vaccination: Vaccination): AppResult<Vaccination> = error("unused in read-only dashboard tests")
        override suspend fun deleteVaccination(id: String): AppResult<Unit> = error("unused in read-only dashboard tests")
        override fun observeVaccinations(animalId: String): Flow<List<Vaccination>> = flowOf(emptyList())
        override fun observeVaccinationsDue(until: LocalDate): Flow<List<Vaccination>> {
            vaccineDueArg = until
            return allVaccinations.map { list -> list.filter { v -> v.nextDueDate?.let { !it.isAfter(until) } == true } }
        }
        override fun observeCoprology(animalId: String): Flow<List<CoprologyTest>> = flowOf(emptyList())
        override suspend fun addCoprology(test: CoprologyTest): AppResult<CoprologyTest> = error("unused in read-only dashboard tests")
        override fun observeRecentCoprology(limit: Int): Flow<List<CoprologyTest>> = flowOf(emptyList())
        override fun observeQuarantines(): Flow<List<Quarantine>> = flowOf(emptyList())
        override fun observeActiveQuarantines(): Flow<List<Quarantine>> = quarantines
        override suspend fun addQuarantine(quarantine: Quarantine): AppResult<Quarantine> = error("unused in read-only dashboard tests")
        override suspend fun updateQuarantine(quarantine: Quarantine): AppResult<Quarantine> = error("unused in read-only dashboard tests")
        override suspend fun updateTreatment(treatment: Treatment): AppResult<Treatment> = error("unused in read-only dashboard tests")
        override suspend fun saveVaccine(vaccine: Vaccine): AppResult<Vaccine> = error("unused in read-only dashboard tests")
        override suspend fun updateVaccination(vaccination: Vaccination): AppResult<Vaccination> = error("unused in read-only dashboard tests")
        override suspend fun deleteVaccine(id: String): AppResult<Unit> = error("unused in read-only dashboard tests")
        override suspend fun deleteMedication(id: String): AppResult<Unit> = error("unused in read-only dashboard tests")
        override fun observeTreatmentsBetween(from: LocalDate, to: LocalDate): Flow<List<Treatment>> = flowOf(emptyList())
        override fun observeRecordsBetween(from: LocalDate, to: LocalDate): Flow<List<HealthRecord>> = flowOf(emptyList())
        override fun observeCoprologyBetween(from: LocalDate, to: LocalDate): Flow<List<CoprologyTest>> = flowOf(emptyList())
        override fun observeLatestVaccinations(): Flow<List<Vaccination>> = flowOf(emptyList())
    }

    private class FakeNutritionRepository : NutritionRepository {
        val feedstuffs = MutableStateFlow<List<Feedstuff>>(emptyList())
        val stocks = MutableStateFlow<List<FeedStock>>(emptyList())
        val lowStocks = MutableStateFlow<List<FeedStock>>(emptyList())
        val distributions = MutableStateFlow<List<FeedDistribution>>(emptyList())
        override fun observeFeedstuffs(): Flow<List<Feedstuff>> = feedstuffs
        override suspend fun saveFeedstuff(feedstuff: Feedstuff): AppResult<Feedstuff> = error("unused in read-only dashboard tests")
        override suspend fun deleteFeedstuff(id: String): AppResult<Unit> = error("unused in read-only dashboard tests")
        override fun observeStocks(): Flow<List<FeedStock>> = stocks
        override fun observeLowStocks(): Flow<List<FeedStock>> = lowStocks
        override suspend fun saveStock(stock: FeedStock): AppResult<FeedStock> = error("unused in read-only dashboard tests")
        override suspend fun deleteStock(id: String): AppResult<Unit> = error("unused in read-only dashboard tests")
        override suspend fun recordStockMovement(movement: FeedStockMovement): AppResult<FeedStockMovement> = error("unused in read-only dashboard tests")
        override fun observeMovements(stockId: String): Flow<List<FeedStockMovement>> = flowOf(emptyList())
        override fun observeRations(): Flow<List<Ration>> = flowOf(emptyList())
        override suspend fun saveRation(ration: Ration, ingredients: List<RationIngredient>): AppResult<Ration> = error("unused in read-only dashboard tests")
        override suspend fun deleteRation(id: String): AppResult<Unit> = error("unused in read-only dashboard tests")
        override suspend fun rationIngredients(rationId: String): List<RationIngredient> = emptyList()
        override suspend fun recordDistribution(distribution: FeedDistribution): AppResult<FeedDistribution> = error("unused in read-only dashboard tests")
        override fun observeDistributions(): Flow<List<FeedDistribution>> = distributions
        override fun observeOutMovementsSince(from: LocalDate): Flow<List<FeedStockMovement>> = flowOf(emptyList())
        override suspend fun recordFeedPurchase(stockId: String, quantityKg: Double, unitCost: Double?, date: LocalDate, partnerId: String?, recordExpense: Boolean, currency: String, label: String?): AppResult<FeedStockMovement> = error("unused in read-only dashboard tests")
        override suspend fun distributeRation(rationId: String, lotId: String?, animalId: String?, headCount: Int, date: LocalDate, stockByFeedstuff: Map<String, String>): AppResult<List<FeedDistribution>> = error("unused in read-only dashboard tests")
    }

    private class FakeEconomicsRepository : EconomicsRepository {
        val transactions = MutableStateFlow<List<FinancialTransaction>>(emptyList())
        override fun observeTransactions(): Flow<List<FinancialTransaction>> = transactions
        override fun observeTransactionsBetween(from: LocalDate, to: LocalDate): Flow<List<FinancialTransaction>> = flowOf(emptyList())
        override fun observeTransactionsForAnimal(animalId: String): Flow<List<FinancialTransaction>> = flowOf(emptyList())
        override suspend fun addTransaction(transaction: FinancialTransaction): AppResult<FinancialTransaction> = error("unused in read-only dashboard tests")
        override suspend fun saveTransaction(transaction: FinancialTransaction): AppResult<FinancialTransaction> = error("unused in read-only dashboard tests")
        override suspend fun deleteTransaction(id: String): AppResult<Unit> = error("unused in read-only dashboard tests")
        override fun observeTotal(type: TransactionType, from: LocalDate, to: LocalDate): Flow<Double> = flowOf(0.0)
        override fun observeCategoryTotals(type: TransactionType, from: LocalDate, to: LocalDate): Flow<List<CategoryTotal>> = flowOf(emptyList())
        override fun observePartners(): Flow<List<Partner>> = flowOf(emptyList())
        override suspend fun addPartner(partner: Partner): AppResult<Partner> = error("unused in read-only dashboard tests")
        override suspend fun savePartner(partner: Partner): AppResult<Partner> = error("unused in read-only dashboard tests")
        override suspend fun deletePartner(id: String): AppResult<Unit> = error("unused in read-only dashboard tests")
        override suspend fun recordAnimalSale(animalId: String, transaction: FinancialTransaction): AppResult<FinancialTransaction> = error("unused in read-only dashboard tests")
    }

    private class FakeProductionRepository : ProductionRepository {
        val shearings = MutableStateFlow<List<ShearingRecord>>(emptyList())
        val milk = MutableStateFlow<List<MilkRecord>>(emptyList())
        override fun observeShearings(animalId: String): Flow<List<ShearingRecord>> = flowOf(emptyList())
        override fun observeAllShearings(): Flow<List<ShearingRecord>> = shearings
        override fun observeShearingsBetween(from: LocalDate, to: LocalDate): Flow<List<ShearingRecord>> = flowOf(emptyList())
        override suspend fun addShearing(record: ShearingRecord): AppResult<ShearingRecord> = error("unused in read-only dashboard tests")
        override suspend fun deleteShearing(id: String): AppResult<Unit> = error("unused in read-only dashboard tests")
        override fun observeMilk(animalId: String): Flow<List<MilkRecord>> = flowOf(emptyList())
        override fun observeAllMilk(): Flow<List<MilkRecord>> = milk
        override fun observeMilkBetween(from: LocalDate, to: LocalDate): Flow<List<MilkRecord>> = flowOf(emptyList())
        override suspend fun addMilk(record: MilkRecord): AppResult<MilkRecord> = error("unused in read-only dashboard tests")
        override suspend fun deleteMilk(id: String): AppResult<Unit> = error("unused in read-only dashboard tests")
        override suspend fun recordWoolSale(shearingIds: List<String>, transaction: FinancialTransaction): AppResult<FinancialTransaction> = error("unused in read-only dashboard tests")
        override suspend fun recordMilkDelivery(delivery: MilkDelivery, recordIncome: Boolean): AppResult<MilkDelivery> = error("unused in read-only dashboard tests")
        override suspend fun deleteMilkDelivery(id: String): AppResult<Unit> = error("unused in read-only dashboard tests")
        override fun observeDeliveriesBetween(from: LocalDate, to: LocalDate): Flow<List<MilkDelivery>> = flowOf(emptyList())
    }

    private class FakeSettingsRepository : SettingsRepository {
        val prefs = MutableStateFlow<AppPreferences>(AppPreferences())
        override fun observePreferences(): Flow<AppPreferences> = prefs
        override suspend fun setLanguage(language: AppLanguage?): AppResult<Unit> = error("unused in read-only dashboard tests")
        override suspend fun setCurrency(code: String): AppResult<Unit> = error("unused in read-only dashboard tests")
        override suspend fun createOrUpdateFarm(name: String, ownerName: String?, country: FarmCountry): AppResult<FarmProfile> = error("unused in read-only dashboard tests")
        override suspend fun completeOnboarding(): AppResult<Unit> = error("unused in read-only dashboard tests")
        override suspend fun setHighContrast(enabled: Boolean): AppResult<Unit> = error("unused in read-only dashboard tests")
        override suspend fun setThemeMode(mode: ThemeMode): AppResult<Unit> = error("unused in read-only dashboard tests")
        override suspend fun setDynamicColor(enabled: Boolean): AppResult<Unit> = error("unused in read-only dashboard tests")
        override suspend fun setMilkRecordingEnabled(enabled: Boolean): AppResult<Unit> = error("unused in read-only dashboard tests")
        override suspend fun setAutoBackupEnabled(enabled: Boolean): AppResult<Unit> = error("unused in read-only dashboard tests")
        override suspend fun setAdviceEnabled(enabled: Boolean): AppResult<Unit> = error("unused in read-only dashboard tests")
        override suspend fun setTaskRemindersEnabled(enabled: Boolean): AppResult<Unit> = error("unused in read-only dashboard tests")
        override suspend fun setTaskReminderHour(hour: Int): AppResult<Unit> = error("unused in read-only dashboard tests")
    }
}