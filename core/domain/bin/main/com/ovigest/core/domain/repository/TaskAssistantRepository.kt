package com.ovigest.core.domain.repository

import com.ovigest.core.common.result.AppResult
import com.ovigest.core.domain.model.TaskAnchorContext
import com.ovigest.core.domain.model.TaskAnimalRef
import com.ovigest.core.domain.model.TaskCampaignRef
import com.ovigest.core.domain.model.TaskLotRef
import com.ovigest.core.domain.model.TaskOccurrence
import com.ovigest.core.domain.model.TaskPlan
import com.ovigest.core.domain.model.TaskStatus
import com.ovigest.core.domain.model.TaskStockRef
import com.ovigest.core.domain.model.TaskTemplate
import com.ovigest.core.domain.model.TaskWeighingRef
import com.ovigest.core.domain.model.TaskWorker
import kotlinx.coroutines.flow.Flow
import java.time.LocalDate

interface TaskAssistantRepository {

    fun observeWorkers(): Flow<List<TaskWorker>>
    fun observeTemplates(): Flow<List<TaskTemplate>>
    fun observePlans(): Flow<List<TaskPlan>>
    fun observeOccurrences(from: LocalDate, to: LocalDate): Flow<List<TaskOccurrence>>
    fun observeOccurrence(id: String): Flow<TaskOccurrence?>

    suspend fun saveWorker(worker: TaskWorker): AppResult<TaskWorker>
    suspend fun deleteWorker(id: String): AppResult<Unit>

    suspend fun saveTemplate(template: TaskTemplate): AppResult<TaskTemplate>
    suspend fun deleteTemplate(id: String): AppResult<Unit>

    suspend fun savePlan(plan: TaskPlan): AppResult<TaskPlan>
    suspend fun deletePlan(id: String): AppResult<Unit>

    suspend fun startOccurrence(id: String): AppResult<Unit>
    suspend fun setOccurrenceStatus(id: String, status: TaskStatus): AppResult<Unit>
    suspend fun setStepDone(id: String, stepId: String, done: Boolean): AppResult<Unit>
    suspend fun setOccurrenceAssignee(id: String, workerId: String?): AppResult<Unit>
    suspend fun setOccurrenceNotes(id: String, notes: String?): AppResult<Unit>
    suspend fun completeOccurrence(id: String, cost: Double?, expenseId: String?): AppResult<Unit>

    /** Matérialisation IDEMPOTENTE de l'horizon (index unique planId+date). Retourne le nombre créé. */
    suspend fun materializeHorizon(today: LocalDate, horizonDays: Int, anchors: TaskAnchorContext): AppResult<Int>

    /** Tâches ouvertes dues au plus tard [day], rappel activé (worker de rappel). */
    suspend fun dueReminders(day: LocalDate): List<Pair<TaskOccurrence, TaskPlan>>
}

/**
 * Port LECTURE SEULE vers les modules existants + écriture financière optionnelle.
 * L'adaptateur (core/database) est l'unique point de contact : aucune dépendance inter-features,
 * aucune duplication de données (projections réactives des mêmes sources que le tableau de bord).
 */
interface TaskFarmSignals {
    fun animals(): Flow<List<TaskAnimalRef>>
    fun lots(): Flow<List<TaskLotRef>>
    fun stocks(): Flow<List<TaskStockRef>>
    fun campaigns(): Flow<List<TaskCampaignRef>>
    fun weighings(): Flow<List<TaskWeighingRef>>

    /** Enregistre une dépense réelle (catégorie MAINTENANCE) ; retourne l'id de la transaction. */
    suspend fun recordExpense(amount: Double, label: String, date: LocalDate): AppResult<String>
}