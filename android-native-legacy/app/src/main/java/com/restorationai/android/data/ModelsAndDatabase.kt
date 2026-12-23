package com.restorationai.android.data

import android.content.Context
import androidx.room.*
import kotlinx.coroutines.flow.Flow

// ==========================================
// 1. Entities
// ==========================================

@Entity(tableName = "projects")
data class ProjectEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val address: String,
    val latitude: Double,
    val longitude: Double,
    val notes: String,
    val status: String, // "Active" or "Completed"
    val dateCreated: Long = System.currentTimeMillis(),
    // When the water damage happened, if the tech has entered it (added in DB v2)
    val dateOfLoss: Long? = null,
    // The matching project id in the web app, set when the tech links the job (added in DB v3).
    // Null means the job lives on this device only and is not synced.
    val remoteId: String? = null
)

@Entity(tableName = "readings")
data class ReadingEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val projectId: Long,
    val type: String, // "Ambient", "Inlet", "Outlet", "HVAC"
    val areaName: String, // e.g. "Main Basement"
    val temperatureF: Double,
    val relativeHumidity: Double,
    val gpp: Double,
    val dewPointF: Double,
    val vaporPressure: Double,
    val dateRecorded: Long = System.currentTimeMillis(),
    // Room this reading was taken in, or null for job-wide readings (added in DB v2)
    val roomId: Long? = null
)

@Entity(tableName = "rooms")
data class RoomEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val projectId: Long,
    val name: String,
    val widthFt: Int,
    val heightFt: Int,
    // Format: "x,y:WET;x,y:DRY"
    val gridStatusString: String = "",
    val floorMaterial: String = "Concrete",
    val dryGoalGpp: Double = 40.0,
    // Added in DB v2. widthFt x heightFt are the floor-plan dimensions (width x length).
    val levelId: Long? = null,
    val ceilingHeightFt: Double = 8.0,
    val waterCategory: Int = 1, // IICRC S500 category 1-3
    val waterClass: Int = 2 // IICRC S500 class 1-4
)

/** A floor of the building (Basement, Level 1, ...). Rooms point at it through RoomEntity.levelId. */
@Entity(tableName = "levels")
data class LevelEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val projectId: Long,
    val name: String,
    val sortOrder: Int = 0
)

/** One moisture-meter reading on one marked spot in a room, e.g. "Drywall, north wall 12in" = 72. */
@Entity(tableName = "moisture_points")
data class MoisturePointEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val projectId: Long,
    val roomId: Long,
    val material: String,
    val location: String,
    val value: Double,
    val dryGoal: Double,
    val dateRecorded: Long = System.currentTimeMillis(),
    // Added in DB v5: where the pin sits on the room's plan, 0..1 across width and length. Null if not placed.
    val pinX: Double? = null,
    val pinY: Double? = null,
    // Added in DB v8: the pin's number in its room (#1, #2 ...). Every reading at the same spot shares it,
    // and it never changes when other pins are deleted. 0 means not numbered yet. The SQL default matches
    // MIGRATION_7_8's column, so fresh and upgraded databases have the same schema.
    @ColumnInfo(defaultValue = "0")
    val spotNumber: Int = 0
)

/** A drying machine placed in a room. endTime is null while it is still running. */
@Entity(tableName = "equipment")
data class EquipmentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val projectId: Long,
    val roomId: Long,
    val type: String, // "Air Mover", "Dehumidifier", "Air Scrubber", "Heater", "Other"
    val label: String, // asset tag or short name, e.g. "A1"
    val startTime: Long = System.currentTimeMillis(),
    val endTime: Long? = null,
    // Added in DB v7, copied from the fleet unit when placed. fleetUnitId is null for a machine not from
    // the fleet; circuit, ampDraw and dailyRate are "" / 0 when not known.
    val fleetUnitId: Long? = null,
    val circuit: String = "",
    val ampDraw: Double = 0.0,
    val dailyRate: Double = 0.0
)

@Entity(tableName = "tasks")
data class TaskEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val projectId: Long,
    val title: String,
    val isDone: Boolean = false,
    val dueDate: Long? = null,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "job_notes")
data class JobNoteEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val projectId: Long,
    val text: String,
    val createdAt: Long = System.currentTimeMillis()
)

/**
 * A customer or tech sign-off captured on the phone (added in DB v4). The drawn signature is a
 * PNG under the app's files folder; [imagePath] points at it.
 */
@Entity(tableName = "signatures")
data class SignatureEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val projectId: Long,
    val signerName: String,
    val signerRole: String, // "Property owner", "Tenant", "Property manager", "Technician"
    val purpose: String, // "Work authorization", "Completion sign-off"
    val imagePath: String,
    val signedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "service_agents")
data class ServiceAgentEntity(
    @PrimaryKey val type: String, // "Frontend Client", "API Server", "Gemini", "IoT Telemetry", "EventBus"
    val name: String,
    val status: String, // "Active", "Paused", "Error"
    val telemetryIntervalMs: Long,
    val warningThresholdMs: Long,
    val cpuUsage: Double,
    val ramUsageMb: Double,
    val latencyMs: Long,
    val lastRunTimestamp: Long = System.currentTimeMillis()
)

@Entity(tableName = "agent_logs")
data class AgentLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val agentType: String,
    val message: String,
    val isWarning: Boolean,
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(tableName = "event_logs")
data class EventLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val type: String, // "BILLING", "COMPLIANCE", "EQ_UPDATE", "SYSTEM"
    val message: String,
    val payload: String = "",
    val timestamp: Long = System.currentTimeMillis()
)

// ==========================================
// 2. DAOs
// ==========================================

@Dao
interface ProjectDao {
    @Query("SELECT * FROM projects ORDER BY dateCreated DESC")
    fun getAllProjectsFlow(): Flow<List<ProjectEntity>>

    @Query("SELECT * FROM projects WHERE id = :id")
    suspend fun getProjectById(id: Long): ProjectEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertProject(project: ProjectEntity): Long

    @Update
    suspend fun updateProject(project: ProjectEntity)

    @Delete
    suspend fun deleteProject(project: ProjectEntity)
}

@Dao
interface ReadingDao {
    @Query("SELECT * FROM readings WHERE projectId = :projectId ORDER BY dateRecorded DESC")
    fun getReadingsForProject(projectId: Long): Flow<List<ReadingEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertReading(reading: ReadingEntity): Long

    @Query("SELECT * FROM readings WHERE id = :id")
    suspend fun getReading(id: Long): ReadingEntity?

    @Query("DELETE FROM readings WHERE id = :id")
    suspend fun deleteReading(id: Long)
}

@Dao
interface RoomDao {
    @Query("SELECT * FROM rooms WHERE projectId = :projectId ORDER BY id ASC")
    fun getRoomsForProject(projectId: Long): Flow<List<RoomEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRoom(room: RoomEntity): Long

    @Update
    suspend fun updateRoom(room: RoomEntity)

    @Query("SELECT * FROM rooms WHERE id = :id")
    suspend fun getRoom(id: Long): RoomEntity?

    @Query("DELETE FROM rooms WHERE id = :id")
    suspend fun deleteRoom(id: Long)
}

@Dao
interface JobDetailDao {
    // Levels
    @Query("SELECT * FROM levels WHERE projectId = :projectId ORDER BY sortOrder ASC, id ASC")
    fun getLevelsForProject(projectId: Long): Flow<List<LevelEntity>>

    @Query("SELECT COUNT(*) FROM levels WHERE projectId = :projectId")
    suspend fun countLevels(projectId: Long): Int

    @Insert
    suspend fun insertLevel(level: LevelEntity): Long

    @Update
    suspend fun updateLevel(level: LevelEntity)

    @Query("DELETE FROM levels WHERE id = :id")
    suspend fun deleteLevel(id: Long)

    @Query("UPDATE rooms SET levelId = NULL WHERE levelId = :levelId")
    suspend fun unassignRoomsFromLevel(levelId: Long)

    // Moisture points
    @Query("SELECT * FROM moisture_points WHERE projectId = :projectId ORDER BY dateRecorded DESC")
    fun getMoisturePointsForProject(projectId: Long): Flow<List<MoisturePointEntity>>

    @Insert
    suspend fun insertMoisturePoint(point: MoisturePointEntity): Long

    @Query("SELECT * FROM moisture_points WHERE id = :id")
    suspend fun getMoisturePoint(id: Long): MoisturePointEntity?

    @Query("DELETE FROM moisture_points WHERE id = :id")
    suspend fun deleteMoisturePoint(id: Long)

    /** The number already given to this spot (same room, material and location), or null for a new spot. */
    @Query(
        "SELECT spotNumber FROM moisture_points WHERE roomId = :roomId AND material = :material " +
            "AND location = :location AND spotNumber > 0 LIMIT 1"
    )
    suspend fun getSpotNumber(roomId: Long, material: String, location: String): Int?

    /** The highest pin number used in the room, or 0 when it has none. */
    @Query("SELECT COALESCE(MAX(spotNumber), 0) FROM moisture_points WHERE roomId = :roomId")
    suspend fun getMaxSpotNumber(roomId: Long): Int

    @Query("DELETE FROM moisture_points WHERE roomId = :roomId")
    suspend fun deleteMoisturePointsForRoom(roomId: Long)

    // Equipment
    @Query("SELECT * FROM equipment WHERE projectId = :projectId ORDER BY startTime DESC")
    fun getEquipmentForProject(projectId: Long): Flow<List<EquipmentEntity>>

    @Insert
    suspend fun insertEquipment(equipment: EquipmentEntity): Long

    @Update
    suspend fun updateEquipment(equipment: EquipmentEntity)

    @Query("DELETE FROM equipment WHERE id = :id")
    suspend fun deleteEquipment(id: Long)

    @Query("DELETE FROM equipment WHERE roomId = :roomId")
    suspend fun deleteEquipmentForRoom(roomId: Long)

    // Readings that belonged to a deleted room stay on the job, just without a room
    @Query("UPDATE readings SET roomId = NULL WHERE roomId = :roomId")
    suspend fun unassignReadingsFromRoom(roomId: Long)

    // Tasks
    @Query("SELECT * FROM tasks WHERE projectId = :projectId ORDER BY isDone ASC, CASE WHEN dueDate IS NULL THEN 1 ELSE 0 END, dueDate ASC, createdAt ASC")
    fun getTasksForProject(projectId: Long): Flow<List<TaskEntity>>

    @Insert
    suspend fun insertTask(task: TaskEntity): Long

    @Query("SELECT title FROM tasks WHERE projectId = :projectId")
    suspend fun getTaskTitles(projectId: Long): List<String>

    @Update
    suspend fun updateTask(task: TaskEntity)

    @Query("DELETE FROM tasks WHERE id = :id")
    suspend fun deleteTask(id: Long)

    // Notes
    @Query("SELECT * FROM job_notes WHERE projectId = :projectId ORDER BY createdAt DESC")
    fun getNotesForProject(projectId: Long): Flow<List<JobNoteEntity>>

    @Insert
    suspend fun insertNote(note: JobNoteEntity): Long

    @Query("DELETE FROM job_notes WHERE id = :id")
    suspend fun deleteNote(id: Long)

    // Signatures
    @Query("SELECT * FROM signatures WHERE projectId = :projectId ORDER BY signedAt ASC")
    fun getSignaturesForProject(projectId: Long): Flow<List<SignatureEntity>>

    @Query("SELECT * FROM signatures WHERE projectId = :projectId ORDER BY signedAt ASC")
    suspend fun getSignaturesOnce(projectId: Long): List<SignatureEntity>

    @Insert
    suspend fun insertSignature(signature: SignatureEntity): Long

    @Query("SELECT * FROM signatures WHERE id = :id")
    suspend fun getSignature(id: Long): SignatureEntity?

    @Query("DELETE FROM signatures WHERE id = :id")
    suspend fun deleteSignature(id: Long)
}

@Dao
interface AgentDao {
    @Query("SELECT * FROM service_agents")
    fun getAllAgentsFlow(): Flow<List<ServiceAgentEntity>>

    @Query("SELECT * FROM service_agents WHERE type = :type")
    suspend fun getAgentByType(type: String): ServiceAgentEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAgent(agent: ServiceAgentEntity)

    @Query("SELECT * FROM agent_logs ORDER BY timestamp DESC LIMIT 100")
    fun getRecentAgentLogsFlow(): Flow<List<AgentLogEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAgentLog(log: AgentLogEntity)

    @Query("DELETE FROM agent_logs")
    suspend fun clearAgentLogs()
}

@Dao
interface EventDao {
    @Query("SELECT * FROM event_logs ORDER BY timestamp DESC LIMIT 150")
    fun getAllEventLogsFlow(): Flow<List<EventLogEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertEventLog(event: EventLogEntity)

    @Query("DELETE FROM event_logs")
    suspend fun clearEventLogs()
}

// ==========================================
// 3. Database
// ==========================================

@Database(
    entities = [
        ProjectEntity::class,
        ReadingEntity::class,
        RoomEntity::class,
        ServiceAgentEntity::class,
        AgentLogEntity::class,
        EventLogEntity::class,
        LevelEntity::class,
        MoisturePointEntity::class,
        EquipmentEntity::class,
        TaskEntity::class,
        JobNoteEntity::class,
        PhotoEntity::class,
        OutboxOpEntity::class,
        SyncStateEntity::class,
        RemoteItemEntity::class,
        SignatureEntity::class,
        CrewEntity::class,
        FleetUnitEntity::class
    ],
    version = 8,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun projectDao(): ProjectDao
    abstract fun readingDao(): ReadingDao
    abstract fun roomDao(): RoomDao
    abstract fun agentDao(): AgentDao
    abstract fun eventDao(): EventDao
    abstract fun jobDetailDao(): JobDetailDao
    abstract fun syncDao(): SyncDao
    abstract fun crewDao(): CrewDao
    abstract fun fleetDao(): FleetDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        /**
         * v1 -> v2: job detail data (levels, moisture points, equipment, tasks, notes) and new
         * columns on projects, readings and rooms. Keeps every job already saved on the device.
         */
        val MIGRATION_1_2 = object : androidx.room.migration.Migration(1, 2) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE projects ADD COLUMN dateOfLoss INTEGER")
                db.execSQL("ALTER TABLE readings ADD COLUMN roomId INTEGER")
                db.execSQL("ALTER TABLE rooms ADD COLUMN levelId INTEGER")
                db.execSQL("ALTER TABLE rooms ADD COLUMN ceilingHeightFt REAL NOT NULL DEFAULT 8.0")
                db.execSQL("ALTER TABLE rooms ADD COLUMN waterCategory INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE rooms ADD COLUMN waterClass INTEGER NOT NULL DEFAULT 2")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `levels` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`projectId` INTEGER NOT NULL, `name` TEXT NOT NULL, `sortOrder` INTEGER NOT NULL)"
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `moisture_points` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`projectId` INTEGER NOT NULL, `roomId` INTEGER NOT NULL, `material` TEXT NOT NULL, " +
                        "`location` TEXT NOT NULL, `value` REAL NOT NULL, `dryGoal` REAL NOT NULL, " +
                        "`dateRecorded` INTEGER NOT NULL)"
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `equipment` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`projectId` INTEGER NOT NULL, `roomId` INTEGER NOT NULL, `type` TEXT NOT NULL, " +
                        "`label` TEXT NOT NULL, `startTime` INTEGER NOT NULL, `endTime` INTEGER)"
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `tasks` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`projectId` INTEGER NOT NULL, `title` TEXT NOT NULL, `isDone` INTEGER NOT NULL, " +
                        "`dueDate` INTEGER, `createdAt` INTEGER NOT NULL)"
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `job_notes` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`projectId` INTEGER NOT NULL, `text` TEXT NOT NULL, `createdAt` INTEGER NOT NULL)"
                )
            }
        }

        /**
         * v2 -> v3: photos, the sync outbox, per-job sync state, pulled server items, and the
         * web-app project id on jobs. Keeps everything already saved on the device.
         */
        val MIGRATION_2_3 = object : androidx.room.migration.Migration(2, 3) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE projects ADD COLUMN remoteId TEXT")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `photos` (`id` TEXT NOT NULL, `projectId` INTEGER NOT NULL, " +
                        "`roomId` INTEGER, `localPath` TEXT NOT NULL, `remoteUrl` TEXT, `caption` TEXT NOT NULL, " +
                        "`createdAt` INTEGER NOT NULL, `uploadState` TEXT NOT NULL, `uploadAttempts` INTEGER NOT NULL, " +
                        "`uploadError` TEXT, PRIMARY KEY(`id`))"
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `outbox_ops` (`seq` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`opId` TEXT NOT NULL, `projectId` INTEGER NOT NULL, `itemId` TEXT NOT NULL, `kind` TEXT NOT NULL, " +
                        "`opJson` TEXT NOT NULL, `createdAt` INTEGER NOT NULL)"
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_outbox_ops_opId` ON `outbox_ops` (`opId`)")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `sync_state` (`projectId` INTEGER NOT NULL, `cursor` INTEGER NOT NULL, " +
                        "`lastSyncAt` INTEGER, `lastStatus` TEXT NOT NULL, `lastError` TEXT, `conflicts` INTEGER NOT NULL, " +
                        "PRIMARY KEY(`projectId`))"
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `remote_items` (`projectId` INTEGER NOT NULL, `id` TEXT NOT NULL, " +
                        "`kind` TEXT NOT NULL, `parentId` TEXT, `dataJson` TEXT NOT NULL, `rev` INTEGER NOT NULL, " +
                        "`deleted` INTEGER NOT NULL, `conflict` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, " +
                        "PRIMARY KEY(`projectId`, `id`))"
                )
            }
        }

        /** v3 -> v4: customer and tech sign-offs. Keeps everything already saved on the device. */
        val MIGRATION_3_4 = object : androidx.room.migration.Migration(3, 4) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `signatures` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`projectId` INTEGER NOT NULL, `signerName` TEXT NOT NULL, `signerRole` TEXT NOT NULL, " +
                        "`purpose` TEXT NOT NULL, `imagePath` TEXT NOT NULL, `signedAt` INTEGER NOT NULL)"
                )
            }
        }

        /** v5: moisture readings can carry a pin position on the room's floor plan. */
        val MIGRATION_4_5 = object : androidx.room.migration.Migration(4, 5) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `moisture_points` ADD COLUMN `pinX` REAL")
                db.execSQL("ALTER TABLE `moisture_points` ADD COLUMN `pinY` REAL")
            }
        }

        /** v6: the crew roster for dispatch. */
        val MIGRATION_5_6 = object : androidx.room.migration.Migration(5, 6) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `crews` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`name` TEXT NOT NULL, `leadTech` TEXT NOT NULL, `vehicle` TEXT NOT NULL, `status` TEXT NOT NULL, " +
                        "`projectId` INTEGER, `priority` TEXT NOT NULL, `directive` TEXT NOT NULL, " +
                        "`dispatchedAt` INTEGER, `arrivedAt` INTEGER, `updatedAt` INTEGER NOT NULL)"
                )
            }
        }

        /** v7: the company equipment fleet, and fleet, circuit, amps and day rate on placed equipment. */
        val MIGRATION_6_7 = object : androidx.room.migration.Migration(6, 7) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `fleet_units` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`tag` TEXT NOT NULL, `type` TEXT NOT NULL, `model` TEXT NOT NULL, `serial` TEXT NOT NULL, " +
                        "`ampDraw` REAL NOT NULL, `dailyRate` REAL NOT NULL, `notes` TEXT NOT NULL)"
                )
                db.execSQL("ALTER TABLE `equipment` ADD COLUMN `fleetUnitId` INTEGER")
                db.execSQL("ALTER TABLE `equipment` ADD COLUMN `circuit` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `equipment` ADD COLUMN `ampDraw` REAL NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `equipment` ADD COLUMN `dailyRate` REAL NOT NULL DEFAULT 0")
            }
        }

        /**
         * v8: a stored pin number on each moisture reading. Existing spots are numbered per room in the
         * order each was first read, which is how the app numbered them before, so no pin changes number.
         */
        val MIGRATION_7_8 = object : androidx.room.migration.Migration(7, 8) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `moisture_points` ADD COLUMN `spotNumber` INTEGER NOT NULL DEFAULT 0")
                numberMoistureSpots(db)
            }
        }

        /**
         * Gives every unnumbered moisture spot (spotNumber 0) a number in its room, in the order each spot
         * was first read, after any number the room already uses. A spot is a room, material and location.
         */
        fun numberMoistureSpots(db: androidx.sqlite.db.SupportSQLiteDatabase) {
            val used = HashMap<Long, Int>()
            db.query("SELECT `roomId`, MAX(`spotNumber`) FROM `moisture_points` GROUP BY `roomId`").use { c ->
                while (c.moveToNext()) used[c.getLong(0)] = c.getInt(1)
            }
            // Oldest reading first, so each spot's number comes from its first reading.
            val numbers = LinkedHashMap<Triple<Long, String, String>, Int>()
            db.query(
                "SELECT `roomId`, `material`, `location` FROM `moisture_points` WHERE `spotNumber` = 0 ORDER BY `dateRecorded`, `id`"
            ).use { c ->
                while (c.moveToNext()) {
                    val key = Triple(c.getLong(0), c.getString(1), c.getString(2))
                    if (key !in numbers) {
                        val next = (used[key.first] ?: 0) + 1
                        used[key.first] = next
                        numbers[key] = next
                    }
                }
            }
            numbers.forEach { (key, number) ->
                db.execSQL(
                    "UPDATE `moisture_points` SET `spotNumber` = ? WHERE `spotNumber` = 0 AND `roomId` = ? AND `material` = ? AND `location` = ?",
                    arrayOf<Any>(number, key.first, key.second, key.third)
                )
            }
        }

        fun getDatabase(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "restoration_ai_db"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8)
                    .fallbackToDestructiveMigration()
                    .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
