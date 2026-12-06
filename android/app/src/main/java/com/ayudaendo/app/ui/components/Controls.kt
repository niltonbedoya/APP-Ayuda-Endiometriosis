package com.ayudaendo.app.ui.components

import android.content.res.Configuration
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ayudaendo.app.R
import com.ayudaendo.app.ui.navigation.NavTags
import com.ayudaendo.app.ui.theme.Marea
import com.ayudaendo.app.ui.theme.MareaShapeTokens

/** Every screen preview renders at default size, at 200 % font scale, and in dark theme (S7). */
@Preview(name = "Font 1.0", widthDp = 360, showBackground = true)
@Preview(name = "Font 2.0", widthDp = 360, fontScale = 2f, showBackground = true)
@Preview(name = "Dark", widthDp = 360, uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
annotation class MareaPreviews

@Composable
fun PreviewSurface(content: @Composable ColumnScope.() -> Unit) {
    Surface(color = MaterialTheme.colorScheme.background) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
    }
}

/**
 * Scrollable screen body: content never overflows, it scrolls. [contentPadding] carries the
 * system-bar and bottom-navigation insets from the app scaffold; it is applied outside the scroll
 * so the visible viewport never extends under a bar (nothing "visible" is actually covered).
 */
@Composable
fun ScreenColumn(
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
    header: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    if (header == null) {
        Column(
            modifier = modifier
                .fillMaxSize()
                .padding(contentPadding)
                .consumeWindowInsets(contentPadding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Marea.spacing.md, vertical = Marea.spacing.lg),
            verticalArrangement = Arrangement.spacedBy(Marea.spacing.lg),
            content = content,
        )
        return
    }
    // A pinned header stays whole below the status bar; only the body under it scrolls.
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(contentPadding)
            .consumeWindowInsets(contentPadding)
            .imePadding(),
    ) {
        Box(Modifier.fillMaxWidth().padding(start = Marea.spacing.md, end = Marea.spacing.md, top = Marea.spacing.lg)) { header() }
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Marea.spacing.md, vertical = Marea.spacing.lg),
            verticalArrangement = Arrangement.spacedBy(Marea.spacing.lg),
            content = content,
        )
    }
}

@Composable
fun ScreenTitle(text: String, modifier: Modifier = Modifier, onBack: (() -> Unit)? = null, onOpenSettings: (() -> Unit)? = null) {
    Row(modifier = modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        if (onBack != null) {
            IconButton(onClick = onBack, modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)) {
                Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = stringResource(R.string.action_back))
            }
            Spacer(Modifier.width(Marea.spacing.xs))
        }
        Text(
            text = text,
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier
                .weight(1f)
                .semantics { heading() },
        )
        if (onOpenSettings != null) {
            Spacer(Modifier.width(Marea.spacing.xs))
            SettingsGearButton(onOpenSettings)
        }
    }
}

/**
 * The gear at the end of every main screen's title row: "Ajustes" is not a tab (S5, D1). The icon button is 48 dp
 * and carries the "Ajustes" label for TalkBack; [NavTags.SETTINGS] stays its test tag.
 */
@Composable
fun SettingsGearButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    IconButton(onClick = onClick, modifier = modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).testTag(NavTags.SETTINGS)) {
        Icon(painterResource(R.drawable.ic_settings), contentDescription = stringResource(R.string.nav_settings))
    }
}

@Composable
fun SectionCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.padding(Marea.spacing.md), verticalArrangement = Arrangement.spacedBy(Marea.spacing.sm), content = content)
    }
}

@Composable
fun QuestionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleLarge,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = modifier.semantics { heading() },
    )
}

@Composable
fun SupportingText(text: String, modifier: Modifier = Modifier) {
    Text(text = text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = modifier)
}

/** Full-width pill; height grows with the label so 200 % text never clips. */
@Composable
fun PrimaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = MareaShapeTokens.action,
        contentPadding = PaddingValues(horizontal = Marea.spacing.lg, vertical = Marea.spacing.md),
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp),
    ) {
        Text(text = text, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
    }
}

@Composable
fun SecondaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        shape = MareaShapeTokens.action,
        contentPadding = PaddingValues(horizontal = Marea.spacing.lg, vertical = Marea.spacing.md),
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = Marea.spacing.touchTarget),
    ) {
        Text(text = text, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
    }
}

data class ChoiceOption<T>(val value: T, val label: String, val description: String = label)

/**
 * Single-choice set of large chips that wraps onto as many rows as needed (never scrolls sideways).
 * Each chip is at least 48 × 48 dp.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun <T> ChoiceChips(
    options: List<ChoiceOption<T>>,
    selected: T?,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    minChipWidth: Dp = Marea.spacing.touchTarget,
) {
    FlowRow(
        modifier = modifier
            .fillMaxWidth()
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(Marea.spacing.sm),
        verticalArrangement = Arrangement.spacedBy(Marea.spacing.sm),
    ) {
        options.forEach { option ->
            val isSelected = option.value == selected
            Surface(
                selected = isSelected,
                onClick = { onSelect(option.value) },
                shape = MaterialTheme.shapes.small,
                color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
                contentColor = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                border = BorderStroke(if (isSelected) 2.dp else 1.dp, if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline),
                modifier = Modifier
                    .sizeIn(minWidth = minChipWidth, minHeight = Marea.spacing.touchTarget)
                    .semantics {
                        if (option.description != option.label) contentDescription = option.description
                        role = Role.RadioButton
                    },
            ) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = Marea.spacing.md, vertical = Marea.spacing.sm)) {
                    Text(text = option.label, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
                }
            }
        }
    }
}

/** Radio list for options that need a plain-language description under the label. */
@Composable
fun <T> DescribedChoiceList(options: List<ChoiceOption<T>>, selected: T?, onSelect: (T) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier = modifier.selectableGroup()) {
        options.forEach { option ->
            val isSelected = option.value == selected
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = Marea.spacing.touchTarget)
                    .selectable(selected = isSelected, role = Role.RadioButton, onClick = { onSelect(option.value) })
                    .padding(vertical = Marea.spacing.xs),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(selected = isSelected, onClick = null)
                Spacer(Modifier.width(Marea.spacing.sm))
                Column(Modifier.weight(1f)) {
                    Text(option.label, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                    if (option.description != option.label) SupportingText(option.description)
                }
            }
        }
    }
}

@Composable
fun CheckboxRow(text: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = Marea.spacing.touchTarget)
            .toggleable(value = checked, role = Role.Checkbox, onValueChange = onCheckedChange)
            .padding(vertical = Marea.spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = checked, onCheckedChange = null)
        Spacer(Modifier.width(Marea.spacing.sm))
        Text(text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
    }
}

/** − value + control; the value text wraps between two fixed 48 dp buttons. */
@Composable
fun DayStepper(
    label: String,
    value: Int,
    range: IntRange,
    valueText: String,
    onValueChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(modifier = modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        StepperButton(R.drawable.ic_remove, stringResource(R.string.stepper_decrease, label), enabled = value > range.first) {
            onValueChange(value - 1)
        }
        Text(
            text = valueText,
            style = MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = Marea.spacing.sm),
        )
        StepperButton(R.drawable.ic_add, stringResource(R.string.stepper_increase, label), enabled = value < range.last) {
            onValueChange(value + 1)
        }
    }
}

@Composable
private fun StepperButton(icon: Int, description: String, enabled: Boolean, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        shape = MaterialTheme.shapes.small,
        contentPadding = PaddingValues(0.dp),
        colors = ButtonDefaults.outlinedButtonColors(),
        modifier = Modifier.sizeIn(minWidth = Marea.spacing.touchTarget, minHeight = Marea.spacing.touchTarget),
    ) {
        Icon(painterResource(icon), contentDescription = description)
    }
}
