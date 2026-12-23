package com.restorationai.android.ui

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.restorationai.android.data.FieldLog
import com.restorationai.android.data.GeminiClient
import com.restorationai.android.ui.theme.*
import java.util.Locale

/**
 * Voice field log, ported from the web app's field log parser. The tech talks (Android's own
 * speech input) or types, the app pulls out the air reading, a moisture reading and to-dos,
 * and the tech checks them before anything is saved to the job.
 */
@Composable
internal fun FieldLogCard(viewModel: AppViewModel) {
    val context = LocalContext.current
    val rooms by viewModel.roomsList.collectAsStateWithLifecycle()
    val points by viewModel.moisturePointsList.collectAsStateWithLifecycle()
    var transcript by rememberSaveable { mutableStateOf("") }
    var reading by remember { mutableStateOf(false) }
    var review by rememberSaveable(stateSaver = FieldLogSaver) { mutableStateOf<FieldLog?>(null) }

    val speech = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val said = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull().orEmpty()
            if (said.isNotBlank()) transcript = if (transcript.isBlank()) said else "${transcript.trim()} $said"
        }
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = DarkSlateSurface),
        border = BorderStroke(1.dp, SlatePanelBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Voice field log", color = Color.White, fontWeight = FontWeight.Bold)
                    Text(
                        "Say the room, temp, RH, a meter reading and any to-dos. You check it before it's saved.",
                        color = SlateTextSecondary,
                        fontSize = 11.sp
                    )
                }
                IconButton(onClick = {
                    val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                        .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                        .putExtra(RecognizerIntent.EXTRA_PROMPT, "Room, temp, RH, meter reading, to-dos")
                    try {
                        speech.launch(intent)
                    } catch (e: ActivityNotFoundException) {
                        Toast.makeText(context, "This phone has no speech input. Type the log instead.", Toast.LENGTH_LONG).show()
                    }
                }) {
                    Icon(Icons.Default.Mic, contentDescription = "Dictate field log", tint = CyanAccent)
                }
            }
            DarkTextField(
                transcript,
                { transcript = it },
                "e.g. Kitchen 74 degrees 48% RH, north wall drywall 27% MC. Add 2 air movers.",
                Modifier.fillMaxWidth(),
                singleLine = false
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (GeminiClient.hasValidKey()) "Read by Gemini, with the phone as backup" else "Read on the phone",
                    color = SlateTextSecondary,
                    fontSize = 10.sp,
                    modifier = Modifier.weight(1f)
                )
                Button(
                    enabled = transcript.isNotBlank() && !reading,
                    onClick = {
                        reading = true
                        viewModel.readFieldLog(transcript) { log ->
                            reading = false
                            if (log.isEmpty) {
                                Toast.makeText(context, "I couldn't find a reading or a to-do in that. Try adding numbers with °F, % RH or % MC.", Toast.LENGTH_LONG).show()
                            } else {
                                review = log
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = CyanAccent, contentColor = ObsidianBackground)
                ) { Text(if (reading) "Reading..." else "Read log") }
            }
        }
    }

    review?.let { log ->
        FieldLogReviewDialog(
            log = log,
            roomNames = rooms.map { it.name },
            goalFor = { room, material ->
                val roomId = rooms.firstOrNull { it.name == room }?.id
                points.filter { it.roomId == roomId && it.material.equals(material, ignoreCase = true) }
                    .maxByOrNull { it.dateRecorded }?.dryGoal
                    ?: points.filter { it.material.equals(material, ignoreCase = true) }.maxByOrNull { it.dateRecorded }?.dryGoal
            },
            onDismiss = { review = null },
            onSave = { checked, roomName, goal, keepNote ->
                val saved = viewModel.saveFieldLog(transcript, checked, rooms.firstOrNull { it.name == roomName }?.id, goal, keepNote)
                review = null
                transcript = ""
                Toast.makeText(context, "Saved $saved ${if (saved == 1) "item" else "items"} to the job", Toast.LENGTH_SHORT).show()
            }
        )
    }
}

@Composable
private fun FieldLogReviewDialog(
    log: FieldLog,
    roomNames: List<String>,
    goalFor: (room: String?, material: String) -> Double?,
    onDismiss: () -> Unit,
    onSave: (FieldLog, String?, Double?, Boolean) -> Unit
) {
    val none = "No room"
    var room by rememberSaveable { mutableStateOf(log.roomName ?: none) }
    var temp by rememberSaveable { mutableStateOf(log.tempF?.let(::plain) ?: "") }
    var rh by rememberSaveable { mutableStateOf(log.rh?.let(::plain) ?: "") }
    var mc by rememberSaveable { mutableStateOf(log.mc?.let(::plain) ?: "") }
    var material by rememberSaveable { mutableStateOf(log.material ?: "") }
    var location by rememberSaveable { mutableStateOf(log.location ?: "") }
    var goal by rememberSaveable { mutableStateOf(goalFor(log.roomName, log.material ?: "")?.let(::plain) ?: "") }
    // The goal follows the room and material until the tech types their own.
    var goalTyped by rememberSaveable { mutableStateOf(false) }
    val keepTask = rememberSaveable(saver = listSaver(save = { it.toList() }, restore = { it.toMutableStateList() })) {
        log.tasks.map { true }.toMutableStateList()
    }
    var keepNote by rememberSaveable { mutableStateOf(true) }

    val t = temp.toDoubleOrNull()
    val h = rh.toDoubleOrNull()
    val m = mc.toDoubleOrNull()
    val g = goal.toDoubleOrNull()
    val pickedRoom = room.takeIf { it != none }
    LaunchedEffect(pickedRoom, material) {
        if (!goalTyped) goal = goalFor(pickedRoom, material.trim())?.let(::plain) ?: ""
    }
    val airOk = t != null && h != null && t in 32.0..140.0 && h in 0.0..100.0
    val airHalf = (temp.isNotBlank() || rh.isNotBlank()) && !airOk
    val moistureOk = m != null && g != null && m in 0.0..100.0 && g in 0.0..100.0 && pickedRoom != null
    val moistureHalf = mc.isNotBlank() && !moistureOk
    val tasks = log.tasks.filterIndexed { i, _ -> keepTask.getOrElse(i) { false } }
    val canSave = airOk || moistureOk || tasks.isNotEmpty() || keepNote

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = DarkSlateSurface,
        title = { Text("Check before saving", color = Color.White) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(if (log.readByGemini) "Read by Gemini" else "Read on the phone", color = SlateTextSecondary, fontSize = 11.sp)
                Text("Room", color = Color.White, fontSize = 12.sp)
                ChoiceRow(listOf(none) + roomNames, room) { room = it }
                Text("Air reading", color = Color.White, fontSize = 12.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DarkTextField(temp, { temp = it }, "Temp °F", Modifier.weight(1f), KeyboardType.Decimal)
                    DarkTextField(rh, { rh = it }, "RH %", Modifier.weight(1f), KeyboardType.Decimal)
                }
                if (airHalf) Text("Needs temp (32 to 140 °F) and RH (0 to 100%) to save the air reading.", color = WarningYellow, fontSize = 11.sp)
                Text("Moisture reading", color = Color.White, fontSize = 12.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DarkTextField(mc, { mc = it }, "MC %", Modifier.weight(1f), KeyboardType.Decimal)
                    DarkTextField(goal, { goal = it; goalTyped = true }, "Dry goal %", Modifier.weight(1f), KeyboardType.Decimal)
                }
                DarkTextField(material, { material = it }, "Material", Modifier.fillMaxWidth())
                DarkTextField(location, { location = it }, "Where (e.g. North wall)", Modifier.fillMaxWidth())
                if (moistureHalf) Text("Needs a room, MC and a dry goal (0 to 100%) to save the moisture reading.", color = WarningYellow, fontSize = 11.sp)
                if (log.tasks.isNotEmpty()) {
                    Text("To-dos", color = Color.White, fontSize = 12.sp)
                    log.tasks.forEachIndexed { i, task ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = keepTask[i], onCheckedChange = { keepTask[i] = it })
                            Text(task, color = Color.White, fontSize = 12.sp)
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = keepNote, onCheckedChange = { keepNote = it })
                    Text("Keep the words as a job note", color = Color.White, fontSize = 12.sp)
                }
            }
        },
        confirmButton = {
            TextButton(enabled = canSave, onClick = {
                onSave(
                    log.copy(
                        roomName = pickedRoom,
                        tempF = if (airOk) t else null,
                        rh = if (airOk) h else null,
                        mc = if (moistureOk) m else null,
                        material = material.trim().ifEmpty { null },
                        location = location.trim().ifEmpty { null },
                        tasks = tasks
                    ),
                    pickedRoom,
                    if (moistureOk) g else null,
                    keepNote
                )
            }) { Text("Save", color = if (canSave) CyanAccent else SlateTextSecondary) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = SlateTextSecondary) } }
    )
}

private fun plain(v: Double): String = if (v % 1.0 == 0.0) String.format(Locale.US, "%.0f", v) else v.toString()

/** Keeps a log that is waiting for review across rotation. */
private val FieldLogSaver = Saver<FieldLog?, Any>(
    save = { log ->
        log?.let { arrayListOf<Any?>(it.roomName, it.tempF, it.rh, it.mc, it.material, it.location, ArrayList(it.tasks), it.readByGemini) }
    },
    restore = { saved ->
        @Suppress("UNCHECKED_CAST")
        val v = saved as List<Any?>
        FieldLog(
            roomName = v[0] as String?,
            tempF = v[1] as Double?,
            rh = v[2] as Double?,
            mc = v[3] as Double?,
            material = v[4] as String?,
            location = v[5] as String?,
            tasks = (v[6] as List<*>).map { it as String },
            readByGemini = v[7] as Boolean
        )
    }
)
