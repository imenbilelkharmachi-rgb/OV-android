package com.ovigest.feature.infrastructure

import com.ovigest.core.common.result.AppResult
import com.ovigest.core.common.result.appError
import com.ovigest.core.common.time.AppClock
import com.ovigest.core.domain.model.Animal
import com.ovigest.core.domain.model.AnimalLotHistory
import com.ovigest.core.domain.model.AnimalName
import com.ovigest.core.domain.model.AppLanguage
import com.ovigest.core.domain.model.AppPreferences
import com.ovigest.core.domain.model.Equipment
import com.ovigest.core.domain.model.EquipmentKind
import com.ovigest.core.domain.model.FarmCountry
import com.ovigest.core.domain.model.FarmLocation
import com.ovigest.core.domain.model.FarmProfile
import com.ovigest.core.domain.model.LifeStatus
import com.ovigest.core.domain.model.LocationKind
import com.ovigest.core.domain.model.Lot
import com.ovigest.core.domain.model.MaintenanceStatus
import com.ovigest.core.domain.model.MaintenanceTask
import com.ovigest.core.domain.model.PedigreeLink
import com.ovigest.core.domain.model.ThemeMode
import com.ovigest.core.domain.repository.AnimalFilter
import com.ovigest.core.domain.repository.FlockRepository
import com.ovigest.core.domain.repository.InfrastructureRepository
import com.ovigest.core.domain.repository.SettingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

/**
 * Tests JVM du ViewModel Infrastructure (fake repositories fidèles aux contrats,
 * pattern feature/settings). Couvre : validation capacité, notes, annulation, report,
 * complétion + prochaine maintenance, filtres, recherche, occupation.
 * Exécution : ./gradlew :feature:infrastructure:testDebugUnitTest
 */
@OptIn(ExperimentalCoroutinesApi::class)
class InfrastructureViewModelTest {

    private val mainDispatcher = StandardTestDispatcher()
    private val now: Instant = Instant.parse("2026-06-15T10:00:00Z")
    private val today: LocalDate = LocalDate.of(2026, 6, 15)
    private val clock = AppClock { now }

    @Before fun setUp() { Dispatchers.setMain(mainDispatcher) }
    @After fun tearDown() { Dispatchers.resetMain() }

    private fun animal(id: String, locationId: String? = null, lotId: String? = null) =
        Animal(id = id, internalCode = id, locationId = locationId, lotId = lotId, createdAt = now, updatedAt = now)

    private fun task(
        id: String, due: LocalDate, status: MaintenanceStatus = MaintenanceStatus.PLANNED,
        equipmentId: String? = null, locationId: String? = null,
    ) = MaintenanceTask(id = id, title = id, equipmentId = equipmentId, locationId = locationId, dueDate = due,
        status = status, createdAt = now, updatedAt = now)

    /** Fake fidèle au contrat InfrastructureRepository (y compris cancelTask). */
    private class FakeInfrastructureRepository(private val now: Instant) : InfrastructureRepository {
        val equipment = MutableStateFlow<List<Equipment>>(emptyList())
        val tasks = MutableStateFlow<List<MaintenanceTask>>(emptyList())
        var failNext = false

        override fun observeEquipment(): Flow<List<Equipment>> = equipment
        override suspend fun saveEquipment(equipment: Equipment): AppResult<Equipment> {
            this.equipment.value = this.equipment.value.filterNot { it.id == equipment.id } + equipment
            return AppResult.Success(equipment)
        }
        override suspend fun deleteEquipment(id: String): AppResult<Unit> {
            equipment.value = equipment.value.map { if (it.id == id) it.copy(deletedAt = now) else it }
            return AppResult.Success(Unit)
        }
        override fun observeTasks(status: MaintenanceStatus?): Flow<List<MaintenanceTask>> =
            tasks.map { list -> if (status == null) list else list.filter { it.status == status } }
        override suspend fun saveTask(task: MaintenanceTask): AppResult<MaintenanceTask> {
            if (failNext) { failNext = false; return AppResult.failure(appError("unexpected", "error_unexpected")) }
            val existing = tasks.value.firstOrNull { it.id == task.id }
            val model = task.copy(
                status = existing?.status ?: MaintenanceStatus.PLANNED,
                completedDate = existing?.completedDate,
                transactionId = existing?.transactionId,
                cost = existing?.cost ?: task.cost,
                createdAt = existing?.createdAt ?: now,
                updatedAt = now,
            )
            tasks.value = tasks.value.filterNot { it.id == model.id } + model
            return AppResult.Success(model)
        }
        override suspend fun completeTask(taskId: String, date: LocalDate, cost: Double?, recordExpense: Boolean, currency: String): AppResult<MaintenanceTask> {
            if (failNext) { failNext = false; return AppResult.failure(appError("unexpected", "error_unexpected")) }
            val existing = tasks.value.firstOrNull { it.id == taskId }
                ?: return AppResult.failure(appError("not_found", "error_not_found"))
            if (existing.status != MaintenanceStatus.PLANNED) return AppResult.failure(appError("task_not_planned", "error_task_not_planned"))
            val model = existing.copy(status = MaintenanceStatus.DONE, completedDate = date, cost = cost, updatedAt = now)
            tasks.value = tasks.value.map { if (it.id == taskId) model else it }
            return AppResult.Success(model)
        }
        override suspend fun cancelTask(id: String): AppResult<MaintenanceTask> {
            val existing = tasks.value.firstOrNull { it.id == id }
                ?: return AppResult.failure(appError("not_found", "error_not_found"))
            if (existing.status != MaintenanceStatus.PLANNED) return AppResult.failure(appError("task_not_cancellable", "error_task_not_cancellable"))
            val model = existing.copy(status = MaintenanceStatus.CANCELLED, updatedAt = now)
            tasks.value = tasks.value.map { if (it.id == id) model else it }
            return AppResult.Success(model)
        }
        override suspend fun deleteTask(id: String): AppResult<Unit> {
            tasks.value = tasks.value.map { if (it.id == id) it.copy(deletedAt = now) else it }
            return AppResult.Success(Unit)
        }
        override suspend fun deleteLocation(id: String): AppResult<Unit> = AppResult.Success(Unit)
    }

    /** Fake fidèle au contrat FlockRepository (15 méthodes). */
    private class FakeFlockRepository(private val now: Instant) : FlockRepository {
        val locations = MutableStateFlow<List<FarmLocation>>(emptyList())
        val lots = MutableStateFlow<List<Lot>>(emptyList())
        val animals = MutableStateFlow<List<Animal>>(emptyList())

        override fun observeAnimals(filter: AnimalFilter): Flow<List<Animal>> =
            animals.map { list -> list.filter { filter.lifeStatus == null || it.lifeStatus == filter.lifeStatus } }
        override fun observeAnimal(id: String): Flow<Animal?> = animals.map { list -> list.firstOrNull { it.id == id } }
        override suspend fun getAnimal(id: String): Animal? = animals.value.firstOrNull { it.id == id }
        override suspend fun saveAnimal(animal: Animal): AppResult<Animal> {
            animals.value = animals.value.filterNot { it.id == animal.id } + animal
            return AppResult.Success(animal)
        }
        override suspend fun deleteAnimal(id: String): AppResult<Unit> = AppResult.Success(Unit)
        override fun observePedigreeLinks(): Flow<List<PedigreeLink>> = flowOf(emptyList())
        override fun observeNames(animalId: String): Flow<List<AnimalName>> = flowOf(emptyList())
        override suspend fun addName(name: AnimalName): AppResult<AnimalName> = AppResult.Success(name)
        override fun observeLots(): Flow<List<Lot>> = lots
        override suspend fun saveLot(lot: Lot): AppResult<Lot> {
            lots.value = lots.value.filterNot { it.id == lot.id } + lot
            return AppResult.Success(lot)
        }
        override suspend fun deleteLot(id: String): AppResult<Unit> = AppResult.Success(Unit)
        override fun observeLocations(): Flow<List<FarmLocation>> = locations
        override suspend fun saveLocation(location: FarmLocation): AppResult<FarmLocation> {
            locations.value = locations.value.filterNot { it.id == location.id } + location
            return AppResult.Success(location)
        }
        override suspend fun transferAnimal(animalId: String, toLotId: String?, reason: String?): AppResult<Unit> = AppResult.Success(Unit)
        override fun observeLotHistory(animalId: String): Flow<List<AnimalLotHistory>> = flowOf(emptyList())
    }

    /** Fake fidèle au contrat SettingsRepository (13 méthodes). */
    private class FakeSettingsRepository : SettingsRepository {
        val prefs = MutableStateFlow(AppPreferences())
        override fun observePreferences(): Flow<AppPreferences> = prefs
        override suspend fun setLanguage(language: AppLanguage?): AppResult<Unit> { prefs.value = prefs.value.copy(language = language); return AppResult.Success(Unit) }
        override suspend fun setCurrency(code: String): AppResult<Unit> { prefs.value = prefs.value.copy(currencyCode = code); return AppResult.Success(Unit) }
        override suspend fun createOrUpdateFarm(name: String, ownerName: String?, country: FarmCountry): AppResult<FarmProfile> =
            AppResult.Success(FarmProfile(name, ownerName, country, Instant.EPOCH))
        override suspend fun completeOnboarding(): AppResult<Unit> = AppResult.Success(Unit)
        override suspend fun setHighContrast(enabled: Boolean): AppResult<Unit> = AppResult.Success(Unit)
        override suspend fun setDynamicColor(enabled: Boolean): AppResult<Unit> = AppResult.Success(Unit)
        override suspend fun setThemeMode(mode: ThemeMode): AppResult<Unit> = AppResult.Success(Unit)
        override suspend fun setMilkRecordingEnabled(enabled: Boolean): AppResult<Unit> = AppResult.Success(Unit)
        override suspend fun setAutoBackupEnabled(enabled: Boolean): AppResult<Unit> = AppResult.Success(Unit)
        override suspend fun setAdviceEnabled(enabled: Boolean): AppResult<Unit> = AppResult.Success(Unit)
        override suspend fun setTaskRemindersEnabled(enabled: Boolean): AppResult<Unit> = AppResult.Success(Unit)
        override suspend fun setTaskReminderHour(hour: Int): AppResult<Unit> = AppResult.Success(Unit)
    }

    private class Fixture {
        val infra = FakeInfrastructureRepository(Instant.parse("2026-06-15T10:00:00Z"))
        val flock = FakeFlockRepository(Instant.parse("2026-06-15T10:00:00Z"))
        val settings = FakeSettingsRepository()
    }

    private fun TestScope.viewModel(fixture: Fixture): InfrastructureViewModel {
        val vm = InfrastructureViewModel(fixture.infra, fixture.flock, fixture.settings, clock)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.state.collect { } }
        return vm
    }

    @Test fun saveLocation_invalidCapacity_usesDedicatedErrorKey() = runTest {
        val f = Fixture(); val vm = viewModel(f); advanceUntilIdle()
        vm.saveLocation(null, "Bergerie", LocationKind.BARN, null, "abc")
        advanceUntilIdle()
        assertEquals("infra_error_capacity_invalid", vm.state.value.errorKey)
        assertTrue(f.flock.locations.value.isEmpty())
        vm.clearError(); assertNull(vm.state.value.errorKey)
    }

    @Test fun saveLocation_normalizesNotes_andParsesCapacity() = runTest {
        val f = Fixture(); val vm = viewModel(f); advanceUntilIdle()
        vm.saveLocation(null, "  Bergerie  ", LocationKind.BARN, null, "10", "  note  ")
        advanceUntilIdle()
        val saved = f.flock.locations.value.single()
        assertEquals("Bergerie", saved.name)
        assertEquals(10, saved.capacity)
        assertEquals("note", saved.notes)
        vm.saveLocation(saved.id, "Bergerie", LocationKind.BARN, null, "10", "   ")
        advanceUntilIdle()
        assertNull(f.flock.locations.value.single().notes)
    }

    @Test fun cancelTask_planned_isCancelled() = runTest {
        val f = Fixture(); f.infra.tasks.value = listOf(task("t1", today.plusDays(2)))
        val vm = viewModel(f); advanceUntilIdle()
        vm.cancelTask(f.infra.tasks.value.single()); advanceUntilIdle()
        assertEquals(MaintenanceStatus.CANCELLED, f.infra.tasks.value.single().status)
        assertNull(vm.state.value.errorKey)
    }

    @Test fun cancelTask_done_isRefused() = runTest {
        val f = Fixture(); f.infra.tasks.value = listOf(task("t1", today, status = MaintenanceStatus.DONE))
        val vm = viewModel(f); advanceUntilIdle()
        vm.cancelTask(f.infra.tasks.value.single()); advanceUntilIdle()
        assertEquals("error_task_not_cancellable", vm.state.value.errorKey)
        assertEquals(MaintenanceStatus.DONE, f.infra.tasks.value.single().status)
    }

    @Test fun postponeTask_shiftsDueDate_keepsStatus() = runTest {
        val f = Fixture(); f.infra.tasks.value = listOf(task("t1", today.plusDays(2)))
        val vm = viewModel(f); advanceUntilIdle()
        vm.postponeTask(f.infra.tasks.value.single(), 7L); advanceUntilIdle()
        val saved = f.infra.tasks.value.single()
        assertEquals(today.plusDays(9), saved.dueDate)
        assertEquals(MaintenanceStatus.PLANNED, saved.status)
    }

    @Test fun completeTask_withNextDue_createsFollowUpTask() = runTest {
        val f = Fixture(); f.infra.tasks.value = listOf(task("t1", today, equipmentId = "E1", locationId = "L1"))
        val vm = viewModel(f); advanceUntilIdle()
        vm.completeTask(f.infra.tasks.value.single(), today, "12,5", true, today.plusDays(30))
        advanceUntilIdle()
        val done = f.infra.tasks.value.first { it.id == "t1" }
        assertEquals(MaintenanceStatus.DONE, done.status)
        assertEquals(12.5, done.cost!!, 1e-9)
        val followUp = f.infra.tasks.value.first { it.id != "t1" }
        assertEquals(MaintenanceStatus.PLANNED, followUp.status)
        assertEquals(today.plusDays(30), followUp.dueDate)
        assertEquals("t1", followUp.title)
        assertEquals("E1", followUp.equipmentId)
        assertEquals("L1", followUp.locationId)
        assertNull(vm.state.value.errorKey)
    }

    @Test fun completeTask_nextDueNotAfterCompletion_isRejected() = runTest {
        val f = Fixture(); f.infra.tasks.value = listOf(task("t1", today))
        val vm = viewModel(f); advanceUntilIdle()
        vm.completeTask(f.infra.tasks.value.single(), today, "", false, today)
        advanceUntilIdle()
        assertEquals("infra_error_next_due_past", vm.state.value.errorKey)
        assertEquals(MaintenanceStatus.PLANNED, f.infra.tasks.value.single().status)
        assertEquals(1, f.infra.tasks.value.size)
    }

    @Test fun completeTask_repositoryFailure_noFollowUp() = runTest {
        val f = Fixture(); f.infra.tasks.value = listOf(task("t1", today))
        val vm = viewModel(f); advanceUntilIdle()
        f.infra.failNext = true
        vm.completeTask(f.infra.tasks.value.single(), today, "", false, today.plusDays(30))
        advanceUntilIdle()
        assertEquals("error_unexpected", vm.state.value.errorKey)
        assertEquals(1, f.infra.tasks.value.size)
        assertEquals(MaintenanceStatus.PLANNED, f.infra.tasks.value.single().status)
    }

    @Test fun filters_statusAndUrgency_areExclusive() = runTest {
        val f = Fixture()
        f.infra.tasks.value = listOf(
            task("overdue", today.minusDays(3)),
            task("later", today.plusDays(20)),
            task("done", today.minusDays(1), status = MaintenanceStatus.DONE),
        )
        val vm = viewModel(f); advanceUntilIdle()
        vm.setUrgencyFilter(InfrastructureAnalytics.MaintenanceUrgency.OVERDUE); advanceUntilIdle()
        assertEquals(listOf("overdue"), vm.state.value.tasks.map { it.id })
        assertNull(vm.state.value.statusFilter)
        vm.setStatusFilter(MaintenanceStatus.DONE); advanceUntilIdle()
        assertEquals(listOf("done"), vm.state.value.tasks.map { it.id })
        assertNull(vm.state.value.urgencyFilter)
    }

    @Test fun equipmentSearch_bySerial() = runTest {
        val f = Fixture()
        f.infra.equipment.value = listOf(
            Equipment(id = "E1", name = "Abreuvoir nord", kind = EquipmentKind.WATERER, serialNumber = "SN-42", createdAt = now, updatedAt = now),
            Equipment(id = "E2", name = "Mangeoire", kind = EquipmentKind.FEEDER, createdAt = now, updatedAt = now),
        )
        val vm = viewModel(f); advanceUntilIdle()
        vm.setEquipmentQuery("sn-42"); advanceUntilIdle()
        assertEquals(listOf("E1"), vm.state.value.equipment.map { it.id })
        vm.setEquipmentQuery(""); vm.setEquipmentKindFilter(EquipmentKind.FEEDER); advanceUntilIdle()
        assertEquals(listOf("E2"), vm.state.value.equipment.map { it.id })
    }

    @Test fun occupancyAndOverview_areExposed() = runTest {
        val f = Fixture()
        f.flock.locations.value = listOf(FarmLocation(id = "L1", name = "Case 1", kind = LocationKind.PEN, capacity = 1, createdAt = now, updatedAt = now))
        f.flock.lots.value = listOf(Lot(id = "lot1", name = "Lot 1", locationId = "L1", createdAt = now, updatedAt = now))
        f.flock.animals.value = listOf(animal("a1", locationId = "L1"), animal("a2", lotId = "lot1"), animal("a3"))
        val vm = viewModel(f); advanceUntilIdle()
        val occ = vm.state.value.occupancies.single()
        assertEquals(2, occ.totalAlive)
        assertTrue(occ.overCapacity)
        assertEquals(2, vm.state.value.overview.housedAnimals)
        assertEquals(1, vm.state.value.overview.unassignedAnimals)
        assertEquals(1, vm.state.value.overview.overCapacityLocations)
    }
}