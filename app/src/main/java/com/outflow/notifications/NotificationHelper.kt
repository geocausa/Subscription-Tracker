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
import java.time.Instant
import androidx.work.Operation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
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

    private const val REMINDER_TAG = "outflow-reminder-v3"
    private const val RECONCILE_PERIODIC = "reconcile_reminders_periodic"
    private const val RECONCILE_NOW = "reconcile_reminders_now"

    internal fun notificationsAllowed(context: Context): Boolean =
        NotificationManagerCompat.from(context).areNotificationsEnabled() &&
            (android.os.Build.VERSION.SDK_INT < 33 ||
                androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.POST_NOTIFICATIONS) ==
                    android.content.pm.PackageManager.PERMISSION_GRANTED)

    private fun ledger(context: Context) =
        context.getSharedPreferences("outflow_reminder_delivery", Context.MODE_PRIVATE)

    internal fun delivered(context: Context, plan: ReminderPlan): Boolean =
        ledger(context).getString(plan.name, null) == plan.deliveryKey

    internal fun recordDelivery(context: Context, plan: ReminderPlan): Boolean =
        ledger(context).edit().putString(plan.name, plan.deliveryKey).commit()

    // Only immutable PendingIntents created by this app carry this private capability.
    // A launcher intent containing a guessed subscription ID must not change the UI state.
    @Synchronized
    internal fun reminderTapToken(context: Context): String {
        val prefs = context.getSharedPreferences("outflow_reminder_tap", Context.MODE_PRIVATE)
        return prefs.getString("token", null) ?: java.util.UUID.randomUUID().toString().also {
            check(prefs.edit().putString("token", it).commit()) { "Cannot persist reminder tap token" }
        }
    }

    internal fun acceptsReminderTap(context: Context, token: String?, subscription: Subscription): Boolean {
        if (token == null) return false
        val expected = context.getSharedPreferences("outflow_reminder_tap", Context.MODE_PRIVATE)
            .getString("token", null) ?: return false
        if (!java.security.MessageDigest.isEqual(expected.toByteArray(), token.toByteArray())) return false
        val current = plan(subscription, false) ?: return false
        return !current.trigger.isAfter(Instant.now()) && delivered(context, current)
    }

    private fun plan(subscription: Subscription, trial: Boolean) =
        ReminderPlan.forSubscription(subscription, trial, ZoneId.systemDefault(), Instant.now())

    private fun enqueuePlan(context: Context, plan: ReminderPlan): Operation {
        val delay = (plan.trigger.toEpochMilli() - System.currentTimeMillis()).coerceAtLeast(0L)
        return WorkManager.getInstance(context).enqueueUniqueWork(
            plan.name, ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<ReminderWorker>()
                .setInitialDelay(delay, TimeUnit.MILLISECONDS)
                .setInputData(workDataOf(ReminderWorker.KEY_SUB_ID to plan.subscriptionId,
                    ReminderWorker.KEY_IS_TRIAL to plan.trial,
                    ReminderWorker.KEY_PLAN to plan.scheduleTag))
                .addTag(REMINDER_TAG).addTag(plan.name).addTag(plan.scheduleTag).build()
        )
    }

    fun scheduleReminder(context: Context, subscription: Subscription) {
        for (trial in listOf(false, true)) {
            val plan = plan(subscription, trial)
            if (plan == null) cancel(context, subscription.id, trial)
            else if (!delivered(context, plan)) enqueuePlan(context, plan)
        }
    }

    private fun cancel(context: Context, subscriptionId: Long, trial: Boolean): Operation {
        val name = (if (trial) "trial_" else "reminder_") + subscriptionId
        NotificationManagerCompat.from(context).cancel((if (trial) "trial_" else "renewal_") + subscriptionId, 0)
        // Cancel notifications posted by the older integer-ID implementation too.
        NotificationManagerCompat.from(context).cancel(subscriptionId.toInt())
        return WorkManager.getInstance(context).cancelUniqueWork(name)
    }

    fun cancelReminder(context: Context, subscriptionId: Long) { cancel(context, subscriptionId, false) }
    fun cancelTrialReminder(context: Context, subscriptionId: Long) { cancel(context, subscriptionId, true) }

    /** Reconcile persisted records with WorkManager without restarting correct pending work.
     * Wait for durable enqueue/cancel operations before reporting worker success. */
    internal suspend fun reconcileReminders(context: Context, subscriptions: List<Subscription>) = withContext(Dispatchers.IO) {
        val wm = WorkManager.getInstance(context)
        val desired = mutableSetOf<String>()
        val allowed = notificationsAllowed(context)
        for (subscription in subscriptions) for (trial in listOf(false, true)) {
            val plan = plan(subscription, trial)
            if (plan == null) {
                cancel(context, subscription.id, trial).result.get()
                continue
            }
            desired.add(plan.name)
            if (!allowed || delivered(context, plan)) continue
            val channelId = ensureChannel(context, subscription.useSound, subscription.useVibration)
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (manager.getNotificationChannel(channelId)?.importance == NotificationManager.IMPORTANCE_NONE) continue
            val active = wm.getWorkInfosForUniqueWork(plan.name).get().filterNot { it.state.isFinished }
            if (active.none { plan.scheduleTag in it.tags }) enqueuePlan(context, plan).result.get()
        }
        // Removed subscriptions may leave work behind if the app died before cancellation.
        wm.getWorkInfosByTag(REMINDER_TAG).get().filterNot { it.state.isFinished }.forEach { work ->
            if (work.tags.none { it in desired }) wm.cancelWorkById(work.id).result.get()
        }
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.activeNotifications.forEach { notification ->
            val tag = notification.tag ?: return@forEach
            val name = when {
                tag.startsWith("renewal_") -> "reminder_" + tag.removePrefix("renewal_")
                tag.startsWith("trial_") -> tag
                else -> return@forEach
            }
            if (name !in desired) manager.cancel(tag, notification.id)
        }
        val prefs = ledger(context)
        val removed = prefs.all.keys - desired
        if (removed.isNotEmpty()) {
            val editor = prefs.edit()
            removed.forEach { editor.remove(it) }
            check(editor.commit()) { "Reminder ledger cleanup failed" }
        }
        val operation = if (PreferenceManager(context).isBackupRemindersEnabled()) scheduleBackupReminder(context)
            else cancelBackupReminder(context)
        operation.result.get()
    }

    fun requestReconciliation(context: Context) {
        val wm = WorkManager.getInstance(context)
        wm.enqueueUniqueWork(RECONCILE_NOW, ExistingWorkPolicy.KEEP,
            OneTimeWorkRequestBuilder<RescheduleRemindersWorker>().build())
        wm.enqueueUniquePeriodicWork(RECONCILE_PERIODIC, ExistingPeriodicWorkPolicy.UPDATE,
            PeriodicWorkRequestBuilder<RescheduleRemindersWorker>(6, TimeUnit.HOURS)
                .setInitialDelay(6, TimeUnit.HOURS).build())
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

    fun scheduleBackupReminder(context: Context): Operation =
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            BACKUP_REMINDER_WORK_NAME,
            ExistingPeriodicWorkPolicy.UPDATE,
            PeriodicWorkRequestBuilder<BackupReminderWorker>(7, TimeUnit.DAYS)
                .addTag("backup_reminder")
                .build()
        )

    fun cancelBackupReminder(context: Context): Operation =
        WorkManager.getInstance(context).cancelUniqueWork(BACKUP_REMINDER_WORK_NAME)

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
