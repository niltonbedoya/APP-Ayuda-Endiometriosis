package com.ayudaendo.app.ui.screens.onboarding

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ayudaendo.app.R
import com.ayudaendo.app.domain.consent.AcceptConsentUseCase
import com.ayudaendo.app.domain.consent.ConsentPolicy
import com.ayudaendo.app.domain.model.ConsentRecord
import com.ayudaendo.app.domain.port.ConsentRepository
import com.ayudaendo.app.ui.components.CheckboxRow
import com.ayudaendo.app.ui.components.MareaPreviews
import com.ayudaendo.app.ui.components.PrimaryButton
import com.ayudaendo.app.ui.components.QuestionTitle
import com.ayudaendo.app.ui.components.ScreenColumn
import com.ayudaendo.app.ui.components.ScreenTitle
import com.ayudaendo.app.ui.components.SectionCard
import com.ayudaendo.app.ui.components.SupportingText
import com.ayudaendo.app.ui.components.longDateFormatter
import com.ayudaendo.app.ui.theme.MareaTheme
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId

class ConsentViewModel(consents: ConsentRepository, private val accept: AcceptConsentUseCase) : ViewModel() {
    val record: StateFlow<ConsentRecord?> = consents.observe().stateIn(viewModelScope, SharingStarted.Eagerly, null)

    fun accept() {
        viewModelScope.launch { accept.invoke() }
    }
}

object ConsentTags {
    const val ACCEPT = "consent_accept"
}

/** Mode of the consent screen: the blocking gate, or a read-only review from Settings. */
sealed interface ConsentMode {
    data class Gate(val onAccept: () -> Unit) : ConsentMode

    data class Review(val onBack: () -> Unit) : ConsentMode
}

/**
 * Versioned medical and privacy consent (GDPR art. 9.2.a explicit consent for health data).
 * Both statements must be checked; the app is unusable until the current version is accepted.
 */
@Composable
fun ConsentScreen(record: ConsentRecord?, mode: ConsentMode, contentPadding: PaddingValues) {
    var medical by rememberSaveable { mutableStateOf(false) }
    var data by rememberSaveable { mutableStateOf(false) }
    ScreenColumn(contentPadding) {
        when (mode) {
            is ConsentMode.Gate -> ScreenTitle(stringResource(R.string.consent_title))
            is ConsentMode.Review -> ScreenTitle(stringResource(R.string.consent_review_title), onBack = mode.onBack)
        }
        if (mode is ConsentMode.Gate && record != null && !ConsentPolicy.isCurrent(record)) {
            Text(stringResource(R.string.consent_updated_notice), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
        }
        SupportingText(stringResource(R.string.consent_intro))
        ConsentSection(R.string.consent_section_medical_title, R.string.consent_section_medical_body)
        ConsentSection(R.string.consent_section_emergency_title, R.string.consent_section_emergency_body)
        ConsentSection(R.string.consent_section_data_title, R.string.consent_section_data_body)
        ConsentSection(R.string.consent_section_rights_title, R.string.consent_section_rights_body)
        SupportingText(stringResource(R.string.consent_version, ConsentPolicy.CURRENT_VERSION))

        when (mode) {
            is ConsentMode.Gate -> {
                CheckboxRow(stringResource(R.string.consent_check_medical), medical, { medical = it })
                CheckboxRow(stringResource(R.string.consent_check_data), data, { data = it })
                if (!(medical && data)) SupportingText(stringResource(R.string.consent_accept_hint))
                PrimaryButton(
                    text = stringResource(R.string.consent_accept),
                    onClick = mode.onAccept,
                    enabled = medical && data,
                    modifier = Modifier.testTag(ConsentTags.ACCEPT),
                )
            }
            is ConsentMode.Review -> record?.let { SupportingText(stringResource(R.string.consent_accepted_on, formatInstant(it.acceptedAt))) }
        }
    }
}

@Composable
private fun formatInstant(instant: Instant): String =
    instant.atZone(ZoneId.systemDefault()).toLocalDate().format(longDateFormatter())

@Composable
private fun ConsentSection(title: Int, body: Int) {
    SectionCard {
        QuestionTitle(stringResource(title))
        Text(stringResource(body), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
    }
}

@MareaPreviews
@Composable
private fun ConsentScreenPreview() {
    MareaTheme {
        ConsentScreen(record = null, mode = ConsentMode.Gate(onAccept = {}), contentPadding = PaddingValues())
    }
}
