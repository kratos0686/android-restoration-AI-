package com.restorationai.android.data

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

// Tables added in DB v3 (see AppDatabase.MIGRATION_2_3; the SQL there must match these exactly).

object PhotoUploadState {
    /** Saved on the device, file not on the server yet (also the state while sync is off). */
    const val PENDING = "pending"
    const val UPLOADED = "uploaded"
    /** The server refused the file for good (too large, wrong type, file missing). */
    const val FAILED = "failed"
}

/** A job photo. The compressed JPEG lives in app storage at localPath and stays as the offline copy. */
@Entity(tableName = "photos")
data class PhotoEntity(
    @PrimaryKey val id: String, // client UUID; also the sync item id and the media id
    val projectId: Long,
    val roomId: Long?,
    val localPath: String,
    val remoteUrl: String? = null,
    val caption: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val uploadState: String = PhotoUploadState.PENDING,
    val uploadAttempts: Int = 0,
    val uploadError: String? = null
)

/** One queued change for the server, written in the same transaction as the change itself. */
@Entity(tableName = "outbox_ops", indices = [Index(value = ["opId"], unique = true)])
data class OutboxOpEntity(
    @PrimaryKey(autoGenerate = true) val seq: Long = 0,
    val opId: String,
    val projectId: Long,
    val itemId: String,
    val kind: String,
    val opJson: String, // a WireOp as JSON
    val createdAt: Long = System.currentTimeMillis()
)

/** Where each job's sync stands. */
@Entity(tableName = "sync_state")
data class SyncStateEntity(
    @PrimaryKey val projectId: Long,
    val cursor: Long = 0,
    val lastSyncAt: Long? = null,
    val lastStatus: String = "",
    val lastError: String? = null,
    val conflicts: Int = 0
)

/**
 * Items pulled from the server (edits made in the web app or on other phones), kept as raw JSON.
 * Not yet merged into the job screens; see docs/android-sync-status.md.
 */
@Entity(tableName = "remote_items", primaryKeys = ["projectId", "id"])
data class RemoteItemEntity(
    val projectId: Long,
    val id: String,
    val kind: String,
    val parentId: String?,
    val dataJson: String,
    val rev: Int,
    val deleted: Boolean,
    val conflict: Boolean,
    val updatedAt: Long
)

@Dao
interface SyncDao {
    // Photos
    @Query("SELECT * FROM photos WHERE projectId = :projectId ORDER BY createdAt DESC")
    fun getPhotosForProject(projectId: Long): Flow<List<PhotoEntity>>

    @Query("SELECT * FROM photos WHERE id = :id")
    suspend fun getPhoto(id: String): PhotoEntity?

    @Insert
    suspend fun insertPhoto(photo: PhotoEntity)

    @Update
    suspend fun updatePhoto(photo: PhotoEntity)

    @Query("DELETE FROM photos WHERE id = :id")
    suspend fun deletePhoto(id: String)

    @Query("SELECT * FROM photos WHERE roomId = :roomId")
    suspend fun getPhotosForRoom(roomId: Long): List<PhotoEntity>

    @Query("UPDATE photos SET roomId = NULL WHERE roomId = :roomId")
    suspend fun unassignPhotosFromRoom(roomId: Long)

    @Query("SELECT * FROM photos WHERE projectId = :projectId AND uploadState = 'pending' ORDER BY createdAt ASC")
    suspend fun getPendingPhotos(projectId: Long): List<PhotoEntity>

    @Query("SELECT COUNT(*) FROM photos WHERE projectId = :projectId AND uploadState = 'pending'")
    fun countPendingPhotos(projectId: Long): Flow<Int>

    // Outbox
    @Insert
    suspend fun insertOp(op: OutboxOpEntity)

    @Query("SELECT * FROM outbox_ops WHERE projectId = :projectId ORDER BY seq ASC LIMIT :limit")
    suspend fun getPendingOps(projectId: Long, limit: Int): List<OutboxOpEntity>

    @Query("DELETE FROM outbox_ops WHERE opId IN (:opIds)")
    suspend fun deleteOps(opIds: List<String>)

    @Query("SELECT COUNT(*) FROM outbox_ops WHERE projectId = :projectId")
    fun countPendingOps(projectId: Long): Flow<Int>

    @Query("SELECT DISTINCT projectId FROM outbox_ops UNION SELECT DISTINCT projectId FROM photos WHERE uploadState = 'pending'")
    suspend fun getProjectsWithPendingWork(): List<Long>

    // Sync state and pulled items
    @Query("SELECT * FROM sync_state WHERE projectId = :projectId")
    suspend fun getSyncState(projectId: Long): SyncStateEntity?

    @Query("SELECT * FROM sync_state WHERE projectId = :projectId")
    fun observeSyncState(projectId: Long): Flow<SyncStateEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSyncState(state: SyncStateEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRemoteItems(items: List<RemoteItemEntity>)
}
