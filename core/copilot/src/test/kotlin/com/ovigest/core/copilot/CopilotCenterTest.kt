package com.ovigest.core.copilot

import com.ovigest.core.common.result.AppResult
import com.ovigest.core.common.time.AppClock
import com.ovigest.core.decision.ActionKind
import com.ovigest.core.decision.DecisionDomain
import com.ovigest.core.decision.DecisionHorizon
import com.ovigest.core.decision.DecisionPriority
import com.ovigest.core.decision.DecisionReport
import com.ovigest.core.decision.EvidenceLevel
import com.ovigest.core.decision.HerdKpis
import com.ovigest.core.decision.Recommendation
import com.ovigest.core.decision.trackingKey
import com.ovigest.core.domain.model.TaskAnimalRef
import com.ovigest.core.domain.model.TaskAnchorContext
import com.ovigest.core.domain.model.TaskCampaignRef
import com.ovigest.core.domain.model.TaskLotRef
import com.ovigest.core.domain.model.TaskOccurrence
import com.ovigest.core.domain.model.TaskPlan
import com.ovigest.core.domain.model.TaskRecurrence
import com.ovigest.core.domain.model.TaskStatus
import com.ovigest.core.domain.model.TaskStockRef
import com.ovigest.core.domain.model.TaskTemplate
import com.ovigest.core.domain.model.TaskWeighingRef
import com.ovigest.core.domain.model.TaskWorker
import com.ovigest.core.domain.repository.TaskAssistantRepository
import com.ovigest.core.domain.repository.TaskFarmSignals
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * LOT COPILOT TRANSVERSAL — tests d'intégration JVM du centre (CRUD simulé par émissions
 * de rapports, faux adaptateurs Assistant). Couvre : baseline silencieuse, popup sur
 * nouveauté pertinente, cooldown, anti-doublon de plan à la validation, report qui
 * re-date le plan, clôture d'occurrence à la réalisation, suppression des ignorées,
 * historique et reconsidération.
 */
class CopilotCenterTest {

    private val fixedNow: Instant = Instant.parse("2026-12-18T08:00:00Z")
    private val clock = object : AppClock { override fun now(): Instant = fixedNow }
    private val today: LocalDate = LocalDate.ofInstant(fixedNow, ZoneId.systemDefault())

    private class FakeStore : CopilotStore {
        val flow = MutableStateFlow(CopilotPersistedState())
        override val state: Flow<CopilotPersistedState> = flow
        override suspend fun update(transform: (CopilotPersistedState) -> CopilotPersistedState) {
            flow.update(transform)
        }
    }

    private class FakeSource : DecisionReportSource {
        val flow = MutableSharedFlow<DecisionReport>(replay = 1)
        override val report: Flow<DecisionReport> = flow
        suspend fun emit(r: DecisionReport) = flow.emit(r)
    }

    private class FakeTasks : TaskAssistantRepository {
        val plans = MutableStateFlow<List<TaskPlan>>(emptyList())
        val occurrences = MutableStateFlow<List<TaskOccurrence>>(emptyList())
        var savePlanCalls = 0

        override fun observeWorkers(): Flow<List<TaskWorker>> = flowOf(emptyList())
        override fun observeTemplates(): Flow<List<TaskTemplate>> = flowOf(emptyList())
        override fun observePlans(): Flow<List<TaskPlan>> = plans
        override fun observeOccurrences(from: LocalDate, to: LocalDate): Flow<List<TaskOccurrence>> =
            occurrences.map { list -> list.filter { !it.dueDate.isBefore(from) && !it.dueDate.isAfter(to) } }
        override fun observeOccurrence(id: String): Flow<TaskOccurrence?> =
            occurrences.map { list -> list.firstOrNull { it.id == id } }

        override suspend fun saveWorker(worker: TaskWorker): AppResult<TaskWorker> = TODO()
        override suspend fun deleteWorker(id: String): AppResult<Unit> = TODO()
        override suspend fun saveTemplate(template: TaskTemplate): AppResult<TaskTemplate> = TODO()
        override suspend fun deleteTemplate(id: String): AppResult<Unit> = TODO()

        override suspend fun savePlan(plan: TaskPlan): AppResult<TaskPlan> {
            savePlanCalls++
            plans.update { list -> list.filterNot { it.id == plan.id } + plan }
            // Tombstone des occurrences ouvertes du plan re-daté (comportement repository réel).
            occurrences.update { list ->
                list.map { if (it.planId == plan.id && it.isOpen) it.copy(deletedAt = fixedNowMillis()) else it }
            }
            return AppResult.success(plan)
        }

        override suspend fun deletePlan(id: String): AppResult<Unit> = TODO()
        override suspend fun startOccurrence(id: String): AppResult<Unit> = TODO()
        override suspend fun setOccurrenceStatus(id: String, status: TaskStatus): AppResult<Unit> = TODO()
        override suspend fun setStepDone(id: String, stepId: String, done: Boolean): AppResult<Unit> = TODO()
        override suspend fun setOccurrenceAssignee(id: String, workerId: String?): AppResult<Unit> = TODO()
        override suspend fun setOccurrenceNotes(id: String, notes: String?): AppResult<Unit> = TODO()

        override suspend fun completeOccurrence(id: String, cost: Double?, expenseId: String?): AppResult<Unit> {
            occurrences.update { list ->
                list.map { if (it.id == id) it.copy(status = TaskStatus.DONE, completedAt = Instant.ofEpochMilli(fixedNowMillis())) else it }
            }
            return AppResult.success(Unit)
        }

        override suspend fun materializeHorizon(today: LocalDate, horizonDays: Int, anchors: TaskAnchorContext): AppResult<Int> {
            var created = 0
            plans.value.filter { it.active && it.deletedAt == null }.forEach { plan ->
                val rec = plan.recurrence
                if (rec is TaskRecurrence.Once) {
                    val date = LocalDate.ofEpochDay(rec.epochDay)
                    if (!date.isBefore(today) && !date.isAfter(today.plusDays(horizonDays.toLong())) &&
                        occurrences.value.none { it.planId == plan.id && it.dueDate == date && it.deletedAt == null }
                    ) {
                        val occ = TaskOccurrence(
                            id = plan.id + ":" + date, planId = plan.id, dueDate = date,
                            status = TaskStatus.PLANNED, startedAt = null, completedAt = null,
                            doneStepIds = emptySet(), assigneeId = null, notes = null,
                            costAmount = null, expenseId = null,
                            createdAt = Instant.ofEpochMilli(fixedNowMillis()), updatedAt = Instant.ofEpochMilli(fixedNowMillis()), deletedAt = null,
                        )
                        occurrences.update { it + occ }
                        created++
                    }
                }
            }
            return AppResult.success(created)
        }

        override suspend fun dueReminders(day: LocalDate): List<Pair<TaskOccurrence, TaskPlan>> = emptyList()

        private fun fixedNowMillis(): Long = Instant.parse("2026-12-18T08:00:00Z").toEpochMilli()
    }

    private class FakeSignals : TaskFarmSignals {
        override fun animals(): Flow<List<TaskAnimalRef>> = flowOf(emptyList())
        override fun lots(): Flow<List<TaskLotRef>> = flowOf(emptyList())
        override fun stocks(): Flow<List<TaskStockRef>> = flowOf(emptyList())
        override fun campaigns(): Flow<List<TaskCampaignRef>> = flowOf(emptyList())
        override fun weighings(): Flow<List<TaskWeighingRef>> = flowOf(emptyList())
        override suspend fun recordExpense(amount: Double, label: String, date: LocalDate): AppResult<String> = TODO()
    }

    private fun rec(
        kind: ActionKind = ActionKind.VACCINE_OVERDUE,
        priority: DecisionPriority = DecisionPriority.HIGH,
        horizon: DecisionHorizon = DecisionHorizon.IMMEDIATE,
        animals: List<String> = listOf("a1"),
        due: LocalDate? = today,
    ) = Recommendation(
        kind = kind, horizon = horizon, priority = priority, domain = DecisionDomain.HEALTH,
        animalIds = animals, dueDate = due, evidence = EvidenceLevel.ESTABLISHED, sourceIds = emptyList(),
    )

    private fun kpis() = HerdKpis(
        aliveCount = 10, fertilityPercent = null, prolificacy = null, neonatalMortalityPercent = null,
        meanInbreedingPercent = null, pedigreeCompletenessPercent = null, agedEwePercent = null,
        margin90 = null, feedSharePercent90 = null, commercialReady30 = 0, commercialReady60 = 0,
        keepCount = 0, watchCount = 0, cullCount = 0, meanCoveragePercent = null,
    )

    private fun report(recs: List<Recommendation>) = DecisionReport(
        today = today, evaluations = emptyList(), recommendations = recs,
        kpis = kpis(), herdGapKeys = emptyList(), currency = "TND",
    )

    private fun center(
        scope: kotlinx.coroutines.CoroutineScope,
        dispatcher: kotlinx.coroutines.CoroutineDispatcher,
        source: FakeSource,
        store: FakeStore,
        tasks: FakeTasks,
    ) = CopilotCenter(source, store, tasks, FakeSignals(), clock, dispatcher, scope)

    @Test
    fun baselineIsSilentThenNewCriticalTriggersPopup() = runTest {
        val source = FakeSource(); val store = FakeStore(); val tasks = FakeTasks()
        val c = center(backgroundScope, StandardTestDispatcher(testScheduler), source, store, tasks)
        val events = mutableListOf<CopilotPopupRequest>()
        val digests = mutableListOf<CopilotDigest>()
        backgroundScope.launch { c.events.collect { events += it } }
        backgroundScope.launch { c.digest.collect { digests += it } }

        // 1) Premier rapport (existant) : baseline silencieuse.
        source.emit(report(listOf(rec())))
        advanceUntilIdle()
        assertTrue(store.flow.value.baselineInitialized)
        assertTrue(events.isEmpty())

        // 2) CRUD simulé : nouvelle action CRITICAL → popup.
        val critical = rec(kind = ActionKind.WITHDRAWAL_ACTIVE, priority = DecisionPriority.CRITICAL, animals = listOf("a2"))
        source.emit(report(listOf(rec(), critical)))
        advanceUntilIdle()
        assertEquals(1, events.size)
        assertTrue(events.single().hasCritical)
        assertTrue(critical.trackingKey in events.single().keys)

        // 3) Même rapport réémis : aucune répétition (seenKeys persistés).
        source.emit(report(listOf(rec(), critical)))
        advanceUntilIdle()
        assertEquals(1, events.size)
    }

    @Test
    fun cooldownSuppressesNonCriticalPopup() = runTest {
        val source = FakeSource(); val store = FakeStore(); val tasks = FakeTasks()
        val c = center(backgroundScope, StandardTestDispatcher(testScheduler), source, store, tasks)
        val events = mutableListOf<CopilotPopupRequest>()
        backgroundScope.launch { c.events.collect { events += it } }
        backgroundScope.launch { c.digest.collect { } }

        source.emit(report(listOf(rec())))
        advanceUntilIdle()
        c.dismissPopup()
        advanceUntilIdle()

        val extra = rec(kind = ActionKind.WEIGHT_LOSS, animals = listOf("a3"))
        source.emit(report(listOf(rec(), extra)))
        advanceUntilIdle()
        assertTrue(events.isEmpty())
    }

    @Test
    fun validateCreatesPlanOnceWithoutDuplicate() = runTest {
        val source = FakeSource(); val store = FakeStore(); val tasks = FakeTasks()
        val c = center(backgroundScope, StandardTestDispatcher(testScheduler), source, store, tasks)
        val r = rec()
        assertTrue(c.validate(r) is AppResult.Success)
        advanceUntilIdle()
        assertEquals(1, tasks.savePlanCalls)
        assertEquals(1, tasks.plans.value.size)
        assertEquals("health_vaccine", tasks.plans.value.single().catalogKey)
        val decision = store.flow.value.decisions[r.trackingKey]
        assertNotNull(decision)
        assertEquals(CopilotDecisionStatus.PLANNED, decision!!.status)
        assertNotNull(decision.occurrenceId)

        // Seconde validation : idempotente, aucun doublon.
        assertTrue(c.validate(r) is AppResult.Success)
        advanceUntilIdle()
        assertEquals(1, tasks.plans.value.size)

        // Un plan ACTIF de même clé existant déjà : liaison, pas de création.
        val other = rec(animals = listOf("a9"))
        assertTrue(c.validate(other) is AppResult.Success)
        advanceUntilIdle()
        assertEquals(1, tasks.plans.value.size)
    }

    @Test
    fun postponeRedatesLinkedPlan() = runTest {
        val source = FakeSource(); val store = FakeStore(); val tasks = FakeTasks()
        val c = center(backgroundScope, StandardTestDispatcher(testScheduler), source, store, tasks)
        val r = rec()
        c.validate(r); advanceUntilIdle()
        val until = today.plusDays(14)
        assertTrue(c.postpone(r, until) is AppResult.Success)
        advanceUntilIdle()
        val plan = tasks.plans.value.single()
        assertEquals(TaskRecurrence.Once(until.toEpochDay()), plan.recurrence)
        val decision = store.flow.value.decisions[r.trackingKey]!!
        assertEquals(CopilotDecisionStatus.POSTPONED, decision.status)
        assertEquals(until.toEpochDay(), decision.snoozeUntilEpochDay)
    }

    @Test
    fun markDoneClosesLinkedOccurrence() = runTest {
        val source = FakeSource(); val store = FakeStore(); val tasks = FakeTasks()
        val c = center(backgroundScope, StandardTestDispatcher(testScheduler), source, store, tasks)
        val r = rec()
        c.validate(r); advanceUntilIdle()
        val occId = store.flow.value.decisions[r.trackingKey]!!.occurrenceId!!
        assertTrue(c.markDone(r) is AppResult.Success)
        advanceUntilIdle()
        assertEquals(TaskStatus.DONE, tasks.occurrences.value.single { it.id == occId }.status)
        assertEquals(CopilotDecisionStatus.DONE, store.flow.value.decisions[r.trackingKey]!!.status)
    }

    @Test
    fun ignoredRecommendationIsSuppressedAndNeverRePopuped() = runTest {
        val source = FakeSource(); val store = FakeStore(); val tasks = FakeTasks()
        val c = center(backgroundScope, StandardTestDispatcher(testScheduler), source, store, tasks)
        val digests = mutableListOf<CopilotDigest>()
        val events = mutableListOf<CopilotPopupRequest>()
        backgroundScope.launch { c.events.collect { events += it } }
        backgroundScope.launch { c.digest.collect { digests += it } }

        source.emit(report(emptyList()))
        advanceUntilIdle()
        val r = rec(kind = ActionKind.PARASITE_WATCH, animals = listOf("a5"))
        assertTrue(c.ignore(r, "traitement déjà fait") is AppResult.Success)
        source.emit(report(listOf(r)))
        advanceUntilIdle()
        assertTrue(events.isEmpty())
        val item = digests.last().items.single { it.trackingKey == r.trackingKey }
        assertTrue(item.suppressed)
        assertEquals("traitement déjà fait", store.flow.value.decisions[r.trackingKey]!!.reason)

        // Reconsidération : la décision est retirée, l'historique conservé.
        assertTrue(c.reactivate(r.trackingKey) is AppResult.Success)
        advanceUntilIdle()
        assertNull(store.flow.value.decisions[r.trackingKey])
        assertTrue(store.flow.value.history.any { it.action == CopilotHistoryAction.REACTIVATED })
    }

    @Test
    fun reminderDigestIncludesOverdueTrackedOnly() = runTest {
        val source = FakeSource(); val store = FakeStore(); val tasks = FakeTasks()
        val c = center(backgroundScope, StandardTestDispatcher(testScheduler), source, store, tasks)
        val overdue = rec(due = today.minusDays(1))
        val future = rec(kind = ActionKind.WEIGHING_STALE, animals = listOf("a7"), due = today.plusDays(30))
        source.emit(report(listOf(overdue, future)))
        advanceUntilIdle()
        c.validate(overdue); advanceUntilIdle()
        c.validate(future); advanceUntilIdle()
        val items = c.reminderDigest()
        assertEquals(1, items.size)
        assertTrue(items.single().overdue)
        assertFalse(items.single().decision.trackingKey == future.trackingKey)
    }
}