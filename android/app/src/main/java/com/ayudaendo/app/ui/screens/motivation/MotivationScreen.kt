package com.ayudaendo.app.ui.screens.motivation

import androidx.annotation.ArrayRes
import androidx.annotation.StringRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.unit.dp
import com.ayudaendo.app.R
import com.ayudaendo.app.ui.components.MareaPreviews
import com.ayudaendo.app.ui.components.ScreenColumn
import com.ayudaendo.app.ui.components.ScreenTitle
import com.ayudaendo.app.ui.components.SectionCard
import com.ayudaendo.app.ui.theme.Marea
import com.ayudaendo.app.ui.theme.MareaTheme
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

object MotivationTags {
    const val SCREEN = "motivation_screen"

    /** The decorative star layer behind the phrases (hidden from TalkBack). */
    const val STARS = "motivation_stars"
}

/** One themed block: a heading and its affirmations, both es-ES resources (S6). */
data class MotivationSection(@StringRes val title: Int, @ArrayRes val items: Int)

/** The five blocks, in screen order. Static and offline: no model text, no network. */
object MotivationCopy {
    val sections: List<MotivationSection> = listOf(
        MotivationSection(R.string.motivation_s1_title, R.array.motivation_s1_items),
        MotivationSection(R.string.motivation_s2_title, R.array.motivation_s2_items),
        MotivationSection(R.string.motivation_s3_title, R.array.motivation_s3_items),
        MotivationSection(R.string.motivation_s4_title, R.array.motivation_s4_items),
        MotivationSection(R.string.motivation_s5_title, R.array.motivation_s5_items),
    )
}

/**
 * "Motivación": affirmations in a warm, first-person voice, in five themed blocks of cards. Stars are scattered
 * behind the phrases as decoration only: seeded so every frame and screenshot is the same, soft in color, and drawn
 * under opaque cards, so no text ever sits on one.
 */
@Composable
fun MotivationScreen(contentPadding: PaddingValues, onOpenSettings: () -> Unit = {}) {
    ScreenColumn(contentPadding, modifier = Modifier.testTag(MotivationTags.SCREEN)) {
        ScreenTitle(stringResource(R.string.motivation_title), onOpenSettings = onOpenSettings)
        val starColor = MaterialTheme.colorScheme.primary
        val greenStar = Marea.status.ringDay
        Box(Modifier.fillMaxWidth()) {
            Canvas(Modifier.matchParentSize().clearAndSetSemantics { testTag = MotivationTags.STARS }) {
                drawStars(starColor.copy(alpha = 0.35f), greenStar.copy(alpha = 0.45f))
            }
            Column(verticalArrangement = Arrangement.spacedBy(Marea.spacing.lg), modifier = Modifier.padding(horizontal = Marea.spacing.xs)) {
                MotivationCopy.sections.forEach { section -> SectionBlock(section) }
            }
        }
    }
}

@Composable
private fun SectionBlock(section: MotivationSection) {
    Column(verticalArrangement = Arrangement.spacedBy(Marea.spacing.sm)) {
        Text(
            text = stringResource(section.title),
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.semantics { heading() },
        )
        stringArrayResource(section.items).forEach { affirmation ->
            SectionCard {
                Text(affirmation, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
            }
        }
    }
}

private const val STAR_SEED = 2026
private const val STAR_SPACING_DP = 56

/** Scatters five-point stars over the whole area with a fixed seed: the same layout on every draw. */
private fun DrawScope.drawStars(first: Color, second: Color) {
    val random = Random(STAR_SEED)
    val count = (size.height / (STAR_SPACING_DP.dp.toPx())).toInt().coerceAtLeast(6) * 2
    repeat(count) { index ->
        val radius = (4 + random.nextInt(5)).dp.toPx()
        val center = Offset(random.nextFloat() * size.width, random.nextFloat() * size.height)
        drawPath(starPath(center, radius), if (index % 2 == 0) first else second)
    }
}

private fun starPath(center: Offset, outer: Float): Path {
    val inner = outer * 0.45f
    return Path().apply {
        for (point in 0 until 10) {
            val radius = if (point % 2 == 0) outer else inner
            val angle = -PI / 2 + point * PI / 5
            val x = center.x + (radius * cos(angle)).toFloat()
            val y = center.y + (radius * sin(angle)).toFloat()
            if (point == 0) moveTo(x, y) else lineTo(x, y)
        }
        close()
    }
}

@MareaPreviews
@Composable
private fun MotivationScreenPreview() {
    MareaTheme { MotivationScreen(PaddingValues(0.dp)) }
}
