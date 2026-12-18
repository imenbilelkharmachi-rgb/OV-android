package com.ovigest.feature.decision.reminder

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.ovigest.core.copilot.CopilotCenter
import com.ovigest.feature.decision.R
import com.ovigest.feature.decision.decisionAsRecommendation
import com.ovigest.feature.decision.recommendationArgs
import com.ovigest.feature.decision.texts
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject

/**
 * LOT COPILOT TRANSVERSAL — rappel quotidien des échéances d'actions SUIVIES
 * (WorkManager périodique, pas d'alarme exacte : pattern TaskReminderWorker).
 *
 * Le titre est retraduit À CHAUD depuis la décision persistée : reconstruction de la
 * recommandation (decisionAsRecommendation) puis gabarit traduit avec l'ordre
 * d'arguments UNIQUE recommendationArgs (même ordre que formatted() côté UI —
 * aucun miroir dupliqué). Un nom d'enum inconnu (version antérieure des données)
 * retombe sur le nom brut : jamais de crash, jamais de texte figé.
 *
 * Les tâches Assistant créées par validation bénéficient EN PLUS des rappels
 * TaskReminderWorker existants (canal distinct « copilot_reminders », identifiant
 * distinct 4101 : aucune interférence, aucun doublon de notification).
 */
@HiltWorker
class CopilotReminderWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val center: CopilotCenter,
    private val notifications: CopilotNotifications,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result = runCatching {
        val items = center.reminderDigest()
        if (items.isEmpty()) return Result.success()
        val lines = items.take(MAX_LINES).map { item ->
            val title = runCatching {
                val rec = decisionAsRecommendation(item.decision)
                applicationContext.getString(rec.kind.texts().title, *recommendationArgs(rec))
            }.getOrNull() ?: item.decision.kindName
            if (item.overdue) applicationContext.getString(R.string.cop_overdue_prefix) + title else title
        }
        notifications.notifyDue(items.size, lines, items.size > MAX_LINES)
        Result.success()
    }.getOrElse { Result.retry() }

    companion object {
        private const val MAX_LINES = 6
    }
}