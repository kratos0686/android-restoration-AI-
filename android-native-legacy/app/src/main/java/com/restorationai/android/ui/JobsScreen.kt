@file:OptIn(ExperimentalMaterial3Api::class)

package com.restorationai.android.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import android.widget.Toast
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.restorationai.android.data.*
import com.restorationai.android.sync.core.MeterReading
import com.restorationai.android.ui.theme.*
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit

// ==========================================================
// Formatting helpers
// ==========================================================

internal fun formatDateTime(millis: Long): String =
    SimpleDateFormat("MM/dd/yyyy h:mm a", Locale.US).format(Date(millis))

private fun formatDay(millis: Long): String =
    SimpleDateFormat("EEE MM/dd/yyyy", Locale.US).format(Date(millis))

internal fun formatTime(millis: Long): String =
    SimpleDateFormat("h:mm a", Locale.US).format(Date(millis))

/** Day key in local time, used to group readings by the day they were taken. */
private fun dayKey(millis: Long): String =
    SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(millis))

/** Date-only values (date of loss, task due dates) come from the DatePicker as UTC midnight. */
private fun formatPickedDate(millis: Long): String =
    SimpleDateFormat("MM/dd/yyyy", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }.format(Date(millis))

private fun fmt(value: Double, decimals: Int = 1): String = String.format(Locale.US, "%.${decimals}f", value)

private fun daysBetween(start: Long, end: Long): Long =
    TimeUnit.MILLISECONDS.toDays((end - start).coerceAtLeast(0)) + 1

// ==========================================================
// Jobs list
// ==========================================================

@Composable
fun RestorationJobsScreen(viewModel: AppViewModel) {
    val projects by viewModel.projectsList.collectAsStateWithLifecycle()
    val activeProject by viewModel.activeProject.collectAsStateWithLifecycle()

    val project = activeProject
    if (project != null) {
        JobDetailsScreen(viewModel = viewModel, project = project, onBack = { viewModel.clearActiveProject() })
        return
    }

    var filter by remember { mutableIntStateOf(0) }
    val active = projects.filter { it.status != "Completed" }
    val completed = projects.filter { it.status == "Completed" }
    val shown = when (filter) {
        0 -> active
        1 -> completed
        else -> projects
    }

    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        Text("RESTORATION JOBS", style = MaterialTheme.typography.titleLarge, color = Color.White, fontWeight = FontWeight.Black)
        Spacer(modifier = Modifier.height(16.dp))

        TabRow(
            selectedTabIndex = filter,
            containerColor = Color.Transparent,
            contentColor = CyanAccent,
            indicator = { TabRowDefaults.SecondaryIndicator(color = CyanAccent, modifier = Modifier.tabIndicatorOffset(it[filter])) }
        ) {
            Tab(selected = filter == 0, onClick = { filter = 0 }, text = { Text("Active (${active.size})") })
            Tab(selected = filter == 1, onClick = { filter = 1 }, text = { Text("Completed (${completed.size})") })
            Tab(selected = filter == 2, onClick = { filter = 2 }, text = { Text("All (${projects.size})") })
        }

        Spacer(modifier = Modifier.height(16.dp))

        if (shown.isEmpty()) {
            EmptyHint(
                when (filter) {
                    0 -> "No active jobs. Start one with New Intake."
                    1 -> "No completed jobs yet."
                    else -> "No jobs yet. Start one with New Intake."
                }
            )
        }

        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(shown, key = { it.id }) { p ->
                JobCard(project = p, onClick = { viewModel.selectProject(p) })
            }
        }
    }
}

@Composable
fun JobCard(project: ProjectEntity, onClick: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().clickable { onClick() },
        colors = CardDefaults.cardColors(containerColor = DarkSlateSurface),
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, SlatePanelBorder)
    ) {
        Row(modifier = Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.Home, contentDescription = null, tint = CyanAccent, modifier = Modifier.size(32.dp))
            Spacer(modifier = Modifier.width(16.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(project.name, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Text("Claim #: CL-00${project.id}", color = SlateTextSecondary, fontSize = 12.sp)
                Text("Address: ${project.address}", color = SlateTextSecondary, fontSize = 12.sp)
                Text("Opened: ${formatDateTime(project.dateCreated)} · ${project.status}", color = SlateTextSecondary, fontSize = 12.sp)
            }
            Icon(Icons.Default.ChevronRight, contentDescription = null, tint = SlateTextSecondary)
        }
    }
}

// ==========================================================
// Job detail
// ==========================================================

private enum class JobSection(val title: String, val icon: ImageVector) {
    ROOMS("Rooms", Icons.Default.Layers),
    TASKS("Tasks", Icons.Default.Checklist),
    DATES("Dates", Icons.Default.CalendarToday),
    FORMS("Forms", Icons.Default.Description),
    NOTES("Notes", Icons.Default.Note)
}

@Composable
fun JobDetailsScreen(viewModel: AppViewModel, project: ProjectEntity, onBack: () -> Unit) {
    val tasks by viewModel.tasksList.collectAsStateWithLifecycle()
    val notes by viewModel.notesList.collectAsStateWithLifecycle()
    var section by remember(project.id) { mutableStateOf(JobSection.ROOMS) }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.Default.ArrowBack, contentDescription = "Back to jobs", tint = Color.White)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(project.name, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 20.sp)
                Text(project.address, color = SlateTextSecondary, fontSize = 12.sp)
            }
            val completed = project.status == "Completed"
            AssistChip(
                onClick = {
                    viewModel.updateActiveProject { it.copy(status = if (completed) "Active" else "Completed") }
                },
                label = { Text(if (completed) "Completed" else "Active") },
                leadingIcon = {
                    Icon(
                        if (completed) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                        contentDescription = null,
                        tint = if (completed) CyberTeal else CyanAccent,
                        modifier = Modifier.size(16.dp)
                    )
                },
                colors = AssistChipDefaults.assistChipColors(labelColor = Color.White)
            )
        }
        SyncStatusRow(viewModel, project)

        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            JobSection.values().forEach { s ->
                val badge = when (s) {
                    JobSection.TASKS -> tasks.count { !it.isDone }.takeIf { it > 0 }
                    JobSection.NOTES -> notes.size.takeIf { it > 0 }
                    else -> null
                }
                JobTab(title = s.title, icon = s.icon, count = badge, selected = section == s, onClick = { section = s })
            }
        }
        Spacer(modifier = Modifier.height(12.dp))

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when (section) {
                JobSection.ROOMS -> RoomsSection(viewModel)
                JobSection.TASKS -> TasksSection(viewModel, tasks)
                JobSection.DATES -> DatesSection(viewModel, project, tasks)
                JobSection.FORMS -> Column(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
                    SignOffCard(viewModel)
                    Spacer(modifier = Modifier.height(12.dp))
                    Box(modifier = Modifier.weight(1f)) { GeminiAIPortalScreen(viewModel) }
                }
                JobSection.NOTES -> NotesSection(viewModel, project, notes)
            }
        }
    }
}

@Composable
fun JobTab(title: String, icon: ImageVector, count: Int? = null, selected: Boolean = false, onClick: () -> Unit = {}) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { onClick() }.padding(horizontal = 8.dp, vertical = 4.dp)
    ) {
        Box {
            Icon(icon, contentDescription = null, tint = if (selected) CyanAccent else SlateTextSecondary, modifier = Modifier.size(28.dp))
            if (count != null) {
                Box(
                    modifier = Modifier.offset(x = 14.dp, y = (-4).dp)
                        .clip(CircleShape).background(RedAlert).padding(horizontal = 4.dp, vertical = 1.dp)
                ) {
                    Text(count.toString(), color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
        Text(title, color = if (selected) CyanAccent else SlateTextSecondary, fontSize = 12.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal)
    }
}

// ==========================================================
// Rooms and levels
// ==========================================================

@Composable
private fun RoomsSection(viewModel: AppViewModel) {
    val levels by viewModel.levelsList.collectAsStateWithLifecycle()
    val rooms by viewModel.roomsList.collectAsStateWithLifecycle()
    val readings by viewModel.readingsList.collectAsStateWithLifecycle()
    val moisture by viewModel.moisturePointsList.collectAsStateWithLifecycle()
    val equipment by viewModel.equipmentList.collectAsStateWithLifecycle()

    var expandedRoomId by remember { mutableStateOf<Long?>(null) }
    var showAddLevel by remember { mutableStateOf(false) }
    var addRoomToLevel by remember { mutableStateOf<Long?>(null) }
    var showAddRoom by remember { mutableStateOf(false) }
    var renameLevel by remember { mutableStateOf<LevelEntity?>(null) }
    var deleteLevel by remember { mutableStateOf<LevelEntity?>(null) }

    val levelIds = levels.map { it.id }.toSet()
    val unassigned = rooms.filter { it.levelId == null || it.levelId !in levelIds }

    LazyColumn(
        modifier = Modifier.padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(bottom = 24.dp)
    ) {
        if (equipment.isNotEmpty()) {
            item { PowerAndRentalCard(equipment) }
        }
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Floor Plans", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlineAction("Level") { showAddLevel = true }
                    OutlineAction("Room") { addRoomToLevel = levels.firstOrNull()?.id; showAddRoom = true }
                }
            }
        }

        if (levels.isEmpty() && rooms.isEmpty()) {
            item { EmptyHint("No levels or rooms yet. Add a level (for example Basement or Level 1), then add its rooms.") }
        }

        levels.forEach { level ->
            val levelRooms = rooms.filter { it.levelId == level.id }
            item(key = "level-${level.id}") {
                LevelHeader(
                    name = level.name,
                    roomCount = levelRooms.size,
                    onAddRoom = { addRoomToLevel = level.id; showAddRoom = true },
                    onRename = { renameLevel = level },
                    onDelete = { deleteLevel = level }
                )
            }
            if (levelRooms.isEmpty()) {
                item(key = "level-empty-${level.id}") { EmptyHint("No rooms on ${level.name} yet.") }
            }
            items(levelRooms, key = { "room-${it.id}" }) { room ->
                RoomCard(
                    viewModel = viewModel,
                    room = room,
                    levelName = level.name,
                    levels = levels,
                    readings = readings.filter { it.roomId == room.id },
                    moisture = moisture.filter { it.roomId == room.id },
                    equipment = equipment.filter { it.roomId == room.id },
                    expanded = expandedRoomId == room.id,
                    onToggle = { expandedRoomId = if (expandedRoomId == room.id) null else room.id }
                )
            }
        }

        if (unassigned.isNotEmpty()) {
            item(key = "level-none") {
                LevelHeader(
                    name = "No level",
                    roomCount = unassigned.size,
                    onAddRoom = { addRoomToLevel = null; showAddRoom = true },
                    onRename = null,
                    onDelete = null
                )
            }
            items(unassigned, key = { "room-${it.id}" }) { room ->
                RoomCard(
                    viewModel = viewModel,
                    room = room,
                    levelName = null,
                    levels = levels,
                    readings = readings.filter { it.roomId == room.id },
                    moisture = moisture.filter { it.roomId == room.id },
                    equipment = equipment.filter { it.roomId == room.id },
                    expanded = expandedRoomId == room.id,
                    onToggle = { expandedRoomId = if (expandedRoomId == room.id) null else room.id }
                )
            }
        }

        val jobWide = readings.filter { it.roomId == null }
        if (jobWide.isNotEmpty()) {
            item(key = "jobwide") {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = DarkSlateSurface),
                    border = BorderStroke(1.dp, SlatePanelBorder)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text("Job-wide readings (not tied to a room)", color = Color.White, fontWeight = FontWeight.Bold)
                        Spacer(modifier = Modifier.height(8.dp))
                        ReadingsTable(jobWide, onDelete = { viewModel.deleteReading(it) })
                    }
                }
            }
        }
    }

    if (showAddLevel) {
        TextPromptDialog(
            title = "Add level",
            label = "Level name",
            initial = "Level ${levels.size + 1}",
            confirmText = "Add",
            onDismiss = { showAddLevel = false },
            onConfirm = { viewModel.addLevel(it); showAddLevel = false }
        )
    }
    renameLevel?.let { level ->
        TextPromptDialog(
            title = "Rename level",
            label = "Level name",
            initial = level.name,
            confirmText = "Save",
            onDismiss = { renameLevel = null },
            onConfirm = { viewModel.renameLevel(level, it); renameLevel = null }
        )
    }
    deleteLevel?.let { level ->
        ConfirmDialog(
            title = "Delete ${level.name}?",
            message = "Its rooms are kept and moved to \"No level\".",
            confirmText = "Delete",
            onDismiss = { deleteLevel = null },
            onConfirm = { viewModel.deleteLevel(level.id); deleteLevel = null }
        )
    }
    if (showAddRoom) {
        RoomFormDialog(
            title = "Add room",
            initial = null,
            levels = levels,
            initialLevelId = addRoomToLevel,
            onDismiss = { showAddRoom = false },
            onConfirm = { r ->
                viewModel.addJobRoom(r)
                showAddRoom = false
            }
        )
    }
}

@Composable
private fun LevelHeader(
    name: String,
    roomCount: Int,
    onAddRoom: () -> Unit,
    onRename: (() -> Unit)?,
    onDelete: (() -> Unit)?
) {
    var menu by remember { mutableStateOf(false) }
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Default.Layers, contentDescription = null, tint = CyanAccent, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(8.dp))
        Text("$name · $roomCount ${if (roomCount == 1) "room" else "rooms"}", color = Color.White, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        IconButton(onClick = onAddRoom) { Icon(Icons.Default.Add, contentDescription = "Add room to $name", tint = CyanAccent) }
        if (onRename != null || onDelete != null) {
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, contentDescription = "Level options", tint = SlateTextSecondary) }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    onRename?.let { DropdownMenuItem(text = { Text("Rename") }, onClick = { menu = false; it() }) }
                    onDelete?.let { DropdownMenuItem(text = { Text("Delete level") }, onClick = { menu = false; it() }) }
                }
            }
        }
    }
}

@Composable
private fun RoomCard(
    viewModel: AppViewModel,
    room: RoomEntity,
    levelName: String?,
    levels: List<LevelEntity>,
    readings: List<ReadingEntity>,
    moisture: List<MoisturePointEntity>,
    equipment: List<EquipmentEntity>,
    expanded: Boolean,
    onToggle: () -> Unit
) {
    if (!expanded) {
        val running = equipment.count { it.endTime == null }
        Card(
            modifier = Modifier.fillMaxWidth().clickable { onToggle() },
            colors = CardDefaults.cardColors(containerColor = DarkSlateSurface),
            border = BorderStroke(1.dp, SlatePanelBorder)
        ) {
            Row(modifier = Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(room.name, color = Color.White)
                    Text(
                        "${room.widthFt}' x ${room.heightFt}' · Cat ${room.waterCategory}, Class ${room.waterClass} · " +
                            "${moisture.size} moisture, $running running",
                        color = SlateTextSecondary,
                        fontSize = 11.sp
                    )
                }
                Icon(Icons.Default.Fullscreen, contentDescription = "Open ${room.name}", tint = SlateTextSecondary)
            }
        }
        return
    }

    ChamberDetailView(viewModel, room, levelName, levels, readings, moisture, equipment, onCollapse = onToggle)
}

@Composable
fun ChamberDetailView(
    viewModel: AppViewModel,
    room: RoomEntity,
    levelName: String?,
    levels: List<LevelEntity>,
    readings: List<ReadingEntity>,
    moisture: List<MoisturePointEntity>,
    equipment: List<EquipmentEntity>,
    onCollapse: () -> Unit
) {
    var expandedSection by remember(room.id) { mutableStateOf<String?>("Dimension / Damage") }
    var editing by remember { mutableStateOf(false) }
    val allPhotos by viewModel.photosList.collectAsStateWithLifecycle()
    val roomPhotos = allPhotos.filter { it.roomId == room.id }
    var confirmDelete by remember { mutableStateOf(false) }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = DarkSlateSurface),
        border = BorderStroke(1.dp, CyanAccent)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("${room.name} [${levelName ?: "No level"}]", color = Color.White, fontWeight = FontWeight.Bold)
                    Text("Category: ${room.waterCategory}, Class: ${room.waterClass}", color = SlateTextSecondary, fontSize = 12.sp)
                }
                IconButton(onClick = { editing = true }) { Icon(Icons.Default.Edit, contentDescription = "Edit room", tint = CyanAccent) }
                IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Default.Delete, contentDescription = "Delete room", tint = RedAlert) }
                IconButton(onClick = onCollapse) { Icon(Icons.Default.Close, contentDescription = "Collapse", tint = SlateTextSecondary) }
            }

            val sections = listOf(
                "Dimension / Damage" to null,
                "Atmospheric" to readings.size,
                "Moisture Content" to moisture.size,
                "Equipment" to equipment.count { it.endTime == null },
                "Photos" to roomPhotos.size
            )
            sections.forEach { (section, count) ->
                HorizontalDivider(color = SlatePanelBorder)
                Row(
                    modifier = Modifier.fillMaxWidth()
                        .clickable { expandedSection = if (expandedSection == section) null else section }
                        .padding(vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(section, color = if (expandedSection == section) CyanAccent else Color.White, modifier = Modifier.weight(1f))
                    if (count != null && count > 0) {
                        Text(count.toString(), color = SlateTextSecondary, fontSize = 12.sp)
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                    Icon(
                        if (expandedSection == section) Icons.Default.ExpandLess else Icons.Default.ChevronRight,
                        contentDescription = null,
                        tint = if (expandedSection == section) CyanAccent else SlateTextSecondary
                    )
                }

                if (expandedSection == section) {
                    Box(modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
                        when (section) {
                            "Dimension / Damage" -> DimensionDamageContent(room, onEdit = { editing = true })
                            "Atmospheric" -> AtmosphericContent(viewModel, room, readings)
                            "Moisture Content" -> MoistureContent(viewModel, room, moisture)
                            "Equipment" -> EquipmentContent(viewModel, room, equipment)
                            "Photos" -> PhotosContent(viewModel, room, roomPhotos)
                        }
                    }
                }
            }
        }
    }

    if (editing) {
        RoomFormDialog(
            title = "Edit room",
            initial = room,
            levels = levels,
            initialLevelId = room.levelId,
            onDismiss = { editing = false },
            onConfirm = { updated -> viewModel.updateRoomDetails(updated); editing = false }
        )
    }
    if (confirmDelete) {
        ConfirmDialog(
            title = "Delete ${room.name}?",
            message = "This removes the room with its moisture points and equipment log. Its atmospheric readings stay on the job.",
            confirmText = "Delete",
            onDismiss = { confirmDelete = false },
            onConfirm = { viewModel.deleteRoom(room.id); confirmDelete = false; onCollapse() }
        )
    }
}

@Composable
fun DimensionDamageContent(room: RoomEntity, onEdit: () -> Unit) {
    val area = room.widthFt.toDouble() * room.heightFt
    val perimeter = 2.0 * (room.widthFt + room.heightFt)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            InputBox("Width", "${room.widthFt}'")
            InputBox("Length", "${room.heightFt}'")
            InputBox("Height", "${fmt(room.ceilingHeightFt)}'")
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            InputBox("Floor (SF)", fmt(area, 2))
            InputBox("Walls (SF)", fmt(perimeter * room.ceilingHeightFt, 2))
            InputBox("Volume (CF)", fmt(area * room.ceilingHeightFt, 2))
        }
        Text("Floor: ${room.floorMaterial} · Dry goal ${fmt(room.dryGoalGpp, 0)} GPP", color = SlateTextSecondary, fontSize = 12.sp)
        TextButton(onClick = onEdit) { Text("Edit dimensions", color = CyanAccent) }
    }
}

@Composable
fun InputBox(label: String, value: String) {
    Column {
        Text(label, color = SlateTextSecondary, fontSize = 10.sp)
        Box(
            modifier = Modifier.background(ObsidianBackground, RoundedCornerShape(4.dp))
                .padding(horizontal = 10.dp, vertical = 8.dp)
        ) {
            Text(value, color = Color.White, fontSize = 12.sp)
        }
    }
}

@Composable
fun AtmosphericContent(viewModel: AppViewModel, room: RoomEntity, readings: List<ReadingEntity>) {
    var adding by remember { mutableStateOf(false) }
    Column {
        if (readings.isEmpty()) {
            Text("No readings in this room yet.", color = SlateTextSecondary, fontSize = 12.sp)
        } else {
            ReadingsTable(readings, dryGoalGpp = room.dryGoalGpp, onDelete = { viewModel.deleteReading(it) })
        }
        TextButton(onClick = { adding = true }) {
            Icon(Icons.Default.Add, contentDescription = null, tint = CyanAccent, modifier = Modifier.size(16.dp))
            Text("Add reading", color = CyanAccent)
        }
    }
    if (adding) {
        RoomReadingDialog(
            onScanMeter = viewModel::scanMeter,
            onDismiss = { adding = false },
            onConfirm = { type, temp, rh ->
                viewModel.addReading(type, room.name, temp, rh, roomId = room.id)
                adding = false
            }
        )
    }
}

/** Readings grouped by day, newest day first. */
@Composable
private fun ReadingsTable(readings: List<ReadingEntity>, dryGoalGpp: Double? = null, onDelete: (Long) -> Unit) {
    val byDay = readings.sortedByDescending { it.dateRecorded }.groupBy { dayKey(it.dateRecorded) }
    Column {
        TableHeader(listOf("Time", "Type", "Temp", "RH", "GPP"), trailingSpace = true)
        byDay.forEach { (_, dayReadings) ->
            Text(formatDay(dayReadings.first().dateRecorded), color = CyanAccent, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp))
            dayReadings.forEach { r ->
                val gppColor = if (dryGoalGpp != null && r.gpp <= dryGoalGpp) CyberTeal else Color.White
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Cell(formatTime(r.dateRecorded))
                    Cell(r.type)
                    Cell("${fmt(r.temperatureF)}°", CyanAccent)
                    Cell("${fmt(r.relativeHumidity)}%", CyanAccent)
                    Cell(fmt(r.gpp, 2), gppColor)
                    DeleteIcon("Delete reading") { onDelete(r.id) }
                }
            }
        }
    }
}

@Composable
fun MoistureContent(viewModel: AppViewModel, room: RoomEntity, points: List<MoisturePointEntity>) {
    // A new reading: either at an existing spot (same material and location), or a new spot dropped on the plan.
    var readingAt by remember { mutableStateOf<MoisturePins.Spot?>(null) }
    var dropAt by remember { mutableStateOf<Pair<Double, Double>?>(null) }
    var adding by remember { mutableStateOf(false) }
    val spots = remember(points) { MoisturePins.spots(points) }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        MoisturePinPlan(
            room = room,
            spots = spots,
            onDrop = { x, y -> dropAt = x to y },
            onPinTap = { readingAt = it }
        )
        if (spots.isEmpty()) {
            Text("No moisture points logged in this room yet.", color = SlateTextSecondary, fontSize = 12.sp)
        } else {
            // One row per marked spot showing the latest value, with older values underneath.
            TableHeader(listOf("Pin", "Material", "Location", "Value", "Goal"), trailingSpace = true)
            spots.forEach { spot ->
                val latest = spot.latest
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Cell("#${spot.number}", if (spot.isPinned) pinColor(spot.status) else SlateTextSecondary)
                    Cell(latest.material)
                    Cell(latest.location.ifEmpty { "-" })
                    Cell(fmt(latest.value), pinColor(spot.status))
                    Cell(fmt(latest.dryGoal))
                    IconButton(onClick = { readingAt = spot }, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Default.Add, contentDescription = "New reading at pin ${spot.number}", tint = CyanAccent, modifier = Modifier.size(16.dp))
                    }
                }
                spot.history.forEach { p ->
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 8.dp)) {
                        Text("${formatDateTime(p.dateRecorded)}: ${fmt(p.value)}", color = SlateTextSecondary, fontSize = 10.sp, modifier = Modifier.weight(1f))
                        DeleteIcon("Delete moisture reading") { viewModel.deleteMoisturePoint(p.id) }
                    }
                }
            }
        }
        TextButton(onClick = { adding = true }) {
            Icon(Icons.Default.Add, contentDescription = null, tint = CyanAccent, modifier = Modifier.size(16.dp))
            Text("Add moisture point without a pin", color = CyanAccent)
        }
    }

    if (adding || readingAt != null || dropAt != null) {
        val spot = readingAt
        val drop = dropAt
        MoisturePointDialog(
            onScanMeter = viewModel::scanMeter,
            title = when {
                spot != null -> "Reading at pin #${spot.number}"
                drop != null -> "New moisture pin"
                else -> "Moisture reading"
            },
            initialMaterial = spot?.material ?: room.floorMaterial,
            initialLocation = spot?.location ?: "",
            initialGoal = spot?.latest?.dryGoal,
            onDismiss = { adding = false; readingAt = null; dropAt = null },
            onConfirm = { material, location, value, goal ->
                // A re-read keeps the spot's pin where it is; a drop places a new one.
                val x = drop?.first ?: spot?.x
                val y = drop?.second ?: spot?.y
                viewModel.addMoisturePoint(room.id, material, location, value, goal, x, y)
                adding = false
                readingAt = null
                dropAt = null
            }
        )
    }
}

private fun pinColor(status: MoisturePins.Status): Color = when (status) {
    MoisturePins.Status.WET -> RedAlert
    MoisturePins.Status.DRYING -> ElectricAmber
    MoisturePins.Status.DRY -> CyberTeal
}

/**
 * The room drawn to scale (width across, length down) with a 1, 2 or 5 ft grid and numbered pins.
 * Tap empty floor to drop a pin; tap a pin to log a new reading there.
 */
@Composable
private fun MoisturePinPlan(
    room: RoomEntity,
    spots: List<MoisturePins.Spot>,
    onDrop: (Double, Double) -> Unit,
    onPinTap: (MoisturePins.Spot) -> Unit
) {
    val widthFt = room.widthFt.coerceAtLeast(1)
    val lengthFt = room.heightFt.coerceAtLeast(1)
    val ratio = (widthFt.toFloat() / lengthFt).coerceIn(0.6f, 2.5f)
    val pinRadiusDp = 12.dp
    val counts = MoisturePins.counts(spots)
    val latestSpots by androidx.compose.runtime.rememberUpdatedState(spots)

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Wet ${counts[MoisturePins.Status.WET]}", color = RedAlert, fontSize = 11.sp)
            Text("Drying ${counts[MoisturePins.Status.DRYING]}", color = ElectricAmber, fontSize = 11.sp)
            Text("Dry ${counts[MoisturePins.Status.DRY]}", color = CyberTeal, fontSize = 11.sp)
        }
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(ratio)
                .clip(RoundedCornerShape(6.dp))
                .background(ObsidianBackground)
                .pointerInput(room.id) {
                    detectTapGestures { tap ->
                        if (size.width == 0 || size.height == 0) return@detectTapGestures
                        val x = (tap.x / size.width).toDouble()
                        val y = (tap.y / size.height).toDouble()
                        val r = pinRadiusDp.toPx() * 1.5
                        val hit = MoisturePins.hit(latestSpots, x, y, r / size.width, r / size.height)
                        if (hit != null) onPinTap(hit) else onDrop(MoisturePins.clamp(x), MoisturePins.clamp(y))
                    }
                }
        ) {
            val ftPx = this.size.width / widthFt
            val step = if (maxOf(widthFt, lengthFt) > 40) 5 else if (maxOf(widthFt, lengthFt) > 16) 2 else 1
            val gridColor = SlatePanelBorder
            var gx = step
            while (gx < widthFt) {
                drawLine(gridColor, Offset(gx * ftPx, 0f), Offset(gx * ftPx, this.size.height), strokeWidth = 1f)
                gx += step
            }
            val ftPy = this.size.height / lengthFt
            var gy = step
            while (gy < lengthFt) {
                drawLine(gridColor, Offset(0f, gy * ftPy), Offset(this.size.width, gy * ftPy), strokeWidth = 1f)
                gy += step
            }
            drawRect(CyanAccent, style = Stroke(width = 2.dp.toPx()))

            val radius = pinRadiusDp.toPx()
            val textPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                color = android.graphics.Color.WHITE
                textSize = 11.dp.toPx()
                textAlign = android.graphics.Paint.Align.CENTER
                isFakeBoldText = true
            }
            spots.filter { it.isPinned }.forEach { spot ->
                val c = Offset((spot.x!! * this.size.width).toFloat(), (spot.y!! * this.size.height).toFloat())
                drawCircle(Color.Black.copy(alpha = 0.5f), radius + 2f, c)
                drawCircle(pinColor(spot.status), radius, c)
                drawContext.canvas.nativeCanvas.drawText(
                    spot.number.toString(),
                    c.x,
                    c.y - (textPaint.descent() + textPaint.ascent()) / 2,
                    textPaint
                )
            }
        }
        Text(
            "$widthFt ft wide × $lengthFt ft long. Tap the floor to drop a pin, tap a pin to log a new reading.",
            color = SlateTextSecondary,
            fontSize = 11.sp
        )
    }
}

@Composable
fun EquipmentContent(viewModel: AppViewModel, room: RoomEntity, equipment: List<EquipmentEntity>) {
    val context = LocalContext.current
    var adding by remember { mutableStateOf(false) }
    val placing by viewModel.placingEquipment.collectAsStateWithLifecycle()
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SizingCard(room, equipment.filter { it.endTime == null })
        if (equipment.isEmpty()) {
            Text("No equipment placed in this room yet.", color = SlateTextSecondary, fontSize = 12.sp)
        }
        equipment.forEach { e ->
            val end = e.endTime
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Air, contentDescription = null, tint = if (end == null) CyanAccent else SlateTextSecondary)
                Spacer(modifier = Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("${e.label}: ${e.type}", color = Color.White, fontSize = 12.sp)
                    Text("Start: ${formatDateTime(e.startTime)}", color = SlateTextSecondary, fontSize = 10.sp)
                    val extras = listOfNotNull(
                        e.circuit.takeIf { it.isNotBlank() }?.let { "Circuit: $it" },
                        e.ampDraw.takeIf { it > 0 }?.let { "${fmt(it)} A" },
                        e.dailyRate.takeIf { it > 0 }?.let { "${money(EquipmentFleet.rental(e, System.currentTimeMillis()))} so far" }
                    )
                    if (extras.isNotEmpty()) Text(extras.joinToString(" · "), color = SlateTextSecondary, fontSize = 10.sp)
                    Text(
                        if (end == null) "Running · day ${daysBetween(e.startTime, System.currentTimeMillis())}"
                        else "Removed: ${formatDateTime(end)} · ${daysBetween(e.startTime, end)} days",
                        color = if (end == null) CyberTeal else SlateTextSecondary,
                        fontSize = 10.sp
                    )
                }
                if (end == null) {
                    TextButton(onClick = { viewModel.stopEquipment(e) }) { Text("Remove", color = ElectricAmber, fontSize = 12.sp) }
                }
                DeleteIcon("Delete equipment") { viewModel.deleteEquipment(e.id) }
            }
        }
        TextButton(onClick = { adding = true }) {
            Icon(Icons.Default.Add, contentDescription = null, tint = CyanAccent, modifier = Modifier.size(16.dp))
            Text("Place equipment", color = CyanAccent)
        }
    }
    if (adding) {
        val fleet by viewModel.fleetList.collectAsStateWithLifecycle()
        val placements by viewModel.runningPlacements.collectAsStateWithLifecycle()
        EquipmentDialog(
            suggestedLabel = "E${equipment.size + 1}",
            fleet = EquipmentFleet.inShop(fleet, placements.map { it.equipment }),
            busy = placing,
            // While a placement is saving the dialog can't be closed, so its result can't land on a newer dialog.
            onDismiss = { if (!placing) adding = false },
            onConfirm = { type, label, unitId, circuit ->
                viewModel.addEquipment(room.id, type, label, unitId, circuit) { placed ->
                    // On a clash the dialog stays open with what was typed, so the tech can pick another unit.
                    if (placed) adding = false
                    else Toast.makeText(context, "That unit is already on a job. Pick another.", Toast.LENGTH_LONG).show()
                }
            }
        )
    }
}

// ==========================================================
// Tasks, dates, notes
// ==========================================================

@Composable
private fun TasksSection(viewModel: AppViewModel, tasks: List<TaskEntity>) {
    val rooms by viewModel.roomsList.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val (jobCat, jobClass) = MitigationChecklist.jobCategoryAndClass(rooms)
    val missingSteps = MitigationChecklist.missingTitles(jobCat, jobClass, tasks.map { it.title })
    var newTitle by remember { mutableStateOf("") }
    var dueDate by remember { mutableStateOf<Long?>(null) }
    var pickingDate by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(bottom = 24.dp)
    ) {
        item {
            Column {
                DarkTextField(value = newTitle, onValueChange = { newTitle = it }, label = "New task", modifier = Modifier.fillMaxWidth())
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { pickingDate = true }) {
                        Icon(Icons.Default.Event, contentDescription = null, tint = CyanAccent, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(dueDate?.let { "Due ${formatPickedDate(it)}" } ?: "Add due date", color = CyanAccent)
                    }
                    if (dueDate != null) {
                        TextButton(onClick = { dueDate = null }) { Text("Clear", color = SlateTextSecondary) }
                    }
                    Spacer(modifier = Modifier.weight(1f))
                    Button(
                        onClick = { viewModel.addTask(newTitle, dueDate); newTitle = ""; dueDate = null },
                        enabled = newTitle.isNotBlank(),
                        colors = ButtonDefaults.buttonColors(containerColor = CyanAccent, contentColor = ObsidianBackground)
                    ) { Text("Add") }
                }
            }
        }
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = DarkSlateSurface),
                border = BorderStroke(1.dp, SlatePanelBorder)
            ) {
                Row(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("IICRC mitigation steps", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        Text(
                            if (missingSteps.isEmpty()) "All steps for Cat $jobCat, Class $jobClass are on the list."
                            else "${missingSteps.size} steps for Cat $jobCat, Class $jobClass (worst room) aren't on the list yet" +
                                missingSteps.count { MitigationChecklist.isSafetyStep(it) }.let { n ->
                                    if (n == 0) "." else ", including $n safety ${if (n == 1) "step" else "steps"}."
                                },
                            color = if (missingSteps.any { MitigationChecklist.isSafetyStep(it) }) WarningYellow else SlateTextSecondary,
                            fontSize = 11.sp
                        )
                    }
                    if (missingSteps.isNotEmpty()) {
                        TextButton(onClick = {
                            viewModel.addChecklistSteps { added ->
                                Toast.makeText(context, "Added $added steps", Toast.LENGTH_SHORT).show()
                            }
                        }) { Text("Add steps", color = CyanAccent) }
                    }
                }
            }
        }
        if (tasks.isEmpty()) {
            item { EmptyHint("No tasks yet. Add the work this job still needs, like \"Pull baseboards\" or \"Final moisture check\".") }
        }
        items(tasks, key = { it.id }) { task ->
            Row(
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(DarkSlateSurface).padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Checkbox(
                    checked = task.isDone,
                    onCheckedChange = { viewModel.toggleTask(task) },
                    colors = CheckboxDefaults.colors(checkedColor = CyberTeal, uncheckedColor = SlateTextSecondary)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(task.title, color = if (task.isDone) SlateTextSecondary else Color.White)
                    task.dueDate?.let { Text("Due ${formatPickedDate(it)}", color = SlateTextSecondary, fontSize = 11.sp) }
                }
                DeleteIcon("Delete task") { viewModel.deleteTask(task.id) }
            }
        }
    }

    if (pickingDate) {
        PickDateDialog(initial = dueDate, onDismiss = { pickingDate = false }, onPicked = { dueDate = it; pickingDate = false })
    }
}

@Composable
private fun DatesSection(viewModel: AppViewModel, project: ProjectEntity, tasks: List<TaskEntity>) {
    val readings by viewModel.readingsList.collectAsStateWithLifecycle()
    val moisture by viewModel.moisturePointsList.collectAsStateWithLifecycle()
    val equipment by viewModel.equipmentList.collectAsStateWithLifecycle()
    var pickingLoss by remember { mutableStateOf(false) }

    val readingTimes = readings.map { it.dateRecorded } + moisture.map { it.dateRecorded }
    val firstEquipment = equipment.minOfOrNull { it.startTime }
    val allRemoved = equipment.isNotEmpty() && equipment.all { it.endTime != null }
    val lastRemoved = if (allRemoved) equipment.maxOf { it.endTime!! } else null

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        DateRow(
            label = "Date of loss",
            value = project.dateOfLoss?.let { formatPickedDate(it) } ?: "Not set",
            action = if (project.dateOfLoss == null) "Set" else "Change",
            onAction = { pickingLoss = true }
        )
        DateRow("Job opened", formatDateTime(project.dateCreated))
        DateRow("First reading", readingTimes.minOrNull()?.let { formatDateTime(it) } ?: "None yet")
        DateRow("Latest reading", readingTimes.maxOrNull()?.let { formatDateTime(it) } ?: "None yet")
        DateRow("Drying started", firstEquipment?.let { formatDateTime(it) } ?: "No equipment placed")
        DateRow(
            "Drying finished",
            when {
                lastRemoved != null -> formatDateTime(lastRemoved)
                equipment.isEmpty() -> "-"
                else -> "${equipment.count { it.endTime == null }} machines still running"
            }
        )
        if (firstEquipment != null) {
            DateRow("Drying days", daysBetween(firstEquipment, lastRemoved ?: System.currentTimeMillis()).toString())
        }

        val upcoming = tasks.filter { !it.isDone && it.dueDate != null }
        if (upcoming.isNotEmpty()) {
            Text("Task due dates", color = Color.White, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp))
            upcoming.forEach { DateRow(it.title, formatPickedDate(it.dueDate!!)) }
        }
        Spacer(modifier = Modifier.height(24.dp))
    }

    if (pickingLoss) {
        PickDateDialog(
            initial = project.dateOfLoss,
            onDismiss = { pickingLoss = false },
            onPicked = { picked -> viewModel.updateActiveProject { it.copy(dateOfLoss = picked) }; pickingLoss = false }
        )
    }
}

@Composable
private fun DateRow(label: String, value: String, action: String? = null, onAction: () -> Unit = {}) {
    Row(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(DarkSlateSurface).padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(label, color = SlateTextSecondary, fontSize = 11.sp)
            Text(value, color = Color.White, fontSize = 14.sp)
        }
        if (action != null) TextButton(onClick = onAction) { Text(action, color = CyanAccent) }
    }
}

@Composable
private fun NotesSection(viewModel: AppViewModel, project: ProjectEntity, notes: List<JobNoteEntity>) {
    var draft by remember { mutableStateOf("") }
    var editingIntake by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(bottom = 24.dp)
    ) {
        item { FieldLogCard(viewModel) }
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = DarkSlateSurface),
                border = BorderStroke(1.dp, SlatePanelBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Intake notes", color = Color.White, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        TextButton(onClick = { editingIntake = true }) { Text("Edit", color = CyanAccent) }
                    }
                    Text(project.notes.ifBlank { "None" }, color = SlateTextSecondary, fontSize = 12.sp)
                }
            }
        }
        item {
            Column {
                DarkTextField(value = draft, onValueChange = { draft = it }, label = "Add a note", singleLine = false, modifier = Modifier.fillMaxWidth())
                Row {
                    Spacer(modifier = Modifier.weight(1f))
                    Button(
                        onClick = { viewModel.addNote(draft); draft = "" },
                        enabled = draft.isNotBlank(),
                        colors = ButtonDefaults.buttonColors(containerColor = CyanAccent, contentColor = ObsidianBackground)
                    ) { Text("Save note") }
                }
            }
        }
        if (notes.isEmpty()) {
            item { EmptyHint("No field notes yet.") }
        }
        items(notes, key = { it.id }) { note ->
            Row(
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(DarkSlateSurface).padding(12.dp),
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(formatDateTime(note.createdAt), color = SlateTextSecondary, fontSize = 10.sp)
                    Text(note.text, color = Color.White, fontSize = 13.sp)
                }
                DeleteIcon("Delete note") { viewModel.deleteNote(note.id) }
            }
        }
    }

    if (editingIntake) {
        TextPromptDialog(
            title = "Intake notes",
            label = "Notes",
            initial = project.notes,
            confirmText = "Save",
            singleLine = false,
            allowBlank = true,
            onDismiss = { editingIntake = false },
            onConfirm = { text -> viewModel.updateActiveProject { it.copy(notes = text) }; editingIntake = false }
        )
    }
}

// ==========================================================
// Dialogs
// ==========================================================

@Composable
private fun RoomFormDialog(
    title: String,
    initial: RoomEntity?,
    levels: List<LevelEntity>,
    initialLevelId: Long?,
    onDismiss: () -> Unit,
    onConfirm: (RoomEntity) -> Unit
) {
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var width by remember { mutableStateOf(initial?.widthFt?.toString() ?: "10") }
    var length by remember { mutableStateOf(initial?.heightFt?.toString() ?: "10") }
    var ceiling by remember { mutableStateOf(initial?.ceilingHeightFt?.let { fmt(it) } ?: "8.0") }
    var material by remember { mutableStateOf(initial?.floorMaterial ?: "Carpet") }
    var dryGoal by remember { mutableStateOf(initial?.dryGoalGpp?.let { fmt(it, 0) } ?: "40") }
    var category by remember { mutableIntStateOf(initial?.waterCategory ?: 1) }
    var waterClass by remember { mutableIntStateOf(initial?.waterClass ?: 2) }
    var levelId by remember { mutableStateOf(initialLevelId) }

    val w = width.toIntOrNull()
    val l = length.toIntOrNull()
    val c = ceiling.toDoubleOrNull()
    val g = dryGoal.toDoubleOrNull()
    val valid = name.isNotBlank() && w != null && w > 0 && l != null && l > 0 && c != null && c > 0 && g != null

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = DarkSlateSurface,
        title = { Text(title, color = Color.White) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                DarkTextField(name, { name = it }, "Room name", Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DarkTextField(width, { width = it }, "Width ft", Modifier.weight(1f), KeyboardType.Number)
                    DarkTextField(length, { length = it }, "Length ft", Modifier.weight(1f), KeyboardType.Number)
                    DarkTextField(ceiling, { ceiling = it }, "Height ft", Modifier.weight(1f), KeyboardType.Decimal)
                }
                DarkTextField(material, { material = it }, "Floor material", Modifier.fillMaxWidth())
                DarkTextField(dryGoal, { dryGoal = it }, "Dry goal (GPP)", Modifier.fillMaxWidth(), KeyboardType.Decimal)
                Text("Water category", color = SlateTextSecondary, fontSize = 11.sp)
                ChoiceRow((1..3).map { it.toString() }, category.toString()) { category = it.toInt() }
                Text("Water class", color = SlateTextSecondary, fontSize = 11.sp)
                ChoiceRow((1..4).map { it.toString() }, waterClass.toString()) { waterClass = it.toInt() }
                if (levels.isNotEmpty()) {
                    Text("Level", color = SlateTextSecondary, fontSize = 11.sp)
                    val names = listOf("No level") + levels.map { it.name }
                    val current = levels.firstOrNull { it.id == levelId }?.name ?: "No level"
                    ChoiceRow(names, current) { picked -> levelId = levels.firstOrNull { it.name == picked }?.id }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = valid, onClick = {
                val base = initial ?: RoomEntity(projectId = 0, name = "", widthFt = 1, heightFt = 1)
                onConfirm(
                    base.copy(
                        name = name.trim(),
                        widthFt = w!!,
                        heightFt = l!!,
                        ceilingHeightFt = c!!,
                        floorMaterial = material.trim(),
                        dryGoalGpp = g!!,
                        waterCategory = category,
                        waterClass = waterClass,
                        levelId = levelId
                    )
                )
            }) { Text("Save", color = if (valid) CyanAccent else SlateTextSecondary) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = SlateTextSecondary) } }
    )
}

@Composable
private fun RoomReadingDialog(
    onScanMeter: ((File, (MeterReading) -> Unit) -> Unit)? = null,
    onDismiss: () -> Unit,
    onConfirm: (String, Double, Double) -> Unit
) {
    var type by remember { mutableStateOf("Ambient") }
    var temp by remember { mutableStateOf("") }
    var rh by remember { mutableStateOf("") }
    var scanNote by remember { mutableStateOf<String?>(null) }
    val t = temp.toDoubleOrNull()
    val h = rh.toDoubleOrNull()
    val valid = t != null && h != null && h in 0.0..100.0

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = DarkSlateSurface,
        title = { Text("Add atmospheric reading", color = Color.White) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ChoiceRow(listOf("Ambient", "Inlet", "Outlet", "HVAC"), type) { type = it }
                if (onScanMeter != null) {
                    ScanMeterButton(onScanMeter, onStatus = { scanNote = it }) { r ->
                        r.tempF?.let { temp = fmt(it) }
                        r.rh?.let { rh = fmt(it) }
                        scanNote = scanResultNote(r.tempF != null || r.rh != null)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DarkTextField(temp, { temp = it }, "Temp °F", Modifier.weight(1f), KeyboardType.Decimal)
                    DarkTextField(rh, { rh = it }, "RH %", Modifier.weight(1f), KeyboardType.Decimal)
                }
                scanNote?.let { Text(it, color = ElectricAmber, fontSize = 12.sp) }
                if (t != null && h != null && h in 0.0..100.0) {
                    Text("GPP ${fmt(Psychrometrics.calculateGPP(t, h), 2)} · Dew point ${fmt(Psychrometrics.calculateDewPointF(t, h))}°F", color = SlateTextSecondary, fontSize = 12.sp)
                }
            }
        },
        confirmButton = {
            TextButton(enabled = valid, onClick = { onConfirm(type, t!!, h!!) }) { Text("Save", color = if (valid) CyanAccent else SlateTextSecondary) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = SlateTextSecondary) } }
    )
}

@Composable
private fun MoisturePointDialog(
    onScanMeter: ((File, (MeterReading) -> Unit) -> Unit)? = null,
    title: String = "Moisture reading",
    initialMaterial: String,
    initialLocation: String,
    initialGoal: Double?,
    onDismiss: () -> Unit,
    onConfirm: (String, String, Double, Double) -> Unit
) {
    var material by remember { mutableStateOf(initialMaterial) }
    var location by remember { mutableStateOf(initialLocation) }
    var value by remember { mutableStateOf("") }
    var goal by remember { mutableStateOf(initialGoal?.let { fmt(it) } ?: "") }
    var scanNote by remember { mutableStateOf<String?>(null) }
    val v = value.toDoubleOrNull()
    val g = goal.toDoubleOrNull()
    val valid = material.isNotBlank() && v != null && g != null

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = DarkSlateSurface,
        title = { Text(title, color = Color.White) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                DarkTextField(material, { material = it }, "Material (e.g. Drywall)", Modifier.fillMaxWidth())
                DarkTextField(location, { location = it }, "Location / ID (e.g. North wall 12in)", Modifier.fillMaxWidth())
                if (onScanMeter != null) {
                    ScanMeterButton(onScanMeter, onStatus = { scanNote = it }) { r ->
                        r.moisture?.let { value = fmt(it) }
                        scanNote = scanResultNote(r.moisture != null)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DarkTextField(value, { value = it }, "Reading", Modifier.weight(1f), KeyboardType.Decimal)
                    DarkTextField(goal, { goal = it }, "Dry goal", Modifier.weight(1f), KeyboardType.Decimal)
                }
                scanNote?.let { Text(it, color = ElectricAmber, fontSize = 12.sp) }
            }
        },
        confirmButton = {
            TextButton(enabled = valid, onClick = { onConfirm(material, location, v!!, g!!) }) { Text("Save", color = if (valid) CyanAccent else SlateTextSecondary) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = SlateTextSecondary) } }
    )
}

// ==========================================================
// Meter scan
// ==========================================================

/** Opens the camera, reads the meter photo and hands back what it found (never saves on its own). */
@Composable
private fun ScanMeterButton(
    onScanMeter: (File, (MeterReading) -> Unit) -> Unit,
    onStatus: (String?) -> Unit,
    onResult: (MeterReading) -> Unit
) {
    var camera by remember { mutableStateOf(false) }
    var scanning by remember { mutableStateOf(false) }
    OutlinedButton(
        onClick = { camera = true },
        enabled = !scanning,
        border = BorderStroke(1.dp, CyanAccent),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
    ) {
        if (scanning) {
            CircularProgressIndicator(color = CyanAccent, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
        } else {
            Icon(Icons.Default.CameraAlt, contentDescription = null, tint = CyanAccent, modifier = Modifier.size(16.dp))
        }
        Spacer(modifier = Modifier.width(6.dp))
        Text(if (scanning) "Reading meter..." else "Scan meter", color = CyanAccent)
    }
    if (camera) {
        CameraCaptureDialog(
            title = "Fill the frame with the meter display",
            onDismiss = { camera = false },
            onCaptured = { file ->
                camera = false
                scanning = true
                onStatus(null)
                onScanMeter(file) { reading ->
                    scanning = false
                    onResult(reading)
                }
            }
        )
    }
}

private fun scanResultNote(filledSomething: Boolean): String =
    if (!filledSomething) "Couldn't read the meter. Type the values in, or scan again closer and without glare."
    else "Filled from the meter photo. Check the numbers before saving."

// ==========================================================
// Photos
// ==========================================================

@Composable
fun PhotosContent(viewModel: AppViewModel, room: RoomEntity, photos: List<PhotoEntity>) {
    var camera by remember { mutableStateOf(false) }
    var viewing by remember { mutableStateOf<PhotoEntity?>(null) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (photos.isEmpty()) {
            Text("No photos in this room yet.", color = SlateTextSecondary, fontSize = 12.sp)
        } else {
            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                photos.forEach { photo -> PhotoThumb(photo) { viewing = photo } }
            }
        }
        TextButton(onClick = { camera = true }) {
            Icon(Icons.Default.CameraAlt, contentDescription = null, tint = CyanAccent, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(4.dp))
            Text("Take photo", color = CyanAccent)
        }
    }
    if (camera) {
        CameraCaptureDialog(
            title = "Photo for ${room.name}",
            onDismiss = { camera = false },
            onCaptured = { file ->
                camera = false
                viewModel.addPhoto(room.id, file)
            }
        )
    }
    viewing?.let { photo ->
        PhotoViewerDialog(photo, onDismiss = { viewing = null }, onDelete = { viewModel.deletePhoto(photo.id); viewing = null })
    }
}

@Composable
private fun PhotoThumb(photo: PhotoEntity, onClick: () -> Unit) {
    Box(modifier = Modifier.size(88.dp).clip(RoundedCornerShape(8.dp)).clickable(onClick = onClick)) {
        AsyncImage(
            model = File(photo.localPath),
            contentDescription = photo.caption.ifEmpty { "Job photo" },
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
        val badge = when (photo.uploadState) {
            PhotoUploadState.PENDING -> Icons.Default.CloudUpload to ElectricAmber
            PhotoUploadState.FAILED -> Icons.Default.ErrorOutline to RedAlert
            else -> null
        }
        badge?.let { (icon, tint) ->
            Icon(
                icon,
                contentDescription = if (photo.uploadState == PhotoUploadState.FAILED) "Upload failed" else "Not uploaded yet",
                tint = tint,
                modifier = Modifier.align(Alignment.TopEnd).padding(4.dp).size(18.dp).background(ObsidianBackground, CircleShape).padding(2.dp)
            )
        }
    }
}

@Composable
private fun PhotoViewerDialog(photo: PhotoEntity, onDismiss: () -> Unit, onDelete: () -> Unit) {
    var confirmDelete by remember { mutableStateOf(false) }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(modifier = Modifier.fillMaxSize().background(Color.Black).padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, contentDescription = "Close photo", tint = Color.White) }
                Text(formatDateTime(photo.createdAt), color = Color.White, modifier = Modifier.weight(1f))
                IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Default.Delete, contentDescription = "Delete photo", tint = RedAlert) }
            }
            AsyncImage(
                model = File(photo.localPath),
                contentDescription = photo.caption.ifEmpty { "Job photo" },
                contentScale = ContentScale.Fit,
                modifier = Modifier.weight(1f).fillMaxWidth()
            )
            val status = when (photo.uploadState) {
                PhotoUploadState.UPLOADED -> "Uploaded"
                PhotoUploadState.FAILED -> "Upload failed: ${photo.uploadError ?: "unknown error"}"
                else -> "Saved on this phone; uploads when the job syncs"
            }
            Text(status, color = SlateTextSecondary, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
        }
    }
    if (confirmDelete) {
        ConfirmDialog(
            title = "Delete this photo?",
            message = "It is removed from this phone, and from the web job once synced.",
            confirmText = "Delete",
            onDismiss = { confirmDelete = false },
            onConfirm = { confirmDelete = false; onDelete() }
        )
    }
}

// ==========================================================
// Sync status
// ==========================================================

/** One line under the job title: where this job's data lives and whether it is sent. Tap to link or sync. */
@Composable
private fun SyncStatusRow(viewModel: AppViewModel, project: ProjectEntity) {
    val pendingOps by viewModel.pendingOps.collectAsStateWithLifecycle()
    val pendingPhotos by viewModel.pendingPhotos.collectAsStateWithLifecycle()
    val state by viewModel.syncState.collectAsStateWithLifecycle()
    var linking by remember { mutableStateOf(false) }

    val pending = pendingOps + pendingPhotos
    val (label, color) = when {
        !viewModel.syncEnabled -> "Saved on this phone (sync not set up)" to SlateTextSecondary
        project.remoteId == null -> "Not linked to a web job. Tap to link" to SlateTextSecondary
        state?.lastStatus == SyncStatus.SIGN_IN -> "Sign in again to sync" to RedAlert
        state?.lastStatus == SyncStatus.ERROR -> (state?.lastError ?: "Sync error") to RedAlert
        pending > 0 -> "$pending change(s) waiting to sync. Tap to sync now" to ElectricAmber
        state?.lastError != null -> state!!.lastError!! to ElectricAmber
        state?.lastSyncAt != null -> "Synced ${formatDateTime(state!!.lastSyncAt!!)}" to CyberTeal
        else -> "Linked. Tap to sync now" to CyanAccent
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = viewModel.syncEnabled) {
                if (project.remoteId == null) linking = true else viewModel.syncNow()
            }
            .padding(horizontal = 20.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            if (project.remoteId != null && viewModel.syncEnabled) Icons.Default.Cloud else Icons.Default.CloudOff,
            contentDescription = null,
            tint = color,
            modifier = Modifier.size(14.dp)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(label, color = color, fontSize = 12.sp, modifier = Modifier.weight(1f), maxLines = 2)
        if (project.remoteId != null && viewModel.syncEnabled) {
            TextButton(onClick = { linking = true }, contentPadding = PaddingValues(horizontal = 8.dp)) {
                Text("Link", color = SlateTextSecondary, fontSize = 11.sp)
            }
        }
    }
    if (linking) {
        TextPromptDialog(
            title = "Link to web job",
            label = "Project id from the web app (blank to unlink)",
            initial = project.remoteId ?: "",
            confirmText = "Save",
            allowBlank = true,
            onDismiss = { linking = false },
            onConfirm = { viewModel.linkProject(it); linking = false }
        )
    }
}

@Composable
private fun EquipmentDialog(
    suggestedLabel: String,
    fleet: List<FleetUnitEntity>,
    busy: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (type: String, label: String, fleetUnitId: Long?, circuit: String) -> Unit
) {
    var type by remember { mutableStateOf("Air Mover") }
    var label by remember { mutableStateOf(suggestedLabel) }
    var circuit by remember { mutableStateOf("") }
    var unitId by remember { mutableStateOf<Long?>(null) }
    // A unit another job just took drops out of the list; clear it so the manual fields come back.
    LaunchedEffect(fleet) {
        if (unitId != null && fleet.none { it.id == unitId }) unitId = null
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = DarkSlateSurface,
        title = { Text("Place equipment", color = Color.White) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (fleet.isNotEmpty()) {
                    Text("From your fleet (in the shop now)", color = SlateTextSecondary, fontSize = 11.sp)
                    fleet.forEach { u ->
                        Row(
                            Modifier.fillMaxWidth().clickable { unitId = if (unitId == u.id) null else u.id },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(selected = unitId == u.id, onClick = { unitId = if (unitId == u.id) null else u.id }, colors = RadioButtonDefaults.colors(selectedColor = CyanAccent))
                            Text(
                                "${u.tag} · ${u.type}" + if (u.model.isNotBlank()) " · ${u.model}" else "",
                                color = Color.White,
                                fontSize = 12.sp
                            )
                        }
                    }
                    Text("Or enter one that isn't in the fleet:", color = SlateTextSecondary, fontSize = 11.sp)
                }
                if (unitId == null) {
                    ChoiceRow(listOf("Air Mover", "Dehumidifier", "Air Scrubber", "Heater", "Other"), type) { type = it }
                    DarkTextField(label, { label = it }, "Asset tag / name", Modifier.fillMaxWidth())
                }
                DarkTextField(circuit, { circuit = it }, "Circuit (e.g. Kitchen breaker 4), optional", Modifier.fillMaxWidth())
                Text("Start time is set to now.", color = SlateTextSecondary, fontSize = 11.sp)
            }
        },
        confirmButton = {
            TextButton(enabled = !busy, onClick = { onConfirm(type, label, unitId, circuit) }) {
                Text("Place", color = if (busy) SlateTextSecondary else CyanAccent)
            }
        },
        dismissButton = { TextButton(enabled = !busy, onClick = onDismiss) { Text("Cancel", color = SlateTextSecondary) } }
    )
}

@Composable
private fun TextPromptDialog(
    title: String,
    label: String,
    initial: String,
    confirmText: String,
    singleLine: Boolean = true,
    allowBlank: Boolean = false,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var text by remember { mutableStateOf(initial) }
    val valid = allowBlank || text.isNotBlank()
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = DarkSlateSurface,
        title = { Text(title, color = Color.White) },
        text = { DarkTextField(text, { text = it }, label, Modifier.fillMaxWidth(), singleLine = singleLine) },
        confirmButton = {
            TextButton(enabled = valid, onClick = { onConfirm(text.trim()) }) { Text(confirmText, color = if (valid) CyanAccent else SlateTextSecondary) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = SlateTextSecondary) } }
    )
}

@Composable
internal fun ConfirmDialog(title: String, message: String, confirmText: String, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = DarkSlateSurface,
        title = { Text(title, color = Color.White) },
        text = { Text(message, color = SlateTextSecondary) },
        confirmButton = { TextButton(onClick = onConfirm) { Text(confirmText, color = RedAlert) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = SlateTextSecondary) } }
    )
}

@Composable
private fun PickDateDialog(initial: Long?, onDismiss: () -> Unit, onPicked: (Long) -> Unit) {
    val state = rememberDatePickerState(initialSelectedDateMillis = initial)
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(enabled = state.selectedDateMillis != null, onClick = { state.selectedDateMillis?.let(onPicked) }) { Text("OK") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    ) {
        DatePicker(state = state)
    }
}

// ==========================================================
// Small building blocks
// ==========================================================

@Composable
internal fun DarkTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    keyboardType: KeyboardType = KeyboardType.Text,
    singleLine: Boolean = true
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label, fontSize = 11.sp) },
        singleLine = singleLine,
        minLines = if (singleLine) 1 else 3,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        modifier = modifier,
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = CyanAccent,
            unfocusedBorderColor = SlatePanelBorder,
            focusedTextColor = Color.White,
            unfocusedTextColor = Color.White,
            focusedLabelColor = CyanAccent,
            unfocusedLabelColor = SlateTextSecondary,
            cursorColor = CyanAccent
        )
    )
}

@Composable
internal fun ChoiceRow(options: List<String>, selected: String, onSelect: (String) -> Unit) {
    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        options.forEach { option ->
            FilterChip(
                selected = option == selected,
                onClick = { onSelect(option) },
                label = { Text(option, fontSize = 12.sp) },
                colors = FilterChipDefaults.filterChipColors(
                    labelColor = SlateTextSecondary,
                    selectedLabelColor = ObsidianBackground,
                    selectedContainerColor = CyanAccent
                )
            )
        }
    }
}

@Composable
private fun OutlineAction(label: String, onClick: () -> Unit) {
    OutlinedButton(onClick = onClick, border = BorderStroke(1.dp, CyanAccent), contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)) {
        Icon(Icons.Default.Add, contentDescription = null, tint = CyanAccent, modifier = Modifier.size(16.dp))
        Spacer(modifier = Modifier.width(4.dp))
        Text(label, color = CyanAccent)
    }
}

@Composable
private fun EmptyHint(text: String) {
    Text(text, color = SlateTextSecondary, fontSize = 13.sp, modifier = Modifier.padding(vertical = 8.dp))
}

@Composable
private fun TableHeader(columns: List<String>, trailingSpace: Boolean) {
    Column {
        Row {
            columns.forEach { Text(it, color = SlateTextSecondary, fontSize = 10.sp, modifier = Modifier.weight(1f)) }
            if (trailingSpace) Spacer(modifier = Modifier.width(32.dp))
        }
        HorizontalDivider(color = SlatePanelBorder, modifier = Modifier.padding(vertical = 4.dp))
    }
}

@Composable
private fun RowScope.Cell(text: String, color: Color = Color.White) {
    Text(text, color = color, fontSize = 12.sp, modifier = Modifier.weight(1f))
}

@Composable
private fun DeleteIcon(description: String, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.size(32.dp)) {
        Icon(Icons.Default.Delete, contentDescription = description, tint = SlateTextSecondary, modifier = Modifier.size(16.dp))
    }
}

// ==========================================================
// S500 equipment sizing (ported from the web app)
// ==========================================================

@Composable
private fun SizingCard(room: RoomEntity, running: List<EquipmentEntity>) {
    val sizing = EquipmentSizing.forRoom(room)
    val dehus = running.count { it.type == "Dehumidifier" }
    val movers = running.count { it.type == "Air Mover" }
    val scrubbers = running.count { it.type == "Air Scrubber" }
    Column(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(ObsidianBackground).padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text("S500 sizing: Cat ${room.waterCategory}, Class ${room.waterClass}", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp)
        Text(
            "${fmt(sizing.cubicFeet, 0)} CF ÷ ${sizing.classFactor} = ${sizing.requiredPpd} PPD (AHAM). " +
                "Counts assume ${EquipmentSizing.DEFAULT_DEHU_PPD} PPD per dehu and ${EquipmentSizing.DEFAULT_SCRUBBER_CFM} CFM per scrubber.",
            color = SlateTextSecondary,
            fontSize = 11.sp
        )
        SizingRow("Dehumidifiers", "${sizing.dehumidifiers}", dehus, sizing.dehumidifiers)
        SizingRow("Air movers", "${sizing.airMoversMin}-${sizing.airMoversMax}", movers, sizing.airMoversMin)
        if (sizing.containmentSuggested) {
            SizingRow("Air scrubbers (6 ACH, ${sizing.scrubberCfm} CFM)", "${sizing.scrubbers}", scrubbers, sizing.scrubbers)
        }
        if (sizing.specialtyDrying) {
            Text("Class 4: specialty drying. Treat these counts as a starting point.", color = ElectricAmber, fontSize = 11.sp)
        }
    }
}

@Composable
private fun SizingRow(label: String, suggested: String, placed: Int, minimum: Int) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = SlateTextSecondary, fontSize = 12.sp, modifier = Modifier.weight(1f))
        Text("need $suggested · placed $placed", color = if (placed >= minimum) CyberTeal else ElectricAmber, fontSize = 12.sp)
    }
}

// ==========================================================
// Customer sign-off (ported from the web app's SignaturePad)
// ==========================================================

private val SIGNER_ROLES = listOf("Property owner", "Tenant", "Property manager", "Technician")
private val SIGN_PURPOSES = listOf("Work authorization", "Completion sign-off")

@Composable
private fun SignOffCard(viewModel: AppViewModel) {
    val context = LocalContext.current
    val signatures by viewModel.signaturesList.collectAsStateWithLifecycle()
    var signing by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<SignatureEntity?>(null) }
    Card(colors = CardDefaults.cardColors(containerColor = DarkSlateSurface), border = BorderStroke(1.dp, SlatePanelBorder)) {
        Column(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Sign-offs", color = Color.White, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                OutlineAction("Get signature") { signing = true }
            }
            if (signatures.isEmpty()) {
                Text("No signatures yet. Signatures go into the exported PDF report.", color = SlateTextSecondary, fontSize = 12.sp)
            }
            signatures.forEach { sig ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AsyncImage(
                        model = File(sig.imagePath),
                        contentDescription = "Signature of ${sig.signerName}",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.size(width = 96.dp, height = 40.dp).clip(RoundedCornerShape(4.dp)).background(Color.White)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("${sig.signerName} · ${sig.signerRole}", color = Color.White, fontSize = 12.sp)
                        Text("${sig.purpose} · ${formatDateTime(sig.signedAt)}", color = SlateTextSecondary, fontSize = 10.sp)
                    }
                    DeleteIcon("Delete signature") { deleting = sig }
                }
            }
        }
    }
    if (signing) {
        SignaturePadDialog(
            onDismiss = { signing = false },
            onSave = { name, role, purpose, strokes, w, h ->
                viewModel.addSignature(name, role, purpose, strokes, w, h) { saved ->
                    if (!saved) Toast.makeText(context, "The signature didn't save. Please ask them to sign again.", Toast.LENGTH_LONG).show()
                }
                signing = false
            }
        )
    }
    deleting?.let { sig ->
        ConfirmDialog(
            title = "Delete signature?",
            message = "This removes ${sig.signerName}'s ${sig.purpose.lowercase()} from the job.",
            confirmText = "Delete",
            onDismiss = { deleting = null },
            onConfirm = { viewModel.deleteSignature(sig.id); deleting = null }
        )
    }
}

@Composable
private fun SignaturePadDialog(
    onDismiss: () -> Unit,
    onSave: (String, String, String, List<List<Pair<Float, Float>>>, Int, Int) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var role by remember { mutableStateOf(SIGNER_ROLES[0]) }
    var purpose by remember { mutableStateOf(SIGN_PURPOSES[0]) }
    val strokes = remember { mutableStateListOf<List<Offset>>() }
    var current by remember { mutableStateOf<List<Offset>>(emptyList()) }
    var padSize by remember { mutableStateOf(androidx.compose.ui.unit.IntSize.Zero) }
    val hasInk = strokes.isNotEmpty() || current.isNotEmpty()
    val canSave = name.isNotBlank() && hasInk

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Card(
            modifier = Modifier.fillMaxWidth(0.95f),
            colors = CardDefaults.cardColors(containerColor = DarkSlateSurface)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Get signature", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                DarkTextField(name, { name = it }, "Signer name", Modifier.fillMaxWidth())
                ChoiceRow(SIGNER_ROLES, role) { role = it }
                ChoiceRow(SIGN_PURPOSES, purpose) { purpose = it }
                Box(
                    modifier = Modifier.fillMaxWidth().height(180.dp).clip(RoundedCornerShape(8.dp)).background(Color.White)
                        .onSizeChanged { padSize = it }
                        .pointerInput(Unit) {
                            detectTapGestures { strokes.add(listOf(it)) }
                        }
                        .pointerInput(Unit) {
                            detectDragGestures(
                                onDragStart = { current = listOf(it) },
                                onDrag = { change, _ -> current = current + change.position },
                                onDragEnd = { strokes.add(current); current = emptyList() },
                                onDragCancel = { strokes.add(current); current = emptyList() }
                            )
                        }
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val stroke = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                        (strokes + listOf(current)).filter { it.isNotEmpty() }.forEach { points ->
                            if (points.size == 1) {
                                drawCircle(Color.Black, radius = 1.5.dp.toPx(), center = points[0])
                            } else {
                                val path = Path().apply {
                                    moveTo(points[0].x, points[0].y)
                                    points.drop(1).forEach { lineTo(it.x, it.y) }
                                }
                                drawPath(path, Color.Black, style = stroke)
                            }
                        }
                    }
                    if (!hasInk) {
                        Text("Sign here", color = Color.Gray, modifier = Modifier.align(Alignment.Center))
                    }
                }
                Text(
                    "By signing, ${name.ifBlank { "the signer" }} confirms the ${purpose.lowercase()} for this job.",
                    color = SlateTextSecondary,
                    fontSize = 11.sp
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { strokes.clear(); current = emptyList() }) { Text("Clear", color = SlateTextSecondary) }
                    Spacer(modifier = Modifier.weight(1f))
                    TextButton(onClick = onDismiss) { Text("Cancel", color = SlateTextSecondary) }
                    TextButton(
                        enabled = canSave,
                        onClick = {
                            val all = (strokes + listOf(current)).filter { it.isNotEmpty() }
                                .map { pts -> pts.map { it.x to it.y } }
                            onSave(name, role, purpose, all, padSize.width, padSize.height)
                        }
                    ) { Text("Save", color = if (canSave) CyanAccent else SlateTextSecondary) }
                }
            }
        }
    }
}

internal fun money(v: Double): String = String.format(Locale.US, "$%,.2f", v)

/** Job-wide circuit load for running machines (15 A breakers, 12 A continuous) and rental so far. */
@Composable
private fun PowerAndRentalCard(equipment: List<EquipmentEntity>) {
    val now = System.currentTimeMillis()
    val circuits = EquipmentFleet.circuits(equipment)
    val running = equipment.count { it.endTime == null }
    val rental = EquipmentFleet.jobRental(equipment, now)
    val perDay = EquipmentFleet.dailyRate(equipment)
    val worst = circuits.firstOrNull()?.load
    val border = when (worst) {
        EquipmentFleet.Load.OVER -> RedAlert
        EquipmentFleet.Load.NEAR -> ElectricAmber
        else -> SlatePanelBorder
    }
    Card(colors = CardDefaults.cardColors(containerColor = DarkSlateSurface), border = BorderStroke(1.dp, border)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Power and rental", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            Text(
                "$running running" +
                    (if (perDay > 0) ", ${money(perDay)} a day" else "") +
                    (if (rental > 0) ", ${money(rental)} billed so far" else ""),
                color = SlateTextSecondary,
                fontSize = 11.sp
            )
            circuits.forEach { c ->
                val color = when (c.load) {
                    EquipmentFleet.Load.OVER -> RedAlert
                    EquipmentFleet.Load.NEAR -> ElectricAmber
                    EquipmentFleet.Load.OK -> CyberTeal
                    EquipmentFleet.Load.UNKNOWN -> SlateTextSecondary
                }
                val missing = if (c.unitsWithoutAmps > 0) ", ${c.unitsWithoutAmps} without amps entered" else ""
                Text(
                    if (c.load == EquipmentFleet.Load.UNKNOWN) "${c.name}: ${c.units} units$missing"
                    else "${c.name}: ${fmt(c.amps)} A on ${c.units} units, ${c.load.label}$missing",
                    color = color,
                    fontSize = 12.sp
                )
            }
        }
    }
}
