package com.ovigest.feature.decision.reminder

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.ovigest.feature.decision.R
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * LOT COPILOT TRANSVERSAL — notifications des échéances d'actions suivies.
 * MIROIR du pattern TaskNotifications (canal idempotent, garde areNotificationsEnabled,
 * PendingIntent IMMUTABLE, InboxStyle) — canal et identifiant DISTINCTS : aucune
 * interférence avec les rappels de tâches existants.
 */
@Singleton
class CopilotNotifications @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    fun notifyDue(count: Int, lines: List<String>, overflow: Boolean) {
        if (count <= 0) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        ensureChannel(manager)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !manager.areNotificationsEnabled()) return

        val launchIntent = context.packageManager.getLaunchIntentForPackage(context.packageName)?.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        val pendingIntent = launchIntent?.let {
            PendingIntent.getActivity(context, 0, it, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        }

        val style = NotificationCompat.InboxStyle()
        lines.forEach { style.addLine(it) }
        val extra = count - lines.size
        if (overflow && extra > 0) style.setSummaryText(context.getString(R.string.cop_notif_more, extra))

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.copilot_ic_notification)
            .setContentTitle(context.resources.getQuantityString(R.plurals.cop_notif_count, count, count))
            .setContentText(lines.firstOrNull().orEmpty())
            .setStyle(style)
            .setNumber(count)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .build()

        manager.notify(NOTIFICATION_ID, notification)
    }

    private fun ensureChannel(manager: NotificationManager) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.cop_notif_channel_name),
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply { description = context.getString(R.string.cop_notif_channel_desc) }
        manager.createNotificationChannel(channel)
    }

    private companion object {
        const val CHANNEL_ID = "copilot_reminders"
        const val NOTIFICATION_ID = 4101
    }
}