package com.outflow.notifications

import android.app.NotificationChannel
import android.app.PendingIntent
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.outflow.MainActivity
import android.app.NotificationManager
import android.content.Context
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.net.Uri
import androidx.work.ExistingWorkPolicy
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.outflow.R
import com.outflow.data.PreferenceManager
import com.outflow.data.Subscription
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.util.concurrent.TimeUnit

object NotificationHelper {
    private const val BACKUP_REMINDER_WORK_NAME = "backup_reminder_weekly"

    // Bump this when channel importance / behaviour changes in a way that needs
    // to reach existing users. Android keeps a channel's original importance even
    // if we recreate it with a new one, so a channel-id suffix is the only reliable
    // way to roll out an importance upgrade without asking users to reinstall.
    //
    //   v1 (unset) — original release, silent channel was IMPORTANCE_DEFAULT
    //   v2        — silent channel bumped to IMPORTANCE_HIGH so urgent reminders
    //               pop through OS notification batching on aggressive devices
    //               (Samsung / Xiaomi / OEM sleepers)
    private const val CHANNEL_SCHEMA_VERSION = "v2"

    fun createChannel(context: Context) {
        ensureChannel(context, soundEnabled = true, vibrateEnabled = true)
        ensureChannel(context, soundEnabled = false, vibrateEnabled = true)
        ensureChannel(context, soundEnabled = false, vibrateEnabled = false)
        ensureBackupChannel(context)
    }

    fun scheduleReminder(context: Context, subscription: Subscription) {
        if (subscription.reminderMinutes == 0) {
            cancelReminder(context, subscription.id)
            cancelTrialReminder(context, subscription.id)
            return
        }

        val renewalDate = LocalDate.parse(subscription.renewalDate)
        val triggerDateTime = LocalDateTime.of(
            renewalDate,
            LocalTime.of(subscription.reminderHour, subscription.reminderMinute)
        ).minusMinutes(subscription.reminderMinutes.toLong())

        val now = LocalDateTime.now()
        val today = LocalDate.now()
        if (triggerDateTime.isBefore(now) && renewalDate.isBefore(today)) {
            cancelReminder(context, subscription.id)
        } else {

        val delayMillis = if (triggerDateTime.isBefore(now)) {
            0L
        } else {
            triggerDateTime.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli() - System.currentTimeMillis()
        }

        val inputData = workDataOf(
            ReminderWorker.KEY_SUB_ID to subscription.id,
            ReminderWorker.KEY_SUB_NAME to subscription.name,
            ReminderWorker.KEY_RENEWAL_DATE to subscription.renewalDate,
            ReminderWorker.KEY_PRICE to subscription.price,
            ReminderWorker.KEY_PERIOD to subscription.period.name,
            ReminderWorker.KEY_VIBRATE to subscription.useVibration,
            ReminderWorker.KEY_SOUND to subscription.useSound,
            ReminderWorker.KEY_CURRENCY to subscription.currency,
            ReminderWorker.KEY_IS_TRIAL to false
        )

        WorkManager.getInstance(context).enqueueUniqueWork(
            "reminder_${subscription.id}",
            ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<ReminderWorker>()
                .setInitialDelay(delayMillis, TimeUnit.MILLISECONDS)
                .setInputData(inputData)
                .addTag("reminder_${subscription.id}")
                .build()
        )

        }

        if (subscription.isTrial && !subscription.trialEndsOn.isNullOrBlank()) {
            val trialTrigger = LocalDateTime.of(
                LocalDate.parse(subscription.trialEndsOn),
                LocalTime.of(subscription.reminderHour, subscription.reminderMinute)
            ).minusMinutes(subscription.reminderMinutes.toLong())

            if (!trialTrigger.isBefore(now) || !LocalDate.parse(subscription.trialEndsOn).isBefore(today)) {
                val trialDelayMillis = if (trialTrigger.isBefore(now)) {
                    0L
                } else {
                    trialTrigger.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli() - System.currentTimeMillis()
                }

                val trialData = workDataOf(
                    ReminderWorker.KEY_SUB_ID to subscription.id,
                    ReminderWorker.KEY_SUB_NAME to subscription.name,
                    ReminderWorker.KEY_RENEWAL_DATE to (subscription.trialEndsOn ?: subscription.renewalDate),
                    ReminderWorker.KEY_PRICE to subscription.price,
                    ReminderWorker.KEY_PERIOD to subscription.period.name,
                    ReminderWorker.KEY_VIBRATE to subscription.useVibration,
                    ReminderWorker.KEY_SOUND to subscription.useSound,
                    ReminderWorker.KEY_CURRENCY to subscription.currency,
                    ReminderWorker.KEY_IS_TRIAL to true
                )

                WorkManager.getInstance(context).enqueueUniqueWork(
                    "trial_${subscription.id}",
                    ExistingWorkPolicy.REPLACE,
                    OneTimeWorkRequestBuilder<ReminderWorker>()
                        .setInitialDelay(trialDelayMillis, TimeUnit.MILLISECONDS)
                        .setInputData(trialData)
                        .addTag("trial_${subscription.id}")
                        .build()
                )
            } else {
                cancelTrialReminder(context, subscription.id)
            }
        } else {
            cancelTrialReminder(context, subscription.id)
        }
    }

    fun cancelReminder(context: Context, subscriptionId: Long) {
        WorkManager.getInstance(context).cancelUniqueWork("reminder_${subscriptionId}")
        NotificationManagerCompat.from(context).cancel("renewal_$subscriptionId", 0)
    }

    fun cancelTrialReminder(context: Context, subscriptionId: Long) {
        WorkManager.getInstance(context).cancelUniqueWork("trial_${subscriptionId}")
        NotificationManagerCompat.from(context).cancel("trial_$subscriptionId", 0)
    }

    /**
     * Applies the current backup reminder preference: schedules if enabled, cancels if disabled.
     * Safe to call on every app launch and on boot — uses UPDATE policy so it won't create duplicates.
     */
    fun applyBackupReminderPreference(context: Context) {
        val enabled = PreferenceManager(context).isBackupRemindersEnabled()
        if (enabled) {
            scheduleBackupReminder(context)
        } else {
            cancelBackupReminder(context)
        }
    }

    fun scheduleBackupReminder(context: Context) {
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            BACKUP_REMINDER_WORK_NAME,
            ExistingPeriodicWorkPolicy.UPDATE,
            PeriodicWorkRequestBuilder<BackupReminderWorker>(7, TimeUnit.DAYS)
                .addTag("backup_reminder")
                .build()
        )
    }

    fun cancelBackupReminder(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(BACKUP_REMINDER_WORK_NAME)
    }

    /** Completion feedback is best-effort; the in-app result is always displayed. */
    fun notifyBackupResult(context: Context, message: String) {
        try {
            val manager = NotificationManagerCompat.from(context)
            if (android.os.Build.VERSION.SDK_INT >= 33 && androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) return
            if (!manager.areNotificationsEnabled()) return
            val channel = "backup_results"
            val system = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            system.createNotificationChannel(NotificationChannel(
                channel, context.getString(R.string.backup_result_channel), NotificationManager.IMPORTANCE_DEFAULT
            ))
            val intent = Intent(context, MainActivity::class.java)
            val pending = PendingIntent.getActivity(context, 900_002, intent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            manager.notify("backup_result", 0, NotificationCompat.Builder(context, channel)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(context.getString(R.string.backup_result_channel))
                .setContentText(message)
                .setStyle(NotificationCompat.BigTextStyle().bigText(message))
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                .setAutoCancel(true).setContentIntent(pending).build())
        } catch (_: Exception) {
            // Notification permission, channel or service failure must not change the backup outcome.
        }
    }

    fun ensureBackupChannel(context: Context): String {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channelId = "backup_reminders"
        manager.createNotificationChannel(
            NotificationChannel(
                channelId,
                context.getString(R.string.backup_channel_name),
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = context.getString(R.string.backup_channel_desc)
                enableVibration(false)
                setSound(null, null)
            }
        )
        return channelId
    }

    fun ensureChannel(context: Context, soundEnabled: Boolean, vibrateEnabled: Boolean): String {
        val settings = PreferenceManager(context).getSettings()
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val vibrationTimings = if (vibrateEnabled) settings.vibrationPattern.timings else longArrayOf(0)
        val ringtoneUri = if (soundEnabled) {
            settings.ringtoneUri?.let(Uri::parse) ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        } else {
            null
        }
        val channelId = buildChannelId(soundEnabled, vibrateEnabled, settings.ringtoneUri, settings.vibrationPattern.storageValue)
        val audioAttributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_NOTIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

        // Both sound and silent channels are now IMPORTANCE_HIGH. Previously the
        // silent channel was IMPORTANCE_DEFAULT, which on aggressive-battery OEMs
        // (Samsung One UI especially) caused notifications to be held until the
        // user unlocked the phone. A subscription-renewal nudge needs to surface
        // promptly even without sound, so both channels share the same priority
        // and differ only in whether sound plays.
        manager.createNotificationChannel(
            NotificationChannel(
                channelId,
                if (soundEnabled) context.getString(R.string.channel_name_sound) else context.getString(R.string.channel_name_silent),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = if (soundEnabled) {
                    context.getString(R.string.channel_desc_sound)
                } else {
                    context.getString(R.string.channel_desc_silent)
                }
                enableVibration(vibrateEnabled && vibrationTimings.size > 1)
                vibrationPattern = vibrationTimings
                setSound(ringtoneUri, if (soundEnabled) audioAttributes else null)
            }
        )

        return channelId
    }

    private fun buildChannelId(
        soundEnabled: Boolean,
        vibrateEnabled: Boolean,
        ringtoneUri: String?,
        vibrationPattern: String
    ): String {
        val soundPart = if (soundEnabled) "sound" else "silent"
        val vibrationPart = if (vibrateEnabled) vibrationPattern else "off"
        val ringtonePart = ringtoneUri?.hashCode()?.toString()?.replace("-", "n") ?: "default"
        // CHANNEL_SCHEMA_VERSION is embedded in every channel id so an importance
        // bump produces fresh channels and takes effect for existing users without
        // requiring a reinstall. See the constant's docs for version history.
        return "subscription_reminders_${soundPart}_${vibrationPart}_${ringtonePart}_$CHANNEL_SCHEMA_VERSION"
    }
}
