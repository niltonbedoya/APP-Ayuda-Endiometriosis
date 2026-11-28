package com.ayudaendo.app.ui.screens.recovery

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import com.ayudaendo.app.ui.components.MareaPreviews
import com.ayudaendo.app.ui.components.PrimaryButton
import com.ayudaendo.app.ui.components.ScreenColumn
import com.ayudaendo.app.ui.components.ScreenTitle
import com.ayudaendo.app.ui.components.SectionCard
import com.ayudaendo.app.ui.components.SupportingText
import com.ayudaendo.app.ui.theme.MareaTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch

object StorageRecoveryTags {
    const val SCREEN = "storage_recovery"
    const val START_OVER = "storage_recovery_start_over"
}

data class StorageRecoveryUiState(val working: Boolean = false, val failed: Boolean = false)

sealed interface StorageRecoveryEvent {
    /** Everything local was erased; the app must restart with a fresh container (back to consent). */
    data object Restart : StorageRecoveryEvent
}

/** Shown when the encrypted data on this device can no longer be unlocked. Nothing leaves the phone. */
class StorageRecoveryViewModel(private val eraser: LocalDataEraser) : ViewModel() {
    private val _state = MutableStateFlow(StorageRecoveryUiState())
    val state: StateFlow<StorageRecoveryUiState> = _state.asStateFlow()

    private val _events = Channel<StorageRecoveryEvent>(Channel.BUFFERED)
    val events: Flow<StorageRecoveryEvent> = _events.receiveAsFlow()

    fun startOver() {
        if (_state.value.working) return
        _state.value = StorageRecoveryUiState(working = true)
        viewModelScope.launch {
            try {
                eraser.eraseAll()
                _events.send(StorageRecoveryEvent.Restart)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _state.value = StorageRecoveryUiState(failed = true)
            }
        }
    }
}

@Composable
fun StorageRecoveryRoute(viewModel: StorageRecoveryViewModel, onRestart: () -> Unit, contentPadding: PaddingValues) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                StorageRecoveryEvent.Restart -> onRestart()
            }
        }
    }
    StorageRecoveryScreen(state, onStartOver = viewModel::startOver, contentPadding = contentPadding)
}

@Composable
fun StorageRecoveryScreen(state: StorageRecoveryUiState, onStartOver: () -> Unit, contentPadding: PaddingValues) {
    ScreenColumn(contentPadding = contentPadding, modifier = Modifier.testTag(StorageRecoveryTags.SCREEN)) {
        ScreenTitle(stringResource(R.string.recovery_title))
        SectionCard {
            Text(stringResource(R.string.recovery_body), style = MaterialTheme.typography.bodyLarge)
            SupportingText(stringResource(R.string.recovery_privacy))
        }
        SupportingText(stringResource(R.string.recovery_next))
        if (state.failed) {
            Text(
                text = stringResource(R.string.erase_failed),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
        PrimaryButton(
            text = stringResource(R.string.recovery_action),
            onClick = onStartOver,
            enabled = !state.working,
            modifier = Modifier.testTag(StorageRecoveryTags.START_OVER),
        )
    }
}

@MareaPreviews
@Composable
private fun StorageRecoveryScreenPreview() {
    MareaTheme {
        StorageRecoveryScreen(StorageRecoveryUiState(), onStartOver = {}, contentPadding = PaddingValues())
    }
}

@MareaPreviews
@Composable
private fun StorageRecoveryFailedPreview() {
    MareaTheme {
        StorageRecoveryScreen(StorageRecoveryUiState(failed = true), onStartOver = {}, contentPadding = PaddingValues())
    }
}
