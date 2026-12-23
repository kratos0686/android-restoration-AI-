package com.restorationai.android.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.restorationai.android.data.CrewDispatch
import com.restorationai.android.data.CrewEntity
import com.restorationai.android.data.ProjectEntity
import com.restorationai.android.ui.theme.*
import kotlinx.coroutines.delay
import kotlin.math.abs

/** Crew dispatch board, ported from the web app: the roster, who is where, and active jobs with no crew. */
@Composable
fun CrewDispatchScreen(viewModel: AppViewModel) {
    val crews by viewModel.crewsList.collectAsStateWithLifecycle()
    val projects by viewModel.projectsList.collectAsStateWithLifecycle()
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000)
            now = System.currentTimeMillis()
        }
    }

    var addingCrew by remember { mutableStateOf(false) }
    // Dispatch starts from a crew (pick the job) or from a job (pick the crew).
    var dispatchCrew by remember { mutableStateOf<CrewEntity?>(null) }
    var dispatchJob by remember { mutableStateOf<ProjectEntity?>(null) }
    var confirmDelete by remember { mutableStateOf<CrewEntity?>(null) }

    val uncovered = CrewDispatch.jobsWithoutCrew(projects, crews)
    val available = crews.filter(CrewDispatch::canDispatch)
    val projectNames = projects.associate { it.id to it.name }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Crew dispatch", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    val late = crews.count { CrewDispatch.isLate(it, now) }
                    Text(
                        "${crews.size} crews, ${available.size} available, ${uncovered.size} active jobs without a crew" +
                            if (late > 0) ", $late late" else "",
                        color = if (late > 0) RedAlert else SlateTextSecondary,
                        fontSize = 12.sp
                    )
                }
                Button(onClick = { addingCrew = true }, colors = ButtonDefaults.buttonColors(containerColor = CyanAccent, contentColor = ObsidianBackground)) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Add crew")
                }
            }
        }

        if (uncovered.isNotEmpty()) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = DarkSlateSurface),
                    border = BorderStroke(1.dp, ElectricAmber.copy(alpha = 0.6f))
                ) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Active jobs without a crew", color = ElectricAmber, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        uncovered.forEach { job ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(job.name, color = Color.White, fontSize = 13.sp)
                                    if (job.address.isNotBlank()) Text(job.address, color = SlateTextSecondary, fontSize = 11.sp)
                                }
                                TextButton(enabled = available.isNotEmpty(), onClick = { dispatchJob = job }) {
                                    Text("Send crew", color = if (available.isNotEmpty()) CyanAccent else SlateTextSecondary)
                                }
                            }
                        }
                        if (available.isEmpty()) Text("No crew is available right now.", color = SlateTextSecondary, fontSize = 11.sp)
                    }
                }
            }
        }

        if (crews.isEmpty()) {
            item {
                Text("No crews yet. Add your trucks and lead techs to start dispatching.", color = SlateTextSecondary, fontSize = 13.sp)
            }
        }

        items(CrewDispatch.boardOrder(crews, now), key = { it.id }) { crew ->
            CrewCard(
                crew = crew,
                jobName = crew.projectId?.let { projectNames[it] },
                now = now,
                onSend = { dispatchCrew = crew },
                onArrived = { viewModel.crewArrived(crew.id) },
                onRelease = { viewModel.releaseCrew(crew.id) },
                onStandDown = { viewModel.standDownCrew(crew.id) },
                onDelete = { confirmDelete = crew }
            )
        }
    }

    if (addingCrew) {
        AddCrewDialog(
            onDismiss = { addingCrew = false },
            onSave = { name, lead, vehicle ->
                viewModel.addCrew(name, lead, vehicle)
                addingCrew = false
            }
        )
    }

    if (dispatchCrew != null || dispatchJob != null) {
        DispatchDialog(
            crews = dispatchCrew?.let { listOf(it) } ?: available,
            jobs = dispatchJob?.let { listOf(it) } ?: projects.filter { it.status == "Active" },
            uncoveredIds = uncovered.map { it.id }.toSet(),
            onDismiss = { dispatchCrew = null; dispatchJob = null },
            onDispatch = { crewId, jobId, priority, directive ->
                viewModel.dispatchCrew(crewId, jobId, priority, directive)
                dispatchCrew = null
                dispatchJob = null
            }
        )
    }

    confirmDelete?.let { crew ->
        ConfirmDialog(
            title = "Remove ${crew.name}?",
            message = "This takes the crew off the roster. Jobs are not changed.",
            confirmText = "Remove",
            onDismiss = { confirmDelete = null },
            onConfirm = {
                viewModel.deleteCrew(crew.id)
                confirmDelete = null
            }
        )
    }
}

private fun statusColor(crew: CrewEntity, now: Long): Color = when {
    CrewDispatch.isLate(crew, now) -> RedAlert
    crew.status == CrewDispatch.DISPATCHED -> ElectricAmber
    crew.status == CrewDispatch.ON_SITE -> CyanAccent
    crew.status == CrewDispatch.AVAILABLE -> CyberTeal
    else -> SlateTextSecondary
}

private fun minutesText(minutes: Long): String {
    val m = abs(minutes)
    return if (m < 60) "$m min" else "${m / 60} hr ${m % 60} min"
}

@Composable
private fun CrewCard(
    crew: CrewEntity,
    jobName: String?,
    now: Long,
    onSend: () -> Unit,
    onArrived: () -> Unit,
    onRelease: () -> Unit,
    onStandDown: () -> Unit,
    onDelete: () -> Unit
) {
    val color = statusColor(crew, now)
    Card(
        colors = CardDefaults.cardColors(containerColor = DarkSlateSurface),
        border = BorderStroke(1.dp, color.copy(alpha = 0.5f))
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(crew.name, color = Color.White, fontWeight = FontWeight.Bold)
                    val sub = listOf(crew.leadTech, crew.vehicle).filter { it.isNotBlank() }.joinToString(" · ")
                    if (sub.isNotEmpty()) Text(sub, color = SlateTextSecondary, fontSize = 11.sp)
                }
                Text(if (CrewDispatch.isLate(crew, now)) "Late" else crew.status, color = color, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                IconButton(onClick = onDelete, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Default.Delete, contentDescription = "Remove ${crew.name}", tint = SlateTextSecondary, modifier = Modifier.size(16.dp))
                }
            }
            if (CrewDispatch.isBusy(crew)) {
                Text("Job: ${jobName ?: "job no longer on this phone"}", color = Color.White, fontSize = 12.sp)
                CrewDispatch.Priority.of(crew.priority)?.let { Text(it.label, color = SlateTextSecondary, fontSize = 11.sp) }
                if (crew.directive.isNotBlank()) Text(crew.directive, color = SlateTextSecondary, fontSize = 11.sp)
                val left = CrewDispatch.minutesLeft(crew, now)
                val due = CrewDispatch.respondBy(crew)
                if (left != null && due != null) {
                    Text(
                        if (left >= 0) "Due on site by ${formatTime(due)}, ${minutesText(left)} left"
                        else "Was due on site at ${formatTime(due)}, late by ${minutesText(left)}",
                        color = color,
                        fontSize = 12.sp
                    )
                }
                crew.arrivedAt?.let { Text("On site since ${formatTime(it)}", color = CyanAccent, fontSize = 12.sp) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                when (crew.status) {
                    CrewDispatch.AVAILABLE -> {
                        TextButton(onClick = onSend) { Text("Send to a job", color = CyanAccent) }
                        TextButton(onClick = onStandDown) { Text("Stand down", color = SlateTextSecondary) }
                    }
                    CrewDispatch.DISPATCHED -> {
                        TextButton(onClick = onArrived) { Text("Arrived", color = CyanAccent) }
                        TextButton(onClick = onRelease) { Text("Release", color = SlateTextSecondary) }
                    }
                    CrewDispatch.ON_SITE -> TextButton(onClick = onRelease) { Text("Release", color = CyanAccent) }
                    else -> TextButton(onClick = onRelease) { Text("Back on duty", color = CyanAccent) }
                }
            }
        }
    }
}

@Composable
private fun AddCrewDialog(onDismiss: () -> Unit, onSave: (String, String, String) -> Unit) {
    var name by remember { mutableStateOf("") }
    var lead by remember { mutableStateOf("") }
    var vehicle by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = DarkSlateSurface,
        title = { Text("Add crew", color = Color.White) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                DarkTextField(name, { name = it }, "Crew name (e.g. Truck 2)", Modifier.fillMaxWidth())
                DarkTextField(lead, { lead = it }, "Lead tech", Modifier.fillMaxWidth())
                DarkTextField(vehicle, { vehicle = it }, "Vehicle (optional)", Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank(), onClick = { onSave(name, lead, vehicle) }) {
                Text("Save", color = if (name.isNotBlank()) CyanAccent else SlateTextSecondary)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = SlateTextSecondary) } }
    )
}

@Composable
private fun DispatchDialog(
    crews: List<CrewEntity>,
    jobs: List<ProjectEntity>,
    uncoveredIds: Set<Long>,
    onDismiss: () -> Unit,
    onDispatch: (Long, Long, CrewDispatch.Priority, String) -> Unit
) {
    var crewId by remember { mutableStateOf(crews.singleOrNull()?.id) }
    var jobId by remember { mutableStateOf(jobs.singleOrNull()?.id ?: jobs.firstOrNull { it.id in uncoveredIds }?.id) }
    var priority by remember { mutableStateOf(CrewDispatch.Priority.STANDARD) }
    var directive by remember { mutableStateOf("") }
    val valid = crewId != null && jobId != null

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = DarkSlateSurface,
        title = { Text("Send a crew", color = Color.White) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Crew", color = SlateTextSecondary, fontSize = 11.sp)
                if (crews.isEmpty()) Text("No crew is available.", color = ElectricAmber, fontSize = 12.sp)
                crews.forEach { c ->
                    PickRow(c.name + if (c.leadTech.isNotBlank()) " · ${c.leadTech}" else "", c.id == crewId) { crewId = c.id }
                }
                Text("Job", color = SlateTextSecondary, fontSize = 11.sp)
                if (jobs.isEmpty()) Text("No active jobs.", color = ElectricAmber, fontSize = 12.sp)
                jobs.forEach { j ->
                    val note = if (j.id in uncoveredIds) "" else " (has a crew)"
                    PickRow(j.name + note, j.id == jobId) { jobId = j.id }
                }
                Text("How fast", color = SlateTextSecondary, fontSize = 11.sp)
                ChoiceRow(CrewDispatch.Priority.values().map { it.label }, priority.label) { label ->
                    CrewDispatch.Priority.values().firstOrNull { it.label == label }?.let { priority = it }
                }
                DarkTextField(directive, { directive = it }, "What to do there (optional)", Modifier.fillMaxWidth(), singleLine = false)
            }
        },
        confirmButton = {
            TextButton(enabled = valid, onClick = { onDispatch(crewId!!, jobId!!, priority, directive) }) {
                Text("Send", color = if (valid) CyanAccent else SlateTextSecondary)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = SlateTextSecondary) } }
    )
}

@Composable
private fun PickRow(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected = selected, onClick = onClick, colors = RadioButtonDefaults.colors(selectedColor = CyanAccent))
        Text(label, color = Color.White, fontSize = 13.sp)
    }
}
