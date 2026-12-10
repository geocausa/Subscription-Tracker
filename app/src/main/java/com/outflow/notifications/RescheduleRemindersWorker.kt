package com.outflow.notifications

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.outflow.data.OutflowDatabase
import kotlinx.coroutines.CancellationException

class RescheduleRemindersWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {
    override suspend fun doWork(): Result = try {
        val database = OutflowDatabase.getInstance(applicationContext)
        NotificationHelper.reconcileReminders(applicationContext, database.subscriptionDao().snapshot())
        Result.success()
    } catch (error: CancellationException) { throw error }
    catch (error: Exception) {
        android.util.Log.w("Outflow", "Reminder reconciliation failed", error)
        Result.retry()
    }
}
