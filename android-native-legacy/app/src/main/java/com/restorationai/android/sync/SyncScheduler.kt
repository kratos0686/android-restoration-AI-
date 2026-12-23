package com.restorationai.android.sync

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import java.util.concurrent.TimeUnit

object SyncScheduler {
    private const val PERIODIC = "sync-all"

    private val connected = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    /** Queues a sync for one job as soon as there is a network. Safe to call after every save. */
    fun requestSync(context: Context, projectId: Long) {
        if (!SyncServices.enabled) return
        val request = OneTimeWorkRequestBuilder<SyncWorker>()
            .setConstraints(connected)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .setInputData(workDataOf(SyncWorker.KEY_PROJECT_ID to projectId))
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork("sync-$projectId", ExistingWorkPolicy.APPEND_OR_REPLACE, request)
    }

    /** Every 15 minutes (WorkManager's minimum) while there is a network. Call once at startup. */
    fun schedulePeriodic(context: Context) {
        if (!SyncServices.enabled) return
        val request = PeriodicWorkRequestBuilder<SyncAllWorker>(15, TimeUnit.MINUTES)
            .setConstraints(connected)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.KEEP, request)
    }
}
