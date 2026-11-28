package com.ayudaendo.app.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

/** "Marea" tokens (docs/design/README.md). Brand and status hexes are the documented seeds. */
object MareaPalette {
    val Ink = Color(0xFF2A2238)
    val Mist = Color(0xFFF2EFF4)
    val Berry = Color(0xFF8E3B67)
    val Sage = Color(0xFF6F9580)
    val StatusGreen = Color(0xFF4F8A6B)
    val StatusYellow = Color(0xFFC98A1E)
    val StatusRed = Color(0xFFB83A4B)
    val Alert = Color(0xFF9E1B2F)
    val White = Color(0xFFFFFFFF)

    // Derived neutrals (documented in docs/design/README.md, "Derived tokens").
    val Paper = Color(0xFFFCFBFD)
    val InkMuted = Color(0xFF5B5168)
    val Outline = Color(0xFF857C92)
    val OutlineVariant = Color(0xFFD9D3DF)
    val BerryContainer = Color(0xFFF3DCE8)
    val OnBerryContainer = Color(0xFF3E0F2A)
    val SageContainer = Color(0xFFDCE9E1)

    // Dark theme: ink surfaces with mist text.
    val NightBackground = Color(0xFF211B2C)
    val NightSurfaceHigh = Color(0xFF362D46)
    val NightMuted = Color(0xFFCBC3D4)
    val NightOutline = Color(0xFF9A90A8)
    val NightOutlineVariant = Color(0xFF4A4058)
    val NightBerry = Color(0xFFF0A8CB)
    val NightOnBerry = Color(0xFF4A1235)
    val NightBerryContainer = Color(0xFF6E2A4F)
    val NightOnBerryContainer = Color(0xFFFFD9E9)
    val NightSage = Color(0xFFA9CDB8)
    val NightSageContainer = Color(0xFF2F4A3B)
    val NightStatusGreen = Color(0xFF7BC09B)
    val NightStatusYellow = Color(0xFFE3B04B)
    val NightStatusRed = Color(0xFFF08A98)
}

/** Colors Material 3 has no slot for: traffic-light status and the alert used by destructive actions. */
@Immutable
data class StatusColors(
    val green: Color,
    val onGreen: Color,
    val yellow: Color,
    val onYellow: Color,
    val red: Color,
    val onRed: Color,
    val alert: Color,
    val onAlert: Color,
)

internal val LightStatusColors = StatusColors(
    green = MareaPalette.StatusGreen,
    onGreen = MareaPalette.White,
    yellow = MareaPalette.StatusYellow,
    onYellow = MareaPalette.Ink,
    red = MareaPalette.StatusRed,
    onRed = MareaPalette.White,
    alert = MareaPalette.Alert,
    onAlert = MareaPalette.White,
)

/** The alert screen keeps the same high-contrast pair in dark theme on purpose. */
internal val DarkStatusColors = StatusColors(
    green = MareaPalette.NightStatusGreen,
    onGreen = MareaPalette.NightBackground,
    yellow = MareaPalette.NightStatusYellow,
    onYellow = MareaPalette.NightBackground,
    red = MareaPalette.NightStatusRed,
    onRed = MareaPalette.NightBackground,
    alert = MareaPalette.Alert,
    onAlert = MareaPalette.White,
)

internal val LightColors: ColorScheme = lightColorScheme(
    primary = MareaPalette.Berry,
    onPrimary = MareaPalette.White,
    primaryContainer = MareaPalette.BerryContainer,
    onPrimaryContainer = MareaPalette.OnBerryContainer,
    secondary = MareaPalette.Sage,
    onSecondary = MareaPalette.Ink,
    secondaryContainer = MareaPalette.SageContainer,
    onSecondaryContainer = MareaPalette.Ink,
    background = MareaPalette.Mist,
    onBackground = MareaPalette.Ink,
    surface = MareaPalette.Paper,
    onSurface = MareaPalette.Ink,
    surfaceVariant = MareaPalette.Mist,
    onSurfaceVariant = MareaPalette.InkMuted,
    surfaceContainerLowest = MareaPalette.White,
    surfaceContainerLow = MareaPalette.Paper,
    surfaceContainer = MareaPalette.Paper,
    surfaceContainerHigh = MareaPalette.White,
    surfaceContainerHighest = MareaPalette.OutlineVariant,
    outline = MareaPalette.Outline,
    outlineVariant = MareaPalette.OutlineVariant,
    error = MareaPalette.Alert,
    onError = MareaPalette.White,
)

internal val DarkColors: ColorScheme = darkColorScheme(
    primary = MareaPalette.NightBerry,
    onPrimary = MareaPalette.NightOnBerry,
    primaryContainer = MareaPalette.NightBerryContainer,
    onPrimaryContainer = MareaPalette.NightOnBerryContainer,
    secondary = MareaPalette.NightSage,
    onSecondary = MareaPalette.NightBackground,
    secondaryContainer = MareaPalette.NightSageContainer,
    onSecondaryContainer = MareaPalette.Mist,
    background = MareaPalette.NightBackground,
    onBackground = MareaPalette.Mist,
    surface = MareaPalette.Ink,
    onSurface = MareaPalette.Mist,
    surfaceVariant = MareaPalette.NightSurfaceHigh,
    onSurfaceVariant = MareaPalette.NightMuted,
    surfaceContainerLowest = MareaPalette.NightBackground,
    surfaceContainerLow = MareaPalette.Ink,
    surfaceContainer = MareaPalette.Ink,
    surfaceContainerHigh = MareaPalette.NightSurfaceHigh,
    surfaceContainerHighest = MareaPalette.NightOutlineVariant,
    outline = MareaPalette.NightOutline,
    outlineVariant = MareaPalette.NightOutlineVariant,
    error = MareaPalette.NightStatusRed,
    onError = MareaPalette.NightBackground,
)
