package com.ayudaendo.app.ui.screens.infusions

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.Column
import com.ayudaendo.app.R
import com.ayudaendo.app.ui.components.MareaPreviews
import com.ayudaendo.app.ui.components.ScreenColumn
import com.ayudaendo.app.ui.components.ScreenTitle
import com.ayudaendo.app.ui.components.SectionCard
import com.ayudaendo.app.ui.components.SupportingText
import com.ayudaendo.app.ui.components.WellnessNotice
import com.ayudaendo.app.ui.theme.Marea
import com.ayudaendo.app.ui.theme.MareaTheme
import com.ayudaendo.shared.infusion.Infusion
import com.ayudaendo.shared.infusion.InfusionCatalog
import com.ayudaendo.shared.infusion.InfusionGroup

object InfusionsTags {
    const val SCREEN = "infusions_screen"

    fun card(infusionId: String): String = "infusion_$infusionId"
}

/**
 * "Infusiones" (S10, decision D4): a static, offline list of everyday hot drinks to go with lunch and dinner, grouped by
 * moment and taste, each with a plant drawing and how to prepare it. It carries the wellness notice (WEL-1) and never
 * claims an effect on the body.
 */
@Composable
fun InfusionsScreen(onBack: () -> Unit, contentPadding: PaddingValues, catalog: InfusionCatalog = InfusionCatalog.DEFAULT) {
    ScreenColumn(contentPadding, Modifier.testTag(InfusionsTags.SCREEN)) {
        ScreenTitle(stringResource(R.string.infusions_title), onBack = onBack)
        WellnessNotice()
        Text(stringResource(R.string.infusions_note), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
        InfusionGroup.entries.forEach { group ->
            val infusions = catalog.inGroup(group)
            if (infusions.isEmpty()) return@forEach
            Text(
                text = stringResource(InfusionCopy.group(group)),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.semantics { heading() },
            )
            infusions.forEach { InfusionCard(it) }
        }
        SupportingText(stringResource(R.string.infusions_footer))
    }
}

@Composable
private fun InfusionCard(infusion: Infusion) {
    val name = InfusionCopy.name(infusion.id) ?: return
    val taste = InfusionCopy.taste(infusion.id) ?: return
    val steps = InfusionCopy.steps(infusion.id) ?: return
    SectionCard(Modifier.testTag(InfusionsTags.card(infusion.id))) {
        PlantIllustration(infusion.id)
        Text(stringResource(name), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
        Text(stringResource(taste), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
        Text(
            stringResource(R.string.infusions_how_title),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.semantics { heading() },
        )
        val amount = stringResource(InfusionCopy.unit(infusion.plantAmount.unit, infusion.plantAmount.quantity), infusion.plantAmount.quantity)
        Column(verticalArrangement = Arrangement.spacedBy(Marea.spacing.xs)) {
            Text(stringResource(R.string.infusions_amount, amount), style = MaterialTheme.typography.bodyLarge)
            Text(stringResource(R.string.infusions_water, infusion.waterMl), style = MaterialTheme.typography.bodyLarge)
            Text(stringResource(R.string.infusions_temperature, infusion.waterCelsius), style = MaterialTheme.typography.bodyLarge)
            Text(stringResource(R.string.infusions_steep, infusion.steepMinutes), style = MaterialTheme.typography.bodyLarge)
        }
        Column(verticalArrangement = Arrangement.spacedBy(Marea.spacing.xs)) {
            stringArrayResource(steps).forEachIndexed { index, step ->
                Text("${index + 1}. $step", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
            }
        }
    }
}

/** A decorative plant drawing tinted with the theme: the name already says which plant it is. */
@Composable
private fun PlantIllustration(infusionId: String, modifier: Modifier = Modifier) {
    val drawable = InfusionCopy.illustration(infusionId) ?: return
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Image(
            painter = painterResource(drawable),
            contentDescription = null,
            contentScale = ContentScale.Fit,
            colorFilter = ColorFilter.tint(MaterialTheme.colorScheme.primary),
            modifier = Modifier.heightIn(max = 120.dp).aspectRatio(3f / 2f),
        )
    }
}

@MareaPreviews
@Composable
private fun InfusionsPreview() {
    MareaTheme { InfusionsScreen(onBack = {}, contentPadding = PaddingValues()) }
}
