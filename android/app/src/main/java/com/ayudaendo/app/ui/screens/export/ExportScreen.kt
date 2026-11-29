package com.ayudaendo.app.ui.screens.export

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Intent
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
import com.ayudaendo.app.domain.export.ExportFormat
import com.ayudaendo.app.ui.components.PastDatePicker
import com.ayudaendo.app.ui.components.PrimaryButton
import com.ayudaendo.app.ui.components.ScreenColumn
import com.ayudaendo.app.ui.components.ScreenTitle
import com.ayudaendo.app.ui.components.SecondaryButton
import com.ayudaendo.app.ui.components.SectionCard
import com.ayudaendo.app.ui.components.SupportingText
import com.ayudaendo.app.ui.components.longDateFormatter
import java.time.LocalDate

object ExportTags {
    const val FROM = "export_from"
    const val TO = "export_to"
    const val RANGE_INVALID = "export_range_invalid"
    const val EMPTY = "export_empty"
    const val UNAVAILABLE = "export_unavailable"
    const val PDF = "export_pdf"
    const val CSV = "export_csv"
    const val EXPORTING = "export_exporting"
    const val EXPORT_FAILED = "export_failed"
    const val SHARE_NOTE = "export_share_note"
}

interface ExportActions {
    fun setFrom(date: LocalDate)

    fun setTo(date: LocalDate)

    fun export(format: ExportFormat)

    fun back()
}

/** For previews and fit tests. */
object NoExportActions : ExportActions {
    override fun setFrom(date: LocalDate) = Unit

    override fun setTo(date: LocalDate) = Unit

    override fun export(format: ExportFormat) = Unit

    override fun back() = Unit
}

/**
 * Opens the system share sheet for the file the view model exported. The file is kept for the receiving app; it is
 * deleted before the next export, when the screen opens again, when the app starts and on erase.
 */
@Composable
fun ExportRoute(viewModel: ExportViewModel, state: ExportUiState, onBack: () -> Unit, contentPadding: PaddingValues) {
    val chooserTitle = stringResource(R.string.export_share_chooser)
    val context = LocalContext.current
    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is ExportEvent.Share -> {
                    val uri = event.uri.toUri()
                    val send = Intent(Intent.ACTION_SEND)
                        .setType(event.mimeType)
                        .putExtra(Intent.EXTRA_STREAM, uri)
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    // The chooser passes the read grant on to the app the user picks.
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
        object : ExportActions {
            override fun setFrom(date: LocalDate) = viewModel.setFrom(date)

            override fun setTo(date: LocalDate) = viewModel.setTo(date)

            override fun export(format: ExportFormat) = viewModel.export(format)

            override fun back() = onBack()
        }
    }
    ExportScreen(state, actions, contentPadding)
}

private enum class RangeEnd { FROM, TO }

/**
 * "Exportar mis registros" (R4): a range (the last 90 days by default) and two actions, "Exportar PDF" and
 * "Exportar CSV". Both files list the stored days as they were saved; an empty range says so and offers nothing.
 */
@Composable
fun ExportScreen(state: ExportUiState, actions: ExportActions, contentPadding: PaddingValues) {
    var picking by rememberSaveable { mutableStateOf<RangeEnd?>(null) }
    val formatter = longDateFormatter()
    ScreenColumn(contentPadding) {
        ScreenTitle(stringResource(R.string.export_title), onBack = actions::back)
        SupportingText(stringResource(R.string.export_intro))
        SectionCard {
            SecondaryButton(
                stringResource(R.string.export_range_button, stringResource(R.string.export_from_label), state.from.format(formatter)),
                onClick = { picking = RangeEnd.FROM },
                modifier = Modifier.testTag(ExportTags.FROM),
            )
            SecondaryButton(
                stringResource(R.string.export_range_button, stringResource(R.string.export_to_label), state.to.format(formatter)),
                onClick = { picking = RangeEnd.TO },
                modifier = Modifier.testTag(ExportTags.TO),
            )
            if (state.rangeInvalid) Message(R.string.export_range_invalid, ExportTags.RANGE_INVALID, error = true)
        }

        when {
            state.loading || state.rangeInvalid -> Unit
            state.failed -> Message(R.string.export_unavailable, ExportTags.UNAVAILABLE)
            state.rows.isEmpty() -> Message(R.string.export_empty, ExportTags.EMPTY)
            else -> {
                if (state.exportFailed) Message(R.string.export_failed, ExportTags.EXPORT_FAILED, error = true)
                if (state.exporting != null) {
                    SupportingText(
                        stringResource(R.string.export_exporting),
                        Modifier
                            .semantics { liveRegion = LiveRegionMode.Polite }
                            .testTag(ExportTags.EXPORTING),
                    )
                }
                PrimaryButton(
                    stringResource(R.string.export_pdf),
                    { actions.export(ExportFormat.PDF) },
                    enabled = state.exporting == null,
                    modifier = Modifier.testTag(ExportTags.PDF),
                )
                SecondaryButton(
                    stringResource(R.string.export_csv),
                    onClick = { actions.export(ExportFormat.CSV) },
                    enabled = state.exporting == null,
                    modifier = Modifier.testTag(ExportTags.CSV),
                )
                SupportingText(stringResource(R.string.export_share_note), Modifier.testTag(ExportTags.SHARE_NOTE))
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
private fun Message(text: Int, tag: String, error: Boolean = false) {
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
