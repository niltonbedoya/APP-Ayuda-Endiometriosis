package com.ayudaendo.app.ui.screens.home

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.TextButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import com.ayudaendo.app.R
import com.ayudaendo.app.ui.components.CycleRing
import com.ayudaendo.app.ui.components.Labels
import com.ayudaendo.app.ui.components.MareaPreviews
import com.ayudaendo.app.ui.components.PrimaryButton
import com.ayudaendo.app.ui.components.ScreenColumn
import com.ayudaendo.app.ui.components.SecondaryButton
import com.ayudaendo.app.ui.components.SectionCard
import com.ayudaendo.app.ui.components.StatusBadge
import com.ayudaendo.app.ui.components.SupportingText
import com.ayudaendo.app.ui.components.previewRingDays
import com.ayudaendo.app.ui.theme.Marea
import com.ayudaendo.app.ui.theme.MareaTheme
import com.ayudaendo.shared.model.CyclePhase
import com.ayudaendo.shared.model.Intensity
import com.ayudaendo.shared.model.LowEnergyWindow
import com.ayudaendo.shared.model.TrafficLight

object HomeTags {
    const val CHECK_IN = "home_check_in"
    const val TODAY_NOTE = "home_today_note"
    const val RING = "home_ring"
    const val PHASE = "home_phase"
    const val STATUS = "home_status"
    const val RISK_WINDOW = "home_risk_window"
    const val LOW_CONFIDENCE = "home_low_confidence"
    const val OVERDUE = "home_overdue"
    const val LONG_OVERDUE = "home_long_overdue"
    const val EXPORT = "home_export"
    const val HELP = "home_help"
}

/**
 * "Hoy": cycle day and phase, the cycle ring, today's status (recorded, or "previsto" from the
 * on-device forecast), the next lower-energy window and the single primary action. The forecast is an
 * estimate from the user's own records: the copy says so and never sounds alarming. A quiet text entry to "Exportar mis registros"
 * (M2) and one to "Cuándo consultar" (WEL-1) sit below the primary action, so they never compete with it.
 */
@Composable
fun HomeScreen(
    state: HomeUiState,
    onCheckIn: () -> Unit,
    onOpenExport: () -> Unit,
    onOpenHelp: () -> Unit,
    contentPadding: PaddingValues,
    onOpenDayNote: (segmentIndex: Int) -> Unit = {},
    onOpenTodayNote: () -> Unit = {},
) {
    ScreenColumn(contentPadding) {
        Text(
            text = stringResource(R.string.home_cycle_day, state.dayOfCycle),
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.semantics { heading() },
        )
        Text(
            text = stringResource(phaseLabel(state.phase)),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.testTag(HomeTags.PHASE),
        )
        CycleRing(
            // The ring is capped for a stale last period; today then sits on its last segment.
            dayOfCycle = state.dayOfCycle.coerceAtMost(state.days.size),
            days = state.days,
            description = ringDescription(state),
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .testTag(HomeTags.RING),
            onDayClick = onOpenDayNote,
        )
        // A thin segment is a small target, so the same note is also one visible button away (TalkBack, VoiceOver).
        SecondaryButton(
            text = stringResource(R.string.day_note_today_button),
            onClick = onOpenTodayNote,
            modifier = Modifier.testTag(HomeTags.TODAY_NOTE),
        )
        SectionCard {
            if (state.todayProjected) {
                Text(stringResource(R.string.home_status_unlogged_title), style = MaterialTheme.typography.titleMedium)
                SupportingText(stringResource(R.string.home_status_unlogged_body))
                SupportingText(stringResource(R.string.home_status_projected_label))
                val projected = stringResource(R.string.home_status_projected_cd, stringResource(Labels.status(state.today)))
                Box(Modifier.testTag(HomeTags.STATUS).clearAndSetSemantics { contentDescription = projected }) {
                    StatusBadge(state.today)
                }
            } else {
                SupportingText(stringResource(R.string.home_status_logged_title))
                StatusBadge(state.today, modifier = Modifier.testTag(HomeTags.STATUS))
                SupportingText(stringResource(R.string.home_status_logged_body))
            }
        }
        SectionCard {
            Text(
                text = lowEnergyWindowText(state.lowEnergyWindow),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.testTag(HomeTags.RISK_WINDOW),
            )
            if (state.longOverdue) {
                SupportingText(stringResource(R.string.home_long_overdue), modifier = Modifier.testTag(HomeTags.LONG_OVERDUE))
            } else if (state.overdue) {
                SupportingText(stringResource(R.string.home_overdue), modifier = Modifier.testTag(HomeTags.OVERDUE))
            }
            if (state.lowConfidence) {
                SupportingText(stringResource(R.string.home_low_confidence), modifier = Modifier.testTag(HomeTags.LOW_CONFIDENCE))
            }
            SupportingText(stringResource(R.string.home_low_energy_note))
        }
        PrimaryButton(
            text = stringResource(R.string.home_cta),
            onClick = onCheckIn,
            modifier = Modifier.testTag(HomeTags.CHECK_IN),
        )
        TextButton(
            onClick = onOpenExport,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = Marea.spacing.touchTarget)
                .testTag(HomeTags.EXPORT),
        ) {
            Text(stringResource(R.string.export_entry_home), style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
        }
        TextButton(
            onClick = onOpenHelp,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = Marea.spacing.touchTarget)
                .testTag(HomeTags.HELP),
        ) {
            Text(stringResource(R.string.help_entry_home), style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
        }
    }
}

@StringRes
private fun phaseLabel(phase: CyclePhase): Int = when (phase) {
    CyclePhase.MENSTRUAL -> R.string.home_phase_menstrual
    CyclePhase.FOLLICULAR -> R.string.home_phase_follicular
    CyclePhase.OVULATORY -> R.string.home_phase_ovulatory
    CyclePhase.LUTEAL -> R.string.home_phase_luteal
}

/**
 * Window days are offsets from today, so "dentro de 4 a 8 días" needs no date formatting. The
 * contract keeps `startDay >= 1` (the window only covers the projected days), so it never reads "dentro de 0".
 */
@Composable
private fun lowEnergyWindowText(window: LowEnergyWindow): String =
    if (window.intensity == Intensity.LOW) {
        // A LOW window is only the calmest stretch ahead, not days of higher risk.
        stringResource(R.string.home_low_energy_none)
    } else if (window.startDay == window.endDay) {
        pluralStringResource(R.plurals.home_low_energy_single, window.startDay, window.startDay)
    } else {
        stringResource(R.string.home_low_energy_range, window.startDay, window.endDay)
    }

@Composable
private fun ringDescription(state: HomeUiState): String {
    val logged = state.days.filterNotNull()
    val parts = buildList {
        add(stringResource(R.string.ring_cd_position, state.dayOfCycle, state.days.size))
        add(pluralStringResource(R.plurals.ring_cd_logged, logged.size, logged.size))
        if (logged.isNotEmpty()) {
            add(
                stringResource(
                    R.string.ring_cd_breakdown,
                    logged.count { it == TrafficLight.GREEN },
                    logged.count { it == TrafficLight.YELLOW },
                    logged.count { it == TrafficLight.RED },
                ),
            )
        }
        add(
            if (state.todayProjected) {
                stringResource(R.string.ring_cd_today_unlogged)
            } else {
                stringResource(R.string.ring_cd_today_logged, stringResource(Labels.status(state.today)))
            },
        )
    }
    return parts.joinToString(" ")
}

@MareaPreviews
@Composable
private fun HomeScreenPreview() {
    MareaTheme {
        HomeScreen(
            state = HomeUiState(
                dayOfCycle = 23,
                days = previewRingDays,
                today = TrafficLight.YELLOW,
                todayProjected = true,
                phase = CyclePhase.LUTEAL,
                lowEnergyWindow = LowEnergyWindow(startDay = 4, endDay = 8, intensity = Intensity.MEDIUM),
                lowConfidence = true,
                overdue = false,
            ),
            onCheckIn = {},
            onOpenExport = {},
            onOpenHelp = {},
            contentPadding = PaddingValues(),
        )
    }
}
