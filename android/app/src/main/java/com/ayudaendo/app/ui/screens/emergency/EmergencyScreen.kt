package com.ayudaendo.app.ui.screens.emergency

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import com.ayudaendo.app.R
import com.ayudaendo.app.ui.components.Labels
import com.ayudaendo.app.ui.components.MareaPreviews
import com.ayudaendo.app.ui.components.ScreenColumn
import com.ayudaendo.app.ui.theme.Marea
import com.ayudaendo.app.ui.theme.MareaShapeTokens
import com.ayudaendo.app.ui.theme.MareaTheme
import com.ayudaendo.shared.model.EmergencyReason

object EmergencyTags {
    const val SCREEN = "emergency_screen"
    const val CALL = "emergency_call"
    const val BULLET = "emergency_bullet"
}

// The middle of capitals and ascenders, where a bullet reads as centred on the first line, at any font scale.
private const val BULLET_RAISE_EM = 0.35f

/** Opens the dialer prefilled with 112; needs no CALL_PHONE permission. Returns false when no dialer exists. */
fun openEmergencyDialer(context: Context, number: String): Boolean = try {
    context.startActivity(Intent(Intent.ACTION_DIAL, "tel:$number".toUri()))
    true
} catch (_: ActivityNotFoundException) {
    false
}

@Composable
fun EmergencyRoute(reasons: List<EmergencyReason>, onInCare: () -> Unit, contentPadding: PaddingValues) {
    val context = LocalContext.current
    val number = stringResource(R.string.emergency_number)
    var dialerMissing by rememberSaveable { mutableStateOf(false) }
    EmergencyScreen(
        reasons = reasons,
        dialerMissing = dialerMissing,
        onCall = { dialerMissing = !openEmergencyDialer(context, number) },
        onInCare = onInCare,
        contentPadding = contentPadding,
    )
}

/**
 * Red-flag circuit breaker screen (SAF-1). It breaks the visual calm on purpose: alert background,
 * white text, one primary action. It shows no ordinary recommendation and keeps the same colors in
 * dark theme.
 */
@Composable
fun EmergencyScreen(
    reasons: List<EmergencyReason>,
    dialerMissing: Boolean,
    onCall: () -> Unit,
    onInCare: () -> Unit,
    contentPadding: PaddingValues,
) {
    val alert = Marea.status.alert
    val onAlert = Marea.status.onAlert
    Box(
        Modifier
            .fillMaxSize()
            .background(alert)
            .testTag(EmergencyTags.SCREEN),
    ) {
        ScreenColumn(contentPadding) {
            Text(
                text = stringResource(R.string.emergency_title),
                style = MaterialTheme.typography.headlineLarge,
                color = onAlert,
                modifier = Modifier.semantics { heading() },
            )
            Text(stringResource(R.string.emergency_intro), style = MaterialTheme.typography.bodyLarge, color = onAlert)

            Column(verticalArrangement = Arrangement.spacedBy(Marea.spacing.sm)) {
                Text(
                    text = stringResource(R.string.emergency_reasons_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = onAlert,
                    modifier = Modifier.semantics { heading() },
                )
                val reasonStyle = MaterialTheme.typography.bodyLarge
                // The bullet's centre sits this far above the text's first baseline, in sp so it follows the font scale.
                val bulletRaise = with(LocalDensity.current) { (reasonStyle.fontSize * BULLET_RAISE_EM).roundToPx() }
                reasons.forEach { reason ->
                    Row {
                        Box(
                            Modifier
                                .alignBy { it.measuredHeight / 2 + bulletRaise }
                                .size(8.dp)
                                .background(onAlert, MareaShapeTokens.action)
                                .testTag(EmergencyTags.BULLET),
                        )
                        Spacer(Modifier.width(Marea.spacing.sm))
                        Text(
                            stringResource(Labels.reason(reason)),
                            style = reasonStyle,
                            color = onAlert,
                            modifier = Modifier.alignByBaseline(),
                        )
                    }
                }
            }

            Button(
                onClick = onCall,
                shape = MareaShapeTokens.action,
                colors = ButtonDefaults.buttonColors(containerColor = onAlert, contentColor = alert),
                contentPadding = PaddingValues(horizontal = Marea.spacing.lg, vertical = Marea.spacing.md),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 64.dp)
                    .testTag(EmergencyTags.CALL),
            ) {
                Icon(painterResource(R.drawable.ic_phone), contentDescription = null)
                Spacer(Modifier.width(Marea.spacing.sm))
                Text(stringResource(R.string.emergency_call), style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
            }
            if (dialerMissing) {
                Text(stringResource(R.string.emergency_no_dialer), style = MaterialTheme.typography.bodyLarge, color = onAlert)
            }

            OutlinedButton(
                onClick = onInCare,
                shape = MareaShapeTokens.action,
                border = BorderStroke(2.dp, onAlert),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = onAlert),
                contentPadding = PaddingValues(horizontal = Marea.spacing.lg, vertical = Marea.spacing.md),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = Marea.spacing.touchTarget),
            ) {
                Text(stringResource(R.string.emergency_in_care), style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
            }

            Text(stringResource(R.string.emergency_footer), style = MaterialTheme.typography.bodyMedium, color = onAlert)
        }
    }
}

@MareaPreviews
@Composable
private fun EmergencyScreenPreview() {
    MareaTheme {
        EmergencyScreen(
            reasons = listOf(EmergencyReason.ABNORMAL_HEAVY_BLEEDING, EmergencyReason.SYNCOPE),
            dialerMissing = false,
            onCall = {},
            onInCare = {},
            contentPadding = PaddingValues(),
        )
    }
}
