package com.ovigest.core.database

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ovigest.core.common.id.EntityTypes
import com.ovigest.core.common.result.AppResult
import com.ovigest.core.domain.model.SyncOperation
import com.ovigest.core.domain.model.TaskAnchorContext
import com.ovigest.core.domain.model.TaskDomain
import com.ovigest.core.domain.model.TaskPlan
import com.ovigest.core.domain.model.TaskPriority
import com.ovigest.core.domain.model.TaskRecurrence
import com.ovigest.core.domain.model.TaskStatus
import com.ovigest.core.domain.model.TaskStep
import com.ovigest.core.domain.model.TaskTemplate
import com.ovigest.core.domain.model.TaskWorker
import com.ovigest.core.domain.model.WorkerRole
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
 * LOT ASSISTANT — tests instrumentés : idempotence, tombstones, versions uniques,
 * reprise d'exécution, intégrité du changelog, désactivation en cascade.
 * Le harness (clock/device fixes, builder Room) est celui des tests existants du module.
 * Exécution : ./gradlew :core:database:connectedDebugAndroidTest
 */
@RunWith(AndroidJUnit4::class)
class TaskAssistantRepositoryTest {

    private lateinit var context: Context
    private lateinit var db: OvigestDatabase
    private lateinit var repository: com.ovigest.core.database.repository.TaskRepositoryImpl

    private val fixedNow: Instant = Instant.parse("2026-12-04T08:00:00Z")
    private val today: LocalDate = LocalDate.of(2026, 12, 4)

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, OvigestDatabase::class.java).allowMainThreadQueries().build()
        repository = TestGraph.taskRepository(context, db, fixedNow, "test-device")
    }

    @After
    fun tearDown() { db.close() }

    private fun worker(name: String) = TaskWorker(
        id = com.ovigest.core.common.id.newUuid(), name = name, role = WorkerRole.SHEPHERD,
        phone = null, active = true, notes = null, createdAt = fixedNow, updatedAt = fixedNow, deletedAt = null,
    )

    private fun template(title: String, recurrence: TaskRecurrence) = TaskTemplate(
        id = com.ovigest.core.common.id.newUuid(), title = title, description = null, domain = TaskDomain.FLOCK,
        recurrence = recurrence, steps = listOf(TaskStep("s1", "Étape 1"), TaskStep("s2", "Étape 2")),
        estimatedMinutes = 30, priority = TaskPriority.NORMAL, graceDays = 3,
        createdAt = fixedNow, updatedAt = fixedNow, deletedAt = null,
    )

    private fun plan(templateId: String, recurrence: TaskRecurrence) = TaskPlan(
        id = com.ovigest.core.common.id.newUuid(), catalogKey = null, templateId = templateId, titleOverride = null,
        domain = TaskDomain.FLOCK, recurrence = recurrence, startDate = today, graceDays = 3,
        reminderEnabled = true, assigneeId = null, lotId = null, active = true, notes = null,
        createdAt = fixedNow, updatedAt = fixedNow, deletedAt = null,
    )

    @Test
    fun materialize_isIdempotent_acrossReplays() = runTest {
        val tpl = (repository.saveTemplate(template("Quotidien", TaskRecurrence.Daily)) as AppResult.Success).data
        val saved = (repository.savePlan(plan(tpl.id, TaskRecurrence.Daily)) as AppResult.Success).data

        val first = repository.materializeHorizon(today, 10, TaskAnchorContext())
        assertTrue(first is AppResult.Success)
        assertEquals(11, (first as AppResult.Success).data) // aujourd'hui + 10 jours

        val replay = repository.materializeHorizon(today, 10, TaskAnchorContext())
        assertEquals(0, (replay as AppResult.Success).data) // aucun doublon

        val occurrences = repository.observeOccurrences(today, today.plusDays(10)).first()
        assertEquals(11, occurrences.size)
        assertTrue(occurrences.all { it.planId == saved.id })
    }

    @Test
    fun materialize_emitsOneChangelogVersion_perOccurrence() = runTest {
        val tpl = (repository.saveTemplate(template("Hebdo", TaskRecurrence.Weekly(setOf(1)))) as AppResult.Success).data
        repository.savePlan(plan(tpl.id, TaskRecurrence.Weekly(setOf(1))))
        repository.materializeHorizon(today, 28, TaskAnchorContext())

        val versions = db.syncDao().changesSince("test-device", 0, 500)
            .filter { it.entityType == com.ovigest.core.domain.model.TaskEntityTypes.OCCURRENCE && it.operation == SyncOperation.CREATE }
            .map { it.version }
        assertTrue(versions.isNotEmpty())
        assertEquals(versions.size, versions.distinct().size)
    }

    @Test
    fun seasonalAnchor_missing_producesNothing() = runTest {
        val recurrence = TaskRecurrence.Seasonal(com.ovigest.core.domain.model.SeasonAnchor.LAMBING_START, -35)
        val tpl = (repository.saveTemplate(template("Pré-agnelage", recurrence)) as AppResult.Success).data
        repository.savePlan(plan(tpl.id, recurrence))
        val created = repository.materializeHorizon(today, 365, TaskAnchorContext())
        assertEquals(0, (created as AppResult.Success).data)
    }

    @Test
    fun stepProgress_isPersisted_andSurvivesReload() = runTest {
        val tpl = (repository.saveTemplate(template("Guidée", TaskRecurrence.Once(today.toEpochDay()))) as AppResult.Success).data
        repository.savePlan(plan(tpl.id, TaskRecurrence.Once(today.toEpochDay())))
        repository.materializeHorizon(today, 1, TaskAnchorContext())
        val occurrence = repository.observeOccurrences(today, today).first().single()

        assertTrue(repository.setStepDone(occurrence.id, "s1", true) is AppResult.Success)
        val reloaded = repository.observeOccurrence(occurrence.id).first()!!
        assertEquals(setOf("s1"), reloaded.doneStepIds)
        assertEquals(TaskStatus.IN_PROGRESS, reloaded.status) // démarrage implicite
        assertNotNull(reloaded.startedAt)

        assertTrue(repository.setStepDone(occurrence.id, "s1", false) is AppResult.Success)
        assertTrue(repository.observeOccurrence(occurrence.id).first()!!.doneStepIds.isEmpty())
    }

    @Test
    fun completion_recordsCostAndExpenseLink() = runTest {
        val tpl = (repository.saveTemplate(template("Avec coût", TaskRecurrence.Once(today.toEpochDay()))) as AppResult.Success).data
        repository.savePlan(plan(tpl.id, TaskRecurrence.Once(today.toEpochDay())))
        repository.materializeHorizon(today, 1, TaskAnchorContext())
        val occurrence = repository.observeOccurrences(today, today).first().single()

        assertTrue(repository.completeOccurrence(occurrence.id, 120.0, "tx-1") is AppResult.Success)
        val done = repository.observeOccurrence(occurrence.id).first()!!
        assertEquals(TaskStatus.DONE, done.status)
        assertEquals(120.0, done.costAmount!!, 1e-9)
        assertEquals("tx-1", done.expenseId)
        assertNotNull(done.completedAt)
    }

    @Test
    fun deletePlan_tombstonesOpenFuture_keepsExecutedHistory() = runTest {
        val tpl = (repository.saveTemplate(template("Quotidien", TaskRecurrence.Daily)) as AppResult.Success).data
        val saved = (repository.savePlan(plan(tpl.id, TaskRecurrence.Daily)) as AppResult.Success).data
        repository.materializeHorizon(today, 5, TaskAnchorContext())
        val first = repository.observeOccurrences(today, today).first().single()
        repository.completeOccurrence(first.id, null, null)

        assertTrue(repository.deletePlan(saved.id) is AppResult.Success)

        assertNull(db.taskDao().plan(saved.id)!!.deletedAt.let { if (it == null) null else it })
        assertNotNull(db.taskDao().plan(saved.id)!!.deletedAt)
        assertEquals("test-device", db.taskDao().plan(saved.id)!!.deletedByDeviceId)

        val remaining = repository.observeOccurrences(today, today.plusDays(5)).first()
        assertEquals(1, remaining.size) // seule la tâche exécutée subsiste
        assertEquals(TaskStatus.DONE, remaining.single().status)
    }

    @Test
    fun deleteTemplate_deactivatesLinkedPlans() = runTest {
        val tpl = (repository.saveTemplate(template("Modèle", TaskRecurrence.Daily)) as AppResult.Success).data
        val saved = (repository.savePlan(plan(tpl.id, TaskRecurrence.Daily)) as AppResult.Success).data
        assertTrue(repository.deleteTemplate(tpl.id) is AppResult.Success)
        assertEquals(0, db.taskDao().plan(saved.id)!!.active)
    }

    @Test
    fun worker_blankName_isRefused_andNothingWritten() = runTest {
        val result = repository.saveWorker(worker("   "))
        assertTrue(result is AppResult.Failure)
        assertEquals("worker_name_required", (result as AppResult.Failure).error.code)
        assertTrue(repository.observeWorkers().first().isEmpty())
    }

    @Test
    fun worker_softDelete_keepsTombstone_andChangelog() = runTest {
        val saved = (repository.saveWorker(worker("Ali")) as AppResult.Success).data
        assertTrue(repository.deleteWorker(saved.id) is AppResult.Success)
        assertNotNull(db.taskDao().worker(saved.id)!!.deletedAt)
        assertEquals("test-device", db.taskDao().worker(saved.id)!!.deletedByDeviceId)
        assertTrue(repository.observeWorkers().first().isEmpty())
        assertTrue(
            db.syncDao().changesSince("test-device", 0, 200).any {
                it.entityType == com.ovigest.core.domain.model.TaskEntityTypes.WORKER && it.operation == SyncOperation.DELETE
            },
        )
    }

    @Test
    fun edit_preservesCreatedAt_andEmitsUpdate() = runTest {
        val saved = (repository.saveWorker(worker("Ali")) as AppResult.Success).data
        val edited = repository.saveWorker(saved.copy(name = "Ali B.", role = WorkerRole.HEALTH))
        assertTrue(edited is AppResult.Success)
        assertEquals(saved.createdAt, (edited as AppResult.Success).data.createdAt)
        assertTrue(
            db.syncDao().changesSince("test-device", 0, 200).any {
                it.entityType == com.ovigest.core.domain.model.TaskEntityTypes.WORKER &&
                    it.operation == SyncOperation.UPDATE && it.entityId == saved.id
            },
        )
    }

    @Test
    fun dueReminders_respectsPlanFlag_andOpenStatus() = runTest {
        val tpl = (repository.saveTemplate(template("Rappel", TaskRecurrence.Once(today.toEpochDay()))) as AppResult.Success).data
        val saved = (repository.savePlan(plan(tpl.id, TaskRecurrence.Once(today.toEpochDay()))) as AppResult.Success).data
        repository.materializeHorizon(today, 1, TaskAnchorContext())
        assertEquals(1, repository.dueReminders(today).size)

        repository.savePlan(saved.copy(reminderEnabled = false))
        assertTrue(repository.dueReminders(today).isEmpty())

        repository.savePlan(saved.copy(reminderEnabled = true))
        val occurrence = repository.observeOccurrences(today, today).first().single()
        repository.completeOccurrence(occurrence.id, null, null)
        assertTrue(repository.dueReminders(today).isEmpty())
    }

    @Test
    fun existingModules_areUntouched_byTaskWrites() = runTest {
        val tpl = (repository.saveTemplate(template("Isolé", TaskRecurrence.Daily)) as AppResult.Success).data
        repository.savePlan(plan(tpl.id, TaskRecurrence.Daily))
        repository.materializeHorizon(today, 3, TaskAnchorContext())
        val taskTypes = setOf(
            com.ovigest.core.domain.model.TaskEntityTypes.WORKER,
            com.ovigest.core.domain.model.TaskEntityTypes.TEMPLATE,
            com.ovigest.core.domain.model.TaskEntityTypes.PLAN,
            com.ovigest.core.domain.model.TaskEntityTypes.OCCURRENCE,
        )
        val foreign = db.syncDao().changesSince("test-device", 0, 500).filter { it.entityType !in taskTypes }
        assertTrue("Aucune écriture dans les modules historiques.", foreign.isEmpty())
        assertEquals(0, db.flockDao().observeAnimals(null, null, null, null, null, null).first().size)
        assertNotNull(EntityTypes.WEIGHING) // contrat de types historiques inchangé
    }
}