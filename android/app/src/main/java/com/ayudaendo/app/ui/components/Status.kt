package com.ayudaendo.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ayudaendo.app.R
import com.ayudaendo.app.ui.theme.Marea
import com.ayudaendo.app.ui.theme.MareaTheme
import com.ayudaendo.shared.model.TrafficLight

private val TriangleShape: Shape = GenericShape { size, _ ->
    moveTo(size.width / 2f, 0f)
    lineTo(size.width, size.height)
    lineTo(0f, size.height)
    close()
}

/** Status never relies on color alone: each state has its own silhouette and glyph. */
private data class StatusStyle(val shape: Shape, val glyph: Int, val fill: Color, val onFill: Color, val glyphTopBias: Dp)

@Composable
private fun styleOf(light: TrafficLight): StatusStyle {
    val status = Marea.status
    return when (light) {
        TrafficLight.GREEN -> StatusStyle(CircleShape, R.drawable.ic_glyph_check, status.green, status.onGreen, 0.dp)
        TrafficLight.YELLOW -> StatusStyle(TriangleShape, R.drawable.ic_glyph_exclamation, status.yellow, status.onYellow, 3.dp)
        TrafficLight.RED -> StatusStyle(CutCornerShape(30), R.drawable.ic_glyph_exclamation, status.red, status.onRed, 0.dp)
    }
}

@Composable
fun statusFill(light: TrafficLight): Color = styleOf(light).fill

/** Decorative icon; the accompanying text or the parent's content description carries the meaning. */
@Composable
fun StatusIcon(light: TrafficLight, modifier: Modifier = Modifier, size: Dp = 24.dp) {
    val style = styleOf(light)
    Box(
        modifier = modifier
            .size(size)
            .background(style.fill, style.shape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(style.glyph),
            contentDescription = null,
            tint = style.onFill,
            modifier = Modifier
                .padding(top = style.glyphTopBias * (size / 24.dp))
                .size(size * 0.7f),
        )
    }
}

/** Icon + label, read as one phrase by TalkBack. The label wraps instead of overflowing. */
@Composable
fun StatusBadge(light: TrafficLight, modifier: Modifier = Modifier) {
    val label = stringResource(Labels.status(light))
    Row(
        modifier = modifier.clearAndSetSemantics { contentDescription = label },
        horizontalArrangement = Arrangement.spacedBy(Marea.spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StatusIcon(light)
        Text(text = label, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
    }
}

@MareaPreviews
@Composable
private fun StatusBadgePreview() {
    MareaTheme {
        PreviewSurface {
            TrafficLight.entries.forEach { StatusBadge(it) }
        }
    }
}
