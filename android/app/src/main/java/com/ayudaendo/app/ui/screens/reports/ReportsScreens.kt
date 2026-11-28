package com.ayudaendo.app.ui.screens.reports

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Intent
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import com.ayudaendo.app.R
import com.ayudaendo.app.data.report.ReportBlock
import com.ayudaendo.app.data.report.ReportContent
import com.ayudaendo.app.data.scan.CacheFiles
import com.ayudaendo.app.domain.port.ScanImage
import com.ayudaendo.app.domain.report.MedicalReport
import com.ayudaendo.app.domain.report.ReportDocument
import com.ayudaendo.app.domain.report.ReportInputError
import com.ayudaendo.app.ui.components.EraseConfirmDialog
import com.ayudaendo.app.ui.components.PastDatePicker
import com.ayudaendo.app.ui.components.PrimaryButton
import com.ayudaendo.app.ui.components.QuestionTitle
import com.ayudaendo.app.ui.components.ScreenColumn
import com.ayudaendo.app.ui.components.ScreenTitle
import com.ayudaendo.app.ui.components.SecondaryButton
import com.ayudaendo.app.ui.components.SectionCard
import com.ayudaendo.app.ui.components.StatusIcon
import com.ayudaendo.app.ui.components.SupportingText
import com.ayudaendo.app.ui.components.longDateFormatter
import com.ayudaendo.app.ui.theme.Marea
import java.time.LocalDate

object ReportsTags {
    const val SCAN = "reports_scan"
    const val GYNECOLOGIST = "reports_gynecologist"
    const val EMPTY = "reports_empty"
    const val UNAVAILABLE = "reports_unavailable"
    const val DELETE_FAILED = "reports_delete_failed"
    const val DELETE_CONFIRM = "reports_delete_confirm"
    const val DELETE_CANCEL = "reports_delete_cancel"

    const val CAMERA = "scan_camera"
    const val PICK = "scan_pick"
    const val CAMERA_NOTICE = "scan_camera_notice"
    const val READING = "scan_reading"
    const val ILLEGIBLE = "scan_illegible"
    const val RETRY = "scan_retry"
    const val TEXT = "scan_text"
    const val TITLE = "scan_title"
    const val TITLE_ERROR = "scan_title_error"
    const val DATE = "scan_date"
    const val DATE_SUGGESTED = "scan_date_suggested"
    const val DATE_ERROR = "scan_date_error"
    const val SAVE = "scan_save"
    const val SAVE_FAILED = "scan_save_failed"

    const val FROM = "report_from"
    const val TO = "report_to"
    const val RANGE_INVALID = "report_range_invalid"
    const val REPORT_UNAVAILABLE = "report_unavailable"
    const val SHARE = "report_share"
    const val EXPORT_FAILED = "report_export_failed"

    fun report(id: String): String = "reports_item_$id"

    fun delete(id: String): String = "reports_delete_$id"

    fun block(index: Int): String = "report_block_$index"
}

interface ReportsActions {
    fun scan()

    fun openGynecologistReport()

    fun delete(id: String)

    fun back()
}

/**
 * "Informes" (P9): a destination reached from Home and Settings, never a tab. The saved reports by title and date,
 * newest first, with a confirmed delete, and the two entries: scan a report and the gynecologist summary.
 */
@Composable
fun ReportsScreen(state: ReportsUiState, actions: ReportsActions, contentPadding: PaddingValues) {
    var deleting by remember { mutableStateOf<MedicalReport?>(null) }
    ScreenColumn(contentPadding) {
        ScreenTitle(stringResource(R.string.reports_title), onBack = actions::back)
        SupportingText(stringResource(R.string.reports_intro))
        PrimaryButton(stringResource(R.string.reports_scan_action), actions::scan, modifier = Modifier.testTag(ReportsTags.SCAN))
        SecondaryButton(stringResource(R.string.reports_pdf_action), actions::openGynecologistReport, modifier = Modifier.testTag(ReportsTags.GYNECOLOGIST))

        QuestionTitle(stringResource(R.string.reports_saved_title))
        if (state.deleteFailed) ErrorMessage(R.string.reports_delete_failed, ReportsTags.DELETE_FAILED)
        when {
            state.loading -> Unit
            state.failed -> CalmMessage(R.string.reports_unavailable, ReportsTags.UNAVAILABLE)
            state.reports.isEmpty() -> CalmMessage(R.string.reports_empty, ReportsTags.EMPTY)
            else -> state.reports.forEach { report -> ReportCard(report, onDelete = { deleting = report }) }
        }
    }

    deleting?.let { report ->
        EraseConfirmDialog(
            title = stringResource(R.string.reports_delete_dialog_title),
            body = stringResource(R.string.reports_delete_dialog_body, report.title),
            confirmLabel = stringResource(R.string.reports_delete_dialog_confirm),
            onConfirm = {
                deleting = null
                actions.delete(report.id)
            },
            onDismiss = { deleting = null },
            confirmTag = ReportsTags.DELETE_CONFIRM,
            cancelTag = ReportsTags.DELETE_CANCEL,
        )
    }
}

/** Title and date, read by TalkBack as one item; the delete button is its own 48 dp target with the title in its label. */
@Composable
private fun ReportCard(report: MedicalReport, onDelete: () -> Unit) {
    val date = report.reportDate.format(longDateFormatter())
    val description = stringResource(R.string.reports_item_cd, report.title, date)
    val deleteDescription = stringResource(R.string.reports_delete_cd, report.title)
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .testTag(ReportsTags.report(report.id)),
    ) {
        Column(Modifier.padding(Marea.spacing.md), verticalArrangement = Arrangement.spacedBy(Marea.spacing.xs)) {
            Column(Modifier.clearAndSetSemantics { contentDescription = description }) {
                Text(report.title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                SupportingText(date)
            }
            TextButton(
                onClick = onDelete,
                modifier = Modifier
                    .heightIn(min = Marea.spacing.touchTarget)
                    .semantics { contentDescription = deleteDescription }
                    .testTag(ReportsTags.delete(report.id)),
            ) {
                Text(stringResource(R.string.reports_delete), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.error)
            }
        }
    }
}

/** Why the camera could not be used; the photo picker always stays available. */
enum class CameraNotice { DENIED, UNAVAILABLE }

interface ScanActions {
    fun camera()

    fun pick()

    fun retry()

    fun setTitle(title: String)

    fun setDate(date: LocalDate)

    fun save()

    fun back()
}

/**
 * Wires the system photo picker (no storage permission) and the camera (CAMERA requested only on tap, into an app
 * cache file the recognizer deletes afterwards) to [ScanReportViewModel].
 */
@Composable
fun ScanReportRoute(viewModel: ScanReportViewModel, state: ScanUiState, onBack: () -> Unit, contentPadding: PaddingValues) {
    val context = LocalContext.current
    var pendingCapture by rememberSaveable { mutableStateOf<String?>(null) }
    var notice by rememberSaveable { mutableStateOf<CameraNotice?>(null) }

    val takePicture = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { saved ->
        val uri = pendingCapture ?: return@rememberLauncherForActivityResult
        pendingCapture = null
        val image = ScanImage(uri, temporary = true)
        if (saved) viewModel.onImage(image) else viewModel.onCaptureCancelled(image)
    }

    fun launchCamera() {
        val uri = CacheFiles.newCaptureUri(context)
        pendingCapture = uri.toString()
        try {
            takePicture.launch(uri)
        } catch (_: ActivityNotFoundException) {
            pendingCapture = null
            viewModel.onCaptureCancelled(ScanImage(uri.toString(), temporary = true))
            notice = CameraNotice.UNAVAILABLE
        }
    }

    val cameraPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) launchCamera() else notice = CameraNotice.DENIED
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        uri?.let { viewModel.onImage(ScanImage(it.toString(), temporary = false)) }
    }

    val actions = remember(viewModel) {
        object : ScanActions {
            override fun camera() {
                notice = null
                if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                    launchCamera()
                } else {
                    cameraPermission.launch(Manifest.permission.CAMERA)
                }
            }

            override fun pick() {
                notice = null
                picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            }

            override fun retry() = viewModel.retry()

            override fun setTitle(title: String) = viewModel.setTitle(title)

            override fun setDate(date: LocalDate) = viewModel.setDate(date)

            override fun save() = viewModel.save()

            override fun back() = onBack()
        }
    }
    ScanReportScreen(state, notice, actions, contentPadding)
}

/** P9-S2: choose a photo → read on the device → either a calm "clearer photo" message or the review and save. */
@Composable
fun ScanReportScreen(state: ScanUiState, cameraNotice: CameraNotice?, actions: ScanActions, contentPadding: PaddingValues) {
    var pickingDate by rememberSaveable { mutableStateOf(false) }
    ScreenColumn(contentPadding) {
        ScreenTitle(stringResource(R.string.scan_title), onBack = actions::back)
        when (state.step) {
            ScanStep.CHOOSE -> {
                SupportingText(stringResource(R.string.scan_intro))
                PrimaryButton(stringResource(R.string.scan_camera), actions::camera, modifier = Modifier.testTag(ReportsTags.CAMERA))
                SecondaryButton(stringResource(R.string.scan_pick), actions::pick, modifier = Modifier.testTag(ReportsTags.PICK))
                cameraNotice?.let {
                    val text = if (it == CameraNotice.DENIED) R.string.scan_camera_denied else R.string.scan_camera_unavailable
                    CalmMessage(text, ReportsTags.CAMERA_NOTICE)
                }
            }
            ScanStep.READING -> Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Marea.spacing.md),
                modifier = Modifier.fillMaxWidth(),
            ) {
                CircularProgressIndicator()
                Text(
                    text = stringResource(R.string.scan_reading),
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier
                        .weight(1f)
                        .semantics { liveRegion = LiveRegionMode.Polite }
                        .testTag(ReportsTags.READING),
                )
            }
            ScanStep.ILLEGIBLE -> {
                SectionCard(Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
                    QuestionTitle(stringResource(R.string.scan_illegible_title))
                    Text(
                        stringResource(R.string.scan_illegible_body),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.testTag(ReportsTags.ILLEGIBLE),
                    )
                }
                PrimaryButton(stringResource(R.string.scan_retry), actions::retry, modifier = Modifier.testTag(ReportsTags.RETRY))
            }
            ScanStep.REVIEW -> Review(state, actions, onPickDate = { pickingDate = true })
        }
    }

    if (pickingDate) {
        PastDatePicker(
            initial = state.date?.takeIf { !it.isAfter(state.today) } ?: state.today,
            today = state.today,
            onPicked = {
                pickingDate = false
                actions.setDate(it)
            },
            onDismiss = { pickingDate = false },
        )
    }
}

@Composable
private fun Review(state: ScanUiState, actions: ScanActions, onPickDate: () -> Unit) {
    SectionCard {
        QuestionTitle(stringResource(R.string.scan_text_title))
        SupportingText(stringResource(R.string.scan_text_note))
        Text(
            state.text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.testTag(ReportsTags.TEXT),
        )
    }
    SectionCard {
        val titleError = ReportInputError.TITLE_BLANK in state.errors
        OutlinedTextField(
            value = state.title,
            onValueChange = actions::setTitle,
            label = { Text(stringResource(R.string.scan_title_label)) },
            isError = titleError,
            singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
            textStyle = MaterialTheme.typography.bodyLarge,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = Marea.spacing.touchTarget)
                .testTag(ReportsTags.TITLE),
        )
        if (titleError) ErrorMessage(R.string.scan_title_error, ReportsTags.TITLE_ERROR)
    }
    SectionCard {
        QuestionTitle(stringResource(R.string.scan_date_label))
        val date = state.date
        SecondaryButton(
            text = date?.let { stringResource(R.string.scan_date_change, it.format(longDateFormatter())) } ?: stringResource(R.string.scan_date_choose),
            onClick = onPickDate,
            modifier = Modifier.testTag(ReportsTags.DATE),
        )
        if (date != null && date == state.suggestedDate) {
            SupportingText(stringResource(R.string.scan_date_suggested), modifier = Modifier.testTag(ReportsTags.DATE_SUGGESTED))
        }
        when {
            ReportInputError.DATE_MISSING in state.errors -> ErrorMessage(R.string.scan_date_missing, ReportsTags.DATE_ERROR)
            ReportInputError.DATE_IN_FUTURE in state.errors -> ErrorMessage(R.string.scan_date_future, ReportsTags.DATE_ERROR)
        }
    }
    if (state.saveFailed) ErrorMessage(R.string.scan_save_failed, ReportsTags.SAVE_FAILED)
    PrimaryButton(stringResource(R.string.scan_save), actions::save, enabled = !state.saving, modifier = Modifier.testTag(ReportsTags.SAVE))
}

interface GynecologistReportActions {
    fun setFrom(date: LocalDate)

    fun setTo(date: LocalDate)

    fun share()

    fun back()
}

/**
 * Opens the system share sheet for the PDF the view model exported, and deletes the file as soon as the share flow
 * returns, whether or not anything was shared.
 */
@Composable
fun GynecologistReportRoute(viewModel: GynecologistReportViewModel, state: GynecologistReportUiState, onBack: () -> Unit, contentPadding: PaddingValues) {
    val chooserTitle = stringResource(R.string.report_share_chooser)
    val shareFlow = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { viewModel.onShareFinished() }
    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is GynecologistReportEvent.Share -> {
                    val uri = event.uri.toUri()
                    val send = Intent(Intent.ACTION_SEND)
                        .setType(PDF_MIME_TYPE)
                        .putExtra(Intent.EXTRA_STREAM, uri)
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    // The chooser passes the read grant on to the app the user picks.
                    send.clipData = ClipData.newRawUri(null, uri)
                    try {
                        shareFlow.launch(Intent.createChooser(send, chooserTitle))
                    } catch (_: ActivityNotFoundException) {
                        viewModel.onShareFinished()
                    }
                }
            }
        }
    }
    val actions = remember(viewModel) {
        object : GynecologistReportActions {
            override fun setFrom(date: LocalDate) = viewModel.setFrom(date)

            override fun setTo(date: LocalDate) = viewModel.setTo(date)

            override fun share() = viewModel.share()

            override fun back() = onBack()
        }
    }
    GynecologistReportScreen(state, actions, contentPadding)
}

private const val PDF_MIME_TYPE = "application/pdf"

private enum class RangeEnd { FROM, TO }

/** P9-S4/S5: the period (last 90 days by default), the same text the PDF will hold, and the share action. */
@Composable
fun GynecologistReportScreen(state: GynecologistReportUiState, actions: GynecologistReportActions, contentPadding: PaddingValues) {
    var picking by rememberSaveable { mutableStateOf<RangeEnd?>(null) }
    val resources = LocalResources.current
    val formatter = longDateFormatter()
    ScreenColumn(contentPadding) {
        ScreenTitle(stringResource(R.string.report_title), onBack = actions::back)
        SupportingText(stringResource(R.string.report_intro))
        SectionCard {
            SecondaryButton(
                stringResource(R.string.report_range_button, stringResource(R.string.report_from_label), state.from.format(formatter)),
                onClick = { picking = RangeEnd.FROM },
                modifier = Modifier.testTag(ReportsTags.FROM),
            )
            SecondaryButton(
                stringResource(R.string.report_range_button, stringResource(R.string.report_to_label), state.to.format(formatter)),
                onClick = { picking = RangeEnd.TO },
                modifier = Modifier.testTag(ReportsTags.TO),
            )
            if (state.rangeInvalid) ErrorMessage(R.string.report_range_invalid, ReportsTags.RANGE_INVALID)
        }

        val summary = state.summary
        when {
            state.loading || state.rangeInvalid -> Unit
            state.failed || summary == null -> CalmMessage(R.string.report_unavailable, ReportsTags.REPORT_UNAVAILABLE)
            else -> {
                val blocks = remember(summary, state.reports, state.today, resources) {
                    ReportContent.build(resources, ReportDocument(summary, state.reports, state.today))
                }
                QuestionTitle(stringResource(R.string.report_preview_title))
                SectionCard { blocks.forEachIndexed { index, block -> PreviewBlock(block, Modifier.testTag(ReportsTags.block(index))) } }
                if (state.exportFailed) ErrorMessage(R.string.report_export_failed, ReportsTags.EXPORT_FAILED)
                if (state.exporting) SupportingText(stringResource(R.string.report_exporting), Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                PrimaryButton(stringResource(R.string.report_share), actions::share, enabled = !state.exporting, modifier = Modifier.testTag(ReportsTags.SHARE))
                SupportingText(stringResource(R.string.report_share_note))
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

/** The PDF text on screen. A traffic-light count shows its icon next to the words, never colour alone. */
@Composable
private fun PreviewBlock(block: ReportBlock, modifier: Modifier) {
    when (block) {
        is ReportBlock.Title -> Text(
            block.text,
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = modifier.semantics { heading() },
        )
        is ReportBlock.Heading -> Text(
            block.text,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = modifier
                .padding(top = Marea.spacing.sm)
                .semantics { heading() },
        )
        is ReportBlock.Paragraph -> Text(block.text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface, modifier = modifier)
        is ReportBlock.LightCount -> Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Marea.spacing.sm),
            modifier = Modifier.fillMaxWidth(),
        ) {
            StatusIcon(block.light)
            Text(
                block.text,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun CalmMessage(text: Int, tag: String) {
    Text(
        text = stringResource(text),
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurface,
        textAlign = TextAlign.Start,
        modifier = Modifier
            .fillMaxWidth()
            .semantics { liveRegion = LiveRegionMode.Polite }
            .testTag(tag),
    )
}

@Composable
private fun ErrorMessage(text: Int, tag: String) {
    Text(
        text = stringResource(text),
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.error,
        modifier = Modifier
            .fillMaxWidth()
            .semantics { liveRegion = LiveRegionMode.Polite }
            .testTag(tag),
    )
}
