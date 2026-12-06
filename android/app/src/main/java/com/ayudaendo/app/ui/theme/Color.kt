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

    // Pastel green look (client improvements S3): the app background, and the deeper green of the cycle ring days.
    val Meadow = Color(0xFFE4F1E7)
    val Fern = Color(0xFF2F7356)
    val NightMeadow = Color(0xFF1B2520)
    val NightMeadowSurface = Color(0xFF24302A)
    val NightMeadowHigh = Color(0xFF2F3D36)
    val NightFern = Color(0xFF8FD1B0)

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
    /** The cycle ring day segments: a deeper green than the pastel background (S3). */
    val ringDay: Color,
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
    ringDay = MareaPalette.Fern,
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
    ringDay = MareaPalette.NightFern,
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
    background = MareaPalette.Meadow,
    onBackground = MareaPalette.Ink,
    surface = MareaPalette.White,
    onSurface = MareaPalette.Ink,
    surfaceVariant = MareaPalette.Meadow,
    onSurfaceVariant = MareaPalette.InkMuted,
    surfaceContainerLowest = MareaPalette.White,
    surfaceContainerLow = MareaPalette.White,
    surfaceContainer = MareaPalette.White,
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
    background = MareaPalette.NightMeadow,
    onBackground = MareaPalette.Mist,
    surface = MareaPalette.NightMeadowSurface,
    onSurface = MareaPalette.Mist,
    surfaceVariant = MareaPalette.NightMeadowHigh,
    onSurfaceVariant = MareaPalette.NightMuted,
    surfaceContainerLowest = MareaPalette.NightMeadow,
    surfaceContainerLow = MareaPalette.NightMeadowSurface,
    surfaceContainer = MareaPalette.NightMeadowSurface,
    surfaceContainerHigh = MareaPalette.NightMeadowHigh,
    surfaceContainerHighest = MareaPalette.NightOutlineVariant,
    outline = MareaPalette.NightOutline,
    outlineVariant = MareaPalette.NightOutlineVariant,
    error = MareaPalette.NightStatusRed,
    onError = MareaPalette.NightBackground,
)
