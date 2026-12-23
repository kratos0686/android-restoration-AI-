package com.restorationai.android.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class JobDetailDatabaseTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private var db: AppDatabase? = null

    @After
    fun tearDown() {
        db?.close()
    }

    /** A v1 database (as shipped before job detail data) must upgrade to the current version without losing jobs. */
    @Test
    fun migrationFromV1KeepsSavedJobs() = runBlocking {
        val name = "migration-test.db"
        context.deleteDatabase(name)
        val file = context.getDatabasePath(name).apply { parentFile?.mkdirs() }
        SQLiteDatabase.openOrCreateDatabase(file, null).use { v1 ->
            V1_SCHEMA.forEach { v1.execSQL(it) }
            v1.execSQL("INSERT INTO projects (id, name, address, latitude, longitude, notes, status, dateCreated) VALUES (1, 'Old job', '1 Main St', 0.0, 0.0, 'intake', 'Active', 1000)")
            v1.execSQL("INSERT INTO rooms (id, projectId, name, widthFt, heightFt, gridStatusString, floorMaterial, dryGoalGpp) VALUES (1, 1, 'Kitchen', 12, 10, '', 'Tile', 40.0)")
            v1.execSQL("INSERT INTO readings (id, projectId, type, areaName, temperatureF, relativeHumidity, gpp, dewPointF, vaporPressure, dateRecorded) VALUES (1, 1, 'Ambient', 'Kitchen', 80.0, 50.0, 76.0, 60.0, 0.5, 2000)")
            v1.version = 1
        }

        val migrated = Room.databaseBuilder(context, AppDatabase::class.java, name)
            .addMigrations(AppDatabase.MIGRATION_1_2, AppDatabase.MIGRATION_2_3, AppDatabase.MIGRATION_3_4, AppDatabase.MIGRATION_4_5, AppDatabase.MIGRATION_5_6, AppDatabase.MIGRATION_6_7, AppDatabase.MIGRATION_7_8)
            .build()
        db = migrated

        val project = migrated.projectDao().getProjectById(1)
        assertEquals("Old job", project?.name)
        assertNull(project?.dateOfLoss)

        val room = migrated.roomDao().getRoomsForProject(1).first().single()
        assertEquals("Kitchen", room.name)
        assertNull(room.levelId)
        assertEquals(8.0, room.ceilingHeightFt, 0.0)
        assertEquals(1, room.waterCategory)
        assertEquals(2, room.waterClass)

        val reading = migrated.readingDao().getReadingsForProject(1).first().single()
        assertNull(reading.roomId)

        assertTrue(migrated.jobDetailDao().getLevelsForProject(1).first().isEmpty())

        // v3: not linked to a web job, and the sync tables exist and are empty
        assertNull(project?.remoteId)
        assertTrue(migrated.syncDao().getPendingOps(1, 10).isEmpty())
        assertTrue(migrated.syncDao().getPhotosForProject(1).first().isEmpty())

        // v4: the signatures table exists and takes a sign-off
        assertTrue(migrated.jobDetailDao().getSignaturesOnce(1).isEmpty())
        migrated.jobDetailDao().insertSignature(
            SignatureEntity(projectId = 1, signerName = "Pat Owner", signerRole = "Property owner", purpose = "Work authorization", imagePath = "/tmp/sig.png")
        )
        assertEquals("Pat Owner", migrated.jobDetailDao().getSignaturesOnce(1).single().signerName)

        // v5: moisture readings take a pin position on the room plan
        migrated.jobDetailDao().insertMoisturePoint(
            MoisturePointEntity(projectId = 1, roomId = 1, material = "Drywall", location = "N wall", value = 30.0, dryGoal = 12.0, pinX = 0.25, pinY = 0.5)
        )
        val pinned = migrated.jobDetailDao().getMoisturePointsForProject(1).first().single()
        assertEquals(0.25, pinned.pinX!!, 0.0)
        assertEquals(0.5, pinned.pinY!!, 0.0)

        // v6: the crew roster exists and takes a crew
        migrated.crewDao().insert(CrewEntity(name = "Truck 2", leadTech = "Sam"))
        assertEquals(CrewDispatch.AVAILABLE, migrated.crewDao().getAll().first().single().status)

        // v7: the fleet table exists, and equipment placed before v7 gets empty fleet fields
        migrated.openHelper.writableDatabase.execSQL(
            "INSERT INTO equipment (projectId, roomId, type, label, startTime) VALUES (1, 1, 'Dehumidifier', 'D1', 3000)"
        )
        val old = migrated.jobDetailDao().getEquipmentForProject(1).first().single()
        assertNull(old.fleetUnitId)
        assertEquals("", old.circuit)
        assertEquals(0.0, old.ampDraw, 0.0)
        val unitId = migrated.fleetDao().insert(FleetUnitEntity(tag = "D-04", type = "Dehumidifier", ampDraw = 7.5, dailyRate = 65.0))
        assertEquals("D-04", migrated.fleetDao().get(unitId)?.tag)
        migrated.jobDetailDao().insertEquipment(
            EquipmentEntity(projectId = 1, roomId = 1, type = "Dehumidifier", label = "D-04", fleetUnitId = unitId, circuit = "Kitchen", ampDraw = 7.5)
        )
        val placement = migrated.fleetDao().getRunningPlacements().first().single { it.equipment.fleetUnitId == unitId }
        assertEquals("Old job", placement.projectName)
        assertEquals("Kitchen", placement.roomName)
    }

    @Test
    fun moisturePinsKeepTheirNumbersWhenAnotherPinIsDeleted() = runBlocking {
        val memory = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        db = memory
        val repo = RestorationRepository(memory)
        fun point(material: String, location: String, value: Double, at: Long) =
            MoisturePointEntity(projectId = 1, roomId = 7, material = material, location = location, value = value, dryGoal = 12.0, dateRecorded = at)

        repo.addMoisturePoint(point("Drywall", "N", 30.0, 100))
        val slab = repo.addMoisturePoint(point("Concrete", "Slab", 8.0, 200))
        repo.addMoisturePoint(point("Tile", "E", 20.0, 300))
        repo.addMoisturePoint(point("Drywall", "N", 25.0, 400))

        repo.deleteMoisturePoint(slab)
        repo.addMoisturePoint(point("Carpet", "W", 40.0, 500))

        val spots = MoisturePins.spots(repo.getMoisturePointsForProject(1).first())
        assertEquals(listOf(1, 3, 4), spots.map { it.number })
        assertEquals(listOf("Drywall", "Tile", "Carpet"), spots.map { it.material })
        assertEquals(listOf(25.0, 30.0), spots.first().history.map { it.value })
    }

    /** Readings saved before v8 have no number; the v7 to v8 upgrade numbers them the way the app used to show them. */
    @Test
    fun upgradeFromV7NumbersOldMoistureSpotsInFirstReadOrder() = runBlocking {
        val name = "migration-v7-test.db"
        context.deleteDatabase(name)
        // Build a current database, then turn its moisture table back into the v7 shape (no spotNumber).
        Room.databaseBuilder(context, AppDatabase::class.java, name).build().apply { openHelper.writableDatabase; close() }
        SQLiteDatabase.openDatabase(context.getDatabasePath(name).path, null, SQLiteDatabase.OPEN_READWRITE).use { v7 ->
            v7.execSQL("DROP TABLE moisture_points")
            v7.execSQL(
                "CREATE TABLE `moisture_points` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `projectId` INTEGER NOT NULL, " +
                    "`roomId` INTEGER NOT NULL, `material` TEXT NOT NULL, `location` TEXT NOT NULL, `value` REAL NOT NULL, " +
                    "`dryGoal` REAL NOT NULL, `dateRecorded` INTEGER NOT NULL, `pinX` REAL, `pinY` REAL)"
            )
            listOf(
                "(1, 1, 'Drywall', 'N', 30.0, 12.0, 300)",
                "(1, 1, 'Concrete', 'Slab', 8.0, 4.0, 100)",
                "(1, 1, 'Drywall', 'N', 20.0, 12.0, 400)",
                "(1, 2, 'Tile', 'E', 15.0, 10.0, 50)",
                "(1, 1, 'Tile', 'E', 15.0, 10.0, 200)"
            ).forEach { row ->
                v7.execSQL("INSERT INTO moisture_points (projectId, roomId, material, location, value, dryGoal, dateRecorded) VALUES $row")
            }
            v7.version = 7
        }

        val migrated = Room.databaseBuilder(context, AppDatabase::class.java, name)
            .addMigrations(AppDatabase.MIGRATION_7_8)
            .build()
        db = migrated

        val byKey = migrated.jobDetailDao().getMoisturePointsForProject(1).first()
            .associate { Triple(it.roomId, it.material, it.dateRecorded) to it.spotNumber }
        assertEquals(1, byKey[Triple(1L, "Concrete", 100L)])
        assertEquals(2, byKey[Triple(1L, "Tile", 200L)])
        assertEquals(3, byKey[Triple(1L, "Drywall", 300L)])
        assertEquals(3, byKey[Triple(1L, "Drywall", 400L)])
        assertEquals(1, byKey[Triple(2L, "Tile", 50L)])
    }

    @Test
    fun deletingRoomRemovesItsMoistureAndEquipmentButKeepsReadings() = runBlocking {
        val memory = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        db = memory
        val repo = RestorationRepository(memory)

        val projectId = repo.createProject(ProjectEntity(name = "Job", address = "", latitude = 0.0, longitude = 0.0, notes = "", status = "Active"))
        val levelId = repo.addLevel(projectId, "Level 1")
        val roomId = repo.addRoom(RoomEntity(projectId = projectId, levelId = levelId, name = "Bath", widthFt = 8, heightFt = 6))
        repo.addMoisturePoint(MoisturePointEntity(projectId = projectId, roomId = roomId, material = "Drywall", location = "N", value = 30.0, dryGoal = 12.0))
        repo.addEquipment(EquipmentEntity(projectId = projectId, roomId = roomId, type = "Air Mover", label = "A1"))
        repo.addReading(ReadingEntity(projectId = projectId, roomId = roomId, type = "Ambient", areaName = "Bath", temperatureF = 75.0, relativeHumidity = 60.0, gpp = 80.0, dewPointF = 60.0, vaporPressure = 0.5))

        repo.deleteRoom(roomId)

        assertTrue(repo.getRoomsForProject(projectId).first().isEmpty())
        assertTrue(repo.getMoisturePointsForProject(projectId).first().isEmpty())
        assertTrue(repo.getEquipmentForProject(projectId).first().isEmpty())
        assertNull(repo.getReadingsForProject(projectId).first().single().roomId)
    }

    @Test
    fun deletingLevelKeepsItsRooms() = runBlocking {
        val memory = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        db = memory
        val repo = RestorationRepository(memory)

        val projectId = repo.createProject(ProjectEntity(name = "Job", address = "", latitude = 0.0, longitude = 0.0, notes = "", status = "Active"))
        val levelId = repo.addLevel(projectId, "Basement")
        repo.addRoom(RoomEntity(projectId = projectId, levelId = levelId, name = "Rec room", widthFt = 20, heightFt = 15))

        repo.deleteLevel(levelId)

        assertTrue(repo.getLevelsForProject(projectId).first().isEmpty())
        assertNull(repo.getRoomsForProject(projectId).first().single().levelId)
    }

    private companion object {
        // Tables exactly as Room created them for database version 1.
        val V1_SCHEMA = listOf(
            "CREATE TABLE IF NOT EXISTS `projects` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `address` TEXT NOT NULL, `latitude` REAL NOT NULL, `longitude` REAL NOT NULL, `notes` TEXT NOT NULL, `status` TEXT NOT NULL, `dateCreated` INTEGER NOT NULL)",
            "CREATE TABLE IF NOT EXISTS `readings` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `projectId` INTEGER NOT NULL, `type` TEXT NOT NULL, `areaName` TEXT NOT NULL, `temperatureF` REAL NOT NULL, `relativeHumidity` REAL NOT NULL, `gpp` REAL NOT NULL, `dewPointF` REAL NOT NULL, `vaporPressure` REAL NOT NULL, `dateRecorded` INTEGER NOT NULL)",
            "CREATE TABLE IF NOT EXISTS `rooms` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `projectId` INTEGER NOT NULL, `name` TEXT NOT NULL, `widthFt` INTEGER NOT NULL, `heightFt` INTEGER NOT NULL, `gridStatusString` TEXT NOT NULL, `floorMaterial` TEXT NOT NULL, `dryGoalGpp` REAL NOT NULL)",
            "CREATE TABLE IF NOT EXISTS `service_agents` (`type` TEXT NOT NULL, `name` TEXT NOT NULL, `status` TEXT NOT NULL, `telemetryIntervalMs` INTEGER NOT NULL, `warningThresholdMs` INTEGER NOT NULL, `cpuUsage` REAL NOT NULL, `ramUsageMb` REAL NOT NULL, `latencyMs` INTEGER NOT NULL, `lastRunTimestamp` INTEGER NOT NULL, PRIMARY KEY(`type`))",
            "CREATE TABLE IF NOT EXISTS `agent_logs` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `agentType` TEXT NOT NULL, `message` TEXT NOT NULL, `isWarning` INTEGER NOT NULL, `timestamp` INTEGER NOT NULL)",
            "CREATE TABLE IF NOT EXISTS `event_logs` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `type` TEXT NOT NULL, `message` TEXT NOT NULL, `payload` TEXT NOT NULL, `timestamp` INTEGER NOT NULL)"
        )
    }
}
