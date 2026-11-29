package com.ayudaendo.app.ui.screens.reminders

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.ayudaendo.app.R
import com.ayudaendo.app.data.reminder.ReminderNotifications
import com.ayudaendo.app.ui.components.MareaPreviews
import com.ayudaendo.app.ui.components.PrimaryButton
import com.ayudaendo.app.ui.components.QuestionTitle
import com.ayudaendo.app.ui.components.ScreenColumn
import com.ayudaendo.app.ui.components.ScreenTitle
import com.ayudaendo.app.ui.components.SecondaryButton
import com.ayudaendo.app.ui.components.SectionCard
import com.ayudaendo.app.ui.components.SupportingText
import com.ayudaendo.app.ui.screens.home.DateChangeEffect
import com.ayudaendo.app.ui.theme.Marea
import com.ayudaendo.app.ui.theme.MareaTheme
import com.ayudaendo.shared.reminder.AlertOffset
import com.ayudaendo.shared.reminder.DayItem
import com.ayudaendo.shared.reminder.Reminder
import com.ayudaendo.shared.reminder.ReminderError
import com.ayudaendo.shared.reminder.ReminderRules
import com.ayudaendo.shared.reminder.ReminderSchedule
import java.time.LocalDate

object RemindersTags {
    const val TODAY = "reminders_today"
    const val TODAY_EMPTY = "reminders_today_empty"
    const val LIST_EMPTY = "reminders_list_empty"
    const val UNAVAILABLE = "reminders_unavailable"
    const val ADD = "reminders_add"
    const val EXPORT = "reminders_export"
    const val NOTIFICATIONS_NOTE = "reminders_notifications_note"
    const val EXACT_NOTE = "reminders_exact_note"
    const val EXACT_OPEN = "reminders_exact_open"

    fun done(key: String) = "reminders_done_$key"

    fun marked(key: String) = "reminders_marked_$key"

    fun undo(key: String) = "reminders_undo_$key"

    fun reminder(id: String) = "reminders_item_$id"
}

interface RemindersActions {
    fun markDone(item: DayItem)

    fun undo(item: DayItem)

    fun add()

    fun edit(reminderId: String)

    fun export()

    fun openExactAlarmSettings()

    fun back()
}

/** For previews and fit tests. */
object NoRemindersActions : RemindersActions {
    override fun markDone(item: DayItem) = Unit

    override fun undo(item: DayItem) = Unit

    override fun add() = Unit

    override fun edit(reminderId: String) = Unit

    override fun export() = Unit

    override fun openExactAlarmSettings() = Unit

    override fun back() = Unit
}

/** The note about notifications: none when they are allowed, otherwise where to allow them (as on iOS). */
enum class NotificationNote { NONE, OFF }

/**
 * "Recordatorios" with its platform side: "today" and the exact-alarm state are read again whenever the screen
 * returns or the date changes, and so is whether notifications are allowed (the editor asks for them after a save);
 * the exact-alarm note opens the system setting for this app.
 */
@Composable
fun RemindersRoute(
    viewModel: RemindersViewModel,
    state: RemindersUiState,
    onBack: () -> Unit,
    onAdd: () -> Unit,
    onEdit: (String) -> Unit,
    onExport: () -> Unit,
    contentPadding: PaddingValues,
) {
    val context = LocalContext.current
    var canNotify by remember { mutableStateOf(ReminderNotifications.canNotify(context)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        viewModel.refresh()
        canNotify = ReminderNotifications.canNotify(context)
    }
    DateChangeEffect(onDateChanged = viewModel::refresh)
    val actions = remember(viewModel) {
        object : RemindersActions {
            override fun markDone(item: DayItem) = viewModel.markDone(item)

            override fun undo(item: DayItem) = viewModel.undo(item)

            override fun add() = onAdd()

            override fun edit(reminderId: String) = onEdit(reminderId)

            override fun export() = onExport()

            override fun openExactAlarmSettings() {
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
                try {
                    context.startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.fromParts("package", context.packageName, null)))
                } catch (_: ActivityNotFoundException) {
                    // No such settings page on this device: the alerts keep firing, a little later.
                }
            }

            override fun back() = onBack()
        }
    }
    val note = if (canNotify) NotificationNote.NONE else NotificationNote.OFF
    RemindersScreen(state, note, actions, contentPadding)
}

/**
 * "Recordatorios" (S2, S3): today's occurrences by time, each with "Hecho" or, once done, the time it was marked and
 * "Deshacer" while it is still that day; the reminders with their times, days and alert; "Añadir recordatorio" and
 * "Exportar recordatorios". Notes about notifications and exact alarms are calm and optional.
 */
@Composable
fun RemindersScreen(state: RemindersUiState, notificationNote: NotificationNote, actions: RemindersActions, contentPadding: PaddingValues) {
    ScreenColumn(contentPadding) {
        ScreenTitle(stringResource(R.string.reminders_title), onBack = actions::back)
        SupportingText(stringResource(R.string.reminders_intro))

        if (notificationNote != NotificationNote.NONE) {
            SectionCard(Modifier.testTag(RemindersTags.NOTIFICATIONS_NOTE)) {
                SupportingText(stringResource(R.string.reminders_notifications_denied))
            }
        }
        if (!state.exactAlarmsAllowed && state.reminders.isNotEmpty() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            SectionCard(Modifier.testTag(RemindersTags.EXACT_NOTE)) {
                SupportingText(stringResource(R.string.reminders_exact_off))
                SecondaryButton(stringResource(R.string.reminders_exact_open), actions::openExactAlarmSettings, Modifier.testTag(RemindersTags.EXACT_OPEN))
            }
        }

        when {
            state.loading -> Unit
            state.failed -> Message(R.string.reminders_load_failed, RemindersTags.UNAVAILABLE)
            else -> {
                TodayCard(state, actions)
                ReminderListCard(state.reminders, actions)
            }
        }

        PrimaryButton(stringResource(R.string.reminders_add), actions::add, Modifier.testTag(RemindersTags.ADD))
        SecondaryButton(stringResource(R.string.reminders_export), actions::export, Modifier.testTag(RemindersTags.EXPORT))
    }
}

@Composable
private fun TodayCard(state: RemindersUiState, actions: RemindersActions) {
    SectionCard(Modifier.testTag(RemindersTags.TODAY)) {
        QuestionTitle(stringResource(R.string.reminders_today_title))
        if (state.todayItems.isEmpty()) {
            SupportingText(stringResource(R.string.reminders_today_empty), Modifier.testTag(RemindersTags.TODAY_EMPTY))
        }
        state.todayItems.forEachIndexed { index, item ->
            if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            val name = item.occurrence.name
            val time = ReminderRules.timeLabel(item.occurrence.minuteOfDay)
            val key = item.occurrence.key
            Column(verticalArrangement = Arrangement.spacedBy(Marea.spacing.xs)) {
                Text(name, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                SupportingText(stringResource(R.string.reminders_notification_body, time))
                val entry = item.entry
                if (entry == null) {
                    val description = stringResource(R.string.reminders_done_description, name, time)
                    PrimaryButton(
                        stringResource(R.string.reminders_done),
                        { actions.markDone(item) },
                        Modifier
                            .semantics { contentDescription = description }
                            .testTag(RemindersTags.done(key)),
                    )
                } else {
                    Text(
                        stringResource(R.string.reminders_done_at, ReminderRules.timeLabel(entry.markedMinute)),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier
                            .semantics { liveRegion = LiveRegionMode.Polite }
                            .testTag(RemindersTags.marked(key)),
                    )
                    if (state.canUndo(item)) {
                        val description = stringResource(R.string.reminders_undo_description, name, time)
                        SecondaryButton(
                            stringResource(R.string.reminders_undo),
                            { actions.undo(item) },
                            Modifier
                                .semantics { contentDescription = description }
                                .testTag(RemindersTags.undo(key)),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ReminderListCard(reminders: List<Reminder>, actions: RemindersActions) {
    SectionCard {
        QuestionTitle(stringResource(R.string.reminders_list_title))
        if (reminders.isEmpty()) SupportingText(stringResource(R.string.reminders_list_empty), Modifier.testTag(RemindersTags.LIST_EMPTY))
        val shortDays = (1..7).map { stringResource(ReminderLabels.dayShort(it)) }
        val fullDays = (1..7).map { stringResource(ReminderLabels.dayFull(it)) }
        val everyDay = stringResource(R.string.reminders_every_day)
        reminders.forEach { reminder ->
            val days = ReminderRules.normalizedDays(reminder.days)
            val daysShown = if (days.size == 7) everyDay else days.joinToString(", ") { shortDays[it - 1] }
            val daysSpoken = if (days.size == 7) everyDay else days.joinToString(", ") { fullDays[it - 1] }
            val times = stringResource(R.string.reminders_item_times, ReminderRules.normalizedTimes(reminder.times).joinToString(" · ") { ReminderRules.timeLabel(it) })
            val daysText = stringResource(R.string.reminders_item_days, daysShown)
            val daysDescription = stringResource(R.string.reminders_item_days, daysSpoken)
            val alert = stringResource(R.string.reminders_item_alert, stringResource(ReminderLabels.alert(reminder.alertOffset)))
            val editLabel = stringResource(R.string.reminders_edit_description, reminder.name)
            Surface(
                shape = MaterialTheme.shapes.small,
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = Marea.spacing.touchTarget)
                    .clickable(onClickLabel = editLabel, role = Role.Button) { actions.edit(reminder.id) }
                    .testTag(RemindersTags.reminder(reminder.id)),
            ) {
                Column(Modifier.padding(Marea.spacing.md), verticalArrangement = Arrangement.spacedBy(Marea.spacing.xs)) {
                    Text(reminder.name, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                    SupportingText(times)
                    SupportingText(daysText, Modifier.semantics { contentDescription = daysDescription })
                    SupportingText(alert)
                }
            }
        }
    }
}

/** A calm status line, announced when it appears. */
@Composable
private fun Message(@StringRes text: Int, tag: String) {
    Text(
        text = stringResource(text),
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier
            .fillMaxWidth()
            .semantics { liveRegion = LiveRegionMode.Polite }
            .testTag(tag),
    )
}

/** The es-ES labels of the days, the alert choices and the validation errors, with the iOS keys. */
object ReminderLabels {
    private val SHORT_DAYS = intArrayOf(
        R.string.reminders_day_short_1, R.string.reminders_day_short_2, R.string.reminders_day_short_3, R.string.reminders_day_short_4,
        R.string.reminders_day_short_5, R.string.reminders_day_short_6, R.string.reminders_day_short_7,
    )
    private val FULL_DAYS = intArrayOf(
        R.string.reminders_day_full_1, R.string.reminders_day_full_2, R.string.reminders_day_full_3, R.string.reminders_day_full_4,
        R.string.reminders_day_full_5, R.string.reminders_day_full_6, R.string.reminders_day_full_7,
    )

    /** "L" … "D" for an ISO weekday (1 = Monday). */
    @StringRes
    fun dayShort(day: Int): Int = SHORT_DAYS[day - 1]

    /** "lunes" … "domingo", what TalkBack reads for a day. */
    @StringRes
    fun dayFull(day: Int): Int = FULL_DAYS[day - 1]

    @StringRes
    fun alert(offset: AlertOffset): Int = when (offset) {
        AlertOffset.AT_TIME -> R.string.reminders_alert_at_time
        AlertOffset.MIN_5 -> R.string.reminders_alert_min_5
        AlertOffset.MIN_10 -> R.string.reminders_alert_min_10
        AlertOffset.MIN_15 -> R.string.reminders_alert_min_15
        AlertOffset.MIN_30 -> R.string.reminders_alert_min_30
        AlertOffset.MIN_60 -> R.string.reminders_alert_min_60
    }

    /** The calm message for a validation error; the name limit is a placeholder of its text. */
    fun errorText(resources: android.content.res.Resources, error: ReminderError): String =
        if (error == ReminderError.NAME_TOO_LONG) resources.getString(error(error), ReminderRules.NAME_MAX_LENGTH) else resources.getString(error(error))

    @StringRes
    fun error(error: ReminderError): Int = when (error) {
        ReminderError.NAME_REQUIRED -> R.string.reminders_error_name_required
        ReminderError.NAME_TOO_LONG -> R.string.reminders_error_name_too_long
        ReminderError.NO_TIMES -> R.string.reminders_error_no_times
        ReminderError.TIME_OUT_OF_RANGE -> R.string.reminders_error_time_out_of_range
        ReminderError.NO_DAYS -> R.string.reminders_error_no_days
        ReminderError.DAY_OUT_OF_RANGE -> R.string.reminders_error_day_out_of_range
    }
}

@MareaPreviews
@Composable
private fun RemindersScreenPreview() {
    val today = LocalDate.of(2026, 11, 28)
    val reminder = Reminder("r-1", "Paseo", listOf(510, 1_200), listOf(1, 3, 6), AlertOffset.MIN_10)
    val items = ReminderSchedule.dayOccurrences(listOf(reminder), Math.toIntExact(today.toEpochDay())).map { DayItem(it, null) }
    MareaTheme {
        RemindersScreen(
            RemindersUiState(today, loading = false, todayItems = items, reminders = listOf(reminder)),
            NotificationNote.NONE,
            NoRemindersActions,
            PaddingValues(),
        )
    }
}
