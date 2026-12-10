package com.ovigest.core.database

import android.content.Context
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ovigest.core.common.id.DeviceIdProvider
import com.ovigest.core.common.id.newUuid
import com.ovigest.core.common.id.referenceUuid
import com.ovigest.core.common.result.AppResult
import com.ovigest.core.common.time.AppClock
import com.ovigest.core.database.repository.CommunicationRepositoryImpl
import com.ovigest.core.database.repository.FlockRepositoryImpl
import com.ovigest.core.database.repository.InfrastructureRepositoryImpl
import com.ovigest.core.database.repository.TaskRepositoryImpl
import com.ovigest.core.database.seed.SeedData
import com.ovigest.core.database.sync.SyncVersionTracker
import com.ovigest.core.database.sync.SyncWriter
import com.ovigest.core.domain.model.Animal
import com.ovigest.core.domain.model.AnimalCategory
import com.ovigest.core.domain.model.Contact
import com.ovigest.core.domain.model.ContactCategory
import com.ovigest.core.domain.model.FarmLocation
import com.ovigest.core.domain.model.LifeStatus
import com.ovigest.core.domain.model.LocationKind
import com.ovigest.core.domain.model.Lot
import com.ovigest.core.domain.model.LotPurpose
import com.ovigest.core.domain.model.PhysiologicalStatus
import com.ovigest.core.domain.model.Sex
import com.ovigest.core.domain.model.Species
import com.ovigest.core.domain.model.TaskAnchorContext
import com.ovigest.core.domain.model.TaskDomain
import com.ovigest.core.domain.model.TaskPlan
import com.ovigest.core.domain.model.TaskPriority
import com.ovigest.core.domain.model.TaskRecurrence
import com.ovigest.core.domain.model.TaskStatus
import com.ovigest.core.domain.model.TaskTemplate
import dagger.Lazy
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant
import java.time.LocalDate

/**
 * CORRECTIFS DB‑1…DB‑6 — garde‑fous d'intégrité ajoutés à la passerelle d'écriture.
 * Même harness que les suites existantes (horloge/identité fixes, SeedData, SyncWriter réel).
 * Exécution : ./gradlew :core:database:connectedDebugAndroidTest
 */
@RunWith(AndroidJUnit4::class)
class DatabaseIntegrityGuardsTest {

    private lateinit var db: OvigestDatabase
    private lateinit var flock: FlockRepositoryImpl
    private lateinit var infra: InfrastructureRepositoryImpl
    private lateinit var tasks: TaskRepositoryImpl
    private lateinit var communication: CommunicationRepositoryImpl

    private val fixedNow: Instant = Instant.parse("2026-12-04T08:00:00Z")
    private val today: LocalDate = LocalDate.of(2026, 12, 4)
    private val clock = object : AppClock { override fun now(): Instant = fixedNow }
    private val device = object : DeviceIdProvider { override suspend fun deviceId(): String = "test-device" }

    @Before
    fun setup() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, OvigestDatabase::class.java)
            .addCallback(object : RoomDatabase.Callback() {
                override fun onCreate(db: SupportSQLiteDatabase) = SeedData.seed(db)
            })
            .build()
        val tracker = SyncVersionTracker(Lazy { db }, device)
        val writer = SyncWriter(db, clock, device, tracker)
        flock = FlockRepositoryImpl(db.flockDao(), db.eventDao(), writer)
        infra = InfrastructureRepositoryImpl(db.infrastructureDao(), db.flockDao(), db.nutritionDao(), db.economicsDao(), db.eventDao(), writer)
        tasks = TestGraph.taskRepository(context, db, fixedNow, "test-device")
        communication = CommunicationRepositoryImpl(db.communicationDao(), clock, db)
    }

    @After
    fun teardown() { db.close() }

    private fun location(name: String, parentId: String? = null) =
        FarmLocation(newUuid(), name, LocationKind.BARN, parentId, null, null, fixedNow, fixedNow, null)

    private fun animal(code: String) = Animal(
        id = newUuid(), internalCode = code, earTag = null, rfidCode = null, qrCode = null,
        species = Species.SHEEP, breedId = referenceUuid("breed", "Barbarine"), sex = Sex.FEMALE,
        birthDate = LocalDate.of(2024, 1, 1), birthWeightKg = 3.5,
        category = AnimalCategory.BREEDING_EWE, physiologicalStatus = PhysiologicalStatus.OPEN,
        lifeStatus = LifeStatus.ALIVE, motherId = null, fatherId = null, lotId = null, locationId = null,
        notes = null, createdAt = fixedNow, updatedAt = fixedNow, deletedAt = null,
    )

    // ---- DB‑1 : hiérarchie d'emplacements ----

    @Test
    fun location_blankName_isRefused() = runTest {
        val result = flock.saveLocation(location("   "))
        assertTrue(result is AppResult.Failure)
        assertEquals("location_name_required", (result as AppResult.Failure).error.code)
        assertTrue(flock.observeLocations().first().isEmpty())
    }

    @Test
    fun location_selfParent_isRefused() = runTest {
        val a = location("Bergerie A")
        assertTrue(flock.saveLocation(a) is AppResult.Success)
        val result = flock.saveLocation(a.copy(parentId = a.id))
        assertTrue(result is AppResult.Failure)
        assertEquals("location_cycle", (result as AppResult.Failure).error.code)
        assertNull(db.flockDao().getLocation(a.id)!!.parentId)
    }

    @Test
    fun location_twoNodeCycle_isRefused() = runTest {
        val a = location("A")
        assertTrue(flock.saveLocation(a) is AppResult.Success)
        val b = location("B", parentId = a.id)
        assertTrue(flock.saveLocation(b) is AppResult.Success)
        // A devient enfant de B alors que B est enfant de A → cycle refusé.
        val result = flock.saveLocation(a.copy(parentId = b.id))
        assertTrue(result is AppResult.Failure)
        assertEquals("location_cycle", (result as AppResult.Failure).error.code)
        assertNull(db.flockDao().getLocation(a.id)!!.parentId)
    }

    @Test
    fun location_missingParent_isRefused() = runTest {
        val result = flock.saveLocation(location("Orphelin", parentId = newUuid()))
        assertTrue(result is AppResult.Failure)
        assertEquals("not_found", (result as AppResult.Failure).error.code)
    }

    @Test
    fun location_validParent_succeeds() = runTest {
        val a = location("A")
        assertTrue(flock.saveLocation(a) is AppResult.Success)
        val b = location("B", parentId = a.id)
        assertTrue(flock.saveLocation(b) is AppResult.Success)
        assertEquals(a.id, db.flockDao().getLocation(b.id)!!.parentId)
    }

    // ---- DB‑2 : suppression d'emplacement avec enfants actifs ----

    @Test
    fun deleteLocation_withActiveChild_isRefused() = runTest {
        val parent = location("Parent")
        assertTrue(flock.saveLocation(parent) is AppResult.Success)
        assertTrue(flock.saveLocation(location("Enfant", parentId = parent.id)) is AppResult.Success)
        val result = infra.deleteLocation(parent.id)
        assertTrue(result is AppResult.Failure)
        assertEquals("location_in_use", (result as AppResult.Failure).error.code)
        assertNull(db.flockDao().getLocation(parent.id)!!.deletedAt)
    }

    @Test
    fun deleteLocation_leaf_succeeds() = runTest {
        val leaf = location("Feuille")
        assertTrue(flock.saveLocation(leaf) is AppResult.Success)
        assertTrue(infra.deleteLocation(leaf.id) is AppResult.Success)
        assertNotNull(db.flockDao().getLocation(leaf.id)!!.deletedAt)
    }

    // ---- DB‑3 : transfert d'un animal supprimé ----

    @Test
    fun transfer_softDeletedAnimal_isRefused() = runTest {
        val a = animal("T001")
        assertTrue(flock.saveAnimal(a) is AppResult.Success)
        val lot = Lot(newUuid(), "Lot", LotPurpose.FATTENING, null, null, null, fixedNow, fixedNow, null)
        assertTrue(flock.saveLot(lot) is AppResult.Success)
        assertTrue(flock.deleteAnimal(a.id) is AppResult.Success)
        val result = flock.transferAnimal(a.id, lot.id, "test")
        assertTrue(result is AppResult.Failure)
        assertEquals("animal_not_found", (result as AppResult.Failure).error.code)
        assertTrue(flock.observeLotHistory(a.id).first().isEmpty())
    }

    // ---- DB‑4 : plan issu d'un modèle inexistant ----

    @Test
    fun savePlan_missingTemplate_isRefused() = runTest {
        val plan = TaskPlan(
            id = newUuid(), catalogKey = null, templateId = newUuid(), titleOverride = null,
            domain = TaskDomain.FLOCK, recurrence = TaskRecurrence.Daily, startDate = today, graceDays = 3,
            reminderEnabled = true, assigneeId = null, lotId = null, active = true, notes = null,
            createdAt = fixedNow, updatedAt = fixedNow, deletedAt = null,
        )
        val result = tasks.savePlan(plan)
        assertTrue(result is AppResult.Failure)
        assertEquals("task_not_found", (result as AppResult.Failure).error.code)
        assertTrue(tasks.observePlans().first().isEmpty())
    }

    // ---- DB‑5 : coût de complétion non fini / négatif ----

    private suspend fun materializedOccurrenceId(): String {
        val template = TaskTemplate(
            id = newUuid(), title = "Avec coût", description = null, domain = TaskDomain.FLOCK,
            recurrence = TaskRecurrence.Once(today.toEpochDay()), steps = emptyList(),
            estimatedMinutes = 30, priority = TaskPriority.NORMAL, graceDays = 3,
            createdAt = fixedNow, updatedAt = fixedNow, deletedAt = null,
        )
        val tpl = (tasks.saveTemplate(template) as AppResult.Success).data
        val plan = TaskPlan(
            id = newUuid(), catalogKey = null, templateId = tpl.id, titleOverride = null,
            domain = TaskDomain.FLOCK, recurrence = TaskRecurrence.Once(today.toEpochDay()), startDate = today,
            graceDays = 3, reminderEnabled = true, assigneeId = null, lotId = null, active = true, notes = null,
            createdAt = fixedNow, updatedAt = fixedNow, deletedAt = null,
        )
        tasks.savePlan(plan)
        tasks.materializeHorizon(today, 1, TaskAnchorContext())
        return tasks.observeOccurrences(today, today).first().single().id
    }

    @Test
    fun completeOccurrence_infiniteCost_isRefused_andNothingWritten() = runTest {
        val id = materializedOccurrenceId()
        val result = tasks.completeOccurrence(id, Double.POSITIVE_INFINITY, null)
        assertTrue(result is AppResult.Failure)
        assertEquals("cost_invalid", (result as AppResult.Failure).error.code)
        val occ = tasks.observeOccurrence(id).first()!!
        assertEquals(TaskStatus.PLANNED, occ.status)
        assertNull(occ.costAmount)
    }

    @Test
    fun completeOccurrence_negativeCost_isRefused() = runTest {
        val id = materializedOccurrenceId()
        val result = tasks.completeOccurrence(id, -5.0, null)
        assertTrue(result is AppResult.Failure)
        assertEquals("cost_invalid", (result as AppResult.Failure).error.code)
    }

    @Test
    fun completeOccurrence_finiteCost_stillSucceeds() = runTest {
        val id = materializedOccurrenceId()
        assertTrue(tasks.completeOccurrence(id, 120.0, "tx-1") is AppResult.Success)
        val occ = tasks.observeOccurrence(id).first()!!
        assertEquals(TaskStatus.DONE, occ.status)
        assertEquals(120.0, occ.costAmount!!, 1e-9)
    }

    // ---- DB‑6 : upsert contact atomique ----

    @Test
    fun saveContact_upsert_keepsSingleRow() = runTest {
        val contact = Contact(
            id = newUuid(), name = "Dr A", category = ContactCategory.VETERINARIAN,
            phone = null, email = null, organization = null, notes = null,
            createdAt = fixedNow, updatedAt = fixedNow, deletedAt = null,
        )
        assertTrue(communication.saveContact(contact) is AppResult.Success)
        assertTrue(communication.saveContact(contact.copy(name = "Dr A modifié")) is AppResult.Success)
        val all = communication.observeContacts().first()
        assertEquals(1, all.size)
        assertEquals("Dr A modifié", all.single().name)
    }
}