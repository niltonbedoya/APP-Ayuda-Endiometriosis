package com.ayudaendo.app.ui.screens.recovery

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.ayudaendo.app.R
import com.ayudaendo.app.domain.port.LocalDataEraser
import com.ayudaendo.app.ui.components.EraseConfirmDialog
import com.ayudaendo.app.ui.components.MareaPreviews
import com.ayudaendo.app.ui.components.PrimaryButton
import com.ayudaendo.app.ui.components.ScreenColumn
import com.ayudaendo.app.ui.components.ScreenTitle
import com.ayudaendo.app.ui.components.SecondaryButton
import com.ayudaendo.app.ui.components.SectionCard
import com.ayudaendo.app.ui.components.SupportingText
import com.ayudaendo.app.ui.state.EraseRunner
import com.ayudaendo.app.ui.state.EraseState
import com.ayudaendo.app.ui.theme.MareaTheme
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.receiveAsFlow

object StorageRecoveryTags {
    const val SCREEN = "storage_recovery"
    const val START_OVER = "storage_recovery_start_over"
    const val RETRY = "storage_recovery_retry"
    const val CONFIRM = "storage_recovery_confirm"
    const val CANCEL = "storage_recovery_cancel"
}

/** Why the storage cannot be opened, which decides the copy and which action comes first. */
enum class StorageProblem {
    /** The key is gone: starting over is the way forward (retrying is still offered). */
    LOCKED,

    /** It may pass: retrying comes first; starting over stays available. */
    TEMPORARY,
}

sealed interface StorageRecoveryEvent {
    /** Everything local was erased; the app must restart with a fresh container (back to consent). */
    data object Restart : StorageRecoveryEvent
}

/** Shown when the encrypted data on this device cannot be opened. Nothing ever leaves the phone. */
class StorageRecoveryViewModel(eraser: LocalDataEraser) : ViewModel() {
    private val erase = EraseRunner(eraser, viewModelScope)
    val state: StateFlow<EraseState> = erase.state

    private val _events = Channel<StorageRecoveryEvent>(Channel.BUFFERED)
    val events: Flow<StorageRecoveryEvent> = _events.receiveAsFlow()

    /** Call only after the user confirmed: this erases everything on the device. */
    fun startOver() = erase.start { _events.send(StorageRecoveryEvent.Restart) }
}

@Composable
fun StorageRecoveryRoute(
    viewModel: StorageRecoveryViewModel,
    problem: StorageProblem,
    onRetry: () -> Unit,
    onRestart: () -> Unit,
    contentPadding: PaddingValues,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                StorageRecoveryEvent.Restart -> onRestart()
            }
        }
    }
    StorageRecoveryScreen(state, problem, onRetry = onRetry, onStartOverConfirmed = viewModel::startOver, contentPadding = contentPadding)
}

@Composable
fun StorageRecoveryScreen(
    state: EraseState,
    problem: StorageProblem,
    onRetry: () -> Unit,
    onStartOverConfirmed: () -> Unit,
    contentPadding: PaddingValues,
) {
    var confirming by rememberSaveable { mutableStateOf(false) }
    val locked = problem == StorageProblem.LOCKED
    ScreenColumn(contentPadding = contentPadding, modifier = Modifier.testTag(StorageRecoveryTags.SCREEN)) {
        ScreenTitle(stringResource(if (locked) R.string.recovery_title else R.string.recovery_temporary_title))
        SectionCard {
            Text(stringResource(if (locked) R.string.recovery_body else R.string.recovery_temporary_body), style = MaterialTheme.typography.bodyLarge)
            SupportingText(stringResource(R.string.recovery_privacy))
        }
        SupportingText(stringResource(if (locked) R.string.recovery_next else R.string.recovery_temporary_next))
        if (state.failed) {
            Text(
                text = stringResource(R.string.erase_failed),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
        val startOver = Modifier.testTag(StorageRecoveryTags.START_OVER)
        val retry = Modifier.testTag(StorageRecoveryTags.RETRY)
        if (locked) {
            PrimaryButton(stringResource(R.string.recovery_action), onClick = { confirming = true }, enabled = !state.running, modifier = startOver)
            SecondaryButton(stringResource(R.string.recovery_retry), onClick = onRetry, modifier = retry, enabled = !state.running)
        } else {
            PrimaryButton(stringResource(R.string.recovery_retry), onClick = onRetry, enabled = !state.running, modifier = retry)
            SecondaryButton(stringResource(R.string.recovery_action), onClick = { confirming = true }, modifier = startOver, enabled = !state.running)
        }
    }
    if (confirming && !state.running) {
        EraseConfirmDialog(
            title = stringResource(R.string.recovery_dialog_title),
            body = stringResource(R.string.recovery_dialog_body),
            confirmLabel = stringResource(R.string.recovery_dialog_confirm),
            onConfirm = {
                confirming = false
                onStartOverConfirmed()
            },
            onDismiss = { confirming = false },
            confirmTag = StorageRecoveryTags.CONFIRM,
            cancelTag = StorageRecoveryTags.CANCEL,
        )
    }
}

@MareaPreviews
@Composable
private fun StorageRecoveryLockedPreview() {
    MareaTheme {
        StorageRecoveryScreen(EraseState(), StorageProblem.LOCKED, onRetry = {}, onStartOverConfirmed = {}, contentPadding = PaddingValues())
    }
}

@MareaPreviews
@Composable
private fun StorageRecoveryTemporaryFailedPreview() {
    MareaTheme {
        StorageRecoveryScreen(EraseState(failed = true), StorageProblem.TEMPORARY, onRetry = {}, onStartOverConfirmed = {}, contentPadding = PaddingValues())
    }
}
