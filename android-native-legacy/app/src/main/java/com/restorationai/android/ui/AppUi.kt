package com.restorationai.android.ui

import android.widget.Toast
import androidx.compose.animation.*
import androidx.compose.animation.core.spring
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.restorationai.android.data.AgentLogEntity
import com.restorationai.android.data.EventLogEntity
import com.restorationai.android.data.ProjectEntity
import com.restorationai.android.data.Psychrometrics
import com.restorationai.android.data.ReadingEntity
import com.restorationai.android.data.RoomEntity
import com.restorationai.android.data.ServiceAgentEntity
import com.restorationai.android.ui.theme.*
import com.restorationai.android.report.ReportPdfExporter
import kotlinx.coroutines.launch

// ==========================================================
// CUSTOM GLASSMORPHIC & BORDER CARDS
// ==========================================================

@Composable
fun GlassmorphicCard(
    modifier: Modifier = Modifier,
    horizontalAlignment: Alignment.Horizontal = Alignment.Start,
    borderIndicator: Color? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(DarkSlateSurface.copy(alpha = 0.85f))
            .border(1.dp, SlatePanelBorder, RoundedCornerShape(16.dp))
            .drawBehind {
                if (borderIndicator != null) {
                    // Thin neon accent indicator line on the left border of the card
                    drawLine(
                        color = borderIndicator,
                        start = Offset(4f, 15f),
                        end = Offset(4f, size.height - 15f),
                        strokeWidth = 8f
                    )
                }
            }
            .padding(16.dp)
    ) {
        Column(
            horizontalAlignment = horizontalAlignment,
            content = content
        )
    }
}

enum class NavigationDeck(val title: String, val icon: ImageVector) {
    JOBS("Restoration Jobs", Icons.Default.Business),
    CREWS("Crew Dispatch", Icons.Default.LocalShipping),
    FLEET("Equipment Fleet", Icons.Default.Inventory2),
    AR_MAPPING("Spatial Floor-Plans", Icons.Default.Layers),
    EVENT_STREAM("Real-Time Eventarc", Icons.Default.SyncAlt),
    ANALYTICS("Analytics & Reports", Icons.Default.Assessment),
    HARDWARE_PAIRING("IoT Hardware Pairing", Icons.Default.BluetoothConnected),
    GEMINI_API("AI Documentation Desk", Icons.Default.AutoAwesome),
    MONITOR_AGENTS("Service Monitors", Icons.Default.MonitorHeart)
}

// ==========================================================
// RESPONSIVE APP SHELL MAIN VIEW COUPLER
// ==========================================================

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RestorationAppMainView(viewModel: AppViewModel) {
    val configuration = LocalConfiguration.current
    val isTabletLayout = configuration.screenWidthDp >= 850
    val scope = rememberCoroutineScope()

    val projects by viewModel.projectsList.collectAsStateWithLifecycle()
    val activeProject by viewModel.activeProject.collectAsStateWithLifecycle()

    var activeScreen by remember { mutableStateOf(NavigationDeck.JOBS) }
    var mobileDrawerOpen by remember { mutableStateOf(false) }
    var showProjectIntakeDialog by remember { mutableStateOf(false) }

    // Sidebar overlay toggle for medium viewports
    var projectsSidebarVisible by remember { mutableStateOf(true) }

    val drawerState = remember { mutableStateOf(false) } // handles animations

    Scaffold(
        topBar = {
            if (!isTabletLayout) {
                // Highly polished glassmorphic TopBar for mobile layout in Bold Typography theme
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .background(DarkSlateSurface.copy(alpha = 0.8f))
                        .border(
                            width = (0.5).dp,
                            color = SlatePanelBorder,
                            shape = RoundedCornerShape(0.dp)
                        )
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = { mobileDrawerOpen = !mobileDrawerOpen },
                                modifier = Modifier.testTag("hamburger_nav_trigger")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Menu,
                                    contentDescription = "Menu Navigation Toggle",
                                    tint = CyanAccent
                                )
                            }
                            Spacer(modifier = Modifier.width(4.dp))
                            Column {
                                Text(
                                    text = "OPERATIONAL INTEL",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = CyanAccent,
                                    fontSize = 10.sp,
                                    letterSpacing = 1.5.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "RESTORATION-AI",
                                    style = MaterialTheme.typography.displayMedium,
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Black,
                                    color = Color.White
                                )
                            }
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            // "LIVE" Pulse Badge
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(CyanAccent.copy(alpha = 0.1f))
                                    .border(0.5.dp, CyanAccent.copy(alpha = 0.2f), RoundedCornerShape(12.dp))
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(6.dp)
                                            .clip(CircleShape)
                                            .background(CyanAccent)
                                    )
                                    Text(
                                        text = "LIVE",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = CyanAccent,
                                        fontSize = 10.sp
                                    )
                                }
                            }

                            IconButton(onClick = { showProjectIntakeDialog = true }) {
                                Icon(
                                    imageVector = Icons.Default.Add,
                                    contentDescription = "Register Intake Project",
                                    tint = ElectricAmber
                                )
                            }
                        }
                    }
                }
            }
        },
        bottomBar = {
            // Respect safe navigation bar insets
        }
    ) { innerPadding ->

        // Mobile drawer overlay slide in container
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(ObsidianBackground)
        ) {
            Row(modifier = Modifier.fillMaxSize()) {
                // Side Navigation Rail + Project Select Drawer for TABLETS
                if (isTabletLayout) {
                    // Left persistent navbar
                    Column(
                        modifier = Modifier
                            .width(220.dp)
                            .fillMaxHeight()
                            .background(DarkSlateSurface)
                            .border(width = 1.dp, color = SlatePanelBorder)
                            .padding(top = 24.dp, bottom = 12.dp, start = 8.dp, end = 8.dp),
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            // Branded header
                            Column(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 12.dp)
                            ) {
                                Text(
                                    text = "OPERATIONAL INTEL",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = CyanAccent,
                                    fontSize = 11.sp,
                                    letterSpacing = 1.5.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Row(
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.WaterDamage,
                                        contentDescription = "Restoration Logo",
                                        tint = Color.White,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "RESTORE-AI",
                                        style = MaterialTheme.typography.titleLarge,
                                        fontWeight = FontWeight.Black,
                                        color = Color.White
                                    )
                                }
                            }

                            Divider(color = SlatePanelBorder, thickness = (0.5).dp, modifier = Modifier.padding(bottom = 16.dp))

                            // Custom interactive nav list
                            NavigationDeck.values().forEach { deck ->
                                val isSelected = activeScreen == deck
                                Button(
                                    onClick = { activeScreen = deck },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = if (isSelected) CyanAccent.copy(alpha = 0.15f) else Color.Transparent,
                                        contentColor = if (isSelected) CyanAccent else SlateTextSecondary
                                    ),
                                    shape = RoundedCornerShape(8.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 4.dp),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = deck.icon,
                                            contentDescription = deck.title,
                                            modifier = Modifier.size(20.dp)
                                        )
                                        Spacer(modifier = Modifier.width(12.dp))
                                        Text(
                                            text = deck.title,
                                            fontSize = 13.sp,
                                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }

                        // Bottom Profile Badge section
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(ObsidianBackground.copy(alpha = 0.5f))
                                .border(1.dp, SlatePanelBorder, RoundedCornerShape(12.dp))
                                .padding(8.dp)
                        ) {
                            Text(text = "OPERATOR PORTAL", fontSize = 10.sp, color = SlateTextSecondary, fontWeight = FontWeight.Bold)
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(text = "merrillalex500@gmail.com", fontSize = 11.sp, color = CyanAccent, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }

                    // Project Drawer sidebar list for Tablets (Width-collapsed toggled via floating trigger)
                    AnimatedVisibility(
                        visible = projectsSidebarVisible,
                        enter = slideInHorizontally() + fadeIn(),
                        exit = slideOutHorizontally() + fadeOut()
                    ) {
                        Column(
                            modifier = Modifier
                                .width(240.dp)
                                .fillMaxHeight()
                                .background(ObsidianBackground)
                                .border(width = (0.5).dp, color = SlatePanelBorder)
                                .padding(12.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "INCIDENTS REGISTRY",
                                    fontSize = 11.sp,
                                    color = SlateTextSecondary,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 1.sp
                                )
                                IconButton(
                                    onClick = { showProjectIntakeDialog = true },
                                    modifier = Modifier.size(24.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Add,
                                        contentDescription = "New Job Registry",
                                        tint = CyanAccent,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(12.dp))

                            LazyColumn(
                                modifier = Modifier.fillMaxHeight(),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                items(projects) { proj ->
                                    val isSelected = activeProject?.id == proj.id
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(if (isSelected) DarkSlateSurface else Color.Transparent)
                                            .border(
                                                width = 1.dp,
                                                color = if (isSelected) CyanAccent.copy(alpha = 0.5f) else Color.Transparent,
                                                shape = RoundedCornerShape(8.dp)
                                            )
                                            .clickable { viewModel.selectProject(proj) }
                                            .padding(10.dp)
                                    ) {
                                        Column {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(8.dp)
                                                        .clip(CircleShape)
                                                        .background(if (proj.status == "Active") ElectricAmber else CyberTeal)
                                                )
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text(
                                                    text = proj.name,
                                                    fontSize = 13.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = if (isSelected) CyanAccent else SlateTextPrimary,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            Spacer(modifier = Modifier.height(4.dp))
                                            Text(
                                                text = proj.address,
                                                fontSize = 11.sp,
                                                color = SlateTextSecondary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Primary Platform Workbench Dashboard
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .background(ObsidianBackground)
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    Column(modifier = Modifier.fillMaxSize()) {
                        // Tablet Header Row with dynamic project sidebar controls
                        if (isTabletLayout) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(onClick = { projectsSidebarVisible = !projectsSidebarVisible }) {
                                        Icon(
                                            imageVector = if (projectsSidebarVisible) Icons.Default.ChevronLeft else Icons.Default.ViewSidebar,
                                            contentDescription = "Collision Registry View Toggle",
                                            tint = CyanAccent
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = activeProject?.name ?: "Select Water loss Incident Node",
                                        fontSize = 18.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = SlateTextPrimary
                                    )
                                }

                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    // Status Badge representing incident classification
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(
                                                if (activeProject?.status == "Active") ElectricAmber.copy(alpha = 0.15f)
                                                else CyberTeal.copy(alpha = 0.15f)
                                            )
                                            .border(
                                                1.dp,
                                                if (activeProject?.status == "Active") ElectricAmber else CyberTeal,
                                                RoundedCornerShape(12.dp)
                                            )
                                            .padding(horizontal = 12.dp, vertical = 4.dp)
                                    ) {
                                        Text(
                                            text = activeProject?.status?.uppercase() ?: "PENDING",
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = if (activeProject?.status == "Active") ElectricAmber else CyberTeal
                                        )
                                    }
                                }
                            }
                        }

                        // Display active workspace screen with graceful animated slide transitions
                        Box(modifier = Modifier.weight(1f)) {
                            when (activeScreen) {
                                NavigationDeck.JOBS -> RestorationJobsScreen(viewModel)
                                NavigationDeck.CREWS -> CrewDispatchScreen(viewModel)
                                NavigationDeck.FLEET -> FleetScreen(viewModel)
                                NavigationDeck.AR_MAPPING -> ArFloorplanMappingScreen(viewModel)
                                NavigationDeck.EVENT_STREAM -> EventarcRoutingLogsScreen(viewModel)
                                NavigationDeck.ANALYTICS -> AnalyticsScreen(viewModel)
                                NavigationDeck.HARDWARE_PAIRING -> HardwarePairingScreen()
                                NavigationDeck.GEMINI_API -> GeminiAIPortalScreen(viewModel)
                                NavigationDeck.MONITOR_AGENTS -> AdminServiceAgentsScreen(viewModel)
                            }
                        }
                    }
                }
            }

            // Mobile Layout Navigation Drawer overlay slide panel
            if (!isTabletLayout && mobileDrawerOpen) {
                // Semitransparent scrim back-board click toggles drawer closed
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.6f))
                        .clickable { mobileDrawerOpen = false }
                )

                // The drawer container
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .width(280.dp)
                        .background(DarkSlateSurface)
                        .border(width = 1.dp, color = SlatePanelBorder)
                        .clickable(enabled = false) {} // block click propagation
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(20.dp),
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Default.WaterDamage,
                                        contentDescription = "App Logo",
                                        tint = CyanAccent,
                                        modifier = Modifier.size(24.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "RESTORATION-AI",
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = CyanAccent,
                                        letterSpacing = 1.sp
                                    )
                                }
                                IconButton(onClick = { mobileDrawerOpen = false }) {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = "Close Drawer",
                                        tint = SlateTextSecondary
                                    )
                                }
                            }

                            Divider(color = SlatePanelBorder, thickness = 1.dp, modifier = Modifier.padding(vertical = 12.dp))

                            Text(
                                text = "SYSTEM SOLUTIONS",
                                fontSize = 10.sp,
                                color = SlateTextSecondary,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(bottom = 8.dp)
                            )

                            NavigationDeck.values().forEach { deck ->
                                val isSelected = activeScreen == deck
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(if (isSelected) CyanAccent.copy(alpha = 0.15f) else Color.Transparent)
                                        .clickable {
                                            activeScreen = deck
                                            mobileDrawerOpen = false
                                        }
                                        .padding(12.dp)
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            imageVector = deck.icon,
                                            contentDescription = deck.title,
                                            tint = if (isSelected) CyanAccent else SlateTextSecondary,
                                            modifier = Modifier.size(20.dp)
                                        )
                                        Spacer(modifier = Modifier.width(12.dp))
                                        Text(
                                            text = deck.title,
                                            fontSize = 13.sp,
                                            color = if (isSelected) CyanAccent else SlateTextPrimary,
                                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal
                                        )
                                    }
                                }
                            }

                            Divider(color = SlatePanelBorder, thickness = 1.dp, modifier = Modifier.padding(vertical = 12.dp))

                            Text(
                                text = "ACTIVE REGISTRY",
                                fontSize = 10.sp,
                                color = SlateTextSecondary,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(bottom = 8.dp)
                            )

                            // Mobile Project selector inside burger drawer!
                            LazyColumn(
                                modifier = Modifier.height(180.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                items(projects) { proj ->
                                    val isSelected = activeProject?.id == proj.id
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(if (isSelected) ObsidianBackground else Color.Transparent)
                                            .border(
                                                1.dp,
                                                if (isSelected) CyanAccent.copy(alpha = 0.4f) else Color.Transparent,
                                                RoundedCornerShape(6.dp)
                                            )
                                            .clickable {
                                                viewModel.selectProject(proj)
                                                mobileDrawerOpen = false
                                            }
                                            .padding(8.dp)
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Box(
                                                modifier = Modifier
                                                    .size(6.dp)
                                                    .clip(CircleShape)
                                                    .background(if (proj.status == "Active") ElectricAmber else CyberTeal)
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = proj.name,
                                                fontSize = 12.sp,
                                                color = if (isSelected) CyanAccent else SlateTextPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // Bottom badge inside hamburger drawer
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(ObsidianBackground)
                                .padding(8.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(CyberTeal)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(text = "Node System Active", fontSize = 10.sp, color = CyberTeal)
                            }
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(text = "merrillalex500@gmail.com", fontSize = 9.sp, color = SlateTextSecondary)
                        }
                    }
                }
            }
        }
    }

    // Dynamic intake registration dialog
    if (showProjectIntakeDialog) {
        ProjectIntakeDialog(
            onDismiss = { showProjectIntakeDialog = false },
            onConfirm = { name, notes, lat, lng ->
                viewModel.createProject(name, notes, lat, lng)
                showProjectIntakeDialog = false
            }
        )
    }
}

// ==========================================================
// 1. DASHBOARD & PSYCHROMETRIC LOGS SCREEN
// ==========================================================

@Composable
fun PsychrometricDashboardScreen(viewModel: AppViewModel) {
    val activeProject by viewModel.activeProject.collectAsStateWithLifecycle()
    val readings by viewModel.readingsList.collectAsStateWithLifecycle()

    var showAddReadingDialog by remember { mutableStateOf(false) }

    // Grain depression state inputs for local physical calculator widget on the side
    var calcTemp by remember { mutableStateOf("80") }
    var calcRh by remember { mutableStateOf("70") }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("dashboard_root"),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Upper telemetry overview: Critical Telemetry Hero Card in Bold Typography style
        item {
            val avgGpp = if (readings.isEmpty()) 72.4 else readings.map { it.gpp }.average()
            val avgTemp = if (readings.isEmpty()) 84.2 else readings.map { it.temperatureF }.average()
            val avgDp = if (readings.isEmpty()) 52.0 else readings.map { it.dewPointF }.average()

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(
                        Brush.linearGradient(
                            colors = listOf(Color(0xFF0F172A), Color(0xFF020617))
                        )
                    )
                    .border(1.dp, SlatePanelBorder, RoundedCornerShape(24.dp))
                    .padding(20.dp)
            ) {
                // Ambient Background Glow in Top Right
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .size(120.dp)
                        .background(
                            Brush.radialGradient(
                                colors = listOf(CyanAccent.copy(alpha = 0.15f), Color.Transparent),
                                radius = 180f
                            )
                        )
                )

                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(Color.White.copy(alpha = 0.05f))
                                .border(0.5.dp, Color.White.copy(alpha = 0.1f), RoundedCornerShape(6.dp))
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = "TARGET: DRYING GOAL",
                                style = MaterialTheme.typography.labelMedium,
                                color = SlateTextSecondary,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        Text(
                            text = "#PROJECT-${activeProject?.id?.toString()?.takeLast(4) ?: "4402"}",
                            style = MaterialTheme.typography.labelMedium,
                            color = CyanAccent,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    Row(
                        verticalAlignment = Alignment.Bottom
                    ) {
                        Text(
                            text = String.format("%.1f", avgGpp),
                            style = MaterialTheme.typography.displayLarge,
                            color = Color.White
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "GPP",
                            style = MaterialTheme.typography.titleLarge,
                            color = SlateTextSecondary,
                            modifier = Modifier.padding(bottom = 6.dp)
                        )
                    }

                    Text(
                        text = "Psychrometric Vapor Pressure / Grains Per Pound",
                        style = MaterialTheme.typography.labelMedium,
                        color = SlateTextSecondary,
                        fontSize = 10.sp,
                        letterSpacing = 0.5.sp
                    )

                    Spacer(modifier = Modifier.height(20.dp))

                    // Visual Waveform (Simulation) from design template
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .padding(horizontal = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.Bottom
                    ) {
                        val barHeights = listOf(0.4f, 0.6f, 0.8f, 1.0f, 0.7f, 0.5f, 0.3f, 0.45f, 0.65f, 0.55f, 0.4f, 0.25f)
                        barHeights.forEachIndexed { idx, height ->
                            val isAccent = idx in 2..4
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight(height)
                                    .clip(RoundedCornerShape(topStart = 2.dp, topEnd = 2.dp))
                                    .background(
                                        if (isAccent) CyanAccent.copy(alpha = 0.8f) else Color(0xFF1E293B).copy(alpha = 0.4f)
                                    )
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(20.dp))
                    Divider(color = Color.White.copy(alpha = 0.05f), thickness = 0.5.dp)
                    Spacer(modifier = Modifier.height(14.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text(
                                text = "AVERAGE TEMP",
                                style = MaterialTheme.typography.labelMedium,
                                color = SlateTextSecondary,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "${String.format("%.1f", avgTemp)}°F",
                                style = MaterialTheme.typography.titleMedium,
                                color = Color.White,
                                fontFamily = FontFamily.Monospace
                            )
                        }

                        Column {
                            Text(
                                text = "AVERAGE DEW POINT",
                                style = MaterialTheme.typography.labelMedium,
                                color = SlateTextSecondary,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "${String.format("%.1f", avgDp)}°F",
                                style = MaterialTheme.typography.titleMedium,
                                color = Color.White,
                                fontFamily = FontFamily.Monospace
                            )
                        }

                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = "STATUS",
                                style = MaterialTheme.typography.labelMedium,
                                color = SlateTextSecondary,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = if (avgGpp > 55.0) "DESICCATE" else "HEALTHY",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (avgGpp > 55.0) ElectricAmber else CyberTeal,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }

        // Project Notes card
        item {
            GlassmorphicCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("project_notes_card")
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(imageVector = Icons.Default.Info, contentDescription = null, tint = CyanAccent, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(text = "FIELD WORK PROTOCOLS & SITE INTENT", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    }

                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(CyanAccent.copy(alpha = 0.15f))
                            .padding(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Text(text = "GEOLOCATED ADDRESS", fontSize = 9.sp, color = CyanAccent, fontWeight = FontWeight.Bold)
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                
                Text(
                    text = activeProject?.address ?: "Pending GPS Coordinates lookup",
                    fontSize = 12.sp,
                    color = CyanAccent,
                    fontWeight = FontWeight.Medium
                )
                Spacer(modifier = Modifier.height(8.dp))

                Text(
                    text = activeProject?.notes ?: "No technician field description available yet.",
                    fontSize = 12.sp,
                    color = SlateTextSecondary,
                    lineHeight = 17.sp
                )
            }
        }

        // Psychrometric interactive calculator & grain depression ledger widget
        item {
            GlassmorphicCard(
                modifier = Modifier.fillMaxWidth(),
                borderIndicator = MarineCyan
            ) {
                Text(
                    text = "PSYCHROMETRIC MOISTURE ANALYZER WIDGET",
                    fontSize = 11.sp,
                    color = SlateTextSecondary,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(10.dp))
                
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(text = "Air Temp (°F)", fontSize = 11.sp, color = SlateTextSecondary)
                        Spacer(modifier = Modifier.height(4.dp))
                        OutlinedTextField(
                            value = calcTemp,
                            onValueChange = { calcTemp = it },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = CyanAccent,
                                unfocusedBorderColor = SlatePanelBorder,
                                focusedTextColor = SlateTextPrimary,
                                unfocusedTextColor = SlateTextPrimary
                            ),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Text(text = "Relative Humidity (%)", fontSize = 11.sp, color = SlateTextSecondary)
                        Spacer(modifier = Modifier.height(4.dp))
                        OutlinedTextField(
                            value = calcRh,
                            onValueChange = { calcRh = it },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = CyanAccent,
                                unfocusedBorderColor = SlatePanelBorder,
                                focusedTextColor = SlateTextPrimary,
                                unfocusedTextColor = SlateTextPrimary
                            ),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Real-time calculations display
                val tVal = calcTemp.toDoubleOrNull() ?: 80.0
                val rhVal = calcRh.toDoubleOrNull() ?: 60.0
                val computedGpp = Psychrometrics.calculateGPP(tVal, rhVal)
                val computedDp = Psychrometrics.calculateDewPointF(tVal, rhVal)
                val computedVp = Psychrometrics.calculateVaporPressure(tVal, rhVal)

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(ObsidianBackground)
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(text = "GRAINS (GPP)", fontSize = 10.sp, color = SlateTextSecondary)
                        Text(text = "${String.format("%.1f", computedGpp)} gr/lb", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = CyanAccent)
                    }
                    Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(text = "DEW POINT", fontSize = 10.sp, color = SlateTextSecondary)
                        Text(text = "${String.format("%.1f", computedDp)}°F", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = ElectricAmber)
                    }
                    Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(text = "VAPOR PRESSURE", fontSize = 10.sp, color = SlateTextSecondary)
                        Text(text = "${String.format("%.3f", computedVp)} inHg", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = CyberTeal)
                    }
                }
                
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = Psychrometrics.getDryingRecommendation(tVal, rhVal, false),
                    fontSize = 11.sp,
                    color = SlateTextSecondary,
                    lineHeight = 15.sp
                )
            }
        }

        // Equipment Load & Power Calculator
        item {
            var airMovers by remember { mutableStateOf("0") }
            var lgrs by remember { mutableStateOf("0") }
            var availableAmps by remember { mutableStateOf("15") }

            val totalAirMoverAmps = (airMovers.toIntOrNull() ?: 0) * 2.5
            val totalLgrAmps = (lgrs.toIntOrNull() ?: 0) * 6.5
            val totalAmps = totalAirMoverAmps + totalLgrAmps
            val maxAmps = availableAmps.toDoubleOrNull() ?: 15.0

            GlassmorphicCard(
                modifier = Modifier.fillMaxWidth(),
                borderIndicator = ElectricAmber
            ) {
                Text(
                    text = "EQUIPMENT LOAD & POWER CALCULATOR",
                    fontSize = 11.sp,
                    color = SlateTextSecondary,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(text = "Air Movers (2.5A)", fontSize = 10.sp, color = SlateTextSecondary)
                        Spacer(modifier = Modifier.height(4.dp))
                        OutlinedTextField(
                            value = airMovers,
                            onValueChange = { airMovers = it },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = ElectricAmber,
                                unfocusedBorderColor = SlatePanelBorder,
                                focusedTextColor = SlateTextPrimary,
                                unfocusedTextColor = SlateTextPrimary
                            ),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.fillMaxWidth(),
                            textStyle = LocalTextStyle.current.copy(fontSize = 13.sp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(text = "LGRs (6.5A)", fontSize = 10.sp, color = SlateTextSecondary)
                        Spacer(modifier = Modifier.height(4.dp))
                        OutlinedTextField(
                            value = lgrs,
                            onValueChange = { lgrs = it },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = ElectricAmber,
                                unfocusedBorderColor = SlatePanelBorder,
                                focusedTextColor = SlateTextPrimary,
                                unfocusedTextColor = SlateTextPrimary
                            ),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.fillMaxWidth(),
                            textStyle = LocalTextStyle.current.copy(fontSize = 13.sp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(text = "Circuit Amps", fontSize = 10.sp, color = SlateTextSecondary)
                        Spacer(modifier = Modifier.height(4.dp))
                        OutlinedTextField(
                            value = availableAmps,
                            onValueChange = { availableAmps = it },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = ElectricAmber,
                                unfocusedBorderColor = SlatePanelBorder,
                                focusedTextColor = SlateTextPrimary,
                                unfocusedTextColor = SlateTextPrimary
                            ),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.fillMaxWidth(),
                            textStyle = LocalTextStyle.current.copy(fontSize = 13.sp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                val safeLoadAmps = maxAmps * 0.8
                val usagePercentage = if (safeLoadAmps > 0) ((totalAmps / safeLoadAmps) * 100).toInt() else 100
                val isOverloaded = totalAmps > safeLoadAmps

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (isOverloaded) RedAlert.copy(alpha = 0.15f) else CyberTeal.copy(alpha = 0.15f))
                        .border(1.dp, if (isOverloaded) RedAlert else CyberTeal, RoundedCornerShape(8.dp))
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "TOTAL DRAW / SAFE LOAD (80%)",
                            fontSize = 10.sp,
                            color = SlateTextSecondary,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "${totalAmps}A / ${safeLoadAmps}A",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (isOverloaded) RedAlert else CyberTeal
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = "CAPACITY",
                            fontSize = 10.sp,
                            color = SlateTextSecondary,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "${usagePercentage}%",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (isOverloaded) RedAlert else CyberTeal
                        )
                    }
                }
                
                if (isOverloaded) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "WARNING: EXCEEDS 80% CONTINUOUS LOAD LIMIT. ADD ADDITIONAL CIRCUIT OR REDUCE EQUIPMENT.",
                        fontSize = 10.sp,
                        color = RedAlert,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // Interactive Readings list container
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(DarkSlateSurface)
                    .border(1.dp, SlatePanelBorder, RoundedCornerShape(16.dp))
                    .padding(16.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(text = "INCIDENT READINGS LOG RECORD", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = SlateTextPrimary)
                        Text(text = "Daily psychrometric parameters tracking sheet", fontSize = 10.sp, color = SlateTextSecondary)
                    }
                    Button(
                        onClick = { showAddReadingDialog = true },
                        colors = ButtonDefaults.buttonColors(containerColor = CyanAccent),
                        shape = RoundedCornerShape(8.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(imageVector = Icons.Default.Add, contentDescription = null, tint = ObsidianBackground, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(text = "Log Reading", fontSize = 12.sp, color = ObsidianBackground)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                if (readings.isEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(imageVector = Icons.Default.CloudQueue, contentDescription = null, tint = SlateTextSecondary, modifier = Modifier.size(36.dp))
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(text = "No readings logged yet.", fontSize = 12.sp, color = SlateTextSecondary)
                        Text(text = "Tap 'Log Reading' to file the first moisture telemetry frame.", fontSize = 11.sp, color = SlateTextSecondary)
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        readings.forEach { reading ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(ObsidianBackground)
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                    // Colored icon badge base on types
                                    Box(
                                        modifier = Modifier
                                            .size(32.dp)
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(
                                                when (reading.type) {
                                                    "Ambient" -> BlueDiagnostic.copy(alpha = 0.15f)
                                                    "Inlet" -> ElectricAmber.copy(alpha = 0.15f)
                                                    "Outlet" -> CyberTeal.copy(alpha = 0.15f)
                                                    else -> CyanAccent.copy(alpha = 0.15f)
                                                }
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = reading.type.take(1).uppercase(),
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 12.sp,
                                            color = when (reading.type) {
                                                "Ambient" -> BlueDiagnostic
                                                "Inlet" -> ElectricAmber
                                                "Outlet" -> CyberTeal
                                                else -> CyanAccent
                                            }
                                        )
                                    }
                                    
                                    Spacer(modifier = Modifier.width(10.dp))

                                    Column {
                                        Text(text = reading.areaName, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = SlateTextPrimary)
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                text = "${reading.type} | Temp: ${reading.temperatureF}°F | RH: ${reading.relativeHumidity}%",
                                                fontSize = 11.sp,
                                                color = SlateTextSecondary
                                            )
                                        }
                                    }
                                }

                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Column(horizontalAlignment = Alignment.End) {
                                        Text(text = "${String.format("%.1f", reading.gpp)} GPP", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = CyanAccent)
                                        Text(text = "DP: ${String.format("%.1f", reading.dewPointF)}°F", fontSize = 10.sp, color = SlateTextSecondary)
                                    }
                                    Spacer(modifier = Modifier.width(8.dp))
                                    IconButton(
                                        onClick = { viewModel.deleteReading(reading.id) },
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Icon(imageVector = Icons.Default.Delete, contentDescription = "Delete readings", tint = RedAlert, modifier = Modifier.size(16.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddReadingDialog) {
        AddReadingDialog(
            onDismiss = { showAddReadingDialog = false },
            onConfirm = { type, name, temp, rh ->
                viewModel.addReading(type, name, temp, rh)
                showAddReadingDialog = false
            }
        )
    }
}

// ==========================================================
// 2. AR SPATIAL FLOOR-PLAN DESIGN SCREEN
// ==========================================================

@Composable
fun ArFloorplanMappingScreen(viewModel: AppViewModel) {
    val rooms by viewModel.roomsList.collectAsStateWithLifecycle()
    val selectedRoom by viewModel.selectedRoom.collectAsStateWithLifecycle()

    var showAddRoomDialog by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .testTag("floorplan_root")
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Selection Tab header
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(DarkSlateSurface)
                .border(1.dp, SlatePanelBorder, RoundedCornerShape(16.dp))
                .padding(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(text = "AUGMENTED ROOM ENCLOSURES", fontWeight = FontWeight.Bold, color = SlateTextPrimary, fontSize = 13.sp)
                Button(
                    onClick = { showAddRoomDialog = true },
                    colors = ButtonDefaults.buttonColors(containerColor = CyanAccent),
                    shape = RoundedCornerShape(8.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(imageVector = Icons.Default.AspectRatio, contentDescription = null, tint = ObsidianBackground, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(text = "Spawn Room Enclosure", fontSize = 11.sp, color = ObsidianBackground)
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Scrollable tabs of rooms
            if (rooms.isEmpty()) {
                Text(
                    text = "No spatial fields mapped yet. Spawn an enclosure to start mapping grids.",
                    fontSize = 11.sp,
                    color = SlateTextSecondary,
                    modifier = Modifier.padding(8.dp)
                )
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    rooms.forEach { room ->
                        val isSelected = selectedRoom?.id == room.id
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (isSelected) CyanAccent.copy(alpha = 0.15f) else ObsidianBackground)
                                .border(
                                    1.dp,
                                    if (isSelected) CyanAccent else SlatePanelBorder,
                                    RoundedCornerShape(8.dp)
                                )
                                .clickable { viewModel.selectRoom(room) }
                                .padding(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Text(
                                text = room.name,
                                fontSize = 12.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                color = if (isSelected) CyanAccent else SlateTextPrimary
                            )
                        }
                    }
                }
            }
        }

        // Active FloorPlan Mapping 2D Canvas layout grid
        if (selectedRoom != null) {
            val room = selectedRoom!!
            
            // Map our grid boundaries
            val activeGridCells = remember(room.gridStatusString) {
                val map = mutableMapOf<Pair<Int, Int>, String>()
                if (room.gridStatusString.isNotEmpty()) {
                    room.gridStatusString.split(";").forEach { item ->
                        if (item.contains(":")) {
                            val parts = item.split(":")
                            val coords = parts[0].split(",")
                            if (coords.size == 2) {
                                val x = coords[0].toIntOrNull() ?: 0
                                val y = coords[1].toIntOrNull() ?: 0
                                map[Pair(x, y)] = parts[1]
                            }
                        }
                    }
                }
                map
            }

            // Calculations based on dimensions bounds
            // Represent grid with scalable tiles depending on sizes. Let's make it a fixed 7x7 grid mapping spatial dimensions.
            val cols = 7
            val rows = 6

            GlassmorphicCard(
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "${room.name.uppercase()} ENCLOSURE FIELD GRID",
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            color = SlateTextPrimary
                        )
                        Text(
                            text = "Floor Material: ${room.floorMaterial} | Boundary: ${room.widthFt}ft x ${room.heightFt}ft",
                            fontSize = 10.sp,
                            color = SlateTextSecondary
                        )
                    }

                    // Delete Room trigger
                    IconButton(onClick = { viewModel.deleteRoom(room.id) }) {
                        Icon(imageVector = Icons.Default.Delete, contentDescription = "Delete Enclosure", tint = RedAlert)
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Interactive 2D Map canvas segment
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(ObsidianBackground)
                        .border(1.dp, SlatePanelBorder, RoundedCornerShape(8.dp))
                        .padding(12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        for (r in 0 until rows) {
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                for (c in 0 until cols) {
                                    val status = activeGridCells[Pair(c, r)]
                                    
                                    Box(
                                        modifier = Modifier
                                            .size(38.dp)
                                            .clip(RoundedCornerShape(4.dp))
                                            .background(
                                                when (status) {
                                                    "WET" -> ElectricAmber.copy(alpha = 0.8f)
                                                    "DRY" -> CyberTeal.copy(alpha = 0.8f)
                                                    else -> DarkSlateSurface
                                                }
                                            )
                                            .border(
                                                width = 0.5.dp,
                                                color = if (status != null) Color.Transparent else SlatePanelBorder,
                                                shape = RoundedCornerShape(4.dp)
                                            )
                                            .clickable { viewModel.toggleRoomGridSquare(c, r) },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = "$c,$r",
                                            fontSize = 9.sp,
                                            fontWeight = FontWeight.Light,
                                            color = if (status != null) ObsidianBackground else SlateTextSecondary.copy(alpha = 0.4f)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Metadata stats panel
                val wCount = activeGridCells.values.count { it == "WET" }
                val dCount = activeGridCells.values.count { it == "DRY" }
                val totalSectors = cols * rows
                val wetPercent = (wCount.toFloat() / totalSectors * 100).toInt()

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .background(ObsidianBackground)
                            .padding(8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(text = "WET TILES", fontSize = 10.sp, color = SlateTextSecondary)
                        Text(text = "$wCount", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = ElectricAmber)
                    }

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .background(ObsidianBackground)
                            .padding(8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(text = "DRIFIED TILES", fontSize = 10.sp, color = SlateTextSecondary)
                        Text(text = "$dCount", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = CyberTeal)
                    }

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .background(ObsidianBackground)
                            .padding(8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(text = "SATURATION RATIO", fontSize = 10.sp, color = SlateTextSecondary)
                        Text(text = "$wetPercent%", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = if (wetPercent > 40) ElectricAmber else CyberTeal)
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(imageVector = Icons.Default.Help, contentDescription = null, tint = CyanAccent, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "Pro Tip: Tap cells to toggle states. [Dry ⇄ Wet ⇄ Empty]. Keeps field records highly augmented.",
                        fontSize = 11.sp,
                        color = SlateTextSecondary
                    )
                }
            }
        } else {
            GlassmorphicCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(imageVector = Icons.Default.SquareFoot, contentDescription = null, tint = SlateTextSecondary, modifier = Modifier.size(42.dp))
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(text = "No Room Mapped Space Selected", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    Text(text = "Select a room enclosure card or spawn a new one to unlock the grid designer.", fontSize = 11.sp, color = SlateTextSecondary, textAlign = TextAlign.Center)
                }
            }
        }
    }

    if (showAddRoomDialog) {
        AddRoomDialog(
            onDismiss = { showAddRoomDialog = false },
            onConfirm = { name, w, h, mat ->
                viewModel.addRoom(name, w, h, mat)
                showAddRoomDialog = false
            }
        )
    }
}

// ==========================================================
// 3. EVENTLOG / DECOUPLED EVENTARC ROUTING LOGS SCREEN
// ==========================================================

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EventarcRoutingLogsScreen(viewModel: AppViewModel) {
    val events by viewModel.eventLogsList.collectAsStateWithLifecycle()
    val context = LocalContext.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .testTag("event_screen_root"),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Eventarc info header
        GlassmorphicCard(
            modifier = Modifier.fillMaxWidth(),
            borderIndicator = MarineCyan
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "EVENTARC ROUTING GCP PUBSUB CONSOLE",
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp,
                    color = SlateTextPrimary
                )
                Button(
                    onClick = { viewModel.clearSysLogs() },
                    colors = ButtonDefaults.buttonColors(containerColor = RedAlert.copy(alpha = 0.2f), contentColor = RedAlert),
                    shape = RoundedCornerShape(8.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                ) {
                    Text(text = "Clear Broadcasts", fontSize = 11.sp)
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Restoration-AI handles decoupled communication events over an asynchronous Eventarc bus. System administrators can monitor persistent hooks mapping compliance states, IoT sensor changes, and billing audits.",
                fontSize = 11.sp,
                color = SlateTextSecondary,
                lineHeight = 16.sp
            )
        }

        var isOfflineMode by remember { mutableStateOf(false) }

        // Offline Sync / Basement Mode Toggle
        GlassmorphicCard(
            modifier = Modifier.fillMaxWidth(),
            borderIndicator = if (isOfflineMode) ElectricAmber else CyberTeal
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "BASEMENT MODE (OFFLINE SYNC)",
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        color = SlateTextPrimary
                    )
                    Text(
                        text = if (isOfflineMode) "Caching telemetry locally. Network disabled." else "Real-time sync active to GCP Eventarc.",
                        fontSize = 11.sp,
                        color = SlateTextSecondary
                    )
                }
                Switch(
                    checked = isOfflineMode,
                    onCheckedChange = { isOfflineMode = it },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = ElectricAmber,
                        checkedTrackColor = ElectricAmber.copy(alpha = 0.3f),
                        uncheckedThumbColor = SlateTextSecondary,
                        uncheckedTrackColor = SlatePanelBorder
                    )
                )
            }
            if (isOfflineMode) {
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(DarkSlateSurface)
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(imageVector = Icons.Default.CloudOff, contentDescription = null, tint = ElectricAmber, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Queued Logs: ${events.size}", fontSize = 12.sp, color = ElectricAmber, fontWeight = FontWeight.Bold)
                    }
                    Button(
                        onClick = {
                            isOfflineMode = false
                            Toast.makeText(context, "Flushed cache to main server via Eventarc.", Toast.LENGTH_SHORT).show()
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = CyberTeal, contentColor = Color.Black),
                        shape = RoundedCornerShape(6.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.height(30.dp)
                    ) {
                        Icon(imageVector = Icons.Default.CloudUpload, contentDescription = null, modifier = Modifier.size(14.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(text = "FORCE SYNC", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        // Broadcaster mock triggers
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(DarkSlateSurface)
                .border(1.dp, SlatePanelBorder, RoundedCornerShape(16.dp))
                .padding(16.dp)
        ) {
            Text(
                text = "DISPATCH MOCK GCP SYSTEM BROADCAST RECORDS",
                fontSize = 10.sp,
                color = SlateTextSecondary,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.5.sp
            )
            Spacer(modifier = Modifier.height(8.dp))

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = {
                        viewModel.addReading("Ambient", "Foyer", 82.1, 74.0)
                        Toast.makeText(context, "Dispatched IoT Ambient log event", Toast.LENGTH_SHORT).show()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ObsidianBackground, contentColor = CyanAccent),
                    shape = RoundedCornerShape(6.dp),
                    border = BorderStroke(1.dp, CyanAccent)
                ) {
                    Text(text = "+ IoT Ambient Sensor Feed", fontSize = 11.sp)
                }

                Button(
                    onClick = {
                        viewModel.deployAgent("DESICCANT_DAEMON", "Desiccant Dry Extender", 3000, 400)
                        Toast.makeText(context, "Dispatched Custom Agent Spawn Broadcast", Toast.LENGTH_SHORT).show()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ObsidianBackground, contentColor = ElectricAmber),
                    shape = RoundedCornerShape(6.dp),
                    border = BorderStroke(1.dp, ElectricAmber)
                ) {
                    Text(text = "+ Deployment Broadcast", fontSize = 11.sp)
                }

                Button(
                    onClick = {
                        viewModel.forceDiagnosticsSweep()
                        Toast.makeText(context, "Global diagnostic sweep executed", Toast.LENGTH_SHORT).show()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ObsidianBackground, contentColor = CyberTeal),
                    shape = RoundedCornerShape(6.dp),
                    border = BorderStroke(1.dp, CyberTeal)
                ) {
                    Text(text = "Sweep Diagnostics", fontSize = 11.sp)
                }
            }
        }

        // Scrolling event deck list
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .clip(RoundedCornerShape(16.dp))
                .background(DarkSlateSurface)
                .border(1.dp, SlatePanelBorder, RoundedCornerShape(16.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item {
                Text(
                    text = "ACTIVE GCP BROKER STREAMS",
                    fontSize = 10.sp,
                    color = SlateTextSecondary,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(10.dp))
            }

            if (events.isEmpty()) {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(text = "Broker queue empty. Disposed stream nominal.", fontSize = 11.sp, color = SlateTextSecondary)
                    }
                }
            } else {
                items(events) { ev ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(ObsidianBackground)
                            .padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(
                                    when (ev.type) {
                                        "BILLING" -> CyberTeal
                                        "COMPLIANCE" -> CyanAccent
                                        "EQ_UPDATE" -> ElectricAmber
                                        else -> SlateTextSecondary
                                    }
                                )
                        )
                        Spacer(modifier = Modifier.width(10.dp))

                        Column {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "[GCP EVENTARC: ${ev.type}]",
                                    fontSize = 11.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                    color = when (ev.type) {
                                        "BILLING" -> CyberTeal
                                        "COMPLIANCE" -> CyanAccent
                                        "EQ_UPDATE" -> ElectricAmber
                                        else -> SlateTextSecondary
                                    }
                                )
                                Text(
                                    text = "Offset: ${ev.timestamp % 100000}",
                                    fontSize = 9.sp,
                                    fontFamily = FontFamily.Monospace,
                                    color = SlateTextSecondary
                                )
                            }
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(text = ev.message, fontSize = 12.sp, color = SlateTextPrimary)
                            if (ev.payload.isNotEmpty()) {
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "Payload: ${ev.payload}",
                                    fontSize = 10.sp,
                                    fontFamily = FontFamily.Monospace,
                                    color = SlateTextSecondary
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

// ==========================================================
// 4. INTELLIGENT GEMINI AI DOCUMENT COMPOSER
// ==========================================================

@Composable
fun GeminiAIPortalScreen(viewModel: AppViewModel) {
    val activeProject by viewModel.activeProject.collectAsStateWithLifecycle()
    val isGenerating by viewModel.isGeneratingNarrative.collectAsStateWithLifecycle()
    val report by viewModel.generatedReport.collectAsStateWithLifecycle()
    val reportKind by viewModel.generatedReportKind.collectAsStateWithLifecycle()
    val isExportingPdf by viewModel.isExportingPdf.collectAsStateWithLifecycle()

    val clipboardManager = LocalClipboardManager.current
    val context = LocalContext.current

    val exportAndShare: () -> Unit = {
        report?.let { body ->
            viewModel.exportReportPdf(reportKind = reportKind, reportBody = body) { file ->
                if (file == null) {
                    Toast.makeText(context, "Could not create the PDF.", Toast.LENGTH_LONG).show()
                } else if (!ReportPdfExporter.share(context, file, "${activeProject?.name ?: "Restoration"} report")) {
                    Toast.makeText(context, "PDF saved, but no app on this device can share it.", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .testTag("gemini_workbench_root")
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Branded AI title
        GlassmorphicCard(
            modifier = Modifier.fillMaxWidth(),
            borderIndicator = CyanAccent
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(imageVector = Icons.Default.AutoAwesome, contentDescription = null, tint = CyanAccent, modifier = Modifier.size(24.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Column {
                    Text(text = "INTELLIGENT AI ENGINE WORKBENCH", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    Text(text = "Assembles structured records matching standard ANSI checklist items", fontSize = 11.sp, color = SlateTextSecondary)
                }
            }
        }

        // Report style Triggers
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(DarkSlateSurface)
                .border(1.dp, SlatePanelBorder, RoundedCornerShape(16.dp))
                .padding(16.dp)
        ) {
            Text(
                text = "SELECT RE-CONSTRUCTION WORKFLOW TARGET",
                fontSize = 11.sp,
                color = SlateTextSecondary,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = { viewModel.runIntelligentAIGenerator("narrative") },
                    colors = ButtonDefaults.buttonColors(containerColor = ObsidianBackground, contentColor = CyanAccent),
                    border = BorderStroke(1.dp, CyanAccent),
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(8.dp),
                    enabled = !isGenerating,
                    contentPadding = PaddingValues(6.dp)
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(imageVector = Icons.Default.HistoryEdu, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text(text = "Narrative Log", fontSize = 11.sp)
                    }
                }

                Button(
                    onClick = { viewModel.runIntelligentAIGenerator("compliance") },
                    colors = ButtonDefaults.buttonColors(containerColor = ObsidianBackground, contentColor = ElectricAmber),
                    border = BorderStroke(1.dp, ElectricAmber),
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(8.dp),
                    enabled = !isGenerating,
                    contentPadding = PaddingValues(6.dp)
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(imageVector = Icons.Default.FactCheck, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text(text = "S500 Compliance", fontSize = 11.sp)
                    }
                }

                Button(
                    onClick = { viewModel.runIntelligentAIGenerator("billing") },
                    colors = ButtonDefaults.buttonColors(containerColor = ObsidianBackground, contentColor = CyberTeal),
                    border = BorderStroke(1.dp, CyberTeal),
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(8.dp),
                    enabled = !isGenerating,
                    contentPadding = PaddingValues(6.dp)
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(imageVector = Icons.Default.ReceiptLong, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text(text = "Billing Items", fontSize = 11.sp)
                    }
                }
            }
        }

        // Output Display Desk
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(DarkSlateSurface)
                .border(1.dp, SlatePanelBorder, RoundedCornerShape(16.dp))
                .padding(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "GENERATED INTELLIGENCE FIELD REPORT",
                    fontSize = 11.sp,
                    color = SlateTextSecondary,
                    fontWeight = FontWeight.Bold
                )

                if (report != null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        IconButton(onClick = {
                            clipboardManager.setText(AnnotatedString(report!!))
                            Toast.makeText(context, "Copied report to clipboard!", Toast.LENGTH_SHORT).show()
                        }) {
                            Icon(imageVector = Icons.Default.ContentCopy, contentDescription = "Copy Report", tint = CyanAccent)
                        }
                        IconButton(onClick = exportAndShare, enabled = !isExportingPdf) {
                            Icon(imageVector = Icons.Default.Share, contentDescription = "Share report as PDF", tint = CyanAccent)
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            if (isGenerating) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    CircularProgressIndicator(color = CyanAccent)
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = "Constituting intelligence parameters over S500 logs...",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        color = CyanAccent
                    )
                }
            } else if (report != null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(ObsidianBackground)
                        .padding(14.dp)
                ) {
                    Text(
                        text = report!!,
                        fontSize = 12.sp,
                        color = SlateTextPrimary,
                        lineHeight = 18.sp
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                Button(
                    onClick = exportAndShare,
                    enabled = !isExportingPdf,
                    colors = ButtonDefaults.buttonColors(containerColor = ElectricAmber, contentColor = Color.Black),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("export_report_pdf")
                ) {
                    if (isExportingPdf) {
                        CircularProgressIndicator(color = Color.Black, modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("BUILDING PDF...", fontWeight = FontWeight.Bold)
                    } else {
                        Icon(Icons.Default.PictureAsPdf, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("EXPORT & SHARE PDF", fontWeight = FontWeight.Bold)
                    }
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(imageVector = Icons.Default.MenuBook, contentDescription = null, tint = SlateTextSecondary, modifier = Modifier.size(36.dp))
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(text = "Report workbench is empty.", fontSize = 12.sp, color = SlateTextSecondary)
                    Text(text = "Tap a reconstruction target above to run Gemini Flash.", fontSize = 11.sp, color = SlateTextSecondary)
                }
            }
        }
    }
}

// ==========================================================
// 5. ADMIN HEALTH MONITORS / SERVICE MONITORING AGENTS SCREEN
// ==========================================================

@Composable
fun AdminServiceAgentsScreen(viewModel: AppViewModel) {
    val agents by viewModel.agentsList.collectAsStateWithLifecycle()
    val logs by viewModel.agentLogsList.collectAsStateWithLifecycle()

    var showConfigDialogAgent by remember { mutableStateOf<ServiceAgentEntity?>(null) }
    var showDeployDialog by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("admin_root"),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Platform healthy pulsing headers
        item {
            GlassmorphicCard(
                modifier = Modifier.fillMaxWidth(),
                borderIndicator = CyberTeal
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(CyberTeal)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(text = "RESTORATION DIAGNOSTIC NODES: OPERATIONAL", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    }

                    Button(
                        onClick = { viewModel.forceDiagnosticsSweep() },
                        colors = ButtonDefaults.buttonColors(containerColor = CyanAccent),
                        shape = RoundedCornerShape(8.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                    ) {
                        Text(text = "Sweep Diagnostics", fontSize = 11.sp, color = ObsidianBackground)
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                
                // Aggregated stats counters
                val totalRam = agents.map { it.ramUsageMb }.sum()
                val avgLatency = if (agents.isEmpty()) 0L else agents.map { it.latencyMs }.average().toLong()

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(ObsidianBackground)
                        .padding(10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text(text = "TOTAL RAM LOAD", fontSize = 10.sp, color = SlateTextSecondary)
                        Text(text = "${String.format("%.1f", totalRam)} MB / 2048 MB", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = SlateTextPrimary)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(text = "AVG ROUTING RTT", fontSize = 10.sp, color = SlateTextSecondary)
                        Text(text = "$avgLatency ms", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = CyanAccent)
                    }
                }
            }
        }

        // Monitoring Agents Grid Cards
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(DarkSlateSurface)
                    .border(1.dp, SlatePanelBorder, RoundedCornerShape(16.dp))
                    .padding(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "CORE TELEMETRY PROVISIONED SYSTEM AGENTS",
                        fontSize = 11.sp,
                        color = SlateTextSecondary,
                        fontWeight = FontWeight.Bold
                    )

                    Button(
                        onClick = { showDeployDialog = true },
                        colors = ButtonDefaults.buttonColors(containerColor = MarineCyan),
                        shape = RoundedCornerShape(8.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp)
                    ) {
                        Text(text = "Deploy Custom", fontSize = 11.sp)
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    agents.forEach { agent ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(ObsidianBackground)
                                .border(
                                    width = 1.dp,
                                    color = if (agent.latencyMs > agent.warningThresholdMs) RedAlert.copy(alpha = 0.5f) else Color.Transparent,
                                    shape = RoundedCornerShape(8.dp)
                                )
                                .clickable { showConfigDialogAgent = agent }
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                // Pulsing orb indicator
                                Box(
                                    modifier = Modifier
                                        .size(10.dp)
                                        .clip(CircleShape)
                                        .background(
                                            when (agent.status) {
                                                "Active" -> if (agent.latencyMs > agent.warningThresholdMs) WarningYellow else CyberTeal
                                                else -> SlateTextSecondary
                                            }
                                        )
                                )
                                Spacer(modifier = Modifier.width(10.dp))

                                Column {
                                    Text(text = agent.name, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = SlateTextPrimary)
                                    Text(
                                        text = "Interval: ${agent.telemetryIntervalMs}ms | CPU: ${String.format("%.1f", agent.cpuUsage)}% | RAM: ${String.format("%.1f", agent.ramUsageMb)}MB",
                                        fontSize = 10.sp,
                                        color = SlateTextSecondary
                                    )
                                }
                            }

                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = "${agent.latencyMs} ms",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (agent.latencyMs > agent.warningThresholdMs) RedAlert else CyanAccent
                                )
                                Text(
                                    text = agent.status.uppercase(),
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (agent.status == "Active") CyberTeal else SlateTextSecondary
                                )
                            }
                        }
                    }
                }
            }
        }

        // Heartbeat Terminal output list
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(DarkSlateSurface)
                    .border(1.dp, SlatePanelBorder, RoundedCornerShape(16.dp))
                    .padding(16.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "HEARTBEAT DIAGNOSTIC TRACE OUTPUT Terminal",
                        fontSize = 11.sp,
                        color = SlateTextSecondary,
                        fontWeight = FontWeight.Bold
                    )
                    IconButton(
                        onClick = { viewModel.clearSysLogs() },
                        modifier = Modifier.size(24.dp)
                    ) {
                        Icon(imageVector = Icons.Default.DeleteSweep, contentDescription = "Clear logs", tint = SlateTextSecondary)
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(220.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color.Black)
                        .border(1.dp, SlatePanelBorder, RoundedCornerShape(8.dp))
                        .padding(10.dp)
                ) {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        items(logs) { log ->
                            Row {
                                Text(
                                    text = "[${log.agentType.uppercase().take(12)}] ",
                                    fontSize = 11.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                    color = when (log.agentType) {
                                        "Gemini" -> CyanAccent
                                        "API Server" -> ElectricAmber
                                        "IoT Telemetry" -> CyberTeal
                                        else -> BlueDiagnostic
                                    }
                                )
                                Text(
                                    text = log.message,
                                    fontSize = 11.sp,
                                    fontFamily = FontFamily.Monospace,
                                    color = if (log.isWarning) RedAlert else SlateTextPrimary
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // Config tuning popup dialog
    if (showConfigDialogAgent != null) {
        AgentTuningDialog(
            agent = showConfigDialogAgent!!,
            onDismiss = { showConfigDialogAgent = null },
            onSave = { interval, limit ->
                viewModel.deployAgent(showConfigDialogAgent!!.type, showConfigDialogAgent!!.name, interval, limit)
                showConfigDialogAgent = null
            },
            onToggle = {
                viewModel.toggleAgent(showConfigDialogAgent!!.type)
                showConfigDialogAgent = null
            }
        )
    }

    if (showConfigDialogAgent != null) {
        // Display tuner modal
    }

    if (showDeployDialog) {
        DeployCustomAgentDialog(
            onDismiss = { showDeployDialog = false },
            onConfirm = { type, name, interval, threshold ->
                viewModel.deployAgent(type, name, interval, threshold)
                showDeployDialog = false
            }
        )
    }
}

// ==========================================================
// MODAL POPUPS AND DIALOG CONTAINERS
// ==========================================================

@Composable
fun ProjectIntakeDialog(onDismiss: () -> Unit, onConfirm: (String, String, Double, Double) -> Unit) {
    var name by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    
    // Choose Cleveland Incident coordinate nodes randomly or by trigger
    var localSubregion by remember { mutableStateOf(0) }
    val subsList = listOf(
        Pair(41.4993, -81.6944), // Oakwood Blvd
        Pair(41.4420, -81.8590), // Fairview Ridge
        Pair(41.1390, -81.8620), // Medical Cent
        Pair(41.4822, -81.7963)  // Lakewood Detroit
    )

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .border(2.dp, CyanAccent, RoundedCornerShape(16.dp)),
            color = DarkSlateSurface
        ) {
            Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(text = "INTELLIGENT PROJECT INTAKE RECORDER", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = CyanAccent)
                
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Incident Job Title") },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = CyanAccent,
                        unfocusedBorderColor = SlatePanelBorder
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Field Observations (Sat level, Class, Category)") },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = CyanAccent,
                        unfocusedBorderColor = SlatePanelBorder
                    ),
                    modifier = Modifier.fillMaxWidth(),
                    maxLines = 3
                )

                Text(text = "Incident Geolocation Grid Target", fontSize = 11.sp, color = SlateTextSecondary)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    subsList.forEachIndexed { i, coords ->
                        val isSelected = localSubregion == i
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(if (isSelected) CyanAccent.copy(alpha = 0.2f) else ObsidianBackground)
                                .border(1.dp, if (isSelected) CyanAccent else SlatePanelBorder, RoundedCornerShape(6.dp))
                                .clickable { localSubregion = i }
                                .padding(8.dp)
                        ) {
                            Text(text = "Zone ${i+1}: Ohio (${coords.first}, ${coords.second})", fontSize = 10.sp, color = if (isSelected) CyanAccent else SlateTextPrimary)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = onDismiss,
                        colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent, contentColor = SlateTextSecondary),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Abrogate")
                    }
                    Button(
                        onClick = {
                            if (name.isNotEmpty()) {
                                val s = subsList[localSubregion]
                                onConfirm(name, notes, s.first, s.second)
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = CyanAccent, contentColor = ObsidianBackground),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Deploy Node")
                    }
                }
            }
        }
    }
}

@Composable
fun AddReadingDialog(onDismiss: () -> Unit, onConfirm: (String, String, Double, Double) -> Unit) {
    var selectedType by remember { mutableStateOf("Ambient") }
    var locationName by remember { mutableStateOf("Admin Enclosure") }
    var tempString by remember { mutableStateOf("82") }
    var rhString by remember { mutableStateOf("74") }

    val types = listOf("Ambient", "Inlet", "Outlet", "HVAC")

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .border(2.dp, CyanAccent, RoundedCornerShape(16.dp)),
            color = DarkSlateSurface
        ) {
            Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(text = "LOG ATMOSPHERIC PARAMETERS FLOW", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = CyanAccent)

                Text(text = "Sensor Placement Category", fontSize = 11.sp, color = SlateTextSecondary)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    types.forEach { type ->
                        val isSelected = selectedType == type
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(6.dp))
                                .background(if (isSelected) CyanAccent.copy(alpha = 0.2f) else ObsidianBackground)
                                .border(1.dp, if (isSelected) CyanAccent else SlatePanelBorder, RoundedCornerShape(6.dp))
                                .clickable { selectedType = type }
                                .padding(vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(text = type, fontSize = 10.sp, color = if (isSelected) CyanAccent else SlateTextPrimary)
                        }
                    }
                }

                OutlinedTextField(
                    value = locationName,
                    onValueChange = { locationName = it },
                    label = { Text("Area Placement Registry Label") },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = CyanAccent,
                        unfocusedBorderColor = SlatePanelBorder
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = tempString,
                        onValueChange = { tempString = it },
                        label = { Text("Temp (°F)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = CyanAccent, unfocusedBorderColor = SlatePanelBorder),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = rhString,
                        onValueChange = { rhString = it },
                        label = { Text("RH (%)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = CyanAccent, unfocusedBorderColor = SlatePanelBorder),
                        modifier = Modifier.weight(1f)
                    )
                }

                // Mini preview calculations in the dialogue Box
                val t = tempString.toDoubleOrNull() ?: 80.0
                val rh = rhString.toDoubleOrNull() ?: 60.0
                val previewGpp = Psychrometrics.calculateGPP(t, rh)
                
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(ObsidianBackground)
                        .padding(10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(text = "S500 Calculated Moisture load:", fontSize = 11.sp, color = SlateTextSecondary)
                    Text(text = "${String.format("%.1f", previewGpp)} GPP", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = CyanAccent)
                }

                Spacer(modifier = Modifier.height(4.dp))

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = onDismiss,
                        colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent, contentColor = SlateTextSecondary),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Cancel")
                    }
                    Button(
                        onClick = {
                            val tempD = tempString.toDoubleOrNull() ?: 80.0
                            val rhD = rhString.toDoubleOrNull() ?: 60.0
                            onConfirm(selectedType, locationName, tempD, rhD)
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = CyanAccent, contentColor = ObsidianBackground),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Record Log")
                    }
                }
            }
        }
    }
}

@Composable
fun AddRoomDialog(onDismiss: () -> Unit, onConfirm: (String, Int, Int, String) -> Unit) {
    var name by remember { mutableStateOf("Sub-Basement Boiler Room") }
    var width by remember { mutableStateOf("15") }
    var height by remember { mutableStateOf("12") }
    var material by remember { mutableStateOf("Commercial Concrete") }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .border(2.dp, CyanAccent, RoundedCornerShape(16.dp)),
            color = DarkSlateSurface
        ) {
            Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(text = "SPAWN PHYSICAL ENCLOSURE METRICS", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = CyanAccent)

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Room Area Enclosure Name") },
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = CyanAccent, unfocusedBorderColor = SlatePanelBorder),
                    modifier = Modifier.fillMaxWidth()
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = width,
                        onValueChange = { width = it },
                        label = { Text("Width (ft)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = CyanAccent, unfocusedBorderColor = SlatePanelBorder),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = height,
                        onValueChange = { height = it },
                        label = { Text("Height (ft)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = CyanAccent, unfocusedBorderColor = SlatePanelBorder),
                        modifier = Modifier.weight(1f)
                    )
                }

                OutlinedTextField(
                    value = material,
                    onValueChange = { material = it },
                    label = { Text("Floor Material / Dry Goal") },
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = CyanAccent, unfocusedBorderColor = SlatePanelBorder),
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(8.dp))

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = onDismiss,
                        colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent, contentColor = SlateTextSecondary),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Discard")
                    }
                    Button(
                        onClick = {
                            val w = width.toIntOrNull() ?: 12
                            val h = height.toIntOrNull() ?: 12
                            onConfirm(name, w, h, material)
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = CyanAccent, contentColor = ObsidianBackground),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Spawn Enclosure")
                    }
                }
            }
        }
    }
}

@Composable
fun AgentTuningDialog(
    agent: ServiceAgentEntity,
    onDismiss: () -> Unit,
    onSave: (Long, Long) -> Unit,
    onToggle: () -> Unit
) {
    var rawInterval by remember { mutableStateOf(agent.telemetryIntervalMs.toString()) }
    var rawLimit by remember { mutableStateOf(agent.warningThresholdMs.toString()) }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .border(2.dp, CyanAccent, RoundedCornerShape(16.dp)),
            color = DarkSlateSurface
        ) {
            Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(text = "TUNING: ${agent.type.uppercase()}", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = CyanAccent)
                    Button(
                        onClick = onToggle,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (agent.status == "Active") RedAlert.copy(alpha = 0.2f) else CyberTeal.copy(alpha = 0.2f),
                            contentColor = if (agent.status == "Active") RedAlert else CyberTeal
                        ),
                        shape = RoundedCornerShape(8.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Text(text = if (agent.status == "Active") "Pause Agent" else "Enable Agent", fontSize = 11.sp)
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))

                OutlinedTextField(
                    value = rawInterval,
                    onValueChange = { rawInterval = it },
                    label = { Text("Diagnostics Simulation Cycle (ms)") },
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = CyanAccent, unfocusedBorderColor = SlatePanelBorder),
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = rawLimit,
                    onValueChange = { rawLimit = it },
                    label = { Text("Latency Warning Threshold (ms)") },
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = CyanAccent, unfocusedBorderColor = SlatePanelBorder),
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(8.dp))

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = onDismiss,
                        colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent, contentColor = SlateTextSecondary),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Dismiss")
                    }
                    Button(
                        onClick = {
                            val interval = rawInterval.toLongOrNull() ?: agent.telemetryIntervalMs
                            val limit = rawLimit.toLongOrNull() ?: agent.warningThresholdMs
                            onSave(interval, limit)
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = CyanAccent, contentColor = ObsidianBackground),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Commit Edits")
                    }
                }
            }
        }
    }
}

@Composable
fun DeployCustomAgentDialog(onDismiss: () -> Unit, onConfirm: (String, String, Long, Long) -> Unit) {
    var rawType by remember { mutableStateOf("DATABASE_DAEMON") }
    var name by remember { mutableStateOf("Spanner DB Shard Auditor") }
    var interval by remember { mutableStateOf("3000") }
    var threshold by remember { mutableStateOf("300") }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .border(2.dp, CyanAccent, RoundedCornerShape(16.dp)),
            color = DarkSlateSurface
        ) {
            Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(text = "PROVISION CUSTOM SERVICE MONITOR AGENT", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = CyanAccent)

                OutlinedTextField(
                    value = rawType,
                    onValueChange = { rawType = it },
                    label = { Text("Platform System Node ID Type") },
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = CyanAccent, unfocusedBorderColor = SlatePanelBorder),
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Agent Diagnostic Title Descriptor") },
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = CyanAccent, unfocusedBorderColor = SlatePanelBorder),
                    modifier = Modifier.fillMaxWidth()
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = interval,
                        onValueChange = { interval = it },
                        label = { Text("Cycle (ms)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = CyanAccent, unfocusedBorderColor = SlatePanelBorder),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = threshold,
                        onValueChange = { threshold = it },
                        label = { Text("Limit Threshold (ms)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = CyanAccent, unfocusedBorderColor = SlatePanelBorder),
                        modifier = Modifier.weight(1f)
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = onDismiss,
                        colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent, contentColor = SlateTextSecondary),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Abrogate")
                    }
                    Button(
                        onClick = {
                            val interVal = interval.toLongOrNull() ?: 3000L
                            val thresVal = threshold.toLongOrNull() ?: 300L
                            onConfirm(rawType, name, interVal, thresVal)
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = CyanAccent, contentColor = ObsidianBackground),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Deploy Agent")
                    }
                }
            }
        }
    }
}
