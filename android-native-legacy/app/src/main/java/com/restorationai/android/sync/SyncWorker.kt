package com.restorationai.android.sync

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.ListenableWorker.Result
import androidx.work.WorkerParameters
import com.restorationai.android.data.AppDatabase
import com.restorationai.android.data.RoomSyncStore
import com.restorationai.android.data.SyncIds
import com.restorationai.android.data.SyncStatus
import com.restorationai.android.sync.core.MediaUploader
import com.restorationai.android.sync.core.SyncEngine
import com.restorationai.android.sync.core.SyncOutcome
import com.restorationai.android.sync.core.UploadOutcome

/**
 * Syncs one job: uploads pending photos first (so their ops can carry the durable URL), then pushes
 * the outbox and pulls server changes. The plan splits this into two workers; one is simpler and
 * keeps the order guaranteed.
 */
class SyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val projectId = inputData.getLong(KEY_PROJECT_ID, -1L)
        if (projectId <= 0) return Result.success()
        return syncProject(applicationContext, projectId, runAttemptCount)
    }

    companion object {
        const val KEY_PROJECT_ID = "projectId"
        private const val TAG = "SyncWorker"
        private const val MAX_ATTEMPTS = 8

        /** Shared by SyncWorker and SyncAllWorker. */
        suspend fun syncProject(context: Context, projectId: Long, attempt: Int = 0): Result {
            val api = SyncServices.api() ?: return Result.success() // sync off: nothing to do
            val db = AppDatabase.getDatabase(context)
            val project = db.projectDao().getProjectById(projectId) ?: return Result.success()
            val remoteId = project.remoteId?.takeIf { it.isNotBlank() } ?: return Result.success() // not linked
            val store = RoomSyncStore(db, SyncIds.installId(context))

            when (val up = MediaUploader(api, store).uploadPending(projectId, remoteId)) {
                is UploadOutcome.AuthExpired -> {
                    store.setStatus(projectId, SyncStatus.SIGN_IN, "Sign in again to sync")
                    return Result.failure()
                }
                is UploadOutcome.Retry -> {
                    store.setStatus(projectId, SyncStatus.RETRYING, "Photo upload will retry")
                    return retryOrFail(attempt)
                }
                is UploadOutcome.Done -> Unit // failures are recorded per photo; continue with data
            }

            return when (val out = SyncEngine(api, store).syncProject(projectId, remoteId)) {
                is SyncOutcome.Done -> {
                    store.setStatus(projectId, SyncStatus.OK, null, syncedAt = System.currentTimeMillis(), keepError = out.rejected > 0)
                    Result.success()
                }
                is SyncOutcome.Retry -> {
                    store.setStatus(projectId, SyncStatus.RETRYING, "Offline or server busy; will retry")
                    retryOrFail(attempt)
                }
                is SyncOutcome.AuthExpired -> {
                    store.setStatus(projectId, SyncStatus.SIGN_IN, "Sign in again to sync")
                    Result.failure()
                }
                is SyncOutcome.Failed -> {
                    Log.w(TAG, "Sync failed for job $projectId: ${out.httpCode} ${out.message}")
                    store.setStatus(projectId, SyncStatus.ERROR, "Server said ${out.httpCode}: ${out.message}")
                    Result.failure()
                }
            }
        }

        private fun retryOrFail(attempt: Int): Result = if (attempt < MAX_ATTEMPTS) Result.retry() else Result.failure()
    }
}

/** Periodic sweep: syncs every linked job that still has unsent changes or photos. */
class SyncAllWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        if (!SyncServices.enabled) return Result.success()
        val db = AppDatabase.getDatabase(applicationContext)
        var retry = false
        for (projectId in db.syncDao().getProjectsWithPendingWork()) {
            if (SyncWorker.syncProject(applicationContext, projectId, runAttemptCount) is Result.Retry) retry = true
        }
        return if (retry) Result.retry() else Result.success()
    }
}
