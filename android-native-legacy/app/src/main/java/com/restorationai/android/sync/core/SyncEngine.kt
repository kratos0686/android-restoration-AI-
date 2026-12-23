package com.restorationai.android.sync.core

import retrofit2.HttpException
import java.io.IOException

/** The device's queue of unsent changes and the server cursor, per local job. */
interface OutboxStore {
    suspend fun pendingOps(localProjectId: Long, limit: Int): List<WireOp>
    suspend fun cursor(localProjectId: Long): Long

    /**
     * In one transaction: drop ops the server finished with (applied, duplicate, rejected), record
     * rejected ones as sync errors, store pulled changes and save the new cursor.
     */
    suspend fun applySyncResponse(localProjectId: Long, sent: List<WireOp>, response: SyncResponse)
}

sealed class SyncOutcome {
    data class Done(val pushed: Int, val pulled: Int, val conflicts: Int, val rejected: Int) : SyncOutcome()
    /** Network trouble or a server error: try again later, nothing lost. */
    object Retry : SyncOutcome()
    /** Token refused after a refresh: the tech has to sign in again. Queued changes are kept. */
    object AuthExpired : SyncOutcome()
    /** The server refused the request itself (a 4xx other than 401/408/429). Queued changes are kept. */
    data class Failed(val httpCode: Int, val message: String) : SyncOutcome()
}

/** Pushes the outbox and pulls changes through POST /projects/:id/sync, in batches of up to 200 ops. */
class SyncEngine(
    private val api: SyncApi,
    private val store: OutboxStore,
    private val batchSize: Int = 200,
    private val maxRounds: Int = 50
) {
    suspend fun syncProject(localProjectId: Long, remoteProjectId: String): SyncOutcome {
        var pushed = 0
        var pulled = 0
        var conflicts = 0
        var rejected = 0

        repeat(maxRounds) {
            val ops = store.pendingOps(localProjectId, batchSize)
            val cursor = store.cursor(localProjectId)
            val response = try {
                api.sync(remoteProjectId, SyncRequest(ops, cursor))
            } catch (e: AuthExpiredException) {
                return SyncOutcome.AuthExpired
            } catch (e: IOException) {
                return SyncOutcome.Retry
            } catch (e: HttpException) {
                return httpOutcome(e)
            }

            store.applySyncResponse(localProjectId, ops, response)
            pushed += response.results.count { it.status == OpStatus.APPLIED || it.status == OpStatus.DUPLICATE }
            rejected += response.results.count { it.status == OpStatus.REJECTED }
            conflicts += response.results.count { it.conflict == true } + response.changes.count { it.conflict }
            pulled += response.changes.size

            // Stop when the server has nothing more and this batch did not fill up.
            if (!response.hasMore && ops.size < batchSize) {
                return SyncOutcome.Done(pushed, pulled, conflicts, rejected)
            }
        }
        // Too many rounds in one run (a server that never acknowledges): come back later.
        return SyncOutcome.Retry
    }

    companion object {
        fun httpOutcome(e: HttpException): SyncOutcome = when (val code = e.code()) {
            401 -> SyncOutcome.AuthExpired
            408, 429 -> SyncOutcome.Retry
            in 500..599 -> SyncOutcome.Retry
            else -> SyncOutcome.Failed(code, e.message())
        }
    }
}
