package com.ayudaendo.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.ayudaendo.app.R
import com.ayudaendo.app.ui.theme.Marea
import com.ayudaendo.shared.reminder.ReminderRules

// Material's clock dial needs about 360 dp; below that, or with large text, it would be cut (S7, as PastDatePicker).
private val DIAL_MIN_WIDTH = 360.dp
private const val LARGE_FONT_SCALE = 1.3f

object TimePickerTags {
    const val DIALOG = "time_picker_dialog"
    const val FIELD = "time_picker_field"
    const val CONFIRM = "time_picker_confirm"
    const val CANCEL = "time_picker_cancel"
}

/**
 * A 24-hour time picker in a dialog that fits the window: the clock dial when there is room, otherwise one text field
 * for "HH:MM" (a window narrower than 360 dp, or a font scale of 1.3 or more), which scales with the font, unlike
 * Material's fixed-size time input, whose minute field drops out of view at 200 %. [title] names the field for
 * TalkBack. The body scrolls and the actions stay visible. [initialMinute] and the picked value are minutes of the day.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TimePickerDialog(title: String, initialMinute: Int, onPicked: (Int) -> Unit, onDismiss: () -> Unit) {
    val windowWidth = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() }
    // The dialog is its own window, so it renders at the device font scale, which is what is read here.
    val compact = windowWidth < DIAL_MIN_WIDTH || LocalConfiguration.current.fontScale >= LARGE_FONT_SCALE
    val state = rememberTimePickerState(initialHour = initialMinute / 60, initialMinute = initialMinute % 60, is24Hour = true)
    var text by rememberSaveable { mutableStateOf(ReminderTimeText.format(initialMinute)) }
    val typed = ReminderTimeText.parse(text)
    BasicAlertDialog(onDismissRequest = onDismiss, modifier = Modifier.testTag(TimePickerTags.DIALOG)) {
        Surface(shape = AlertDialogDefaults.shape, color = AlertDialogDefaults.containerColor, tonalElevation = AlertDialogDefaults.TonalElevation) {
            Column {
                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                        .padding(Marea.spacing.lg),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(Marea.spacing.md),
                ) {
                    Text(
                        title,
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier
                            .fillMaxWidth()
                            .semantics { heading() },
                    )
                    if (compact) {
                        OutlinedTextField(
                            value = text,
                            onValueChange = { value -> text = value.filter { it.isDigit() || it == ':' }.take(5) },
                            isError = typed == null,
                            singleLine = true,
                            textStyle = MaterialTheme.typography.headlineMedium,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                            modifier = Modifier
                                .fillMaxWidth()
                                .semantics { contentDescription = title }
                                .testTag(TimePickerTags.FIELD),
                        )
                    } else {
                        TimePicker(state = state)
                    }
                }
                FlowRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = Marea.spacing.sm, end = Marea.spacing.sm, bottom = Marea.spacing.sm),
                    horizontalArrangement = Arrangement.spacedBy(Marea.spacing.sm, Alignment.End),
                ) {
                    TextButton(onClick = onDismiss, modifier = Modifier.testTag(TimePickerTags.CANCEL)) {
                        Text(stringResource(R.string.date_picker_cancel))
                    }
                    TextButton(
                        onClick = { onPicked(if (compact) checkNotNull(typed) else state.hour * 60 + state.minute) },
                        enabled = !compact || typed != null,
                        modifier = Modifier.testTag(TimePickerTags.CONFIRM),
                    ) {
                        Text(stringResource(R.string.date_picker_confirm))
                    }
                }
            }
        }
    }
}

/** "HH:MM" for the compact time field: what it shows and what it accepts ("8:30", "08:30", "0830", "8"). */
internal object ReminderTimeText {
    fun format(minuteOfDay: Int): String = ReminderRules.timeLabel(minuteOfDay)

    /** The minute of the day, or null while the text is not a time between 00:00 and 23:59. */
    fun parse(text: String): Int? {
        val (hour, minute) = when {
            ":" in text -> text.split(":").takeIf { it.size == 2 && it[0].length in 1..2 && it[1].length == 2 } ?: return null
            text.length in 1..2 -> listOf(text, "0")
            text.length in 3..4 -> listOf(text.dropLast(2), text.takeLast(2))
            else -> return null
        }
        val h = hour.toIntOrNull()?.takeIf { it in 0..23 } ?: return null
        val m = minute.toIntOrNull()?.takeIf { it in 0..59 } ?: return null
        return h * 60 + m
    }
}
