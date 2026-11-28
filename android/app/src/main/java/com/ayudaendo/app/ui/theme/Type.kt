package com.ayudaendo.app.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.ayudaendo.app.R

/** Atkinson Hyperlegible Next (SIL OFL 1.1, license in assets/licenses). */
val Atkinson = FontFamily(
    Font(R.font.atkinson_hyperlegible_next_regular, FontWeight.Normal),
    Font(R.font.atkinson_hyperlegible_next_semibold, FontWeight.SemiBold),
    Font(R.font.atkinson_hyperlegible_next_bold, FontWeight.Bold),
)

private fun style(size: Int, line: Int, weight: FontWeight) =
    TextStyle(fontFamily = Atkinson, fontWeight = weight, fontSize = size.sp, lineHeight = line.sp)

/** Scale 13 / 15 / 17 (body) / 22 / 28 / 40, weights 400 / 600 / 700. Every size is in sp, so it follows font scaling. */
val MareaTypography = Typography(
    displayLarge = style(40, 48, FontWeight.Bold),
    displayMedium = style(40, 48, FontWeight.Bold),
    displaySmall = style(28, 36, FontWeight.Bold),
    headlineLarge = style(28, 36, FontWeight.Bold),
    headlineMedium = style(28, 36, FontWeight.Bold),
    headlineSmall = style(22, 30, FontWeight.Bold),
    titleLarge = style(22, 30, FontWeight.SemiBold),
    titleMedium = style(17, 24, FontWeight.SemiBold),
    titleSmall = style(15, 22, FontWeight.SemiBold),
    bodyLarge = style(17, 26, FontWeight.Normal),
    bodyMedium = style(15, 22, FontWeight.Normal),
    bodySmall = style(13, 20, FontWeight.Normal),
    labelLarge = style(17, 24, FontWeight.SemiBold),
    labelMedium = style(15, 20, FontWeight.SemiBold),
    labelSmall = style(13, 18, FontWeight.SemiBold),
)
