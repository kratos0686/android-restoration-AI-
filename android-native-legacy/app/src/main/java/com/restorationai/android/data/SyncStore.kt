package com.restorationai.android.data

import android.content.Context
import androidx.room.withTransaction
import com.restorationai.android.sync.core.ApiClient
import com.restorationai.android.sync.core.OpStatus
import com.restorationai.android.sync.core.OutboxStore
import com.restorationai.android.sync.core.PendingMedia
import com.restorationai.android.sync.core.PendingMediaStore
import com.restorationai.android.sync.core.SyncResponse
import com.restorationai.android.sync.core.WireOp
import com.squareup.moshi.Types
import java.util.UUID

/**
 * Stable sync ids for things saved on this phone. Local Room ids (1, 2, 3...) repeat on every phone,
 * so each id carries this install's random id. Reading ids follow the backend's deterministic
 * `{parentId}:r:{timestamp}` / `{parentId}:mr:{timestamp}` form.
 */
object SyncIds {
    private const val PREFS = "sync"
    private const val KEY_INSTALL_ID = "install_id"

    fun installId(context: Context): String {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs.getString(KEY_INSTALL_ID, null)?.let { return it }
        val fresh = UUID.randomUUID().toString().replace("-", "").take(12)
        prefs.edit().putString(KEY_INSTALL_ID, fresh).apply()
        return fresh
    }

    fun job(installId: String, projectId: Long) = "job-$installId-$projectId"
    fun room(installId: String, roomId: Long) = "room-$installId-$roomId"
    fun parent(installId: String, projectId: Long, roomId: Long?) =
        if (roomId != null) room(installId, roomId) else job(installId, projectId)
    fun reading(parent: String, timestamp: Long) = "$parent:r:$timestamp"
    fun moisture(parent: String, timestamp: Long) = "$parent:mr:$timestamp"
}

/** Writes WireOps into the outbox table. Call it inside the same transaction as the change. */
class Outbox(private val dao: SyncDao) {
    // serializeNulls so a patch like {"pendingMediaId": null} really clears the field on the server
    private val adapter = ApiClient.moshi.adapter(WireOp::class.java).serializeNulls()

    suspend fun put(
        projectId: Long,
        id: String,
        kind: String,
        parentId: String?,
        patch: Map<String, Any?>,
        delete: Boolean = false,
        now: Long = System.currentTimeMillis()
    ) {
        val op = WireOp(
            opId = UUID.randomUUID().toString(),
            id = id,
            kind = kind,
            parentId = parentId,
            patch = patch,
            baseRev = null, // local entities do not track server revisions yet; the server treats null as "last writer"
            delete = delete,
            clientEditedAt = now
        )
        dao.insertOp(OutboxOpEntity(opId = op.opId, projectId = projectId, itemId = id, kind = kind, opJson = adapter.toJson(op), createdAt = now))
    }

    fun decode(json: String): WireOp? = try { adapter.fromJson(json) } catch (e: Exception) { null }
}

object SyncStatus {
    const val OK = "ok"
    const val RETRYING = "retrying"
    const val SIGN_IN = "sign_in"
    const val ERROR = "error"
}

/** Room-backed outbox and photo queue used by SyncWorker. */
class RoomSyncStore(private val db: AppDatabase, private val installId: String) : OutboxStore, PendingMediaStore {
    private val dao = db.syncDao()
    private val outbox = Outbox(dao)
    private val dataAdapter = ApiClient.moshi.adapter<Map<String, Any?>>(
        Types.newParameterizedType(Map::class.java, String::class.java, Any::class.java)
    ).serializeNulls()

    override suspend fun pendingOps(localProjectId: Long, limit: Int): List<WireOp> =
        dao.getPendingOps(localProjectId, limit).mapNotNull { outbox.decode(it.opJson) }

    override suspend fun cursor(localProjectId: Long): Long = dao.getSyncState(localProjectId)?.cursor ?: 0L

    override suspend fun applySyncResponse(localProjectId: Long, sent: List<WireOp>, response: SyncResponse) {
        db.withTransaction {
            val finished = response.results.filter { OpStatus.isFinal(it.status) }.map { it.opId }
            if (finished.isNotEmpty()) dao.deleteOps(finished)

            if (response.changes.isNotEmpty()) {
                dao.upsertRemoteItems(response.changes.map {
                    RemoteItemEntity(
                        projectId = localProjectId,
                        id = it.id,
                        kind = it.kind,
                        parentId = it.parentId,
                        dataJson = dataAdapter.toJson(it.data),
                        rev = it.rev,
                        deleted = it.deleted,
                        conflict = it.conflict,
                        updatedAt = it.updatedAt
                    )
                })
            }

            val rejected = response.results.filter { it.status == OpStatus.REJECTED }
            val newConflicts = response.results.count { it.conflict == true } + response.changes.count { it.conflict }
            val previous = dao.getSyncState(localProjectId) ?: SyncStateEntity(projectId = localProjectId)
            dao.upsertSyncState(
                previous.copy(
                    cursor = response.cursor,
                    conflicts = previous.conflicts + newConflicts,
                    lastError = if (rejected.isEmpty()) previous.lastError else {
                        val reasons = rejected.mapNotNull { it.reason }.distinct().take(3).joinToString("; ")
                        "${rejected.size} change(s) refused by the server" + if (reasons.isEmpty()) "" else ": $reasons"
                    }
                )
            )
        }
    }

    override suspend fun pendingMedia(localProjectId: Long): List<PendingMedia> =
        dao.getPendingPhotos(localProjectId).map { PendingMedia(it.id, it.localPath, it.uploadAttempts) }

    override suspend fun markUploaded(photoId: String, url: String) {
        db.withTransaction {
            val photo = dao.getPhoto(photoId) ?: return@withTransaction
            dao.updatePhoto(photo.copy(remoteUrl = url, uploadState = PhotoUploadState.UPLOADED, uploadError = null))
            outbox.put(
                projectId = photo.projectId,
                id = photo.id,
                kind = "photo",
                parentId = SyncIds.parent(installId, photo.projectId, photo.roomId),
                patch = mapOf("url" to url, "pendingMediaId" to null)
            )
        }
    }

    override suspend fun markFailed(photoId: String, permanent: Boolean, reason: String) {
        val photo = dao.getPhoto(photoId) ?: return
        dao.updatePhoto(
            photo.copy(
                uploadAttempts = photo.uploadAttempts + 1,
                uploadState = if (permanent) PhotoUploadState.FAILED else photo.uploadState,
                uploadError = reason
            )
        )
    }

    /** Records how the last run went. keepError keeps a message applySyncResponse just wrote (refused changes). */
    suspend fun setStatus(projectId: Long, status: String, error: String?, syncedAt: Long? = null, keepError: Boolean = false) {
        val previous = dao.getSyncState(projectId) ?: SyncStateEntity(projectId = projectId)
        dao.upsertSyncState(
            previous.copy(
                lastStatus = status,
                lastError = if (keepError) previous.lastError else error,
                lastSyncAt = syncedAt ?: previous.lastSyncAt
            )
        )
    }
}
