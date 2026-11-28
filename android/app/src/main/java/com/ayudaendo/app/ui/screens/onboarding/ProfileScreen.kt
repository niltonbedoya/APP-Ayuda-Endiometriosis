package com.ayudaendo.app.ui.screens.onboarding

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.ayudaendo.app.R
import com.ayudaendo.app.domain.model.UserProfile
import com.ayudaendo.app.domain.profile.ProfileError
import com.ayudaendo.app.domain.profile.ProfileInput
import com.ayudaendo.app.ui.components.CheckboxRow
import com.ayudaendo.app.ui.components.DayStepper
import com.ayudaendo.app.ui.components.MareaPreviews
import com.ayudaendo.app.ui.components.PrimaryButton
import com.ayudaendo.app.ui.components.QuestionTitle
import com.ayudaendo.app.ui.components.ScreenColumn
import com.ayudaendo.app.ui.components.ScreenTitle
import com.ayudaendo.app.ui.components.SecondaryButton
import com.ayudaendo.app.ui.components.SectionCard
import com.ayudaendo.app.ui.components.SupportingText
import com.ayudaendo.app.ui.components.longDateFormatter
import com.ayudaendo.app.ui.theme.MareaTheme
import com.ayudaendo.shared.model.RiskProfile
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

object ProfileTags {
    const val SAVE = "profile_save"
    const val LAST_PERIOD = "profile_last_period"
}

/** Onboarding (no back, "Empezar") or editing from Settings (back, "Guardar cambios"). */
@Composable
fun ProfileScreen(
    state: ProfileUiState,
    actions: ProfileActions,
    onBack: (() -> Unit)?,
    contentPadding: PaddingValues,
) {
    val input = state.input
    val editing = onBack != null
    var picking by rememberSaveable { mutableStateOf(false) }
    val dateFormatter = longDateFormatter()
    ScreenColumn(contentPadding) {
        ScreenTitle(stringResource(if (editing) R.string.profile_title_edit else R.string.profile_title_onboarding), onBack = onBack)
        if (!editing) SupportingText(stringResource(R.string.profile_intro))

        SectionCard {
            QuestionTitle(stringResource(R.string.profile_last_period_label))
            val date = input.lastPeriodStart
            SecondaryButton(
                text = date?.let {
                    stringResource(R.string.profile_last_period_change, it.format(dateFormatter))
                } ?: stringResource(R.string.profile_last_period_choose),
                onClick = { picking = true },
                modifier = Modifier.testTag(ProfileTags.LAST_PERIOD),
            )
            ErrorText(state.errors, ProfileError.LAST_PERIOD_MISSING, stringResource(R.string.profile_error_last_period_missing))
            ErrorText(state.errors, ProfileError.LAST_PERIOD_IN_FUTURE, stringResource(R.string.profile_error_last_period_future))
        }

        LengthCard(
            label = stringResource(R.string.profile_cycle_length_label),
            help = stringResource(R.string.profile_cycle_length_help),
            value = input.cycleLength,
            range = UserProfile.CYCLE_LENGTH_RANGE,
            onChange = actions::setCycleLength,
            error = if (ProfileError.CYCLE_LENGTH_OUT_OF_RANGE in state.errors) {
                rangeError(R.string.profile_error_cycle_length, UserProfile.CYCLE_LENGTH_RANGE)
            } else {
                null
            },
        )
        LengthCard(
            label = stringResource(R.string.profile_period_length_label),
            help = stringResource(R.string.profile_period_length_help),
            value = input.periodLength,
            range = UserProfile.PERIOD_LENGTH_RANGE,
            onChange = actions::setPeriodLength,
            error = if (ProfileError.PERIOD_LENGTH_OUT_OF_RANGE in state.errors) {
                rangeError(R.string.profile_error_period_length, UserProfile.PERIOD_LENGTH_RANGE)
            } else {
                null
            },
        )

        SectionCard {
            QuestionTitle(stringResource(R.string.profile_risk_title))
            SupportingText(stringResource(R.string.profile_risk_help))
            val risk = input.risk
            CheckboxRow(stringResource(R.string.profile_risk_pregnant), risk.pregnant, { actions.setRisk(risk.copy(pregnant = it)) })
            CheckboxRow(stringResource(R.string.profile_risk_breastfeeding), risk.breastfeeding, { actions.setRisk(risk.copy(breastfeeding = it)) })
            CheckboxRow(stringResource(R.string.profile_risk_anticoagulants), risk.anticoagulants, { actions.setRisk(risk.copy(anticoagulants = it)) })
        }

        if (state.saveFailed) {
            Text(
                text = stringResource(R.string.profile_save_failed),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
        PrimaryButton(
            text = stringResource(if (editing) R.string.profile_save_edit else R.string.profile_save_onboarding),
            onClick = actions::save,
            enabled = !state.saving,
            modifier = Modifier.testTag(ProfileTags.SAVE),
        )
    }

    if (picking) {
        LastPeriodPicker(
            initial = input.lastPeriodStart ?: state.today,
            today = state.today,
            onPicked = {
                picking = false
                actions.setLastPeriodStart(it)
            },
            onDismiss = { picking = false },
        )
    }
}

@Composable
private fun LengthCard(label: String, help: String, value: Int, range: IntRange, onChange: (Int) -> Unit, error: String?) {
    SectionCard {
        QuestionTitle(label)
        DayStepper(
            label = label,
            value = value,
            range = range,
            valueText = pluralStringResource(R.plurals.days_count, value, value),
            onValueChange = onChange,
        )
        SupportingText(help)
        error?.let { Text(it, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.error) }
    }
}

/** "… entre 21 y 45 días." with the unit pluralized for the upper bound. */
@Composable
private fun rangeError(@StringRes message: Int, range: IntRange): String =
    stringResource(message, range.first, pluralStringResource(R.plurals.days_count, range.last, range.last))

@Composable
private fun ErrorText(errors: Set<ProfileError>, error: ProfileError, text: String) {
    if (error in errors) Text(text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.error)
}

/** Material date picker limited to today and earlier. Its millis are UTC midnights. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LastPeriodPicker(initial: LocalDate, today: LocalDate, onPicked: (LocalDate) -> Unit, onDismiss: () -> Unit) {
    val todayMillis = today.atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli()
    val pickerState = rememberDatePickerState(
        initialSelectedDateMillis = initial.atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli(),
        selectableDates = object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long): Boolean = utcTimeMillis <= todayMillis

            override fun isSelectableYear(year: Int): Boolean = year <= today.year
        },
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                onClick = {
                    pickerState.selectedDateMillis?.let { onPicked(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()) } ?: onDismiss()
                },
            ) { Text(stringResource(R.string.date_picker_confirm)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.date_picker_cancel)) } },
    ) {
        DatePicker(state = pickerState)
    }
}

private object NoProfileActions : ProfileActions {
    override fun setLastPeriodStart(date: LocalDate) = Unit
    override fun setCycleLength(days: Int) = Unit
    override fun setPeriodLength(days: Int) = Unit
    override fun setRisk(risk: RiskProfile) = Unit
    override fun save() = Unit
}

@MareaPreviews
@Composable
private fun ProfileScreenPreview() {
    val today = LocalDate.of(2026, 11, 28)
    MareaTheme {
        ProfileScreen(
            state = ProfileUiState(input = ProfileInput(lastPeriodStart = today.minusDays(22)), today = today),
            actions = NoProfileActions,
            onBack = null,
            contentPadding = PaddingValues(),
        )
    }
}
