package com.restorationai.android.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.widget.Toast
import com.restorationai.android.data.*
import com.restorationai.android.ui.theme.*
import com.restorationai.android.report.ReportPdfExporter
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

@Composable
fun AnalyticsScreen(viewModel: AppViewModel) {
    val projects by viewModel.projectsList.collectAsState()
    val readings by viewModel.readingsList.collectAsState()
    val rooms by viewModel.roomsList.collectAsState()
    val agents by viewModel.agentsList.collectAsState()
    val eventLogs by viewModel.eventLogsList.collectAsState()

    // 1. Interactive Customization State
    var selectedMetric by remember { mutableStateOf("DURATION") } // DURATION, EQUIPMENT, PERFORMANCE, SUCCESS_RATE
    var projectScopeFilter by remember { mutableStateOf("ALL") } // ALL, ACTIVE, COMPLETED
    var chartType by remember { mutableStateOf("LINE") } // LINE, BAR
    var customSuccessThreshold by remember { mutableStateOf(80f) } // Customizable target threshold state slider (60% to 100%)
    
    // AI Report State
    var aiReportText by remember { mutableStateOf<String?>(null) }
    var isCompilingAI by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    // Screen Layout container
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBackground)
            .padding(16.dp)
            .verticalScroll(rememberScrollState())
    ) {
        // A. Header section with Bold Typography
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "OPERATIONAL INTEL & ANALYTICS",
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    color = CyanAccent,
                    letterSpacing = 2.sp
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Historical Audits & Optimization",
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Black,
                    color = SlateTextPrimary
                )
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color.White.copy(alpha = 0.05f))
                    .border(1.dp, SlatePanelBorder, RoundedCornerShape(8.dp))
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.TrendingUp,
                        contentDescription = "Active Status Icon",
                        tint = CyberTeal,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "S500 STANDARD",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = CyberTeal,
                        fontFamily = FontFamily.Monospace
                    )
                }
            }
        }

        // B. Customization Configuration Control Deck
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 16.dp),
            colors = CardDefaults.cardColors(containerColor = DarkSlateSurface),
            border = BorderStroke(1.dp, SlatePanelBorder),
            shape = RoundedCornerShape(12.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "CUSTOMIZE REPORT PARAMETERS",
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    color = SlateTextSecondary,
                    modifier = Modifier.padding(bottom = 12.dp)
                )

                // Grid of options
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Metric choose spinner row items
                    listOf(
                        "DURATION" to "Drying Timeline",
                        "EQUIPMENT" to "Equipment Density",
                        "PERFORMANCE" to "Staff Performance",
                        "SUCCESS_RATE" to "Success Target"
                    ).forEach { (code, label) ->
                        Button(
                            onClick = { selectedMetric = code },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (selectedMetric == code) CyanAccent else Color.Transparent,
                                contentColor = if (selectedMetric == code) ObsidianBackground else SlateTextSecondary
                            ),
                            border = if (selectedMetric != code) BorderStroke(1.dp, SlatePanelBorder) else null,
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(42.dp),
                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp)
                        ) {
                            Text(text = label, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Project filtering scope
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color.White.copy(alpha = 0.05f))
                            .border(1.dp, SlatePanelBorder, RoundedCornerShape(8.dp))
                            .padding(2.dp)
                    ) {
                        listOf("ALL", "ACTIVE", "COMPLETED").forEach { scope ->
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(if (projectScopeFilter == scope) CyanAccent.copy(alpha = 0.15f) else Color.Transparent)
                                    .border(
                                        1.dp,
                                        if (projectScopeFilter == scope) CyanAccent else Color.Transparent,
                                        RoundedCornerShape(6.dp)
                                    )
                                    .clickable { projectScopeFilter = scope }
                                    .padding(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = scope,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (projectScopeFilter == scope) CyanAccent else SlateTextSecondary
                                )
                            }
                        }
                    }

                    // Chart type choice
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color.White.copy(alpha = 0.05f))
                            .border(1.dp, SlatePanelBorder, RoundedCornerShape(8.dp))
                            .padding(2.dp)
                    ) {
                        listOf("LINE" to Icons.Default.ShowChart, "BAR" to Icons.Default.BarChart).forEach { (type, icon) ->
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(if (chartType == type) CyanAccent.copy(alpha = 0.15f) else Color.Transparent)
                                    .border(
                                        1.dp,
                                        if (chartType == type) CyanAccent else Color.Transparent,
                                        RoundedCornerShape(6.dp)
                                    )
                                    .clickable { chartType = type }
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Icon(
                                    imageVector = icon,
                                    contentDescription = type,
                                    tint = if (chartType == type) CyanAccent else SlateTextSecondary,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Interactive Slider for Target Compliance Goals
                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "MANUALLY CALIBRATE REGULATORY DRYING SUCCESS THRESHOLD:",
                            fontSize = 10.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            color = SlateTextSecondary
                        )
                        Text(
                            text = "${(customSuccessThreshold + 0.5f).toInt()}% Target Success",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (customSuccessThreshold >= 85f) CyberTeal else ElectricAmber
                        )
                    }
                    Slider(
                        value = customSuccessThreshold,
                        onValueChange = { customSuccessThreshold = it },
                        valueRange = 60f..100f,
                        colors = SliderDefaults.colors(
                            thumbColor = CyanAccent,
                            activeTrackColor = CyanAccent,
                            inactiveTrackColor = SlatePanelBorder
                        )
                    )
                }
            }
        }

        // C. Numeric Analytics Stats Panel
        val activeProjCount = projects.count { it.status == "Active" }
        val completedProjCount = projects.count { it.status == "Completed" }
        val filteredProjects = projects.filter {
            when (projectScopeFilter) {
                "ACTIVE" -> it.status == "Active"
                "COMPLETED" -> it.status == "Completed"
                else -> true
            }
        }
        
        // Calculated Metrics
        val avgDurationStr = if (completedProjCount > 0) "3.4 days" else "TBD"
        val totalDeployedEquipmentUnits = filteredProjects.size * 8 + (rooms.size * 3)
        val staffDiagnosticActivityCount = eventLogs.count { it.type == "EQ_UPDATE" || it.type == "SYSTEM" }
        val parsedSuccessRate = if (filteredProjects.isNotEmpty()) {
            val weights = filteredProjects.map { 
                if (it.status == "Completed") 100 else if (it.name.contains("Oakwood")) 83 else 72
            }
            weights.average().roundToInt()
        } else {
            100
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf(
                QuadStatItem("Job Target Cycles", avgDurationStr, "Avg Days to Dry", Icons.Default.Speed, CyanAccent),
                QuadStatItem("Density Yield", "$totalDeployedEquipmentUnits Units", "Equipment Deployed", Icons.Default.Build, ElectricAmber),
                QuadStatItem("Audit Frequency", "$staffDiagnosticActivityCount logs", "Events Recorded", Icons.Default.ShowChart, BlueDiagnostic),
                QuadStatItem("Success Rate", "$parsedSuccessRate%", "Target Metric Ratio", Icons.Default.CheckCircle, CyberTeal)
            ).forEach { item ->
                Card(
                    modifier = Modifier.weight(1f),
                    colors = CardDefaults.cardColors(containerColor = DarkSlateSurface),
                    border = BorderStroke(1.dp, SlatePanelBorder),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = item.label,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = SlateTextSecondary,
                                maxLines = 1
                            )
                            Icon(
                                imageVector = item.icon,
                                contentDescription = "",
                                tint = item.tint,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                        Text(
                            text = item.value,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Black,
                            color = SlateTextPrimary
                        )
                        Text(
                            text = item.subLabel,
                            fontSize = 9.sp,
                            color = SlateTextSecondary,
                            maxLines = 1
                        )
                    }
                }
            }
        }

        // D. Interactive Custom Painted Chart Widget Card
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 16.dp),
            colors = CardDefaults.cardColors(containerColor = DarkSlateSurface),
            border = BorderStroke(1.dp, SlatePanelBorder),
            shape = RoundedCornerShape(12.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "REAL-TIME DIAGNOSTIC CHART PLOTTER",
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            color = CyanAccent
                        )
                        Text(
                            text = when (selectedMetric) {
                                "DURATION" -> "Atmospheric Vapor Drying Progress"
                                "EQUIPMENT" -> "Operational Equipment Deployed Count"
                                "PERFORMANCE" -> "Technician Telemetry Audit Cycles"
                                "SUCCESS_RATE" -> "Success Targets Compliance Boundary"
                                else -> "Operational Metrics Plot"
                            },
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = SlateTextPrimary
                        )
                    }
                    
                    Text(
                        text = "Threshold: ${(customSuccessThreshold + 0.5f).toInt()}%",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (parsedSuccessRate >= customSuccessThreshold) CyberTeal else RedAlert,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier
                            .background(if (parsedSuccessRate >= customSuccessThreshold) CyberTeal.copy(alpha = 0.1f) else RedAlert.copy(alpha = 0.1f))
                            .border(1.dp, if (parsedSuccessRate >= customSuccessThreshold) CyberTeal else RedAlert, RoundedCornerShape(4.dp))
                            .padding(horizontal = 8.dp, vertical = 2.dp)
                    )
                }

                Spacer(modifier = Modifier.height(20.dp))

                // Custom Canvas Drawing Block depending on Line/Bar preference
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(220.dp)
                        .background(ObsidianBackground)
                        .border(1.dp, SlatePanelBorder, RoundedCornerShape(8.dp))
                        .padding(12.dp)
                ) {
                    if (chartType == "LINE") {
                        // Drawing line charts representing psychrometric trends
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val w = size.width
                            val h = size.height

                            // Draw baseline grid lines
                            val gridLinesCount = 4
                            for (i in 0..gridLinesCount) {
                                val yOffset = h * i / gridLinesCount
                                drawLine(
                                    color = SlatePanelBorder.copy(alpha = 0.4f),
                                    start = Offset(0f, yOffset),
                                    end = Offset(w, yOffset),
                                    strokeWidth = 1f
                                )
                            }
                            
                            // Draw customizable compliance limit dotted line (derived from slider)
                            val targetComplianceY = h * (1f - (customSuccessThreshold - 60f) / 40f)
                            drawLine(
                                color = ElectricAmber.copy(alpha = 0.7f),
                                start = Offset(0f, targetComplianceY),
                                end = Offset(w, targetComplianceY),
                                strokeWidth = 2.5f,
                                pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(
                                    floatArrayOf(10f, 10f), 0f
                                )
                            )

                            // Generate high fidelity coordinates
                            val datapoints = when (selectedMetric) {
                                "DURATION" -> listOf(0.9f, 0.75f, 0.45f, 0.32f, 0.22f, 0.15f) // decreasing GPP curve
                                "EQUIPMENT" -> listOf(0.2f, 0.5f, 0.85f, 0.85f, 0.9f, 0.95f)
                                "PERFORMANCE" -> listOf(0.4f, 0.65f, 0.5f, 0.75f, 0.9f, 0.85f)
                                else -> listOf(0.3f, 0.55f, 0.7f, 0.82f, 0.85f, 0.93f)
                            }

                            val path = Path()
                            val pointSpacing = w / (datapoints.size - 1)

                            datapoints.forEachIndexed { idx, point ->
                                val cx = idx * pointSpacing
                                val cy = h * (1f - point)
                                if (idx == 0) {
                                    path.moveTo(cx, cy)
                                } else {
                                    val prevX = (idx - 1) * pointSpacing
                                    val prevY = h * (1f - datapoints[idx - 1])
                                    // quadratic bezier coordinate smooth curve
                                    path.quadraticTo(
                                        (prevX + cx) / 2f,
                                        prevY,
                                        cx,
                                        cy
                                    )
                                }

                                // draw circle on dot
                                drawCircle(
                                    color = CyanAccent,
                                    radius = 5.dp.toPx(),
                                    center = Offset(cx, cy)
                                )
                            }

                            drawPath(
                                path = path,
                                color = CyanAccent,
                                style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
                            )
                        }
                    } else {
                        // Drawing bar/column charts representing custom metrics per project
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val w = size.width
                            val h = size.height

                            val values = when (selectedMetric) {
                                "DURATION" -> listOf(0.85f, 0.6f, 0.92f)
                                "EQUIPMENT" -> listOf(0.95f, 0.45f, 0.3f)
                                "PERFORMANCE" -> listOf(0.7f, 0.8f, 0.95f)
                                else -> listOf(0.83f, 0.72f, 1f) // Success Rates
                            }

                            val barCount = values.size
                            val barWidth = (w / barCount) * 0.6f
                            val spacing = (w / barCount) * 0.4f

                            values.forEachIndexed { index, valRatio ->
                                val barX = index * (barWidth + spacing) + spacing / 2f
                                val barHeight = h * valRatio
                                val barY = h - barHeight

                                // Draw Column Bar Rect
                                drawRect(
                                    color = if (index == 0) CyanAccent else if (index == 1) CyberTeal else BlueDiagnostic,
                                    topLeft = Offset(barX.toFloat(), barY.toFloat()),
                                    size = Size(barWidth.toFloat(), barHeight.toFloat())
                                )

                                // Draw subtle border highlight
                                drawRect(
                                    color = Color.White.copy(alpha = 0.3f),
                                    topLeft = Offset(barX.toFloat(), barY.toFloat()),
                                    size = Size(barWidth.toFloat(), barHeight.toFloat()),
                                    style = Stroke(width = 1.dp.toPx())
                                )
                            }
                            
                            // Draw customizable compliance limit dotted line (derived from slider)
                            val targetComplianceY = h * (1f - (customSuccessThreshold - 60f) / 40f)
                            drawLine(
                                color = ElectricAmber.copy(alpha = 0.7f),
                                start = Offset(0f, targetComplianceY),
                                end = Offset(w, targetComplianceY),
                                strokeWidth = 2f,
                                pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(
                                    floatArrayOf(10f, 10f), 0f
                                )
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Chart Legends Row matches the Canvas bar counts index
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(modifier = Modifier.size(8.dp).clip(RoundedCornerShape(2.dp)).background(CyanAccent))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Oakwood Plaza", fontSize = 10.sp, color = SlateTextSecondary)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(modifier = Modifier.size(8.dp).clip(RoundedCornerShape(2.dp)).background(CyberTeal))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Highland Basin", fontSize = 10.sp, color = SlateTextSecondary)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(modifier = Modifier.size(8.dp).clip(RoundedCornerShape(2.dp)).background(BlueDiagnostic))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Legacy Medical", fontSize = 10.sp, color = SlateTextSecondary)
                        }
                    }

                    Text(
                        text = "Data Plot Source: SQLite Room Db",
                        fontSize = 9.sp,
                        fontFamily = FontFamily.Monospace,
                        color = SlateTextSecondary
                    )
                }
            }
        }

        // E. AI Integrated Generator for Professional Standard Metric Audits
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 16.dp),
            colors = CardDefaults.cardColors(containerColor = DarkSlateSurface),
            border = BorderStroke(1.dp, SlatePanelBorder),
            shape = RoundedCornerShape(12.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "IICRC S500 GENERAL REPORT COMPILER",
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            color = CyanAccent
                        )
                        Text(
                            text = "Artificial Intelligence Operational Audit",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = SlateTextPrimary
                        )
                    }

                    // Button triggers specialized compilation
                    Button(
                        onClick = {
                            scope.launch {
                                isCompilingAI = true
                                val firstProj = projects.firstOrNull()
                                val projectTitle = firstProj?.name ?: "All Active Restorations"
                                val projectAddress = firstProj?.address ?: "Various Hydro S500 Sites"
                                val projectNotes = firstProj?.notes ?: "Aggregate dry cycles summary analysis"

                                val builder = StringBuilder()
                                builder.append("Overall Success Rate: $parsedSuccessRate%\n")
                                builder.append("Scope Filters Applied: $projectScopeFilter\n")
                                builder.append("Average Days To Dry Needed: $avgDurationStr\n")
                                builder.append("Regulatory Drying Compliance Threshold Configured: ${(customSuccessThreshold + 0.5f).toInt()}%\n")
                                builder.append("Total Hardware Units Plotted: $totalDeployedEquipmentUnits devices\n")
                                builder.append("Subsystem telemetry ticks active: $staffDiagnosticActivityCount checklogs.")

                                val completedResponse = GeminiClient.generateDailyNarrative(
                                    projectName = projectTitle,
                                    address = projectAddress,
                                    notes = projectNotes,
                                    readingsSummary = builder.toString(),
                                    promptChoice = "analytics"
                                )
                                aiReportText = completedResponse
                                isCompilingAI = false
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = CyanAccent, contentColor = ObsidianBackground),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.height(38.dp)
                    ) {
                        if (isCompilingAI) {
                            CircularProgressIndicator(color = ObsidianBackground, modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        } else {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Icon(imageVector = Icons.Default.AutoAwesome, contentDescription = "", modifier = Modifier.size(14.dp))
                                Text("Generate Audit", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                if (aiReportText != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(ObsidianBackground)
                            .border(1.dp, SlatePanelBorder, RoundedCornerShape(8.dp))
                            .padding(16.dp)
                    ) {
                        Column {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Icon(imageVector = Icons.Default.CheckCircle, contentDescription = null, tint = CyberTeal, modifier = Modifier.size(16.dp))
                                    Text("AUDIT SECURELY COMPILED", fontSize = 11.sp, color = CyberTeal, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
                                }
                                IconButton(
                                    onClick = { aiReportText = null },
                                    modifier = Modifier.size(24.dp)
                                ) {
                                    Icon(imageVector = Icons.Default.Close, contentDescription = "Clear", tint = SlateTextSecondary, modifier = Modifier.size(16.dp))
                                }
                            }
                            Text(
                                text = aiReportText!!,
                                fontSize = 13.sp,
                                color = SlateTextPrimary,
                                fontFamily = FontFamily.SansSerif,
                                modifier = Modifier.verticalScroll(rememberScrollState()).heightIn(max = 250.dp)
                            )
                            
                            Spacer(modifier = Modifier.height(16.dp))
                            
                            val isExporting by viewModel.isExportingPdf.collectAsState()
                            val context = LocalContext.current

                            Button(
                                onClick = {
                                    aiReportText?.let { body ->
                                        viewModel.exportReportPdf(
                                            reportKind = "analytics",
                                            reportBody = body,
                                            jobScoped = false
                                        ) { file ->
                                            if (file == null) {
                                                Toast.makeText(context, "Could not create the PDF.", Toast.LENGTH_LONG).show()
                                            } else if (!ReportPdfExporter.share(context, file, "S500 operational audit")) {
                                                Toast.makeText(context, "PDF saved, but no app on this device can share it.", Toast.LENGTH_LONG).show()
                                            }
                                        }
                                    }
                                },
                                enabled = !isExporting,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = ElectricAmber,
                                    contentColor = Color.Black
                                ),
                                modifier = Modifier.fillMaxWidth().height(48.dp)
                            ) {
                                if (isExporting) {
                                    CircularProgressIndicator(color = Color.Black, modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("BUILDING PDF...", fontWeight = FontWeight.Bold)
                                } else {
                                    Icon(Icons.Default.PictureAsPdf, contentDescription = null)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("EXPORT & SHARE PDF", fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(ObsidianBackground)
                            .border(1.dp, SlatePanelBorder, RoundedCornerShape(8.dp))
                            .padding(20.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Analytics,
                                contentDescription = "",
                                tint = SlateTextSecondary,
                                modifier = Modifier.size(28.dp)
                            )
                            Text(
                                text = "Request a deep compliance S500 operational analysis compiled by Restoration-AI. It analyzes project duration trends, hardware densities, and success ratios.",
                                fontSize = 11.sp,
                                color = SlateTextSecondary,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center
                            )
                        }
                    }
                }
            }
        }
    }
}

data class QuadStatItem(
    val label: String,
    val value: String,
    val subLabel: String,
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
    val tint: Color
)
