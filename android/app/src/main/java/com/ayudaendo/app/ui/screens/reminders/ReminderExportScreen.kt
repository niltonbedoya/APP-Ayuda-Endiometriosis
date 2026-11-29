package com.ayudaendo.app.ui.screens.reminders

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Intent
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.core.net.toUri
import com.ayudaendo.app.R
import com.ayudaendo.app.ui.components.PastDatePicker
import com.ayudaendo.app.ui.components.PrimaryButton
import com.ayudaendo.app.ui.components.ScreenColumn
import com.ayudaendo.app.ui.components.ScreenTitle
import com.ayudaendo.app.ui.components.SecondaryButton
import com.ayudaendo.app.ui.components.SectionCard
import com.ayudaendo.app.ui.components.SupportingText
import com.ayudaendo.app.ui.components.longDateFormatter
import java.time.LocalDate

object ReminderExportTags {
    const val FROM = "reminder_export_from"
    const val TO = "reminder_export_to"
    const val RANGE_INVALID = "reminder_export_range_invalid"
    const val EMPTY = "reminder_export_empty"
    const val UNAVAILABLE = "reminder_export_unavailable"
    const val PDF = "reminder_export_pdf"
    const val EXPORTING = "reminder_export_exporting"
    const val EXPORT_FAILED = "reminder_export_failed"
    const val SHARE_NOTE = "reminder_export_share_note"
}

interface ReminderExportActions {
    fun setFrom(date: LocalDate)

    fun setTo(date: LocalDate)

    fun export()

    fun back()
}

/** For previews and fit tests. */
object NoReminderExportActions : ReminderExportActions {
    override fun setFrom(date: LocalDate) = Unit

    override fun setTo(date: LocalDate) = Unit

    override fun export() = Unit

    override fun back() = Unit
}

/**
 * Opens the system share sheet for the PDF the view model wrote, with the same intent as "Exportar mis registros": the
 * chooser passes the read grant on to the app the user picks, and nothing else ever sees the file.
 */
@Composable
fun ReminderExportRoute(viewModel: ReminderExportViewModel, state: ReminderExportUiState, onBack: () -> Unit, contentPadding: PaddingValues) {
    val chooserTitle = stringResource(R.string.reminders_export)
    val context = LocalContext.current
    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is ReminderExportEvent.Share -> {
                    val uri = event.uri.toUri()
                    val send = Intent(Intent.ACTION_SEND)
                        .setType(PDF_MIME_TYPE)
                        .putExtra(Intent.EXTRA_STREAM, uri)
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    send.clipData = ClipData.newRawUri(null, uri)
                    try {
                        context.startActivity(Intent.createChooser(send, chooserTitle))
                    } catch (_: ActivityNotFoundException) {
                        // No app can receive the file: it stays until the next export, visit, app start or erase.
                    }
                }
            }
        }
    }
    val actions = remember(viewModel) {
        object : ReminderExportActions {
            override fun setFrom(date: LocalDate) = viewModel.setFrom(date)

            override fun setTo(date: LocalDate) = viewModel.setTo(date)

            override fun export() = viewModel.export()

            override fun back() = onBack()
        }
    }
    ReminderExportScreen(state, actions, contentPadding)
}

private const val PDF_MIME_TYPE = "application/pdf"

private enum class RangeEnd { FROM, TO }

/**
 * "Exportar recordatorios" (S4): the range (the last 90 days by default) and "Exportar PDF". The PDF lists what was
 * marked as done, with no summary; an empty range says so and offers nothing.
 */
@Composable
fun ReminderExportScreen(state: ReminderExportUiState, actions: ReminderExportActions, contentPadding: PaddingValues) {
    var picking by rememberSaveable { mutableStateOf<RangeEnd?>(null) }
    val formatter = longDateFormatter()
    ScreenColumn(contentPadding) {
        ScreenTitle(stringResource(R.string.reminders_export), onBack = actions::back)
        SupportingText(stringResource(R.string.reminders_export_intro))
        SectionCard {
            SecondaryButton(
                stringResource(R.string.export_range_button, stringResource(R.string.export_from_label), state.from.format(formatter)),
                onClick = { picking = RangeEnd.FROM },
                modifier = Modifier.testTag(ReminderExportTags.FROM),
            )
            SecondaryButton(
                stringResource(R.string.export_range_button, stringResource(R.string.export_to_label), state.to.format(formatter)),
                onClick = { picking = RangeEnd.TO },
                modifier = Modifier.testTag(ReminderExportTags.TO),
            )
            if (state.rangeInvalid) Message(R.string.export_range_invalid, ReminderExportTags.RANGE_INVALID, error = true)
        }

        when {
            state.loading || state.rangeInvalid -> Unit
            state.failed -> Message(R.string.reminders_load_failed, ReminderExportTags.UNAVAILABLE)
            state.rows.isEmpty() -> Message(R.string.reminders_export_empty, ReminderExportTags.EMPTY)
            else -> {
                if (state.exportFailed) Message(R.string.export_failed, ReminderExportTags.EXPORT_FAILED, error = true)
                if (state.exporting) {
                    SupportingText(
                        stringResource(R.string.export_exporting),
                        Modifier
                            .semantics { liveRegion = LiveRegionMode.Polite }
                            .testTag(ReminderExportTags.EXPORTING),
                    )
                }
                PrimaryButton(stringResource(R.string.export_pdf), actions::export, enabled = !state.exporting, modifier = Modifier.testTag(ReminderExportTags.PDF))
                SupportingText(stringResource(R.string.export_share_note), Modifier.testTag(ReminderExportTags.SHARE_NOTE))
            }
        }
    }

    picking?.let { end ->
        PastDatePicker(
            initial = if (end == RangeEnd.FROM) state.from else state.to,
            today = state.today,
            onPicked = { date ->
                picking = null
                if (end == RangeEnd.FROM) actions.setFrom(date) else actions.setTo(date)
            },
            onDismiss = { picking = null },
        )
    }
}

/** A calm status line, announced when it appears; an error uses the error colour as well as its words. */
@Composable
private fun Message(@StringRes text: Int, tag: String, error: Boolean = false) {
    Text(
        text = stringResource(text),
        style = MaterialTheme.typography.bodyLarge,
        color = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
        modifier = Modifier
            .fillMaxWidth()
            .semantics { liveRegion = LiveRegionMode.Polite }
            .testTag(tag),
    )
}
