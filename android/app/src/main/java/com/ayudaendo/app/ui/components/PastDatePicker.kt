package com.ayudaendo.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DatePickerState
import androidx.compose.material3.DisplayMode
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.ayudaendo.app.R
import com.ayudaendo.app.ui.theme.Marea
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

// Material's calendar dialog is a fixed 360 dp wide; below that, or with large text, it is cut (P10-S1).
private val CALENDAR_MIN_WIDTH = 360.dp
private const val LARGE_FONT_SCALE = 1.3f

/**
 * Material date picker limited to [today] and earlier. Its millis are UTC midnights.
 *
 * P10-S1 (S7): a window narrower than 360 dp, or a font scale of 1.3 or more, gets the text-entry picker in a dialog
 * that fits the window and whose body scrolls; there is no switch back to the calendar, which would not fit.
 * Otherwise the calendar dialog is kept. Both block future dates and share the confirm and cancel actions.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PastDatePicker(initial: LocalDate, today: LocalDate, onPicked: (LocalDate) -> Unit, onDismiss: () -> Unit) {
    val windowWidth = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() }
    // The dialog is its own window, so it renders at the device font scale, which is what is read here.
    val compact = windowWidth < CALENDAR_MIN_WIDTH || LocalConfiguration.current.fontScale >= LARGE_FONT_SCALE
    val todayMillis = today.atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli()
    val pickerState = rememberDatePickerState(
        initialSelectedDateMillis = initial.atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli(),
        initialDisplayMode = if (compact) DisplayMode.Input else DisplayMode.Picker,
        selectableDates = object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long): Boolean = utcTimeMillis <= todayMillis

            override fun isSelectableYear(year: Int): Boolean = year <= today.year
        },
    )
    val confirmButton = @Composable {
        TextButton(
            // A typed date that is partial, invalid or in the future selects nothing: confirming then would drop the
            // input silently, so it waits while the field shows its own error. The calendar keeps closing on no pick.
            enabled = !compact || pickerState.selectedDateMillis != null,
            onClick = {
                pickerState.selectedDateMillis?.let { onPicked(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()) } ?: onDismiss()
            },
        ) { Text(stringResource(R.string.date_picker_confirm)) }
    }
    val dismissButton = @Composable { TextButton(onClick = onDismiss) { Text(stringResource(R.string.date_picker_cancel)) } }

    if (compact) {
        // A saved state (rotation, a window resized while open) may still hold the calendar mode.
        SideEffect { if (pickerState.displayMode != DisplayMode.Input) pickerState.displayMode = DisplayMode.Input }
        CompactDatePickerDialog(pickerState, onDismiss, confirmButton, dismissButton)
    } else {
        DatePickerDialog(onDismissRequest = onDismiss, confirmButton = confirmButton, dismissButton = dismissButton) {
            DatePicker(state = pickerState)
        }
    }
}

/** Material's date picker surface without its fixed size: as wide as the window allows, the body scrolls. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun CompactDatePickerDialog(
    state: DatePickerState,
    onDismiss: () -> Unit,
    confirmButton: @Composable () -> Unit,
    dismissButton: @Composable () -> Unit,
) {
    BasicAlertDialog(onDismissRequest = onDismiss) {
        Surface(
            shape = DatePickerDefaults.shape,
            color = DatePickerDefaults.colors().containerColor,
            tonalElevation = DatePickerDefaults.TonalElevation,
        ) {
            Column {
                DatePicker(
                    state = state,
                    showModeToggle = false,
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()),
                )
                // The actions stay outside the scroll, always visible; with large text they wrap onto two rows.
                FlowRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = Marea.spacing.sm, end = Marea.spacing.sm, bottom = Marea.spacing.sm),
                    horizontalArrangement = Arrangement.spacedBy(Marea.spacing.sm, Alignment.End),
                ) {
                    dismissButton()
                    confirmButton()
                }
            }
        }
    }
}
