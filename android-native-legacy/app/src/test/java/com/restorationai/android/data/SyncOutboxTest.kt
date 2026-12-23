package com.restorationai.android.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.restorationai.android.sync.core.OpResult
import com.restorationai.android.sync.core.OpStatus
import com.restorationai.android.sync.core.SyncResponse
import com.restorationai.android.sync.core.WireItem
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** Saves must queue matching outbox ops, and a server answer must clear them. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SyncOutboxTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var db: AppDatabase
    private lateinit var repo: RestorationRepository
    private lateinit var store: RoomSyncStore
    private var projectId = 0L

    @Before
    fun setUp() = runBlocking {
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        repo = RestorationRepository(db, installId = "abc")
        store = RoomSyncStore(db, "abc")
        projectId = repo.createProject(ProjectEntity(name = "Job", address = "", latitude = 0.0, longitude = 0.0, notes = "", status = "Active"))
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun readingQueuesOneOpWithRawValues() = runBlocking {
        val roomId = repo.addRoom(RoomEntity(projectId = projectId, name = "Bath", widthFt = 8, heightFt = 6))
        repo.addReading(ReadingEntity(projectId = projectId, roomId = roomId, type = "Ambient", areaName = "Bath", temperatureF = 75.0, relativeHumidity = 60.0, gpp = 80.0, dewPointF = 60.0, vaporPressure = 0.5, dateRecorded = 5000))

        val ops = store.pendingOps(projectId, 10)
        assertEquals(listOf("room", "reading"), ops.map { it.kind })
        val reading = ops[1]
        assertEquals("room-abc-$roomId:r:5000", reading.id)
        assertEquals("room-abc-$roomId", reading.parentId)
        assertEquals(75.0, reading.patch["temp"])
        assertEquals(60.0, reading.patch["rh"])
    }

    @Test
    fun gridTapQueuesNothingButRenameDoes() = runBlocking {
        val roomId = repo.addRoom(RoomEntity(projectId = projectId, name = "Bath", widthFt = 8, heightFt = 6))
        val room = repo.getRoomsForProject(projectId).first().single()
        assertEquals(roomId, room.id)

        repo.updateRoom(room.copy(gridStatusString = "0,0:WET"))
        assertEquals(1, store.pendingOps(projectId, 10).size)

        repo.updateRoom(room.copy(name = "Main bath"))
        val ops = store.pendingOps(projectId, 10)
        assertEquals(2, ops.size)
        assertEquals("Main bath", ops.last().patch["name"])
    }

    @Test
    fun deletingRoomQueuesDeleteAndKeepsPhotosOnJob() = runBlocking {
        val roomId = repo.addRoom(RoomEntity(projectId = projectId, name = "Bath", widthFt = 8, heightFt = 6))
        val file = File(context.filesDir, "p1.jpg").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        repo.addPhoto(PhotoEntity(id = "p1", projectId = projectId, roomId = roomId, localPath = file.absolutePath))

        repo.deleteRoom(roomId)

        val ops = store.pendingOps(projectId, 10)
        assertEquals(listOf("room", "photo", "room"), ops.map { it.kind })
        assertTrue(ops.last().delete)
        assertNull(db.syncDao().getPhoto("p1")?.roomId)
    }

    @Test
    fun photoUploadThenSyncClearsQueue() = runBlocking {
        val file = File(context.filesDir, "p2.jpg").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        repo.addPhoto(PhotoEntity(id = "p2", projectId = projectId, roomId = null, localPath = file.absolutePath))
        assertEquals(listOf("p2"), store.pendingMedia(projectId).map { it.photoId })

        store.markUploaded("p2", "https://cdn.example/p2.jpg")
        assertTrue(store.pendingMedia(projectId).isEmpty())
        val ops = store.pendingOps(projectId, 10)
        assertEquals(2, ops.size)
        assertEquals("https://cdn.example/p2.jpg", ops.last().patch["url"])
        assertTrue(ops.last().patch.containsKey("pendingMediaId"))

        val response = SyncResponse(
            results = ops.map { OpResult(opId = it.opId, id = it.id, status = OpStatus.APPLIED, rev = 1) },
            changes = listOf(WireItem(id = "note-1", projectId = "web-1", kind = "note", parentId = null, data = mapOf("text" to "from web"))),
            cursor = 42
        )
        store.applySyncResponse(projectId, ops, response)

        assertTrue(store.pendingOps(projectId, 10).isEmpty())
        assertEquals(42L, store.cursor(projectId))
    }

    @Test
    fun deletingPhotoRemovesFile() = runBlocking {
        val file = File(context.filesDir, "p3.jpg").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        repo.addPhoto(PhotoEntity(id = "p3", projectId = projectId, roomId = null, localPath = file.absolutePath))
        repo.deletePhoto("p3")
        assertTrue(!file.exists())
        assertNull(db.syncDao().getPhoto("p3"))
        assertTrue(store.pendingOps(projectId, 10).last().delete)
    }
}
