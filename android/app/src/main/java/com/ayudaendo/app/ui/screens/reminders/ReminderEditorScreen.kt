package com.ayudaendo.app.ui.screens.reminders

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.ayudaendo.app.R
import com.ayudaendo.app.data.reminder.ReminderNotifications
import com.ayudaendo.app.ui.components.ChoiceChips
import com.ayudaendo.app.ui.components.ChoiceOption
import com.ayudaendo.app.ui.components.EraseConfirmDialog
import com.ayudaendo.app.ui.components.MareaPreviews
import com.ayudaendo.app.ui.components.PrimaryButton
import com.ayudaendo.app.ui.components.QuestionTitle
import com.ayudaendo.app.ui.components.ScreenColumn
import com.ayudaendo.app.ui.components.ScreenTitle
import com.ayudaendo.app.ui.components.SecondaryButton
import com.ayudaendo.app.ui.components.SectionCard
import com.ayudaendo.app.ui.components.TimePickerDialog
import com.ayudaendo.app.ui.theme.Marea
import com.ayudaendo.app.ui.theme.MareaShapeTokens
import com.ayudaendo.app.ui.theme.MareaTheme
import com.ayudaendo.shared.reminder.AlertOffset
import com.ayudaendo.shared.reminder.ReminderError
import com.ayudaendo.shared.reminder.ReminderRules

object ReminderEditorTags {
    const val NAME = "reminder_name"
    const val COUNTER = "reminder_name_counter"
    const val ADD_TIME = "reminder_add_time"
    const val ERRORS = "reminder_errors"
    const val SAVE_FAILED = "reminder_save_failed"
    const val SAVE = "reminder_save"
    const val DELETE = "reminder_delete"
    const val DELETE_CONFIRM = "reminder_delete_confirm"
    const val DELETE_CANCEL = "reminder_delete_cancel"
    const val CANCEL = "reminder_cancel"

    fun time(minute: Int) = "reminder_time_$minute"

    fun removeTime(minute: Int) = "reminder_remove_time_$minute"

    fun day(isoDay: Int) = "reminder_day_$isoDay"
}

interface ReminderEditorActions {
    fun setName(name: String)

    fun addTime(minuteOfDay: Int)

    fun changeTime(old: Int, new: Int)

    fun removeTime(minuteOfDay: Int)

    fun toggleDay(isoDay: Int)

    fun setAlert(offset: AlertOffset)

    fun save()

    fun delete()

    fun cancel()
}

/** For previews and fit tests. */
object NoReminderEditorActions : ReminderEditorActions {
    override fun setName(name: String) = Unit

    override fun addTime(minuteOfDay: Int) = Unit

    override fun changeTime(old: Int, new: Int) = Unit

    override fun removeTime(minuteOfDay: Int) = Unit

    override fun toggleDay(isoDay: Int) = Unit

    override fun setAlert(offset: AlertOffset) = Unit

    override fun save() = Unit

    override fun delete() = Unit

    override fun cancel() = Unit
}

/**
 * The editor with its platform side: after a save, POST_NOTIFICATIONS is requested when it is missing (API 33+),
 * as the daily reminder does when it is turned on; the screen closes whatever the answer.
 */
@Composable
fun ReminderEditorRoute(viewModel: ReminderEditorViewModel, state: ReminderEditorUiState, onClose: () -> Unit, contentPadding: PaddingValues) {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { onClose() }
    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                ReminderEditorEvent.Saved ->
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !ReminderNotifications.canNotify(context)) {
                        launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        onClose()
                    }
                ReminderEditorEvent.Deleted, ReminderEditorEvent.Missing -> onClose()
            }
        }
    }
    val actions = remember(viewModel) {
        object : ReminderEditorActions {
            override fun setName(name: String) = viewModel.setName(name)

            override fun addTime(minuteOfDay: Int) = viewModel.addTime(minuteOfDay)

            override fun changeTime(old: Int, new: Int) = viewModel.changeTime(old, new)

            override fun removeTime(minuteOfDay: Int) = viewModel.removeTime(minuteOfDay)

            override fun toggleDay(isoDay: Int) = viewModel.toggleDay(isoDay)

            override fun setAlert(offset: AlertOffset) = viewModel.setAlert(offset)

            override fun save() = viewModel.save()

            override fun delete() = viewModel.delete()

            override fun cancel() = onClose()
        }
    }
    ReminderEditorScreen(state, actions, contentPadding)
}

/** A new time, or the time being changed. */
private const val NEW_TIME = -1
private const val DEFAULT_NEW_TIME = 9 * 60

/**
 * "Nuevo recordatorio" / "Editar recordatorio" (S2): a name (required, at most 60 characters, with a counter), one or
 * more times, the days of the week, the alert, and save, delete (after a confirmation) or cancel. Every validation
 * error shows at once, in calm words.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ReminderEditorScreen(state: ReminderEditorUiState, actions: ReminderEditorActions, contentPadding: PaddingValues) {
    var editingTime by rememberSaveable { mutableStateOf<Int?>(null) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    ScreenColumn(contentPadding) {
        ScreenTitle(stringResource(if (state.isNew) R.string.reminders_editor_new_title else R.string.reminders_editor_edit_title), onBack = actions::cancel)
        if (state.loading) return@ScreenColumn

        val nameError = state.errors.any { it == ReminderError.NAME_REQUIRED || it == ReminderError.NAME_TOO_LONG }
        OutlinedTextField(
            value = state.name,
            onValueChange = actions::setName,
            label = { Text(stringResource(R.string.reminders_name_label)) },
            placeholder = { Text(stringResource(R.string.reminders_name_placeholder)) },
            supportingText = {
                Text(
                    stringResource(R.string.reminders_name_counter, state.nameLength, ReminderRules.NAME_MAX_LENGTH),
                    textAlign = TextAlign.End,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag(ReminderEditorTags.COUNTER),
                )
            },
            isError = nameError,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            modifier = Modifier
                .fillMaxWidth()
                .testTag(ReminderEditorTags.NAME),
        )

        SectionCard {
            QuestionTitle(stringResource(R.string.reminders_times_label))
            state.times.forEachIndexed { index, minute ->
                val label = ReminderRules.timeLabel(minute)
                val change = "${stringResource(R.string.reminders_time_label, index + 1)}: $label"
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Marea.spacing.sm)) {
                    SecondaryButton(
                        label,
                        onClick = { editingTime = minute },
                        modifier = Modifier
                            .weight(1f)
                            .semantics { contentDescription = change }
                            .testTag(ReminderEditorTags.time(minute)),
                    )
                    IconButton(
                        onClick = { actions.removeTime(minute) },
                        modifier = Modifier
                            .sizeIn(minWidth = Marea.spacing.touchTarget, minHeight = Marea.spacing.touchTarget)
                            .testTag(ReminderEditorTags.removeTime(minute)),
                    ) {
                        Icon(painterResource(R.drawable.ic_remove), contentDescription = stringResource(R.string.reminders_remove_time, label))
                    }
                }
            }
            SecondaryButton(stringResource(R.string.reminders_add_time), onClick = { editingTime = NEW_TIME }, modifier = Modifier.testTag(ReminderEditorTags.ADD_TIME))
        }

        SectionCard {
            QuestionTitle(stringResource(R.string.reminders_days_label))
            val short = (1..7).map { stringResource(ReminderLabels.dayShort(it)) }
            val full = (1..7).map { stringResource(ReminderLabels.dayFull(it)) }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Marea.spacing.sm), verticalArrangement = Arrangement.spacedBy(Marea.spacing.sm)) {
                (1..7).forEach { day ->
                    val checked = day in state.days
                    Surface(
                        checked = checked,
                        onCheckedChange = { actions.toggleDay(day) },
                        shape = MaterialTheme.shapes.small,
                        color = if (checked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
                        contentColor = if (checked) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                        border = BorderStroke(if (checked) 2.dp else 1.dp, if (checked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline),
                        modifier = Modifier
                            .sizeIn(minWidth = Marea.spacing.touchTarget, minHeight = Marea.spacing.touchTarget)
                            .semantics {
                                contentDescription = full[day - 1]
                                role = Role.Checkbox
                            }
                            .testTag(ReminderEditorTags.day(day)),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(short[day - 1], style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
                        }
                    }
                }
            }
        }

        SectionCard {
            QuestionTitle(stringResource(R.string.reminders_alert_label))
            ChoiceChips(
                options = AlertOffset.entries.map { ChoiceOption(it, stringResource(ReminderLabels.alert(it))) },
                selected = state.alertOffset,
                onSelect = actions::setAlert,
            )
        }

        if (state.errors.isNotEmpty()) {
            Column(
                verticalArrangement = Arrangement.spacedBy(Marea.spacing.xs),
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics { liveRegion = LiveRegionMode.Polite }
                    .testTag(ReminderEditorTags.ERRORS),
            ) {
                val resources = LocalResources.current
                state.errors.forEach { error ->
                    Text(ReminderLabels.errorText(resources, error), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.error)
                }
            }
        }
        if (state.saveFailed) {
            Text(
                stringResource(R.string.reminders_action_failed),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics { liveRegion = LiveRegionMode.Polite }
                    .testTag(ReminderEditorTags.SAVE_FAILED),
            )
        }

        PrimaryButton(stringResource(R.string.reminders_save), actions::save, Modifier.testTag(ReminderEditorTags.SAVE), enabled = !state.saving)
        if (!state.isNew) {
            Button(
                onClick = { confirmDelete = true },
                shape = MareaShapeTokens.action,
                colors = ButtonDefaults.buttonColors(containerColor = Marea.status.alert, contentColor = Marea.status.onAlert),
                contentPadding = PaddingValues(horizontal = Marea.spacing.lg, vertical = Marea.spacing.md),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = Marea.spacing.touchTarget)
                    .testTag(ReminderEditorTags.DELETE),
            ) {
                Text(stringResource(R.string.reminders_delete), style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
            }
        }
        SecondaryButton(stringResource(R.string.reminders_cancel), actions::cancel, Modifier.testTag(ReminderEditorTags.CANCEL))
    }

    editingTime?.let { editing ->
        TimePickerDialog(
            // "Hora 1", "Hora 2"…: the number of the time being picked.
            title = stringResource(R.string.reminders_time_label, if (editing == NEW_TIME) state.times.size + 1 else state.times.indexOf(editing) + 1),
            initialMinute = if (editing == NEW_TIME) DEFAULT_NEW_TIME else editing,
            onPicked = { minute ->
                editingTime = null
                if (editing == NEW_TIME) actions.addTime(minute) else actions.changeTime(editing, minute)
            },
            onDismiss = { editingTime = null },
        )
    }
    if (confirmDelete) {
        EraseConfirmDialog(
            title = stringResource(R.string.reminders_delete_title),
            body = stringResource(R.string.reminders_delete_body),
            confirmLabel = stringResource(R.string.reminders_delete_confirm),
            onConfirm = {
                confirmDelete = false
                actions.delete()
            },
            onDismiss = { confirmDelete = false },
            confirmTag = ReminderEditorTags.DELETE_CONFIRM,
            cancelTag = ReminderEditorTags.DELETE_CANCEL,
        )
    }
}

@MareaPreviews
@Composable
private fun ReminderEditorPreview() {
    MareaTheme {
        ReminderEditorScreen(
            ReminderEditorUiState(isNew = false, name = "Paseo", times = listOf(510, 1_200), days = listOf(1, 3, 5), alertOffset = AlertOffset.MIN_10),
            NoReminderEditorActions,
            PaddingValues(),
        )
    }
}
