package com.restorationai.android.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.restorationai.android.data.EquipmentFleet
import com.restorationai.android.data.FleetUnitEntity
import com.restorationai.android.data.Placement
import com.restorationai.android.ui.theme.*
import java.util.Locale

private val FLEET_TYPES = listOf("Air Mover", "Dehumidifier", "Air Scrubber", "Heater", "Other")

/** The company's machines, ported from the web app's fleet view: what's out on which job and what's in the shop. */
@Composable
fun FleetScreen(viewModel: AppViewModel) {
    val fleet by viewModel.fleetList.collectAsStateWithLifecycle()
    val placements by viewModel.runningPlacements.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<FleetUnitEntity?>(null) }
    var confirmDelete by remember { mutableStateOf<FleetUnitEntity?>(null) }
    var typeFilter by remember { mutableStateOf("All") }
    LaunchedEffect(fleet) { if (typeFilter != "All" && fleet.none { it.type == typeFilter }) typeFilter = "All" }

    val now = System.currentTimeMillis()
    val byUnit: Map<Long, Placement> = placements.filter { it.equipment.fleetUnitId != null }.associateBy { it.equipment.fleetUnitId!! }
    val shown = fleet.filter { typeFilter == "All" || it.type == typeFilter }
    val out = fleet.count { it.id in byUnit }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Equipment fleet", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Text(
                        "${fleet.size} units, $out out on jobs, ${fleet.size - out} in the shop",
                        color = SlateTextSecondary,
                        fontSize = 12.sp
                    )
                }
                Button(
                    onClick = { editing = FleetUnitEntity(tag = "", type = "Dehumidifier") },
                    colors = ButtonDefaults.buttonColors(containerColor = CyanAccent, contentColor = ObsidianBackground)
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Add unit")
                }
            }
        }
        if (fleet.isNotEmpty()) {
            item {
                ChoiceRow(listOf("All") + FLEET_TYPES.filter { t -> fleet.any { it.type == t } }, typeFilter) { typeFilter = it }
            }
        }
        if (fleet.isEmpty()) {
            item {
                Text(
                    "No units yet. Add your dehus, air movers and scrubbers with their asset tags, nameplate amps and day rate. " +
                        "Then you can pick them when you place equipment on a job.",
                    color = SlateTextSecondary,
                    fontSize = 13.sp
                )
            }
        }
        items(shown, key = { it.id }) { unit ->
            FleetUnitCard(unit, byUnit[unit.id], now, onEdit = { editing = unit }, onDelete = { confirmDelete = unit })
        }
    }

    editing?.let { unit ->
        FleetUnitDialog(
            initial = unit,
            onDismiss = { editing = null },
            onSave = {
                viewModel.saveFleetUnit(it)
                editing = null
            }
        )
    }

    confirmDelete?.let { unit ->
        ConfirmDialog(
            title = "Remove ${unit.tag}?",
            message = "This takes the unit out of the fleet list. Jobs it was placed on keep their records.",
            confirmText = "Remove",
            onDismiss = { confirmDelete = null },
            onConfirm = {
                viewModel.deleteFleetUnit(unit)
                confirmDelete = null
            }
        )
    }
}

@Composable
private fun FleetUnitCard(unit: FleetUnitEntity, placement: Placement?, now: Long, onEdit: () -> Unit, onDelete: () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = DarkSlateSurface),
        border = BorderStroke(1.dp, if (placement != null) CyanAccent.copy(alpha = 0.5f) else SlatePanelBorder)
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("${unit.tag} · ${unit.type}", color = Color.White, fontWeight = FontWeight.Bold)
                    val details = listOfNotNull(
                        unit.model.takeIf { it.isNotBlank() },
                        unit.serial.takeIf { it.isNotBlank() }?.let { "SN $it" },
                        unit.ampDraw.takeIf { it > 0 }?.let { "${num(it)} A" },
                        unit.dailyRate.takeIf { it > 0 }?.let { "${money(it)}/day" }
                    )
                    if (details.isNotEmpty()) Text(details.joinToString(" · "), color = SlateTextSecondary, fontSize = 11.sp)
                }
                IconButton(onClick = onEdit, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Default.Edit, contentDescription = "Edit ${unit.tag}", tint = CyanAccent, modifier = Modifier.size(16.dp))
                }
                IconButton(onClick = onDelete, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Default.Delete, contentDescription = "Remove ${unit.tag}", tint = SlateTextSecondary, modifier = Modifier.size(16.dp))
                }
            }
            if (placement != null) {
                val e = placement.equipment
                val where = placement.roomName?.let { "${placement.projectName}, $it" } ?: placement.projectName
                Text(
                    "On $where since ${formatDateTime(e.startTime)}, day ${EquipmentFleet.billedDays(e.startTime, now)}",
                    color = CyanAccent,
                    fontSize = 12.sp
                )
            } else {
                Text("In the shop", color = CyberTeal, fontSize = 12.sp)
            }
            if (unit.notes.isNotBlank()) Text(unit.notes, color = SlateTextSecondary, fontSize = 11.sp)
        }
    }
}

@Composable
private fun FleetUnitDialog(initial: FleetUnitEntity, onDismiss: () -> Unit, onSave: (FleetUnitEntity) -> Unit) {
    var tag by remember { mutableStateOf(initial.tag) }
    var type by remember { mutableStateOf(initial.type) }
    var model by remember { mutableStateOf(initial.model) }
    var serial by remember { mutableStateOf(initial.serial) }
    var amps by remember { mutableStateOf(if (initial.ampDraw > 0) num(initial.ampDraw) else "") }
    var rate by remember { mutableStateOf(if (initial.dailyRate > 0) num(initial.dailyRate) else "") }
    var notes by remember { mutableStateOf(initial.notes) }
    val ampsValue = amps.trim().takeIf { it.isNotEmpty() }?.toDoubleOrNull()
    val rateValue = rate.trim().replace("$", "").takeIf { it.isNotEmpty() }?.toDoubleOrNull()
    val ampsOk = amps.isBlank() || (ampsValue != null && ampsValue in 0.0..MAX_AMPS)
    val rateOk = rate.isBlank() || (rateValue != null && rateValue in 0.0..MAX_DAY_RATE)
    val valid = tag.isNotBlank() && ampsOk && rateOk

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = DarkSlateSurface,
        title = { Text(if (initial.id == 0L) "Add unit" else "Edit ${initial.tag}", color = Color.White) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ChoiceRow(FLEET_TYPES, type) { type = it }
                DarkTextField(tag, { tag = it }, "Asset tag (e.g. D-04)", Modifier.fillMaxWidth())
                DarkTextField(model, { model = it }, "Model (e.g. Dri-Eaz LGR 6000)", Modifier.fillMaxWidth())
                DarkTextField(serial, { serial = it }, "Serial number", Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DarkTextField(amps, { amps = it }, "Amps (nameplate)", Modifier.weight(1f), KeyboardType.Decimal)
                    DarkTextField(rate, { rate = it }, "Day rate $", Modifier.weight(1f), KeyboardType.Decimal)
                }
                DarkTextField(notes, { notes = it }, "Notes", Modifier.fillMaxWidth(), singleLine = false)
            }
        },
        confirmButton = {
            TextButton(enabled = valid, onClick = {
                onSave(
                    initial.copy(
                        tag = tag,
                        type = type,
                        model = model,
                        serial = serial,
                        ampDraw = ampsValue ?: 0.0,
                        dailyRate = rateValue ?: 0.0,
                        notes = notes
                    )
                )
            }) { Text("Save", color = if (valid) CyanAccent else SlateTextSecondary) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = SlateTextSecondary) } }
    )
}

// Same limits as the web app's fleet rules.
private const val MAX_AMPS = 50.0
private const val MAX_DAY_RATE = 5000.0

/** Up to two decimals with trailing zeros dropped, so editing a unit never rounds its stored amps or rate. */
private fun num(v: Double): String = String.format(Locale.US, "%.2f", v).trimEnd('0').trimEnd('.')
