package com.ayudaendo.app.ui.screens.nutrition

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.ayudaendo.app.R
import com.ayudaendo.app.domain.port.GatewayFailure
import com.ayudaendo.app.ui.components.CheckboxRow
import com.ayudaendo.app.ui.components.MareaPreviews
import com.ayudaendo.app.ui.components.PrimaryButton
import com.ayudaendo.app.ui.components.ScreenColumn
import com.ayudaendo.app.ui.components.ScreenTitle
import com.ayudaendo.app.ui.components.SecondaryButton
import com.ayudaendo.app.ui.components.SectionCard
import com.ayudaendo.app.ui.components.SupportingText
import com.ayudaendo.app.ui.components.WellnessNotice
import com.ayudaendo.app.ui.theme.Marea
import com.ayudaendo.app.ui.theme.MareaTheme
import com.ayudaendo.shared.model.DigestiveLevel
import com.ayudaendo.shared.model.DigestiveTags
import com.ayudaendo.shared.model.GroceryCategory
import com.ayudaendo.shared.model.GroceryItem
import com.ayudaendo.shared.model.Ingredient
import com.ayudaendo.shared.model.Meal
import com.ayudaendo.shared.model.MealSlot
import com.ayudaendo.shared.model.MeasureUnit
import com.ayudaendo.shared.model.MenuDay
import com.ayudaendo.shared.model.ReplaceTarget
import com.ayudaendo.shared.model.WeeklyNutritionPlan
import com.ayudaendo.shared.nutrition.withDeviceGroceryList
import java.text.NumberFormat

object NutritionTags {
    const val INFUSIONS = "nutrition_infusions"
    const val GENERATE = "nutrition_generate"
    const val BATCH = "nutrition_batch"
    const val WORKING = "nutrition_working"
    const val FAILURE = "nutrition_failure"
    const val RETRY = "nutrition_retry"
    const val UNCHANGED = "nutrition_unchanged"
    const val PROPOSAL = "nutrition_proposal"
    const val ACCEPT = "nutrition_accept"
    const val DISCARD = "nutrition_discard"
    const val ACTIVE = "nutrition_active"
    const val GROCERY = "nutrition_grocery"
    const val CHANGED_LABEL = "nutrition_changed_label"
    const val MEAL_DIALOG = "nutrition_meal_dialog"
    const val CHANGE_MEAL = "nutrition_change_meal"
    const val MESSAGE = "nutrition_message"
    const val SEND = "nutrition_send"
    const val CLOSE_DIALOG = "nutrition_close_dialog"


    fun meal(dayIndex: Int, mealIndex: Int): String = "nutrition_meal_${dayIndex}_$mealIndex"

    /** The slot label (Desayuno, Comida, Cena) above a meal; absent when the meal has no slot. */
    fun mealSlot(dayIndex: Int, mealIndex: Int): String = "nutrition_meal_slot_${dayIndex}_$mealIndex"

    fun grocery(item: GroceryItem): String = "nutrition_grocery_${item.item}_${item.unit.wire}"
}

/**
 * "Comida": the weekly menu (P5-S1), its grocery list derived on the device (WEL-3), proposals the user
 * accepts or discards (HITL, P5-S5) and the one-meal replacement (P5-S3). Everything is informational copy;
 * server or model text is never shown.
 */
@Composable
fun NutritionScreen(state: NutritionUiState, actions: NutritionActions, contentPadding: PaddingValues, onOpenSettings: () -> Unit = {}, onOpenInfusions: () -> Unit = {}) {
    ScreenColumn(contentPadding) {
        ScreenTitle(stringResource(R.string.nutrition_title), onOpenSettings = onOpenSettings)
        WellnessNotice()
        InfusionsEntryCard(onOpenInfusions)
        if (state.loading) return@ScreenColumn

        state.failure?.let { FailureCard(failureText(it), onRetry = actions::retry) }
        if (state.saveFailed) FailureCard(R.string.nutrition_failure_save, onRetry = actions::retry)
        if (state.replaceUnchanged) UnchangedCard(onDismiss = actions::dismissNotice)
        state.working?.let { WorkingCard(it) }

        val proposal = state.proposal
        val active = state.active
        when {
            proposal != null -> ProposalSection(proposal, actions)
            active != null -> {
                ActiveSection(active, actions)
                GenerateCard(again = true, state = state, actions = actions)
            }
            else -> GenerateCard(again = false, state = state, actions = actions)
        }
    }
    val editor = state.editor
    val meal = editor?.let { state.active?.mealAt(it.target.dayIndex, it.target.mealIndex) }
    if (editor != null && meal != null) MealDialog(editor, meal, actions)
}

/**
 * S10: the way into the offline "Infusiones" section. Always shown, with or without a menu, because the section is
 * static copy and needs no connection.
 */
@Composable
private fun InfusionsEntryCard(onOpen: () -> Unit) {
    SectionCard(
        Modifier
            .testTag(NutritionTags.INFUSIONS)
            .clickable(role = Role.Button, onClick = onOpen),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.heightIn(min = 48.dp)) {
            Image(
                painter = painterResource(R.drawable.infusion_chamomile),
                contentDescription = null,
                colorFilter = ColorFilter.tint(MaterialTheme.colorScheme.primary),
                modifier = Modifier.size(56.dp),
            )
            Spacer(Modifier.width(Marea.spacing.md))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Marea.spacing.xs)) {
                Text(stringResource(R.string.infusions_title), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                SupportingText(stringResource(R.string.infusions_note))
            }
        }
    }
}

@Composable
private fun FailureCard(@StringRes text: Int, onRetry: () -> Unit) {
    SectionCard(Modifier.testTag(NutritionTags.FAILURE).semantics { liveRegion = LiveRegionMode.Polite }) {
        Text(stringResource(text), style = MaterialTheme.typography.bodyLarge)
        SecondaryButton(stringResource(R.string.nutrition_retry), onClick = onRetry, modifier = Modifier.testTag(NutritionTags.RETRY))
    }
}

@StringRes
private fun failureText(failure: GatewayFailure): Int = when (failure) {
    GatewayFailure.OFFLINE -> R.string.nutrition_failure_offline
    GatewayFailure.TIMEOUT -> R.string.nutrition_failure_timeout
    GatewayFailure.REJECTED -> R.string.nutrition_failure_rejected
    GatewayFailure.UNAVAILABLE, GatewayFailure.MALFORMED -> R.string.nutrition_failure_unavailable
}

@Composable
private fun UnchangedCard(onDismiss: () -> Unit) {
    SectionCard(Modifier.testTag(NutritionTags.UNCHANGED).semantics { liveRegion = LiveRegionMode.Polite }) {
        Text(stringResource(R.string.nutrition_unchanged), style = MaterialTheme.typography.bodyLarge)
        SecondaryButton(stringResource(R.string.nutrition_dismiss), onClick = onDismiss)
    }
}

/** No spinner: the text says what is happening and how long it may take (and respects reduce-motion). */
@Composable
private fun WorkingCard(work: NutritionWork) {
    SectionCard(Modifier.testTag(NutritionTags.WORKING).semantics { liveRegion = LiveRegionMode.Polite }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(R.drawable.ic_food), contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
            Spacer(Modifier.width(Marea.spacing.sm))
            Text(
                text = stringResource(if (work == NutritionWork.GENERATING) R.string.nutrition_working_plan else R.string.nutrition_working_replace),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun GenerateCard(again: Boolean, state: NutritionUiState, actions: NutritionActions) {
    SectionCard {
        SectionHeading(stringResource(if (again) R.string.nutrition_generate_again_title else R.string.nutrition_intro_title))
        SupportingText(stringResource(if (again) R.string.nutrition_generate_again_hint else R.string.nutrition_intro_body))
        SupportingText(stringResource(R.string.nutrition_privacy))
        CheckboxRow(
            text = stringResource(R.string.nutrition_batch),
            checked = state.batchCooking,
            onCheckedChange = actions::setBatchCooking,
            modifier = Modifier.testTag(NutritionTags.BATCH),
        )
        SupportingText(stringResource(R.string.nutrition_batch_hint))
        PrimaryButton(
            text = stringResource(if (again) R.string.nutrition_generate_again else R.string.nutrition_generate),
            onClick = actions::generate,
            enabled = state.working == null,
            modifier = Modifier.testTag(NutritionTags.GENERATE),
        )
    }
}

@Composable
private fun ProposalSection(proposal: PlanProposal, actions: NutritionActions) {
    val changed = proposal.changed
    Column(Modifier.testTag(NutritionTags.PROPOSAL), verticalArrangement = Arrangement.spacedBy(Marea.spacing.lg)) {
        SectionHeading(stringResource(R.string.nutrition_proposal_title))
        SupportingText(stringResource(if (changed == null) R.string.nutrition_proposal_body else R.string.nutrition_replace_proposal_body))
        // A replacement only changes one day: show that day, the rest is unchanged by construction.
        val days = if (changed == null) proposal.plan.days else proposal.plan.days.filter { it.dayIndex == changed.dayIndex }
        days.forEach { day -> DayCard(day, highlighted = changed, onMeal = null) }
        SeasonalityCard(proposal.plan.seasonalityNotes)
        PrimaryButton(stringResource(R.string.nutrition_accept), onClick = actions::accept, modifier = Modifier.testTag(NutritionTags.ACCEPT))
        SecondaryButton(
            text = stringResource(if (changed == null) R.string.nutrition_discard else R.string.nutrition_keep_current),
            onClick = actions::discard,
            modifier = Modifier.testTag(NutritionTags.DISCARD),
        )
    }
}

@Composable
private fun ActiveSection(plan: WeeklyNutritionPlan, actions: NutritionActions) {
    Column(Modifier.testTag(NutritionTags.ACTIVE), verticalArrangement = Arrangement.spacedBy(Marea.spacing.lg)) {
        SectionHeading(stringResource(R.string.nutrition_active_title))
        SupportingText(stringResource(R.string.nutrition_active_hint))
        plan.days.forEach { day -> DayCard(day, highlighted = null, onMeal = actions::openMeal) }
        SeasonalityCard(plan.seasonalityNotes)
        GroceryCard(plan.groceryList, onChecked = actions::setChecked)
    }
}

@Composable
private fun SectionHeading(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleLarge,
        color = MaterialTheme.colorScheme.onBackground,
        modifier = Modifier.semantics { heading() },
    )
}

@Composable
private fun DayCard(day: MenuDay, highlighted: ReplaceTarget?, onMeal: ((ReplaceTarget) -> Unit)?) {
    SectionCard {
        Text(
            text = stringResource(R.string.nutrition_day, day.dayIndex),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.semantics { heading() },
        )
        if (day.batchCookingFlag == true) InfoChip(R.drawable.ic_food, stringResource(R.string.nutrition_day_batch))
        if (!day.enabled) SupportingText(stringResource(R.string.nutrition_day_disabled))
        day.meals.forEachIndexed { index, meal ->
            val target = ReplaceTarget(day.dayIndex, index)
            MealCard(
                meal = meal,
                highlighted = highlighted == target,
                onClick = onMeal?.let { open -> { open(target) } },
                modifier = Modifier.testTag(NutritionTags.meal(day.dayIndex, index)),
                slotTag = NutritionTags.mealSlot(day.dayIndex, index),
            )
        }
    }
}

/** The es-ES label of a slot, shown above the meal. */
@StringRes
internal fun MealSlot.labelRes(): Int = when (this) {
    MealSlot.BREAKFAST -> R.string.nutrition_slot_breakfast
    MealSlot.LUNCH -> R.string.nutrition_slot_lunch
    MealSlot.DINNER -> R.string.nutrition_slot_dinner
}

/** A meal; on the active plan it opens the meal dialog. The new meal of a replacement is marked by icon + label. */
@Composable
private fun MealCard(meal: Meal, highlighted: Boolean, onClick: (() -> Unit)?, modifier: Modifier = Modifier, slotTag: String? = null) {
    val openLabel = stringResource(R.string.nutrition_meal_open)
    val clickable = if (onClick != null) Modifier.clickable(onClickLabel = openLabel, role = Role.Button, onClick = onClick) else Modifier
    Surface(
        shape = MaterialTheme.shapes.small,
        color = if (highlighted) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
        contentColor = if (highlighted) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(if (highlighted) 2.dp else 1.dp, if (highlighted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = Marea.spacing.touchTarget)
            .then(clickable),
    ) {
        Column(Modifier.padding(Marea.spacing.md), verticalArrangement = Arrangement.spacedBy(Marea.spacing.xs)) {
            if (highlighted) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(painterResource(R.drawable.ic_star), contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(Marea.spacing.xs))
                    Text(
                        stringResource(R.string.nutrition_changed),
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.testTag(NutritionTags.CHANGED_LABEL),
                    )
                }
            }
            meal.slot?.let { slot ->
                Text(
                    stringResource(slot.labelRes()),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = if (slotTag != null) Modifier.testTag(slotTag) else Modifier,
                )
            }
            Text(meal.name, style = MaterialTheme.typography.titleMedium)
            Text(
                stringResource(R.string.nutrition_ingredients, meal.ingredients.joinToString(", ") { it.name.trim() }),
                style = MaterialTheme.typography.bodyMedium,
            )
            meal.digestiveTags?.let { DigestiveChips(it) }
        }
    }
}

/** Digestive-tolerance tags as icon + label (never color alone). Informational: they never block a meal. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DigestiveChips(tags: DigestiveTags) {
    val free = R.drawable.ic_glyph_check
    val present = R.drawable.ic_dot
    FlowRow(horizontalArrangement = Arrangement.spacedBy(Marea.spacing.xs), verticalArrangement = Arrangement.spacedBy(Marea.spacing.xs)) {
        InfoChip(if (tags.gluten) present else free, stringResource(if (tags.gluten) R.string.tag_gluten_yes else R.string.tag_gluten_no))
        InfoChip(if (tags.dairyCasein) present else free, stringResource(if (tags.dairyCasein) R.string.tag_dairy_yes else R.string.tag_dairy_no))
        InfoChip(levelIcon(tags.histamine), stringResource(histamineText(tags.histamine)))
        InfoChip(if (tags.legumesLectins) present else free, stringResource(if (tags.legumesLectins) R.string.tag_legumes_yes else R.string.tag_legumes_no))
        InfoChip(levelIcon(tags.fodmap), stringResource(fodmapText(tags.fodmap)))
    }
}

@DrawableRes
private fun levelIcon(level: DigestiveLevel): Int = if (level == DigestiveLevel.LOW) R.drawable.ic_glyph_check else R.drawable.ic_dot

@StringRes
private fun histamineText(level: DigestiveLevel): Int = when (level) {
    DigestiveLevel.LOW -> R.string.tag_histamine_low
    DigestiveLevel.MEDIUM -> R.string.tag_histamine_medium
    DigestiveLevel.HIGH -> R.string.tag_histamine_high
}

@StringRes
private fun fodmapText(level: DigestiveLevel): Int = when (level) {
    DigestiveLevel.LOW -> R.string.tag_fodmap_low
    DigestiveLevel.MEDIUM -> R.string.tag_fodmap_medium
    DigestiveLevel.HIGH -> R.string.tag_fodmap_high
}

/** A small, non-interactive label chip; the text wraps instead of clipping at large font scales. */
@Composable
private fun InfoChip(@DrawableRes icon: Int, text: String) {
    Surface(
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = Marea.spacing.sm, vertical = Marea.spacing.xs),
        ) {
            Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(Marea.spacing.xs))
            Text(text, style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
private fun SeasonalityCard(notes: List<String>) {
    if (notes.isEmpty()) return
    SectionCard {
        Text(stringResource(R.string.nutrition_seasonality_title), style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
        notes.forEach { SupportingText(it) }
    }
}

/** WEL-3: [items] is the list the device derived from the enabled days; ticking a line persists it. */
@Composable
private fun GroceryCard(items: List<GroceryItem>, onChecked: (GroceryItem, Boolean) -> Unit) {
    SectionCard(Modifier.testTag(NutritionTags.GROCERY)) {
        Text(stringResource(R.string.nutrition_grocery_title), style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
        SupportingText(stringResource(R.string.nutrition_grocery_hint))
        items.groupBy { it.category }.forEach { (category, lines) ->
            Text(
                stringResource(categoryText(category)),
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier
                    .padding(top = Marea.spacing.sm)
                    .semantics { heading() },
            )
            lines.forEach { item ->
                CheckboxRow(
                    text = stringResource(R.string.nutrition_grocery_line, item.displayName, quantityText(item.quantity, item.unit)),
                    checked = item.checked,
                    onCheckedChange = { onChecked(item, it) },
                    modifier = Modifier.testTag(NutritionTags.grocery(item)),
                )
            }
        }
    }
}

@StringRes
private fun categoryText(category: GroceryCategory): Int = when (category) {
    GroceryCategory.PRODUCE -> R.string.category_produce
    GroceryCategory.FRUIT -> R.string.category_fruit
    GroceryCategory.FISH -> R.string.category_fish
    GroceryCategory.MEAT -> R.string.category_meat
    GroceryCategory.EGGS -> R.string.category_eggs
    GroceryCategory.DAIRY -> R.string.category_dairy
    GroceryCategory.DAIRY_ALT -> R.string.category_dairy_alt
    GroceryCategory.LEGUMES -> R.string.category_legumes
    GroceryCategory.GRAINS -> R.string.category_grains
    GroceryCategory.NUTS -> R.string.category_nuts
    GroceryCategory.SPICES -> R.string.category_spices
    GroceryCategory.PANTRY -> R.string.category_pantry
    GroceryCategory.FROZEN -> R.string.category_frozen
    GroceryCategory.OTHER -> R.string.category_other
}

/** "300 g", "1,5 cucharadas". Quantities are shown in base units (kg and l are converted). */
@Composable
private fun quantityText(quantity: Double, unit: MeasureUnit): String {
    val amount = quantity * unit.toBaseFactor
    val locale = LocalConfiguration.current.locales[0]
    val number = remember(amount, locale) { NumberFormat.getNumberInstance(locale).apply { maximumFractionDigits = 2 }.format(amount) }
    val count = if (amount == 1.0) 1 else 2
    return when (unit.baseUnit) {
        MeasureUnit.G, MeasureUnit.KG -> stringResource(R.string.unit_g, number)
        MeasureUnit.ML, MeasureUnit.L -> stringResource(R.string.unit_ml, number)
        MeasureUnit.UNIT -> pluralStringResource(R.plurals.unit_unit, count, number)
        MeasureUnit.TBSP -> pluralStringResource(R.plurals.unit_tbsp, count, number)
        MeasureUnit.TSP -> pluralStringResource(R.plurals.unit_tsp, count, number)
        MeasureUnit.CLOVE -> pluralStringResource(R.plurals.unit_clove, count, number)
        MeasureUnit.BUNCH -> pluralStringResource(R.plurals.unit_bunch, count, number)
        MeasureUnit.PINCH -> pluralStringResource(R.plurals.unit_pinch, count, number)
    }
}

/**
 * Tap a meal (1), "Cambiar este plato" (2), type one message, "Enviar" (3): P5-S4. The body scrolls, so it never
 * clips at 200 % text; the message field takes focus by itself, so typing needs no extra tap.
 */
@Composable
private fun MealDialog(editor: MealEditor, meal: Meal, actions: NutritionActions) {
    AlertDialog(
        onDismissRequest = actions::closeEditor,
        modifier = Modifier.testTag(NutritionTags.MEAL_DIALOG),
        title = { Text(meal.name) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(Marea.spacing.sm)) {
                if (!editor.writing) {
                    meal.ingredients.forEach { IngredientLine(it) }
                    meal.digestiveTags?.let { DigestiveChips(it) }
                } else {
                    Text(stringResource(R.string.nutrition_message_label), style = MaterialTheme.typography.bodyLarge)
                    val focus = remember { FocusRequester() }
                    OutlinedTextField(
                        value = editor.message,
                        onValueChange = actions::setMessage,
                        placeholder = { Text(stringResource(R.string.nutrition_message_placeholder)) },
                        minLines = 2,
                        maxLines = 5,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(focus)
                            .testTag(NutritionTags.MESSAGE),
                    )
                    LaunchedEffect(Unit) { focus.requestFocus() }
                }
            }
        },
        confirmButton = {
            if (!editor.writing) {
                TextButton(onClick = actions::startReplace, modifier = Modifier.testTag(NutritionTags.CHANGE_MEAL)) {
                    Text(stringResource(R.string.nutrition_change_meal))
                }
            } else {
                TextButton(onClick = actions::sendReplace, enabled = editor.canSend, modifier = Modifier.testTag(NutritionTags.SEND)) {
                    Text(stringResource(R.string.nutrition_send))
                }
            }
        },
        dismissButton = {
            TextButton(onClick = actions::closeEditor, modifier = Modifier.testTag(NutritionTags.CLOSE_DIALOG)) {
                Text(stringResource(if (editor.writing) R.string.nutrition_cancel else R.string.nutrition_close))
            }
        },
    )
}

@Composable
private fun IngredientLine(ingredient: Ingredient) {
    SupportingText(stringResource(R.string.nutrition_grocery_line, ingredient.name.trim(), quantityText(ingredient.quantity, ingredient.unit)))
}

private val previewPlan = WeeklyNutritionPlan(
    days = listOf(
        MenuDay(
            dayIndex = 1,
            enabled = true,
            batchCookingFlag = true,
            meals = listOf(
                Meal(
                    name = "Crema de calabaza con lentejas rojas",
                    ingredients = listOf(Ingredient("Calabaza", 250.0, MeasureUnit.G, GroceryCategory.PRODUCE), Ingredient("Lentejas rojas", 60.0, MeasureUnit.G, GroceryCategory.LEGUMES)),
                    microbiotaTags = listOf("fibra"),
                    digestiveTags = DigestiveTags(false, false, DigestiveLevel.LOW, true, DigestiveLevel.MEDIUM),
                ),
            ),
        ),
    ),
    groceryList = emptyList(),
    seasonalityNotes = listOf("La calabaza está en temporada en otoño."),
).withDeviceGroceryList()

@MareaPreviews
@Composable
private fun NutritionActivePreview() {
    MareaTheme {
        NutritionScreen(NutritionUiState(loading = false, active = previewPlan), NoNutritionActions, PaddingValues())
    }
}

@MareaPreviews
@Composable
private fun NutritionProposalPreview() {
    MareaTheme {
        NutritionScreen(NutritionUiState(loading = false, proposal = PlanProposal(previewPlan, ReplaceTarget(1, 0))), NoNutritionActions, PaddingValues())
    }
}

/** Actions that do nothing, for previews and for rendering the screen from a fixed state in tests. */
internal object NoNutritionActions : NutritionActions {
    override fun setBatchCooking(enabled: Boolean) = Unit

    override fun generate() = Unit

    override fun accept() = Unit

    override fun discard() = Unit

    override fun retry() = Unit

    override fun dismissNotice() = Unit

    override fun openMeal(target: ReplaceTarget) = Unit

    override fun startReplace() = Unit

    override fun setMessage(message: String) = Unit

    override fun sendReplace() = Unit

    override fun closeEditor() = Unit

    override fun setChecked(item: GroceryItem, checked: Boolean) = Unit
}
