package com.ayudaendo.app.ui.screens.calendar

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.ayudaendo.app.R
import com.ayudaendo.app.domain.model.DailyCheckIn
import com.ayudaendo.app.ui.components.Labels
import com.ayudaendo.app.ui.components.MareaPreviews
import com.ayudaendo.app.ui.components.ScreenColumn
import com.ayudaendo.app.ui.components.ScreenTitle
import com.ayudaendo.app.ui.components.SectionCard
import com.ayudaendo.app.ui.components.StatusBadge
import com.ayudaendo.app.ui.components.StatusIcon
import com.ayudaendo.app.ui.components.contentLocale
import com.ayudaendo.app.ui.components.longDateFormatter
import com.ayudaendo.app.ui.components.SupportingText
import com.ayudaendo.app.ui.components.statusFill
import com.ayudaendo.app.ui.theme.Marea
import com.ayudaendo.app.ui.theme.MareaTheme
import com.ayudaendo.shared.model.BleedingLevel
import com.ayudaendo.shared.model.CheckIn
import com.ayudaendo.shared.model.SafetyStatus
import com.ayudaendo.shared.model.TrafficLight
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.WeekFields
import java.util.Locale

interface CalendarActions {
    fun previousMonth()
    fun nextMonth()
    fun select(date: LocalDate)
}

object CalendarTags {
    const val GRID = "calendar_grid"
    const val PREVIOUS = "calendar_previous"
    const val NEXT = "calendar_next"
    fun day(date: LocalDate) = "calendar_day_$date"
}

/** Month heatmap: color + icon per logged day, tap for the summary. Cells grow with text, never clip. */
@Composable
fun CalendarScreen(state: CalendarUiState, actions: CalendarActions, contentPadding: PaddingValues) {
    val locale = contentLocale()
    val dayFormatter = longDateFormatter()
    ScreenColumn(contentPadding) {
        ScreenTitle(stringResource(R.string.nav_calendar))
        MonthHeader(state, actions, locale)
        MonthGrid(state, actions, locale, dayFormatter)
        Legend()
        val selected = state.selected
        if (selected == null) {
            SupportingText(stringResource(if (state.days.isEmpty()) R.string.calendar_empty_month else R.string.calendar_hint))
        } else {
            DayDetail(selected.format(dayFormatter), state.days[selected])
        }
    }
}

@Composable
private fun MonthHeader(state: CalendarUiState, actions: CalendarActions, locale: Locale) {
    val title = state.month.format(DateTimeFormatter.ofPattern("LLLL yyyy", locale)).replaceFirstChar { it.titlecase(locale) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = actions::previousMonth, modifier = Modifier.testTag(CalendarTags.PREVIOUS)) {
            Icon(painterResource(R.drawable.ic_chevron_left), contentDescription = stringResource(R.string.calendar_previous_month))
        }
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier
                .weight(1f)
                .semantics { heading() },
        )
        IconButton(onClick = actions::nextMonth, enabled = state.canGoNext, modifier = Modifier.testTag(CalendarTags.NEXT)) {
            Icon(painterResource(R.drawable.ic_chevron_right), contentDescription = stringResource(R.string.calendar_next_month))
        }
    }
}

@Composable
private fun MonthGrid(state: CalendarUiState, actions: CalendarActions, locale: Locale, dayFormatter: DateTimeFormatter) {
    val firstDayOfWeek = WeekFields.of(locale).firstDayOfWeek
    val weekDays = (0L until 7L).map { firstDayOfWeek.plus(it) }
    val leading = (state.month.atDay(1).dayOfWeek.value - firstDayOfWeek.value + 7) % 7
    val cells: List<LocalDate?> = List(leading) { null } + (1..state.month.lengthOfMonth()).map { state.month.atDay(it) }
    Column(Modifier.testTag(CalendarTags.GRID), verticalArrangement = Arrangement.spacedBy(Marea.spacing.xs)) {
        Row(Modifier.fillMaxWidth().clearAndSetSemantics { }) {
            weekDays.forEach { day: DayOfWeek ->
                Text(
                    text = day.getDisplayName(TextStyle.NARROW, locale),
                    style = MaterialTheme.typography.labelSmall,
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        cells.chunked(7).forEach { week ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Marea.spacing.xs)) {
                week.forEach { date ->
                    Box(Modifier.weight(1f)) {
                        if (date != null) DayCell(date, state, actions, dayFormatter)
                    }
                }
                repeat(7 - week.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun DayCell(date: LocalDate, state: CalendarUiState, actions: CalendarActions, dayFormatter: DateTimeFormatter) {
    val record = state.days[date]
    val light = record?.trafficLight
    val isSelected = date == state.selected
    val label = date.format(dayFormatter)
    val description = if (light == null) {
        stringResource(R.string.calendar_day_unlogged, label)
    } else {
        stringResource(R.string.calendar_day_logged, label, stringResource(Labels.status(light)))
    }
    val container = light?.let { statusFill(it).copy(alpha = 0.22f) } ?: MaterialTheme.colorScheme.surface
    Surface(
        shape = MaterialTheme.shapes.extraSmall,
        color = if (isSelected) MaterialTheme.colorScheme.primaryContainer else container,
        border = when {
            isSelected -> BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
            date == state.today -> BorderStroke(1.dp, MaterialTheme.colorScheme.primary)
            else -> null
        },
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = Marea.spacing.touchTarget)
            .selectable(selected = isSelected, onClick = { actions.select(date) })
            // The tag lives inside the cleared semantics: a testTag modifier after it would be cleared too.
            .clearAndSetSemantics {
                contentDescription = description
                selected = isSelected
                role = Role.Button
                testTag = CalendarTags.day(date)
            },
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.padding(vertical = Marea.spacing.xs),
        ) {
            Text(date.dayOfMonth.toString(), style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center)
            if (light != null) StatusIcon(light, size = 14.dp)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Legend() {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(Marea.spacing.md),
        verticalArrangement = Arrangement.spacedBy(Marea.spacing.sm),
    ) {
        TrafficLight.entries.reversed().forEach { StatusBadge(it) }
    }
}

@Composable
private fun DayDetail(title: String, record: DailyCheckIn?) {
    SectionCard {
        Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
        if (record == null) {
            SupportingText(stringResource(R.string.calendar_detail_unlogged))
            return@SectionCard
        }
        StatusBadge(record.trafficLight)
        val checkIn = record.checkIn
        DetailLine(stringResource(R.string.detail_pain, checkIn.painScore))
        checkIn.painOnset?.let { DetailLine(stringResource(R.string.detail_onset, stringResource(Labels.onset(it)))) }
        DetailLine(stringResource(R.string.detail_energy, stringResource(Labels.energy(checkIn.energy))))
        DetailLine(stringResource(R.string.detail_bloating, stringResource(Labels.bloating(checkIn.bloating))))
        DetailLine(stringResource(R.string.detail_bleeding, stringResource(Labels.bleeding(checkIn.bleedingLevel))))
        if (checkIn.symptoms.isNotEmpty()) {
            val names = checkIn.symptoms.sortedBy { it.name }.map { stringResource(Labels.symptom(it)) }
            DetailLine(stringResource(R.string.detail_symptoms, names.joinToString(", ")))
        }
        record.note?.let { DetailLine(stringResource(R.string.detail_note, it)) }
        if (record.safetyStatus == SafetyStatus.EMERGENCY_REDIRECT) {
            Text(stringResource(R.string.detail_emergency), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.error)
        }
    }
}

@Composable
private fun DetailLine(text: String) {
    Text(text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
}

private object NoCalendarActions : CalendarActions {
    override fun previousMonth() = Unit
    override fun nextMonth() = Unit
    override fun select(date: LocalDate) = Unit
}

@MareaPreviews
@Composable
private fun CalendarScreenPreview() {
    val today = LocalDate.of(2026, 11, 28)
    val record = DailyCheckIn(
        date = today.minusDays(2),
        checkIn = CheckIn(6, null, 2, 2, BleedingLevel.MODERATE, emptySet()),
        note = null,
        trafficLight = TrafficLight.YELLOW,
        safetyStatus = SafetyStatus.SAFE,
        emergencyReasons = emptyList(),
    )
    MareaTheme {
        CalendarScreen(
            state = CalendarUiState(
                month = YearMonth.from(today),
                today = today,
                days = mapOf(record.date to record, today to record.copy(date = today, trafficLight = TrafficLight.GREEN)),
                selected = record.date,
            ),
            actions = NoCalendarActions,
            contentPadding = PaddingValues(),
        )
    }
}
