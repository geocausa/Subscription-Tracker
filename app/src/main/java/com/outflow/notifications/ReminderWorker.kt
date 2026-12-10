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
import java.time.LocalDate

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
        const val EXTRA_NOTIFIED_SUB_ID = "notified_sub_id"
    }

    override suspend fun doWork(): Result {
        val id = inputData.getLong(KEY_SUB_ID, 0L)
        val isTrial = inputData.getBoolean(KEY_IS_TRIAL, false)
        val current = try { OutflowDatabase.getInstance(context).subscriptionDao().getById(id) }
            catch (_: Exception) { return Result.retry() } ?: return Result.success()
        if (current.reminderMinutes == 0) return Result.success()
        val renewalDate = if (isTrial) {
            if (!current.isTrial) return Result.success()
            current.trialEndsOn ?: return Result.success()
        } else current.renewalDate
        if (renewalDate != inputData.getString(KEY_RENEWAL_DATE)) return Result.success()
        if (LocalDate.parse(renewalDate).isBefore(LocalDate.now())) return Result.success()
        val name = current.name
        val price = current.price
        val period = current.period.name
        val vibrate = current.useVibration
        val sound = current.useSound
        val currency = current.currency
        val tag = if (isTrial) "trial_$id" else "renewal_$id"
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
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setVibrate(if (vibrate) longArrayOf(0, 500, 200, 500) else longArrayOf(0))

        try {
            NotificationManagerCompat.from(context).notify(tag, notificationId, builder.build())
        } catch (_: SecurityException) {
            return Result.success()
        }

        return Result.success()
    }
}
