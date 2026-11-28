package com.ayudaendo.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Shape hierarchy: the smaller and more repeated the element, the tighter the corner.
 * Option chips 10dp, cards 20dp, hero/emergency panels 32dp, actions are pills.
 */
val MareaShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(32.dp),
    extraLarge = RoundedCornerShape(40.dp),
)

@Immutable
data class MareaSpacing(
    val xs: Dp = 4.dp,
    val sm: Dp = 8.dp,
    val md: Dp = 16.dp,
    val lg: Dp = 24.dp,
    val xl: Dp = 32.dp,
    /** Minimum touch target (WCAG 2.2 AA + Android guidance). */
    val touchTarget: Dp = 48.dp,
)

object MareaShapeTokens {
    val action: Shape = CircleShape
}

private val LocalStatusColors = staticCompositionLocalOf { LightStatusColors }
private val LocalSpacing = staticCompositionLocalOf { MareaSpacing() }

object Marea {
    val status: StatusColors
        @Composable @ReadOnlyComposable get() = LocalStatusColors.current

    val spacing: MareaSpacing
        @Composable @ReadOnlyComposable get() = LocalSpacing.current
}

@Composable
fun MareaTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    CompositionLocalProvider(
        LocalStatusColors provides if (darkTheme) DarkStatusColors else LightStatusColors,
        LocalSpacing provides MareaSpacing(),
    ) {
        MaterialTheme(
            colorScheme = if (darkTheme) DarkColors else LightColors,
            typography = MareaTypography,
            shapes = MareaShapes,
            content = content,
        )
    }
}
