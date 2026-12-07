package com.ovigest.feature.taskassistant.reminder

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.ovigest.feature.taskassistant.R
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Émission des rappels. CORRECTIF B5 :
 * - canal créé avant toute émission (idempotent) ;
 * - garde areNotificationsEnabled() sur API 33+ (permission refusée → no-op, pas de crash) ;
 * - PendingIntent IMMUTABLE vers l'app (notification actionnable) ;
 * - InboxStyle + compteur, débordement signalé.
 */
@Singleton
class TaskNotifications @Inject constructor(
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
            PendingIntent.getActivity(
                context, 0, it,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }

        val style = NotificationCompat.InboxStyle()
        lines.forEach { style.addLine(it) }
        if (overflow) style.setSummaryText(context.getString(R.string.ta_notif_more))

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ta_ic_task)
            .setContentTitle(context.resources.getQuantityString(R.plurals.ta_notif_count, count, count))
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
            context.getString(R.string.ta_notif_channel_name),
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply { description = context.getString(R.string.ta_notif_channel_desc) }
        manager.createNotificationChannel(channel)
    }

    private companion object {
        const val CHANNEL_ID = "ta_reminders"
        const val NOTIFICATION_ID = 4001
    }
}