package com.ovigest.feature.taskassistant.reminder

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.ovigest.core.common.result.AppResult
import com.ovigest.core.common.time.AppClock
import com.ovigest.core.domain.repository.TaskAssistantRepository
import com.ovigest.core.domain.repository.TaskFarmSignals
import com.ovigest.core.domain.task.TaskRecurrenceEngine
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
 * LOT ASSISTANT+ : les ancres zootechniques sont résolues depuis les campagnes RÉELLES
 * (TaskFarmSignals.campaigns) avant matérialisation → les tâches saisonnières (agnelage)
 * produisent enfin des échéances. Le titre préfère titleOverride, puis catalogue, puis modèle.
 * Matérialisation idempotente (index unique planId+date). Émission via TaskNotifications (B5).
 */
@HiltWorker
class TaskReminderWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val repository: TaskAssistantRepository,
    private val signals: TaskFarmSignals,
    private val notifications: TaskNotifications,
    private val clock: AppClock,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result = runCatching {
        val today = LocalDate.ofInstant(clock.now(), ZoneId.systemDefault())
        val campaigns = signals.campaigns().first()
        val anchors = TaskRecurrenceEngine.anchorsFrom(today, campaigns)

        when (repository.materializeHorizon(today, HORIZON, anchors)) {
            is AppResult.Success -> Unit
            is AppResult.Failure -> return Result.retry()
        }

        val due = repository.dueReminders(today)
        if (due.isEmpty()) return Result.success()

        val templates = repository.observeTemplates().first().associateBy { it.id }
        val lines = due.take(MAX_LINES).map { (occurrence, plan) ->
            val title = plan.titleOverride
                ?: TaskCatalog.byKey(plan.catalogKey)?.titleRes?.let { applicationContext.getString(it) }
                ?: templates[plan.templateId]?.title
                ?: applicationContext.getString(R.string.ta_title)
            if (occurrence.dueDate.isBefore(today)) {
                applicationContext.getString(R.string.ta_overdue) + " · " + title
            } else title
        }

        notifications.notifyDue(due.size, lines, due.size > MAX_LINES)
        Result.success()
    }.getOrElse { Result.retry() }

    companion object {
        private const val HORIZON = 90
        private const val MAX_LINES = 6
    }
}