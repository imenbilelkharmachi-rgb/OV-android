package com.ovigest.core.domain.repository

import com.ovigest.core.common.result.AppResult
import com.ovigest.core.domain.model.TaskAnchorContext
import com.ovigest.core.domain.model.TaskAnimalRef
import com.ovigest.core.domain.model.TaskCampaignRef
import com.ovigest.core.domain.model.TaskKindlingRef
import com.ovigest.core.domain.model.TaskLotRef
import com.ovigest.core.domain.model.TaskMaintenanceRef
import com.ovigest.core.domain.model.TaskOccurrence
import com.ovigest.core.domain.model.TaskPlan
import com.ovigest.core.domain.model.TaskQuarantineRef
import com.ovigest.core.domain.model.TaskStatus
import com.ovigest.core.domain.model.TaskStockRef
import com.ovigest.core.domain.model.TaskTemplate
import com.ovigest.core.domain.model.TaskVaccinationRef
import com.ovigest.core.domain.model.TaskWeighingRef
import com.ovigest.core.domain.model.TaskWithdrawalRef
import com.ovigest.core.domain.model.TaskWorker
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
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
 *
 * LOT TA-INTELLIGENCE (additif) : cinq signaux supplémentaires (rappels vaccinaux, délais
 * d'attente, quarantaines, agnelages confirmés, maintenance planifiée). Chacun a une
 * implémentation PAR DÉFAUT [emptyFlow] = « signal indisponible » : tout implémenteur existant
 * (worker de rappel, tests, faux adaptateurs) reste compilable et fonctionnel sans ces signaux
 * (aucune suggestion inventée à partir d'un flux vide). Aucune signature existante modifiée.
 */
interface TaskFarmSignals {
    fun animals(): Flow<List<TaskAnimalRef>>
    fun lots(): Flow<List<TaskLotRef>>
    fun stocks(): Flow<List<TaskStockRef>>
    fun campaigns(): Flow<List<TaskCampaignRef>>
    fun weighings(): Flow<List<TaskWeighingRef>>

    /** Enregistre une dépense réelle (catégorie MAINTENANCE) ; retourne l'id de la transaction. */
    suspend fun recordExpense(amount: Double, label: String, date: LocalDate): AppResult<String>

    // ---- LOT TA-INTELLIGENCE : signaux additifs (défaut = indisponible) ----

    /** Rappels vaccinaux des animaux vivants (dernière dose par couple animal/vaccin). */
    fun vaccinations(): Flow<List<TaskVaccinationRef>> = emptyFlow()

    /** Délais d'attente sanitaire (viande/lait) encore actifs des animaux vivants. */
    fun withdrawals(): Flow<List<TaskWithdrawalRef>> = emptyFlow()

    /** Quarantaines actives des animaux vivants. */
    fun quarantines(): Flow<List<TaskQuarantineRef>> = emptyFlow()

    /** Agnelages confirmés (diagnostics positifs) à échéance connue, brebis vivantes. */
    fun kindlings(): Flow<List<TaskKindlingRef>> = emptyFlow()

    /** Tâches de maintenance planifiées (module Infrastructures). */
    fun maintenance(): Flow<List<TaskMaintenanceRef>> = emptyFlow()
}