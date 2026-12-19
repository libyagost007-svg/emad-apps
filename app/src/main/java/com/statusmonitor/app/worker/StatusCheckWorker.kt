package com.statusmonitor.app.worker

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.statusmonitor.app.data.repository.MonitorRepository
import com.statusmonitor.app.notifications.NotificationHelper
import java.util.concurrent.TimeUnit

/**
 * Periodic background check. WorkManager guarantees the minimum interval is
 * 15 minutes; per-service finer intervals are honoured only for in-app
 * foreground checks (see the ViewModel). Each run probes all enabled services
 * through the active provider and fires notifications on transitions.
 */
class StatusCheckWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        return try {
            val repo = MonitorRepository.get(applicationContext)
            // A worker may run in a fresh process; make sure it uses the same
            // data source the user last selected (persisted in SharedPreferences).
            repo.applyPersistedSource()
            val outcomes = repo.checkDue()
            outcomes.forEach { NotificationHelper.notifyStatusChange(applicationContext, it) }
            Result.success()
        } catch (t: Throwable) {
            Result.retry()
        }
    }

    companion object {
        const val UNIQUE_NAME = "status_check_periodic"

        fun schedule(context: Context, intervalMinutes: Long = 15L) {
            val request = PeriodicWorkRequestBuilder<StatusCheckWorker>(
                intervalMinutes.coerceAtLeast(15L), TimeUnit.MINUTES
            ).build()

            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                UNIQUE_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                request,
            )
        }

        fun cancel(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(UNIQUE_NAME)
        }
    }
}
