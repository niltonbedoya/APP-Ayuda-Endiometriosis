package com.ayudaendo.app.ui.screens.home

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import com.ayudaendo.app.R
import com.ayudaendo.app.ui.components.CycleRing
import com.ayudaendo.app.ui.components.Labels
import com.ayudaendo.app.ui.components.MareaPreviews
import com.ayudaendo.app.ui.components.PrimaryButton
import com.ayudaendo.app.ui.components.ScreenColumn
import com.ayudaendo.app.ui.components.SectionCard
import com.ayudaendo.app.ui.components.StatusBadge
import com.ayudaendo.app.ui.components.SupportingText
import com.ayudaendo.app.ui.components.previewRingDays
import com.ayudaendo.app.ui.theme.MareaTheme
import com.ayudaendo.shared.model.TrafficLight

object HomeTags {
    const val CHECK_IN = "home_check_in"
    const val RING = "home_ring"
}

/** "Hoy": the cycle ring, today's status and the single primary action. No predictions until Phase 3. */
@Composable
fun HomeScreen(state: HomeUiState, onCheckIn: () -> Unit, contentPadding: PaddingValues) {
    ScreenColumn(contentPadding) {
        Text(
            text = stringResource(R.string.home_cycle_day, state.dayOfCycle),
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.semantics { heading() },
        )
        CycleRing(
            dayOfCycle = state.dayOfCycle,
            days = state.days,
            description = ringDescription(state),
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .testTag(HomeTags.RING),
        )
        SectionCard {
            if (state.today == null) {
                Text(stringResource(R.string.home_status_unlogged_title), style = MaterialTheme.typography.titleMedium)
                SupportingText(stringResource(R.string.home_status_unlogged_body))
            } else {
                SupportingText(stringResource(R.string.home_status_logged_title))
                StatusBadge(state.today)
                SupportingText(stringResource(R.string.home_status_logged_body))
            }
        }
        PrimaryButton(
            text = stringResource(R.string.home_cta),
            onClick = onCheckIn,
            modifier = Modifier.testTag(HomeTags.CHECK_IN),
        )
    }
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
            if (state.today == null) {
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
            state = HomeUiState(dayOfCycle = 23, days = previewRingDays, today = TrafficLight.YELLOW),
            onCheckIn = {},
            contentPadding = PaddingValues(),
        )
    }
}
