package com.ayudaendo.app.ui.screens.onboarding

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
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
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ayudaendo.app.BuildConfig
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
import com.ayudaendo.app.ui.components.SecondaryButton
import com.ayudaendo.app.ui.components.SectionCard
import com.ayudaendo.app.ui.components.SupportingText
import com.ayudaendo.app.ui.components.longDateFormatter
import com.ayudaendo.app.ui.theme.MareaTheme
import com.ayudaendo.shared.consent.ConsentDocument
import com.ayudaendo.shared.consent.ConsentRules
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId

data class ConsentAcceptState(val accepting: Boolean = false, val failed: Boolean = false)

class ConsentViewModel(
    consents: ConsentRepository,
    private val accept: AcceptConsentUseCase,
    private val savedState: SavedStateHandle = SavedStateHandle(),
) : ViewModel() {
    val record: StateFlow<ConsentRecord?> = consents.observe().stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** Kept in the saved state by name, so the ticks survive process death as `rememberSaveable` ticks did. */
    private val _checked = MutableStateFlow(
        savedState.get<ArrayList<String>>(CHECKED_KEY).orEmpty()
            .mapNotNull { name -> ConsentDocument.entries.firstOrNull { it.name == name } }
            .toSet(),
    )

    /** The documents the user ticked (v5: the wellness disclaimer, the terms and the privacy policy). */
    val checked: StateFlow<Set<ConsentDocument>> = _checked.asStateFlow()

    /** The shared rule: every one of the three documents is checked. */
    val canAccept: StateFlow<Boolean> = _checked.map(ConsentRules::canAccept)
        .stateIn(viewModelScope, SharingStarted.Eagerly, ConsentRules.canAccept(_checked.value))

    private val _acceptState = MutableStateFlow(ConsentAcceptState())
    val acceptState: StateFlow<ConsentAcceptState> = _acceptState.asStateFlow()

    fun setChecked(document: ConsentDocument, checked: Boolean) {
        _checked.value = if (checked) _checked.value + document else _checked.value - document
        savedState[CHECKED_KEY] = ArrayList(_checked.value.map { it.name })
    }

    private companion object {
        const val CHECKED_KEY = "consent_checked"
    }

    /**
     * Ignored until every document is checked, and while an accept is in flight; a failure is shown and the user can
     * try again.
     */
    fun accept() {
        if (_acceptState.value.accepting || !ConsentRules.canAccept(_checked.value)) return
        _acceptState.value = ConsentAcceptState(accepting = true)
        viewModelScope.launch {
            _acceptState.value = try {
                accept.invoke()
                // The gate moves on by itself once the stored consent is observed.
                ConsentAcceptState()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                ConsentAcceptState(failed = true)
            }
        }
    }
}

object ConsentTags {
    const val ACCEPT = "consent_accept"

    fun check(document: ConsentDocument): String = "consent_check_${document.name}"

    fun link(document: ConsentDocument): String = "consent_link_${document.name}"
}

/** Mode of the consent screen: the blocking gate, or a read-only review from Settings. */
sealed interface ConsentMode {
    data class Gate(
        val checked: Set<ConsentDocument>,
        val onCheckedChange: (ConsentDocument, Boolean) -> Unit,
        val onAccept: () -> Unit,
        val state: ConsentAcceptState = ConsentAcceptState(),
    ) : ConsentMode

    data class Review(val onBack: () -> Unit) : ConsentMode
}

/** The in-app summary, the link label and the checkbox text of each document. */
private class DocumentCopy(@StringRes val title: Int, val bodies: List<Int>, @StringRes val link: Int, @StringRes val check: Int)

private fun copyOf(document: ConsentDocument): DocumentCopy = when (document) {
    ConsentDocument.WELLNESS_DISCLAIMER -> DocumentCopy(
        R.string.consent_section_wellness_title,
        listOf(R.string.consent_section_wellness_body),
        R.string.consent_link_wellness,
        R.string.consent_check_wellness,
    )
    ConsentDocument.TERMS_OF_USE -> DocumentCopy(
        R.string.consent_section_terms_title,
        listOf(R.string.consent_section_terms_body),
        R.string.consent_link_terms,
        R.string.consent_check_terms,
    )
    ConsentDocument.PRIVACY_POLICY -> DocumentCopy(
        R.string.consent_section_data_title,
        listOf(
            R.string.consent_section_data_body,
            R.string.consent_section_data_menu_body,
            R.string.consent_section_data_offline_body,
            R.string.consent_section_rights_body,
        ),
        R.string.consent_link_privacy,
        R.string.consent_check_privacy,
    )
}

/** Opens [url] in the browser. False when no app can open it. */
fun openInBrowser(context: Context, url: String): Boolean = try {
    context.startActivity(Intent(Intent.ACTION_VIEW, url.toUri()).addCategory(Intent.CATEGORY_BROWSABLE))
    true
} catch (_: ActivityNotFoundException) {
    false
}

/**
 * Versioned consent v5 (M6): the wellness disclaimer, the terms of use and the privacy policy, each with an in-app
 * summary, a link to its public page on the edge host ([legalBaseUrl], the same config as the gateway) and, in the
 * gate, its own explicit checkbox. The privacy checkbox carries the explicit health-data consent (GDPR art. 9.2.a).
 * The app is unusable until the current version is accepted.
 */
@Composable
fun ConsentScreen(
    record: ConsentRecord?,
    mode: ConsentMode,
    contentPadding: PaddingValues,
    legalBaseUrl: String = BuildConfig.EDGE_BASE_URL,
) {
    val context = LocalContext.current
    var unopened by rememberSaveable { mutableStateOf<String?>(null) }
    ScreenColumn(contentPadding) {
        when (mode) {
            is ConsentMode.Gate -> ScreenTitle(stringResource(R.string.consent_title))
            is ConsentMode.Review -> ScreenTitle(stringResource(R.string.consent_review_title), onBack = mode.onBack)
        }
        if (mode is ConsentMode.Gate && record != null && !ConsentPolicy.isCurrent(record)) {
            Text(stringResource(R.string.consent_updated_notice), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
        }
        SupportingText(stringResource(R.string.consent_intro))
        ConsentDocument.entries.forEach { document ->
            val copy = copyOf(document)
            val url = ConsentRules.documentUrl(legalBaseUrl, document)
            SectionCard {
                QuestionTitle(stringResource(copy.title))
                copy.bodies.forEach { body ->
                    Text(stringResource(body), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
                }
                if (url != null) {
                    SecondaryButton(
                        text = stringResource(copy.link),
                        onClick = { unopened = if (openInBrowser(context, url)) null else url },
                        modifier = Modifier.testTag(ConsentTags.link(document)),
                    )
                }
            }
            if (mode is ConsentMode.Gate) {
                CheckboxRow(
                    text = stringResource(copy.check),
                    checked = document in mode.checked,
                    onCheckedChange = { mode.onCheckedChange(document, it) },
                    modifier = Modifier.testTag(ConsentTags.check(document)),
                )
            }
        }
        unopened?.let { url ->
            Text(
                text = stringResource(R.string.consent_link_failed, url),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
        SupportingText(stringResource(R.string.consent_version, ConsentPolicy.CURRENT_VERSION))

        when (mode) {
            is ConsentMode.Gate -> {
                val canAccept = ConsentRules.canAccept(mode.checked)
                if (!canAccept) SupportingText(stringResource(R.string.consent_accept_hint))
                if (mode.state.failed) {
                    Text(
                        text = stringResource(R.string.consent_accept_failed),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }
                PrimaryButton(
                    text = stringResource(R.string.consent_accept),
                    onClick = mode.onAccept,
                    enabled = canAccept && !mode.state.accepting,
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

private val PREVIEW_GATE = ConsentMode.Gate(checked = setOf(ConsentDocument.WELLNESS_DISCLAIMER), onCheckedChange = { _, _ -> }, onAccept = {})

@MareaPreviews
@Composable
private fun ConsentScreenPreview() {
    MareaTheme {
        ConsentScreen(record = null, mode = PREVIEW_GATE, contentPadding = PaddingValues(), legalBaseUrl = "https://marea.services-nba.com")
    }
}

@MareaPreviews
@Composable
private fun ConsentScreenFailedPreview() {
    MareaTheme {
        ConsentScreen(
            record = null,
            mode = PREVIEW_GATE.copy(checked = ConsentDocument.entries.toSet(), state = ConsentAcceptState(failed = true)),
            contentPadding = PaddingValues(),
            legalBaseUrl = "https://marea.services-nba.com",
        )
    }
}
