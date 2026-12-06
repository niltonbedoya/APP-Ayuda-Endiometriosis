package com.ayudaendo.app.ui.screens.notes

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import com.ayudaendo.app.R
import com.ayudaendo.app.ui.components.PrimaryButton
import com.ayudaendo.app.ui.components.SecondaryButton
import com.ayudaendo.app.ui.components.SupportingText
import com.ayudaendo.app.ui.components.longDateFormatter
import com.ayudaendo.app.ui.theme.Marea
import com.ayudaendo.shared.note.DayNoteRules

object DayNoteTags {
    const val SHEET = "day_note_sheet"
    const val TITLE = "day_note_title"
    const val FIELD = "day_note_field"
    const val COUNTER = "day_note_counter"
    const val SAVE = "day_note_save"
    const val DELETE = "day_note_delete"
    const val CLOSE = "day_note_close"
}

/**
 * The bottom sheet where the user reads, writes, edits and deletes the quick note of one date (S4). It is shown while
 * [state] has a date and closes through [actions]. The title is the long date; the field counts the 500 characters; a
 * note over the limit cannot be saved; "Borrar nota" appears only when the day already has one. Everything scrolls, so
 * nothing clips at large font scales.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DayNoteSheet(state: DayNoteUiState, actions: DayNoteActions) {
    val date = state.date ?: return
    val formatter = longDateFormatter()
    ModalBottomSheet(
        onDismissRequest = actions::close,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        modifier = Modifier.testTag(DayNoteTags.SHEET),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Marea.spacing.md)
                .padding(bottom = Marea.spacing.lg),
            verticalArrangement = Arrangement.spacedBy(Marea.spacing.md),
        ) {
            Text(
                text = date.format(formatter),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier
                    .semantics { heading() }
                    .testTag(DayNoteTags.TITLE),
            )
            OutlinedTextField(
                value = state.draft,
                onValueChange = actions::setDraft,
                enabled = !state.loading,
                label = { Text(stringResource(R.string.day_note_field_label)) },
                placeholder = { Text(stringResource(R.string.day_note_placeholder)) },
                supportingText = {
                    Text(
                        text = if (state.tooLong) {
                            stringResource(R.string.day_note_too_long, DayNoteRules.MAX_LENGTH)
                        } else {
                            stringResource(R.string.day_note_counter, state.length, DayNoteRules.MAX_LENGTH)
                        },
                        textAlign = TextAlign.End,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag(DayNoteTags.COUNTER),
                    )
                },
                isError = state.tooLong,
                minLines = 3,
                maxLines = 8,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(DayNoteTags.FIELD),
            )
            SupportingText(stringResource(R.string.day_note_privacy))
            if (state.failed) {
                Text(stringResource(R.string.day_note_failed), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
            }
            PrimaryButton(
                text = stringResource(R.string.day_note_save),
                onClick = actions::save,
                enabled = !state.loading && !state.tooLong,
                modifier = Modifier.testTag(DayNoteTags.SAVE),
            )
            if (state.hasSaved) {
                SecondaryButton(
                    text = stringResource(R.string.day_note_delete),
                    onClick = actions::delete,
                    modifier = Modifier.testTag(DayNoteTags.DELETE),
                )
            }
            TextButton(
                onClick = actions::close,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = Marea.spacing.touchTarget)
                    .testTag(DayNoteTags.CLOSE),
            ) {
                Text(stringResource(R.string.day_note_close), style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
            }
        }
    }
}
