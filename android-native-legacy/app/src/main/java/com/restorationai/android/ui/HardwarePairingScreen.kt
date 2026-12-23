package com.restorationai.android.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.restorationai.android.ui.theme.*
import kotlinx.coroutines.delay

@Composable
fun HardwarePairingScreen() {
    var isScanning by remember { mutableStateOf(false) }
    var discoveredDevices by remember { mutableStateOf(listOf<String>()) }
    var pairedDevices by remember { mutableStateOf(listOf("LGR-Max-001 (Basement)", "Sensor-Hum-09A (Kitchen)")) }

    LaunchedEffect(isScanning) {
        if (isScanning) {
            delay(1500)
            discoveredDevices = discoveredDevices + "Sensor-Temp-404"
            delay(2000)
            discoveredDevices = discoveredDevices + "AirMover-Pro-123"
            isScanning = false
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Header
        Column {
            Text(
                text = "IoT HARDWARE PAIRING",
                style = MaterialTheme.typography.titleLarge,
                color = Color.White,
                fontWeight = FontWeight.Black
            )
            Text(
                text = "Discover and register psychrometric sensors & equipment",
                style = MaterialTheme.typography.bodyMedium,
                color = SlateTextSecondary
            )
        }

        // Radar / Scanning Button
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 16.dp),
            contentAlignment = Alignment.Center
        ) {
            Button(
                onClick = {
                    if (!isScanning) {
                        isScanning = true
                        discoveredDevices = emptyList()
                    }
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isScanning) ElectricAmber else CyanAccent,
                    contentColor = Color.Black
                ),
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier.height(56.dp)
            ) {
                Icon(
                    imageVector = if (isScanning) Icons.Default.Sync else Icons.Default.BluetoothSearching,
                    contentDescription = null,
                    modifier = Modifier.size(24.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (isScanning) "SCANNING FREQUENCIES..." else "INITIATE SCAN",
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp
                )
            }
        }

        Divider(color = SlatePanelBorder, thickness = 0.5.dp)

        // Discovered Devices
        if (discoveredDevices.isNotEmpty() || isScanning) {
            Text(
                text = "DISCOVERED DEVICES",
                style = MaterialTheme.typography.labelMedium,
                color = ElectricAmber,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp
            )
            
            discoveredDevices.forEach { deviceName ->
                HardwareItemRow(
                    name = deviceName,
                    icon = Icons.Default.Bluetooth,
                    iconTint = ElectricAmber,
                    actionText = "PAIR",
                    onAction = {
                        pairedDevices = pairedDevices + deviceName
                        discoveredDevices = discoveredDevices - deviceName
                    }
                )
            }
            if (isScanning && discoveredDevices.isEmpty()) {
                Text("Searching nearby devices...", color = SlateTextSecondary, fontSize = 12.sp, modifier = Modifier.padding(8.dp))
            }
            Spacer(modifier = Modifier.height(16.dp))
        }

        // Paired Devices
        Text(
            text = "ACTIVELY PAIRED HARDWARE",
            style = MaterialTheme.typography.labelMedium,
            color = CyberTeal,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.sp
        )

        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            items(pairedDevices) { device ->
                HardwareItemRow(
                    name = device,
                    icon = Icons.Default.VerifiedUser,
                    iconTint = CyberTeal,
                    actionText = "DISCONNECT",
                    onAction = {
                        pairedDevices = pairedDevices - device
                    }
                )
            }
        }
    }
}

@Composable
fun HardwareItemRow(
    name: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    iconTint: Color,
    actionText: String,
    onAction: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(DarkSlateSurface)
            .border(0.5.dp, SlatePanelBorder, RoundedCornerShape(12.dp))
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(iconTint.copy(alpha = 0.1f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(modifier = Modifier.width(16.dp))
            Column {
                Text(
                    text = name,
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp
                )
                Text(
                    text = "RSSI: -65 dBm",
                    color = SlateTextSecondary,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace
                )
            }
        }

        TextButton(onClick = onAction) {
            Text(
                text = actionText,
                color = iconTint,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}
