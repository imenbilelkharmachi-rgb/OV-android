package com.ovigest.feature.taskassistant.reminder

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.ovigest.core.common.result.AppResult
import com.ovigest.core.common.time.AppClock
import com.ovigest.core.domain.model.TaskAnchorContext
import com.ovigest.core.domain.repository.TaskAssistantRepository
import com.ovigest.feature.taskassistant.R
import com.ovigest.feature.taskassistant.TaskCatalog
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.flow.first

/**
 * Rappel quotidien des tâches dues (WorkManager périodique, pas d'alarme exacte).
 *
 * CORRECTIF D1 — dueReminders() retourne List<Pair<TaskOccurrence, TaskPlan>> :
 * le code précédent traitait chaque élément comme un TaskOccurrence
 * (occurrence.planId / occurrence.dueDate sur une Pair → unresolved reference).
 * La paire est désormais déstructurée ; la map `plans` (redondante avec le
 * second élément de la paire) est supprimée.
 *
 * Matérialisation de l'horizon : idempotente (index unique planId+date attesté
 * par TaskAssistantRepositoryTest.materialize_isIdempotent_acrossReplays).
 * Les ancres saisonnières sont résolues côté écran avec les signaux réels ;
 * le worker utilise le contexte par défaut (aucune donnée inventée : une ancre
 * indisponible ne produit aucune échéance, conformément au contrat du module).
 *
 * Émission : TaskNotifications applique le correctif B5 (canal créé avant
 * émission, garde areNotificationsEnabled() re-vérifiée).
 */
@HiltWorker
class TaskReminderWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val repository: TaskAssistantRepository,
    private val notifications: TaskNotifications,
    private val clock: AppClock,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result = runCatching {
        val today = LocalDate.ofInstant(clock.now(), ZoneId.systemDefault())

        // Étend l'horizon avant lecture des rappels : idempotent, aucun doublon.
        when (repository.materializeHorizon(today, HORIZON, TaskAnchorContext())) {
            is AppResult.Success -> Unit
            is AppResult.Failure -> return Result.retry()
        }

        val due = repository.dueReminders(today)
        if (due.isEmpty()) return Result.success()

        val templates = repository.observeTemplates().first().associateBy { it.id }

        // D1 : déstructuration de la paire (occurrence, plan).
        val lines = due.take(MAX_LINES).map { (occurrence, plan) ->
            val title = TaskCatalog.byKey(plan.catalogKey)?.titleRes
                ?.let { applicationContext.getString(it) }
                ?: templates[plan.templateId]?.title
                ?: ""
            if (occurrence.dueDate.isBefore(today)) {
                applicationContext.getString(R.string.ta_overdue) + " · " + title
            } else {
                title
            }
        }

        notifications.notifyDue(due.size, lines, due.size > MAX_LINES)
        Result.success()
    }.getOrElse { Result.retry() }

    companion object {
        private const val HORIZON = 90
        private const val MAX_LINES = 6
    }
}