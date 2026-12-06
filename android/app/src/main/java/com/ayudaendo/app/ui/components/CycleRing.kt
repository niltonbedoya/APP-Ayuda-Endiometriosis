package com.ayudaendo.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.ayudaendo.app.R
import com.ayudaendo.app.ui.theme.Marea
import com.ayudaendo.app.ui.theme.MareaTheme
import com.ayudaendo.shared.model.TrafficLight
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * The signature cycle ring: one segment per cycle day, filled with that day's traffic light and
 * drawn thicker the more severe the day was ([ringSegmentWeight]), so it never relies on color
 * alone; today is marked with a dot outside the ring. It scales with the available width (capped
 * so it never dominates a tablet) and is announced as one summary sentence ([description]). The
 * screen also shows today's status as icon + label next to it, which stays the primary source.
 */
@Composable
fun CycleRing(
    dayOfCycle: Int,
    days: List<TrafficLight?>,
    description: String,
    modifier: Modifier = Modifier,
) {
    val colors = TrafficLight.entries.associateWith { statusFill(it) }
    val empty = Marea.status.ringDay
    val accent = MaterialTheme.colorScheme.primary

    BoxWithConstraints(
        modifier = modifier
            .widthIn(max = 320.dp)
            .fillMaxWidth()
            .aspectRatio(1f)
            .clearAndSetSemantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        val innerPadding = maxWidth * 0.2f
        Canvas(Modifier.fillMaxSize()) {
            val count = days.size
            val diameter = min(size.width, size.height)
            val stroke = diameter * 0.085f
            val markerRadius = stroke * 0.22f
            val radius = diameter / 2f - stroke / 2f - markerRadius * 3f
            val step = 360f / count
            val gap = min(2.5f, step * 0.3f)
            val topLeft = Offset(center.x - radius, center.y - radius)

            days.forEachIndexed { index, light ->
                drawArc(
                    color = light?.let { colors.getValue(it) } ?: empty,
                    startAngle = -90f + index * step + gap / 2f,
                    sweepAngle = step - gap,
                    useCenter = false,
                    topLeft = topLeft,
                    size = Size(radius * 2f, radius * 2f),
                    style = Stroke(width = stroke * ringSegmentWeight(light)),
                )
            }

            val todayAngle = Math.toRadians((-90.0 + (dayOfCycle - 0.5) * step))
            val markerDistance = radius + stroke / 2f + markerRadius * 1.8f
            drawCircle(
                color = accent,
                radius = markerRadius,
                center = Offset(
                    center.x + markerDistance * cos(todayAngle).toFloat(),
                    center.y + markerDistance * sin(todayAngle).toFloat(),
                ),
            )
            drawCircle(color = accent.copy(alpha = 0.35f), radius = radius - stroke / 2f - markerRadius, style = Stroke(width = 1.dp.toPx()), center = center)
        }
        Column(Modifier.padding(innerPadding), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = dayOfCycle.toString(),
                style = MaterialTheme.typography.displayLarge,
                color = MaterialTheme.colorScheme.onBackground,
                textAlign = TextAlign.Center,
            )
            Text(
                text = pluralStringResource(R.plurals.ring_of_days, days.size, days.size),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

/**
 * Share of the full stroke a segment is drawn with. Severity is encoded twice, by color and by
 * thickness, so the ring never relies on color alone: crisis days are the thickest, unlogged days
 * a hairline. Exact values are a design choice; the order and the visible steps are the contract.
 */
fun ringSegmentWeight(light: TrafficLight?): Float = when (light) {
    TrafficLight.RED -> 1f
    TrafficLight.YELLOW -> 0.72f
    TrafficLight.GREEN -> 0.5f
    null -> 0.3f
}

internal val previewRingDays: List<TrafficLight?> = List(28) { day ->
    when {
        day > 22 -> null
        day < 4 -> TrafficLight.RED
        day % 5 == 0 -> TrafficLight.YELLOW
        day % 7 == 0 -> null
        else -> TrafficLight.GREEN
    }
}

@MareaPreviews
@Composable
private fun CycleRingPreview() {
    MareaTheme {
        PreviewSurface {
            CycleRing(dayOfCycle = 23, days = previewRingDays, description = "", modifier = Modifier.align(Alignment.CenterHorizontally))
        }
    }
}
