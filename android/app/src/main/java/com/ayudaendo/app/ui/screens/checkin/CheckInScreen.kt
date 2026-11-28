package com.ayudaendo.app.ui.screens.checkin

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import com.ayudaendo.app.R
import com.ayudaendo.app.ui.components.ChoiceChips
import com.ayudaendo.app.ui.components.ChoiceOption
import com.ayudaendo.app.ui.components.DescribedChoiceList
import com.ayudaendo.app.ui.components.Labels
import com.ayudaendo.app.ui.components.MareaPreviews
import com.ayudaendo.app.ui.components.PrimaryButton
import com.ayudaendo.app.ui.components.QuestionTitle
import com.ayudaendo.app.ui.components.ScreenColumn
import com.ayudaendo.app.ui.components.ScreenTitle
import com.ayudaendo.app.ui.components.SectionCard
import com.ayudaendo.app.ui.components.SupportingText
import com.ayudaendo.app.ui.theme.MareaTheme
import com.ayudaendo.shared.checkin.CheckInDraft
import com.ayudaendo.shared.model.BleedingLevel
import com.ayudaendo.shared.model.CheckIn

/** User intents of the check-in form; the ViewModel implements them, previews use no-ops. */
interface CheckInActions {
    fun setPain(score: Int)
    fun setEnergy(level: Int)
    fun setBloating(level: Int)
    fun setBleeding(level: BleedingLevel)
    fun setNote(note: String)
    fun save()
}

object CheckInTags {
    const val SAVE = "checkin_save"
}

/** Four required answers by tapping (< 30 s) and an optional note. Nothing here is evaluated (WEL-1). */
@Composable
fun CheckInScreen(
    state: CheckInUiState,
    actions: CheckInActions,
    onClose: () -> Unit,
    contentPadding: PaddingValues,
) {
    val draft = state.draft
    ScreenColumn(contentPadding) {
        ScreenTitle(stringResource(R.string.checkin_title), onBack = onClose)

        SectionCard {
            QuestionTitle(stringResource(R.string.checkin_pain_question))
            SupportingText(stringResource(R.string.checkin_pain_hint))
            ChoiceChips(
                options = CheckIn.PAIN_RANGE.map { ChoiceOption(it, it.toString(), stringResource(R.string.checkin_pain_option, it)) },
                selected = draft.painScore,
                onSelect = actions::setPain,
            )
        }

        SectionCard {
            QuestionTitle(stringResource(R.string.checkin_energy_question))
            ChoiceChips(
                options = CheckIn.ENERGY_RANGE.map { ChoiceOption(it, stringResource(Labels.energy(it))) },
                selected = draft.energy,
                onSelect = actions::setEnergy,
            )
        }

        SectionCard {
            QuestionTitle(stringResource(R.string.checkin_bloating_question))
            ChoiceChips(
                options = CheckIn.BLOATING_RANGE.map { ChoiceOption(it, stringResource(Labels.bloating(it))) },
                selected = draft.bloating,
                onSelect = actions::setBloating,
            )
        }

        SectionCard {
            QuestionTitle(stringResource(R.string.checkin_bleeding_question))
            DescribedChoiceList(
                options = BleedingLevel.entries.map {
                    ChoiceOption(it, stringResource(Labels.bleeding(it)), stringResource(Labels.bleedingDescription(it)))
                },
                selected = draft.bleedingLevel,
                onSelect = actions::setBleeding,
            )
        }

        OutlinedTextField(
            value = draft.note,
            onValueChange = actions::setNote,
            label = { Text(stringResource(R.string.checkin_note_label)) },
            placeholder = { Text(stringResource(R.string.checkin_note_placeholder)) },
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Default),
            textStyle = MaterialTheme.typography.bodyLarge,
            minLines = 2,
            modifier = Modifier.fillMaxWidth(),
        )

        if (!draft.isComplete) SupportingText(stringResource(R.string.checkin_incomplete))
        if (state.saveFailed) {
            Text(stringResource(R.string.checkin_save_failed), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyLarge)
        }
        PrimaryButton(
            text = stringResource(R.string.checkin_save),
            onClick = actions::save,
            enabled = draft.isComplete && !state.saving,
            modifier = Modifier.testTag(CheckInTags.SAVE),
        )
    }
}

private object NoCheckInActions : CheckInActions {
    override fun setPain(score: Int) = Unit
    override fun setEnergy(level: Int) = Unit
    override fun setBloating(level: Int) = Unit
    override fun setBleeding(level: BleedingLevel) = Unit
    override fun setNote(note: String) = Unit
    override fun save() = Unit
}

@MareaPreviews
@Composable
private fun CheckInScreenPreview() {
    MareaTheme {
        CheckInScreen(
            state = CheckInUiState(CheckInDraft(painScore = 8, energy = 2, bloating = 1, bleedingLevel = BleedingLevel.MODERATE)),
            actions = NoCheckInActions,
            onClose = {},
            contentPadding = PaddingValues(),
        )
    }
}
