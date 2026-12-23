package com.restorationai.android.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext

private val CyberSlateColorScheme = darkColorScheme(
    primary = CyanAccent,
    secondary = MarineCyan,
    tertiary = ElectricAmber,
    background = ObsidianBackground,
    surface = DarkSlateSurface,
    onBackground = SlateTextPrimary,
    onSurface = SlateTextPrimary,
    onPrimary = ObsidianBackground,
    onSecondary = ObsidianBackground,
    outline = SlatePanelBorder,
    error = RedAlert
)

@Composable
fun RestorationAiTheme(
    darkTheme: Boolean = true, // Force standard dark theme for advanced operational telemetry HUD
    dynamicColor: Boolean = false, // Disable dynamic pastels to preserve the high-impact cybernetic color scheme
    content: @Composable () -> Unit,
) {
    // We enforce our highly customized CyberSlateColorScheme to maintain beautiful glassmorphic dark theme
    MaterialTheme(
        colorScheme = CyberSlateColorScheme,
        typography = Typography,
        content = content
    )
}
