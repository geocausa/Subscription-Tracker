package com.outflow.notifications

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.outflow.data.OutflowDatabase
import com.outflow.data.SubscriptionRepository
import kotlinx.coroutines.flow.first

class RescheduleRemindersWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val database = OutflowDatabase.getInstance(applicationContext)
        val repository = SubscriptionRepository(
            database.subscriptionDao(),
            database.renewalHistoryDao()
        )

        repository.allSubscriptions.first().forEach { subscription ->
            NotificationHelper.scheduleReminder(applicationContext, subscription)
        }
        NotificationHelper.applyBackupReminderPreference(applicationContext)

        return Result.success()
    }
}
