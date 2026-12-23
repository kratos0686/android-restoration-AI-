package com.restorationai.android.data

import android.content.Context
import android.util.Log
import androidx.room.withTransaction
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.random.Random

/**
 * @param installId this phone's random id (SyncIds.installId), used to build sync ids that do not
 * collide with other phones. Tests can leave the default.
 */
class RestorationRepository(private val db: AppDatabase, private val installId: String = "local") {

    private val projectDao = db.projectDao()
    private val readingDao = db.readingDao()
    private val roomDao = db.roomDao()
    private val agentDao = db.agentDao()
    private val eventDao = db.eventDao()
    private val jobDao = db.jobDetailDao()
    private val syncDao = db.syncDao()
    private val crewDao = db.crewDao()
    private val fleetDao = db.fleetDao()
    private val outbox = Outbox(syncDao)

    val allProjects: Flow<List<ProjectEntity>> = projectDao.getAllProjectsFlow()
    val allAgents: Flow<List<ServiceAgentEntity>> = agentDao.getAllAgentsFlow()
    val recentAgentLogs: Flow<List<AgentLogEntity>> = agentDao.getRecentAgentLogsFlow()
    val allEventLogs: Flow<List<EventLogEntity>> = eventDao.getAllEventLogsFlow()

    fun getReadingsForProject(projectId: Long): Flow<List<ReadingEntity>> =
        readingDao.getReadingsForProject(projectId)

    fun getRoomsForProject(projectId: Long): Flow<List<RoomEntity>> =
        roomDao.getRoomsForProject(projectId)

    suspend fun getProjectById(id: Long): ProjectEntity? = projectDao.getProjectById(id)

    fun getLevelsForProject(projectId: Long): Flow<List<LevelEntity>> = jobDao.getLevelsForProject(projectId)
    fun getMoisturePointsForProject(projectId: Long): Flow<List<MoisturePointEntity>> = jobDao.getMoisturePointsForProject(projectId)
    fun getEquipmentForProject(projectId: Long): Flow<List<EquipmentEntity>> = jobDao.getEquipmentForProject(projectId)
    fun getTasksForProject(projectId: Long): Flow<List<TaskEntity>> = jobDao.getTasksForProject(projectId)
    fun getNotesForProject(projectId: Long): Flow<List<JobNoteEntity>> = jobDao.getNotesForProject(projectId)
    fun getPhotosForProject(projectId: Long): Flow<List<PhotoEntity>> = syncDao.getPhotosForProject(projectId)
    fun countPendingOps(projectId: Long): Flow<Int> = syncDao.countPendingOps(projectId)
    fun countPendingPhotos(projectId: Long): Flow<Int> = syncDao.countPendingPhotos(projectId)
    fun observeSyncState(projectId: Long): Flow<SyncStateEntity?> = syncDao.observeSyncState(projectId)

    // ==========================================
    // Sync payloads. Every change below writes its row and its outbox op in one transaction,
    // so a process kill mid-save leaves both or neither.
    // ==========================================
    private fun roomKey(roomId: Long) = SyncIds.room(installId, roomId)
    private fun parentKey(projectId: Long, roomId: Long?) = SyncIds.parent(installId, projectId, roomId)

    private fun roomPatch(room: RoomEntity): Map<String, Any?> = mapOf(
        "name" to room.name,
        "widthFt" to room.widthFt,
        "lengthFt" to room.heightFt,
        "ceilingHeightFt" to room.ceilingHeightFt,
        "floorMaterial" to room.floorMaterial,
        "waterCategory" to room.waterCategory,
        "waterClass" to room.waterClass,
        "dryGoalGpp" to room.dryGoalGpp
    )

    private fun readingId(r: ReadingEntity) = SyncIds.reading(parentKey(r.projectId, r.roomId), r.dateRecorded)
    private fun moistureId(p: MoisturePointEntity) = SyncIds.moisture(roomKey(p.roomId), p.dateRecorded)

    /**
     * Seeds realistic restoration jobs and system agents if empty.
     */
    suspend fun seedMockDatabaseIfEmpty() = withContext(Dispatchers.IO) {
        val existingProjects = projectDao.getAllProjectsFlow().first()
        if (existingProjects.isEmpty()) {
            Log.d("Repository", "Seeding database with professional restoration jobs and agents...")

            // 1. Insert Projects
            val proj1Id = projectDao.insertProject(
                ProjectEntity(
                    name = "Oakwood Commercial Plaza Flood",
                    address = "1402 N Oakwood Blvd, Suite B, Cleveland, OH",
                    latitude = 41.4993,
                    longitude = -81.6944,
                    notes = "Severe Class 3 water intrusion spanning administrative rooms. Concrete floor subgrade and drywall panels saturated up to 3 feet high. Immediate isolation enclosure erected.",
                    status = "Active"
                )
            )

            val proj2Id = projectDao.insertProject(
                ProjectEntity(
                    name = "Highland Residential Basement Water Back-up",
                    address = "294 West Ridge Dr, Fairview, OH",
                    latitude = 41.442,
                    longitude = -81.859,
                    notes = "Category 3 black water back-up due to storm sewer fail-over. Engineered wood floor floating layer requires complete extraction. Containment zone isolating first floor.",
                    status = "Active"
                )
            )

            val proj3Id = projectDao.insertProject(
                ProjectEntity(
                    name = "Legacy Medical Centre Pipe Burst",
                    address = "805 Medical Plaza Dr, Medina, OH",
                    latitude = 41.139,
                    longitude = -81.862,
                    notes = "Copper coolant feed-line rupture. Commercial carpet tiles on self-leveling gypcrete base. Fast drying required to protect high-value MRI machinery and prevent facility downtime.",
                    status = "Completed"
                )
            )

            // 2. Insert Levels and Rooms
            val proj1Level = jobDao.insertLevel(LevelEntity(projectId = proj1Id, name = "Level 1", sortOrder = 0))
            val proj2Level = jobDao.insertLevel(LevelEntity(projectId = proj2Id, name = "Basement", sortOrder = 0))

            val adminRoomId = roomDao.insertRoom(
                RoomEntity(
                    projectId = proj1Id,
                    levelId = proj1Level,
                    waterCategory = 2,
                    waterClass = 3,
                    ceilingHeightFt = 10.0,
                    name = "Main Admin Open Space (Grid A)",
                    widthFt = 40,
                    heightFt = 30,
                    gridStatusString = "0,0:WET;0,1:WET;0,2:WET;1,0:WET;1,1:WET;1,2:WET;2,0:WET;2,1:WET;2,2:DRY;3,0:DRY;3,1:DRY;3,2:DRY",
                    floorMaterial = "Concrete",
                    dryGoalGpp = 40.0
                )
            )

            val serverRoomId = roomDao.insertRoom(
                RoomEntity(
                    projectId = proj1Id,
                    levelId = proj1Level,
                    name = "Server & Telecom Enclosure",
                    widthFt = 15,
                    heightFt = 12,
                    gridStatusString = "0,0:WET;0,1:DRY;1,0:DRY;1,1:DRY",
                    floorMaterial = "Raised Ceramic Tiles",
                    dryGoalGpp = 35.0
                )
            )

            val recRoomId = roomDao.insertRoom(
                RoomEntity(
                    projectId = proj2Id,
                    levelId = proj2Level,
                    waterCategory = 3,
                    waterClass = 2,
                    name = "Recreation Center",
                    widthFt = 25,
                    heightFt = 20,
                    gridStatusString = "0,0:WET;0,1:WET;0,2:WET;1,0:WET;1,1:WET;1,2:WET;2,0:WET;2,1:WET;2,2:WET;3,0:WET;3,1:WET;3,2:WET",
                    floorMaterial = "Engineered Hardwood",
                    dryGoalGpp = 38.0
                )
            )

            // Moisture points, equipment, tasks and notes so the demo job detail screen has data
            val day = 86400000L
            val now = System.currentTimeMillis()
            listOf(
                MoisturePointEntity(projectId = proj1Id, roomId = adminRoomId, material = "Drywall", location = "North wall 12in", value = 38.0, dryGoal = 12.0, dateRecorded = now - day * 2, pinX = 0.5, pinY = 0.06, spotNumber = 1),
                MoisturePointEntity(projectId = proj1Id, roomId = adminRoomId, material = "Drywall", location = "North wall 12in", value = 21.0, dryGoal = 12.0, dateRecorded = now - day, pinX = 0.5, pinY = 0.06, spotNumber = 1),
                MoisturePointEntity(projectId = proj1Id, roomId = adminRoomId, material = "Concrete", location = "Center slab", value = 6.5, dryGoal = 4.0, dateRecorded = now - day, pinX = 0.45, pinY = 0.55, spotNumber = 2),
                MoisturePointEntity(projectId = proj1Id, roomId = serverRoomId, material = "Subfloor", location = "Under rack B", value = 14.0, dryGoal = 15.0, dateRecorded = now - day, pinX = 0.7, pinY = 0.4, spotNumber = 1),
                MoisturePointEntity(projectId = proj2Id, roomId = recRoomId, material = "Engineered wood", location = "East corner", value = 32.0, dryGoal = 10.0, dateRecorded = now - day, pinX = 0.92, pinY = 0.1, spotNumber = 1)
            ).forEach { jobDao.insertMoisturePoint(it) }
            listOf(
                EquipmentEntity(projectId = proj1Id, roomId = adminRoomId, type = "Air Mover", label = "A1", startTime = now - day * 2),
                EquipmentEntity(projectId = proj1Id, roomId = adminRoomId, type = "Air Mover", label = "A2", startTime = now - day * 2),
                EquipmentEntity(projectId = proj1Id, roomId = adminRoomId, type = "Dehumidifier", label = "XL-2", startTime = now - day * 2),
                EquipmentEntity(projectId = proj1Id, roomId = serverRoomId, type = "Air Scrubber", label = "S1", startTime = now - day * 2, endTime = now - day),
                EquipmentEntity(projectId = proj2Id, roomId = recRoomId, type = "Dehumidifier", label = "D1", startTime = now - day)
            ).forEach { jobDao.insertEquipment(it) }
            jobDao.insertTask(TaskEntity(projectId = proj1Id, title = "Cut flood line at 24in in admin space", isDone = true))
            jobDao.insertTask(TaskEntity(projectId = proj1Id, title = "Daily moisture check", dueDate = (now / day + 1) * day))
            jobDao.insertTask(TaskEntity(projectId = proj1Id, title = "Send photos to adjuster"))
            jobDao.insertNote(JobNoteEntity(projectId = proj1Id, text = "Owner approved removal of baseboards in admin space.", createdAt = now - day))

            // 3. Insert Historical Psychrometric Logs
            readingDao.insertReading(
                ReadingEntity(
                    projectId = proj1Id,
                    roomId = adminRoomId,
                    type = "Ambient",
                    areaName = "Main Admin Open Space",
                    temperatureF = 84.5,
                    relativeHumidity = 76.0,
                    gpp = Psychrometrics.calculateGPP(84.5, 76.0),
                    dewPointF = Psychrometrics.calculateDewPointF(84.5, 76.0),
                    vaporPressure = Psychrometrics.calculateVaporPressure(84.5, 76.0),
                    dateRecorded = System.currentTimeMillis() - 86400000 * 2 // 2 days ago
                )
            )

            readingDao.insertReading(
                ReadingEntity(
                    projectId = proj1Id,
                    type = "Inlet",
                    areaName = "Dehumidifier XL-2",
                    temperatureF = 85.0,
                    relativeHumidity = 72.0,
                    gpp = Psychrometrics.calculateGPP(85.0, 72.0),
                    dewPointF = Psychrometrics.calculateDewPointF(85.0, 72.0),
                    vaporPressure = Psychrometrics.calculateVaporPressure(85.0, 72.0),
                    dateRecorded = System.currentTimeMillis() - 86400000 // 1 day ago
                )
            )

            readingDao.insertReading(
                ReadingEntity(
                    projectId = proj1Id,
                    type = "Outlet",
                    areaName = "Dehumidifier XL-2",
                    temperatureF = 95.0,
                    relativeHumidity = 36.0,
                    gpp = Psychrometrics.calculateGPP(95.0, 36.0),
                    dewPointF = Psychrometrics.calculateDewPointF(95.0, 36.0),
                    vaporPressure = Psychrometrics.calculateVaporPressure(95.0, 36.0),
                    dateRecorded = System.currentTimeMillis() - 86400000 // 1 day ago
                )
            )

            readingDao.insertReading(
                ReadingEntity(
                    projectId = proj2Id,
                    roomId = recRoomId,
                    type = "Ambient",
                    areaName = "Basement Recreation Center",
                    temperatureF = 72.0,
                    relativeHumidity = 88.0,
                    gpp = Psychrometrics.calculateGPP(72.0, 88.0),
                    dewPointF = Psychrometrics.calculateDewPointF(72.0, 88.0),
                    vaporPressure = Psychrometrics.calculateVaporPressure(72.0, 88.0),
                    dateRecorded = System.currentTimeMillis() - 40000000
                )
            )

            // 4. Seed Monitoring Agents
            agentDao.insertAgent(
                ServiceAgentEntity(
                    type = "Frontend Client",
                    name = "Vite Bundle Web Agent Client",
                    status = "Active",
                    telemetryIntervalMs = 2500,
                    warningThresholdMs = 280,
                    cpuUsage = 2.4,
                    ramUsageMb = 84.1,
                    latencyMs = 120
                )
            )

            agentDao.insertAgent(
                ServiceAgentEntity(
                    type = "API Server",
                    name = "Express rest Route API Dispatcher",
                    status = "Active",
                    telemetryIntervalMs = 3000,
                    warningThresholdMs = 350,
                    cpuUsage = 4.8,
                    ramUsageMb = 245.5,
                    latencyMs = 85
                )
            )

            agentDao.insertAgent(
                ServiceAgentEntity(
                    type = "Gemini",
                    name = "Gemini Flash Inference Token Audit",
                    status = "Active",
                    telemetryIntervalMs = 5000,
                    warningThresholdMs = 1500,
                    cpuUsage = 15.2,
                    ramUsageMb = 512.0,
                    latencyMs = 450
                )
            )

            agentDao.insertAgent(
                ServiceAgentEntity(
                    type = "IoT Telemetry",
                    name = "Sensors Psychrometrics MQTT Feed",
                    status = "Active",
                    telemetryIntervalMs = 1500,
                    warningThresholdMs = 200,
                    cpuUsage = 1.1,
                    ramUsageMb = 48.2,
                    latencyMs = 42
                )
            )

            agentDao.insertAgent(
                ServiceAgentEntity(
                    type = "EventBus",
                    name = "Eventarc Broker Pub/Sub Bridge",
                    status = "Active",
                    telemetryIntervalMs = 4000,
                    warningThresholdMs = 500,
                    cpuUsage = 3.6,
                    ramUsageMb = 128.4,
                    latencyMs = 95
                )
            )

            // Seed Some logs
            agentDao.insertAgentLog(AgentLogEntity(agentType = "Frontend Client", message = "Client HMR websocket connection active.", isWarning = false))
            agentDao.insertAgentLog(AgentLogEntity(agentType = "API Server", message = "Restoration controllers initialized and listening.", isWarning = false))
            agentDao.insertAgentLog(AgentLogEntity(agentType = "Gemini", message = "Gemini 3.5 Flash quota limits verified. 15 RPM fully available.", isWarning = false))
            agentDao.insertAgentLog(AgentLogEntity(agentType = "IoT Telemetry", message = "Smart probe gateway detected. Waiting for telemetry frames...", isWarning = false))
            agentDao.insertAgentLog(AgentLogEntity(agentType = "EventBus", message = "Eventarc GCP Bridge bound successfully to #gcp-org-restoration.", isWarning = false))

            // Seed Event logs
            eventDao.insertEventLog(EventLogEntity(type = "SYSTEM", message = "Restoration-AI Core Operational Nodes initialized.", payload = "{\"nodes\":5}"))
            eventDao.insertEventLog(EventLogEntity(type = "COMPLIANCE", message = "Compliance checking initialized corresponding to S500 Standard dry bounds.", payload = "{\"version\":\"S500-2021\"}"))
            eventDao.insertEventLog(EventLogEntity(type = "BILLING", message = "Billing estimations routing engine standby.", payload = "{\"currency\":\"USD\"}"))
        }
    }

    // ==========================================
    // Project operations
    // ==========================================
    suspend fun createProject(project: ProjectEntity): Long = withContext(Dispatchers.IO) {
        val id = projectDao.insertProject(project)
        eventDao.insertEventLog(
            EventLogEntity(
                type = "SYSTEM",
                message = "New Project Intake Registered: ${project.name}",
                payload = "{\"id\":$id,\"status\":\"Active\"}"
            )
        )
        id
    }

    suspend fun updateProject(project: ProjectEntity) = db.withTransaction {
        projectDao.updateProject(project)
        // A finished job frees the crews that were on it.
        if (project.status == "Completed") crewDao.releaseFromProject(project.id, System.currentTimeMillis())
    }

    // Crew dispatch (company roster, not tied to one job)
    val allCrews: Flow<List<CrewEntity>> = crewDao.getAll()

    suspend fun addCrew(crew: CrewEntity): Long = withContext(Dispatchers.IO) { crewDao.insert(crew) }

    suspend fun getCrew(id: Long): CrewEntity? = withContext(Dispatchers.IO) { crewDao.get(id) }

    suspend fun updateCrew(crew: CrewEntity) = withContext(Dispatchers.IO) { crewDao.update(crew) }

    suspend fun deleteCrew(crew: CrewEntity) = withContext(Dispatchers.IO) { crewDao.delete(crew) }

    // Company equipment fleet
    val allFleetUnits: Flow<List<FleetUnitEntity>> = fleetDao.getAll()

    val runningPlacements: Flow<List<Placement>> = fleetDao.getRunningPlacements()

    suspend fun getFleetUnit(id: Long): FleetUnitEntity? = withContext(Dispatchers.IO) { fleetDao.get(id) }

    suspend fun addFleetUnit(unit: FleetUnitEntity): Long = withContext(Dispatchers.IO) { fleetDao.insert(unit) }

    suspend fun updateFleetUnit(unit: FleetUnitEntity) = withContext(Dispatchers.IO) { fleetDao.update(unit) }

    suspend fun deleteFleetUnit(unit: FleetUnitEntity) = withContext(Dispatchers.IO) { fleetDao.delete(unit) }

    suspend fun addReading(reading: ReadingEntity): Long = db.withTransaction {
        val id = readingDao.insertReading(reading)
        // Raw temp (F) and RH are what count; the server recomputes GPP and dew point.
        outbox.put(
            projectId = reading.projectId,
            id = readingId(reading),
            kind = "reading",
            parentId = parentKey(reading.projectId, reading.roomId),
            patch = mapOf(
                "type" to reading.type,
                "areaName" to reading.areaName,
                "temp" to reading.temperatureF,
                "rh" to reading.relativeHumidity,
                "gpp" to reading.gpp,
                "dewPoint" to reading.dewPointF,
                "timestamp" to reading.dateRecorded
            ),
            now = reading.dateRecorded
        )
        eventDao.insertEventLog(
            EventLogEntity(
                type = "EQ_UPDATE",
                message = "Telemetry update: ${reading.type} recorded in ${reading.areaName} (${reading.temperatureF}°F, ${reading.relativeHumidity}% RH)",
                payload = "{\"readingId\":$id,\"gpp\":${reading.gpp}}"
            )
        )
        id
    }

    suspend fun deleteReading(id: Long) = db.withTransaction {
        val reading = readingDao.getReading(id) ?: return@withTransaction
        readingDao.deleteReading(id)
        outbox.put(reading.projectId, readingId(reading), "reading", parentKey(reading.projectId, reading.roomId), emptyMap(), delete = true)
    }

    suspend fun addRoom(room: RoomEntity): Long = db.withTransaction {
        val id = roomDao.insertRoom(room)
        outbox.put(room.projectId, roomKey(id), "room", SyncIds.job(installId, room.projectId), roomPatch(room))
        eventDao.insertEventLog(
            EventLogEntity(
                type = "SYSTEM",
                message = "New spatial arena mapped: ${room.name}",
                payload = "{\"roomId\":$id}"
            )
        )
        id
    }

    suspend fun updateRoom(room: RoomEntity) = db.withTransaction {
        val before = roomDao.getRoom(room.id)
        roomDao.updateRoom(room)
        // Wet/dry grid taps change nothing the server stores, so they queue no op.
        if (before == null || roomPatch(before) != roomPatch(room)) {
            outbox.put(room.projectId, roomKey(room.id), "room", SyncIds.job(installId, room.projectId), roomPatch(room))
        }
    }

    /** Deletes the room with its moisture points and equipment. Its readings stay on the job. */
    suspend fun deleteRoom(id: Long) = db.withTransaction {
        roomDao.getRoom(id)?.let { room ->
            outbox.put(room.projectId, roomKey(id), "room", SyncIds.job(installId, room.projectId), emptyMap(), delete = true)
        }
        syncDao.unassignPhotosFromRoom(id) // photos stay on the job
        jobDao.deleteMoisturePointsForRoom(id)
        jobDao.deleteEquipmentForRoom(id)
        jobDao.unassignReadingsFromRoom(id)
        roomDao.deleteRoom(id)
    }

    // ==========================================
    // Job detail operations (levels, moisture, equipment, tasks, notes)
    // ==========================================
    suspend fun addLevel(projectId: Long, name: String): Long = withContext(Dispatchers.IO) {
        val order = jobDao.countLevels(projectId)
        jobDao.insertLevel(LevelEntity(projectId = projectId, name = name, sortOrder = order))
    }

    suspend fun updateLevel(level: LevelEntity) = withContext(Dispatchers.IO) {
        jobDao.updateLevel(level)
    }

    /** Deletes the level; its rooms are kept and moved to "No level". */
    suspend fun deleteLevel(id: Long) = db.withTransaction {
        jobDao.unassignRoomsFromLevel(id)
        jobDao.deleteLevel(id)
    }

    /**
     * Saves a reading. A reading at an existing spot (same room, material and location) keeps that spot's
     * pin number; a new spot gets the next number in the room, so numbers never shift.
     */
    suspend fun addMoisturePoint(point: MoisturePointEntity): Long = db.withTransaction {
        // The number always comes from the room, material and location, never from the caller, so a stale
        // number can't merge this reading into another pin.
        val number = jobDao.getSpotNumber(point.roomId, point.material, point.location)
            ?: (jobDao.getMaxSpotNumber(point.roomId) + 1)
        val id = jobDao.insertMoisturePoint(point.copy(spotNumber = number))
        outbox.put(
            projectId = point.projectId,
            id = moistureId(point),
            kind = "materialReading",
            parentId = roomKey(point.roomId),
            patch = mapOf(
                "material" to point.material,
                "location" to point.location,
                "value" to point.value,
                "dryGoal" to point.dryGoal,
                "timestamp" to point.dateRecorded
            ),
            now = point.dateRecorded
        )
        id
    }

    suspend fun deleteMoisturePoint(id: Long) = db.withTransaction {
        val point = jobDao.getMoisturePoint(id) ?: return@withTransaction
        jobDao.deleteMoisturePoint(id)
        outbox.put(point.projectId, moistureId(point), "materialReading", roomKey(point.roomId), emptyMap(), delete = true)
    }

    // ==========================================
    // Photos
    // ==========================================
    /** Saves an already-compressed photo and queues it for upload, in one transaction. */
    suspend fun addPhoto(photo: PhotoEntity) = db.withTransaction {
        syncDao.insertPhoto(photo)
        outbox.put(
            projectId = photo.projectId,
            id = photo.id,
            kind = "photo",
            parentId = parentKey(photo.projectId, photo.roomId),
            patch = mapOf(
                "url" to "file://${photo.localPath}", // replaced by the durable URL once uploaded
                "pendingMediaId" to photo.id,
                "caption" to photo.caption,
                "timestamp" to photo.createdAt
            ),
            now = photo.createdAt
        )
    }

    /** Removes the photo row, queues the delete, then removes the file from the device. */
    suspend fun deletePhoto(id: String) {
        val photo = db.withTransaction {
            val existing = syncDao.getPhoto(id) ?: return@withTransaction null
            syncDao.deletePhoto(id)
            outbox.put(existing.projectId, id, "photo", parentKey(existing.projectId, existing.roomId), emptyMap(), delete = true)
            existing
        } ?: return
        withContext(Dispatchers.IO) { java.io.File(photo.localPath).delete() }
    }

    /**
     * Places a machine. Returns -1 and places nothing when it is a fleet unit that is already running
     * on a job, so one physical unit can't be on two jobs at once.
     */
    suspend fun addEquipment(equipment: EquipmentEntity): Long = db.withTransaction {
        val unitId = equipment.fleetUnitId
        if (unitId != null && fleetDao.countRunning(unitId) > 0) return@withTransaction -1L
        val id = jobDao.insertEquipment(equipment)
        eventDao.insertEventLog(
            EventLogEntity(
                type = "EQ_UPDATE",
                message = "Equipment placed: ${equipment.label} ${equipment.type}",
                payload = "{\"equipmentId\":$id,\"roomId\":${equipment.roomId}}"
            )
        )
        id
    }

    suspend fun updateEquipment(equipment: EquipmentEntity) = withContext(Dispatchers.IO) {
        jobDao.updateEquipment(equipment)
    }

    suspend fun deleteEquipment(id: Long) = withContext(Dispatchers.IO) {
        jobDao.deleteEquipment(id)
    }

    suspend fun addTask(task: TaskEntity): Long = withContext(Dispatchers.IO) {
        jobDao.insertTask(task)
    }

    /** Adds the titles the job doesn't already have (case ignored), in order. Returns how many were added. */
    suspend fun addMissingTasks(projectId: Long, titles: List<String>, createdAt: Long): Int = db.withTransaction {
        val have = jobDao.getTaskTitles(projectId).map { it.trim().lowercase() }.toMutableSet()
        var added = 0
        titles.forEach { title ->
            if (have.add(title.trim().lowercase())) {
                // createdAt keeps the steps in phase order on the list
                jobDao.insertTask(TaskEntity(projectId = projectId, title = title, createdAt = createdAt + added))
                added++
            }
        }
        added
    }

    suspend fun updateTask(task: TaskEntity) = withContext(Dispatchers.IO) {
        jobDao.updateTask(task)
    }

    suspend fun deleteTask(id: Long) = withContext(Dispatchers.IO) {
        jobDao.deleteTask(id)
    }

    suspend fun addNote(note: JobNoteEntity): Long = withContext(Dispatchers.IO) {
        jobDao.insertNote(note)
    }

    suspend fun deleteNote(id: Long) = withContext(Dispatchers.IO) {
        jobDao.deleteNote(id)
    }

    fun getSignaturesForProject(projectId: Long): Flow<List<SignatureEntity>> = jobDao.getSignaturesForProject(projectId)

    suspend fun addSignature(signature: SignatureEntity): Long = withContext(Dispatchers.IO) {
        jobDao.insertSignature(signature)
    }

    /** Deletes the sign-off, then its PNG, so a failed delete never leaves a sign-off without its image. */
    suspend fun deleteSignature(id: Long) = withContext(Dispatchers.IO) {
        val path = jobDao.getSignature(id)?.imagePath
        jobDao.deleteSignature(id)
        path?.let { java.io.File(it).delete() }
    }

    // ==========================================
    // Service Agent / Telemetry Operations
    // ==========================================
    suspend fun toggleAgentStatus(type: String) = withContext(Dispatchers.IO) {
        val agent = agentDao.getAgentByType(type) ?: return@withContext
        val newStatus = if (agent.status == "Active") "Paused" else "Active"
        val updatedAgent = agent.copy(
            status = newStatus,
            lastRunTimestamp = System.currentTimeMillis()
        )
        agentDao.insertAgent(updatedAgent)
        agentDao.insertAgentLog(
            AgentLogEntity(
                agentType = type,
                message = "Agent transition: State updated manually to $newStatus.",
                isWarning = newStatus == "Paused"
            )
        )
        eventDao.insertEventLog(
            EventLogEntity(
                type = "SYSTEM",
                message = "Service Agent status updated: $type is $newStatus",
                payload = "{\"agent\":\"$type\",\"transition\":\"$newStatus\"}"
            )
        )
    }

    suspend fun updateAgentConfiguration(type: String, intervalMs: Long, thresholdMs: Long) = withContext(Dispatchers.IO) {
        val agent = agentDao.getAgentByType(type) ?: return@withContext
        val updatedAgent = agent.copy(
            telemetryIntervalMs = intervalMs,
            warningThresholdMs = thresholdMs
        )
        agentDao.insertAgent(updatedAgent)
        agentDao.insertAgentLog(
            AgentLogEntity(
                agentType = type,
                message = "Configuration modified. Internal loop adjusted to $intervalMs ms. Warning threshold set to $thresholdMs ms.",
                isWarning = false
            )
        )
    }

    suspend fun provisionCustomMonitoringAgent(type: String, name: String, intervalMs: Long, thresholdMs: Long) = withContext(Dispatchers.IO) {
        val agent = ServiceAgentEntity(
            type = type,
            name = name,
            status = "Active",
            telemetryIntervalMs = intervalMs,
            warningThresholdMs = thresholdMs,
            cpuUsage = 0.5,
            ramUsageMb = 32.5,
            latencyMs = 15
        )
        agentDao.insertAgent(agent)
        agentDao.insertAgentLog(
            AgentLogEntity(
                agentType = type,
                message = "Monitoring Broker SPARKED: Host system diagnostics active.",
                isWarning = false
            )
        )
        eventDao.insertEventLog(
            EventLogEntity(
                type = "SYSTEM",
                message = "Custom Monitoring Agent deployed: '$name' ($type)",
                payload = "{\"type\":\"$type\",\"interval\":$intervalMs}"
            )
        )
    }

    suspend fun forceGlobalDiagnosticSweep() = withContext(Dispatchers.IO) {
        val agents = agentDao.getAllAgentsFlow().first()
        eventDao.insertEventLog(
            EventLogEntity(
                type = "SYSTEM",
                message = "INITIATING FULL-SCALE OPERATIONAL SYSTEM DIAGNOSTIC SWEEP...",
                payload = "{\"totalNodes\":${agents.size}}"
            )
        )

        for (agent in agents) {
            if (agent.status != "Active") continue

            val r = Random.Default
            val isCongested = r.nextFloat() > 0.85f
            val newLatency = if (isCongested) {
                agent.warningThresholdMs + r.nextLong(20, 100)
            } else {
                r.nextLong(15, agent.warningThresholdMs - 10)
            }
            val newCpu = if (isCongested) r.nextDouble(18.0, 45.0) else r.nextDouble(0.5, 12.0)
            val newRamChange = r.nextDouble(-5.0, 15.0)
            val updatedAgent = agent.copy(
                cpuUsage = newCpu,
                ramUsageMb = (agent.ramUsageMb + newRamChange).coerceAtLeast(16.0),
                latencyMs = newLatency,
                lastRunTimestamp = System.currentTimeMillis()
            )
            agentDao.insertAgent(agent) // Triggers update

            if (isCongested) {
                agentDao.insertAgentLog(
                    AgentLogEntity(
                        agentType = agent.type,
                        message = "CONGESTION WARNING: latency ($newLatency ms) exceeds threshold limit (${agent.warningThresholdMs} ms). Queue size ascending.",
                        isWarning = true
                    )
                )
                eventDao.insertEventLog(
                    EventLogEntity(
                        type = "COMPLIANCE",
                        message = "Congested telemetry response observed in operational node: ${agent.type}",
                        payload = "{\"latency\":$newLatency,\"threshold\":${agent.warningThresholdMs}}"
                    )
                )
            } else {
                val debugLogs = listOf(
                    "Heartbeat trace response: Code 200 OK. Queue state empty.",
                    "Garbage collector released frame cycles.",
                    "Diagnostic sweep check: All subsystems nominal.",
                    "Active connections verified with REST Gateway."
                )
                agentDao.insertAgentLog(
                    AgentLogEntity(
                        agentType = agent.type,
                        message = debugLogs[r.nextInt(debugLogs.size)],
                        isWarning = false
                    )
                )
            }
        }
    }

    /**
     * Simulation tick invoked continuously in ViewModel to give real-time heartbeat feeling.
     */
    suspend fun performSimulationTick() = withContext(Dispatchers.IO) {
        val agents = agentDao.getAllAgentsFlow().first()
        val randomAgent = agents.filter { it.status == "Active" }.randomOrNull() ?: return@withContext

        val r = Random.Default
        val isWarningState = r.nextFloat() > 0.93f
        
        val newCpu = if (isWarningState) r.nextDouble(25.0, 60.0) else r.nextDouble(0.8, 14.0)
        val newLatency = if (isWarningState) {
            randomAgent.warningThresholdMs + r.nextLong(5, 75)
        } else {
            r.nextLong(10, randomAgent.warningThresholdMs - 5)
        }
        val memoryDrift = r.nextDouble(-3.0, 7.0)

        val updatedAgent = randomAgent.copy(
            cpuUsage = newCpu,
            latencyMs = newLatency,
            ramUsageMb = (randomAgent.ramUsageMb + memoryDrift).coerceIn(10.0, 1024.0),
            lastRunTimestamp = System.currentTimeMillis()
        )
        agentDao.insertAgent(updatedAgent)

        if (isWarningState) {
            val messages = listOf(
                "Excessive processing load encountered during frame buffer serialization.",
                "Inbound message overflow on active broker gateway queue.",
                "Slight network jitter causing response spike ($newLatency ms). Checking routes.",
                "Heavy token throughput auditing initiated."
            )
            val msg = messages.random()
            agentDao.insertAgentLog(
                AgentLogEntity(
                    agentType = randomAgent.type,
                    message = msg,
                    isWarning = true
                )
            )
            eventDao.insertEventLog(
                EventLogEntity(
                    type = "EQ_UPDATE",
                    message = "[AGENT WARNING] ${randomAgent.type} performance spike: $msg",
                    payload = "{\"latency\":$newLatency,\"cpu\":${String.format("%.2f", newCpu)}}"
                )
            )
        } else {
            val normalMessages = listOf(
                "Grains balance calculations completed.",
                "Active poll cycle resolved and acknowledged.",
                "Diagnostic telemetry chunk uploaded. Session verified.",
                "Refreshed layout node matrices successfully."
            )
            agentDao.insertAgentLog(
                AgentLogEntity(
                    agentType = randomAgent.type,
                    message = normalMessages.random(),
                    isWarning = false
                )
            )
        }
    }

    suspend fun clearLogs() = withContext(Dispatchers.IO) {
        agentDao.clearAgentLogs()
        eventDao.clearEventLogs()
    }
}
