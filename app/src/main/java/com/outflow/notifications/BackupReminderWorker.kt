package com.outflow.notifications

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.outflow.MainActivity
import com.outflow.R
import com.outflow.data.PreferenceManager
import java.time.LocalDateTime

class BackupReminderWorker(
    private val context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val settings = PreferenceManager(context).getSettings()
        if (!settings.backupRemindersEnabled || !NotificationHelper.notificationsAllowed(context)) return Result.success()
        val last = settings.lastBackupAt?.let { runCatching { LocalDateTime.parse(it) }.getOrNull() }
        if (last != null && last.isAfter(LocalDateTime.now().minusDays(7))) return Result.success()
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        }

        val pendingIntent = PendingIntent.getActivity(
            context,
            900_001,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(context, NotificationHelper.ensureBackupChannel(context))
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(context.getString(R.string.backup_reminder_title))
            .setContentText(context.getString(R.string.backup_reminder_body))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)

        try {
            NotificationManagerCompat.from(context).notify(900_001, builder.build())
        } catch (_: SecurityException) {
            return Result.success()
        }

        return Result.success()
    }
}
