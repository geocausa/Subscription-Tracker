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
import com.outflow.data.OutflowDatabase
import android.net.Uri
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.CancellationException

class ReminderWorker(
    private val context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    companion object {
        const val KEY_SUB_ID = "sub_id"
        const val KEY_SUB_NAME = "sub_name"
        const val KEY_RENEWAL_DATE = "renewal_date"
        const val KEY_PRICE = "price"
        const val KEY_PERIOD = "period"
        const val KEY_VIBRATE = "vibrate"
        const val KEY_SOUND = "sound"
        const val KEY_CURRENCY = "currency"
        const val KEY_IS_TRIAL = "is_trial"
        const val KEY_PLAN = "plan"
        const val EXTRA_NOTIFIED_SUB_ID = "notified_sub_id"
        const val EXTRA_REMINDER_TAP_TOKEN = "reminder_tap_token"
    }

    override suspend fun doWork(): Result {
        val id = inputData.getLong(KEY_SUB_ID, 0L)
        val isTrial = inputData.getBoolean(KEY_IS_TRIAL, false)
        val current = try { OutflowDatabase.getInstance(context).subscriptionDao().getById(id) }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { return Result.retry() } ?: return Result.success()
        val plan = ReminderPlan.forSubscription(current, isTrial, ZoneId.systemDefault(), Instant.now())
            ?: return Result.success()
        if (plan.scheduleTag != inputData.getString(KEY_PLAN)) {
            NotificationHelper.requestReconciliation(context)
            return Result.success()
        }
        if (plan.trigger.isAfter(Instant.now())) return Result.retry()
        if (!NotificationHelper.notificationsAllowed(context) || NotificationHelper.delivered(context, plan)) return Result.success()
        val renewalDate = plan.date
        val name = current.name
        val price = current.price
        val period = current.period.name
        val vibrate = current.useVibration
        val sound = current.useSound
        val currency = current.currency
        val tag = plan.notificationTag
        val notificationId = 0
        val periodLabel = if (period == "YEARLY") {
            context.getString(R.string.period_year_word)
        } else {
            context.getString(R.string.period_month_word)
        }
        val priceLabel = currency + "%.2f".format(price)

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            data = Uri.parse("outflow://reminder/$tag")
            if (!isTrial) {
                putExtra(EXTRA_NOTIFIED_SUB_ID, id)
                putExtra(EXTRA_REMINDER_TAP_TOKEN, NotificationHelper.reminderTapToken(context))
            }
        }

        val pendingIntent = PendingIntent.getActivity(
            context,
            notificationId,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val channelId = NotificationHelper.ensureChannel(
            context = context,
            soundEnabled = sound,
            vibrateEnabled = vibrate
        )

        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
        if (manager.getNotificationChannel(channelId)?.importance == android.app.NotificationManager.IMPORTANCE_NONE)
            return Result.success()
        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(
                if (isTrial) {
                    context.getString(R.string.notification_trial_title, name, renewalDate)
                } else {
                    context.getString(R.string.notification_title, name, renewalDate)
                }
            )
            .setContentText(
                if (isTrial) {
                    context.getString(R.string.notification_trial_text, priceLabel, periodLabel)
                } else {
                    context.getString(R.string.notification_text, priceLabel, periodLabel)
                }
            )
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setVibrate(if (vibrate) longArrayOf(0, 500, 200, 500) else longArrayOf(0))

        try {
            NotificationManagerCompat.from(context).notify(tag, notificationId, builder.build())
            // A crash between posting and committing may repeat the same notification tag;
            // it cannot create multiple simultaneously visible notifications for this plan.
            if (!NotificationHelper.recordDelivery(context, plan)) return Result.retry()
        } catch (_: SecurityException) {
            return Result.success()
        }

        return Result.success()
    }
}
