package com.ayudaendo.app.ui.screens.help

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import com.ayudaendo.app.R
import com.ayudaendo.app.ui.components.MareaPreviews
import com.ayudaendo.app.ui.components.ScreenColumn
import com.ayudaendo.app.ui.components.ScreenTitle
import com.ayudaendo.app.ui.components.SectionCard
import com.ayudaendo.app.ui.theme.Marea
import com.ayudaendo.app.ui.theme.MareaShapeTokens
import com.ayudaendo.app.ui.theme.MareaTheme
import com.ayudaendo.shared.wellness.WellnessContent

object HelpTags {
    const val SCREEN = "help_screen"
    const val CALL = "help_call"
}

/** Opens the dialer prefilled with 112. ACTION_DIAL never places the call and needs no permission. False when no dialer exists. */
fun openDialer(context: Context): Boolean = try {
    context.startActivity(Intent(Intent.ACTION_DIAL, WellnessContent.DIAL_URI.toUri()))
    true
} catch (_: ActivityNotFoundException) {
    false
}

@Composable
fun HelpRoute(onBack: () -> Unit, contentPadding: PaddingValues) {
    val context = LocalContext.current
    var dialerMissing by rememberSaveable { mutableStateOf(false) }
    HelpScreen(
        dialerMissing = dialerMissing,
        onCall = { dialerMissing = !openDialer(context) },
        onBack = onBack,
        contentPadding = contentPadding,
    )
}

/**
 * "Cuándo consultar" (WEL-1): static copy that works offline. It takes no records on purpose, so it reads the same
 * whatever the user logged, and it stays calm: one plain action that only opens the dialer.
 */
@Composable
fun HelpScreen(dialerMissing: Boolean, onCall: () -> Unit, onBack: () -> Unit, contentPadding: PaddingValues) {
    ScreenColumn(contentPadding, Modifier.testTag(HelpTags.SCREEN)) {
        ScreenTitle(stringResource(R.string.help_title), onBack = onBack)
        SectionCard {
            listOf(R.string.help_intro, R.string.help_concern, R.string.help_emergency).forEach { paragraph ->
                Text(stringResource(paragraph), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
            }
        }
        Button(
            onClick = onCall,
            shape = MareaShapeTokens.action,
            contentPadding = PaddingValues(horizontal = Marea.spacing.lg, vertical = Marea.spacing.md),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .testTag(HelpTags.CALL),
        ) {
            Icon(painterResource(R.drawable.ic_phone), contentDescription = null)
            Spacer(Modifier.width(Marea.spacing.sm))
            Text(stringResource(R.string.help_call), style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
        }
        if (dialerMissing) {
            Text(stringResource(R.string.help_no_dialer), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
        }
    }
}

@MareaPreviews
@Composable
private fun HelpScreenPreview() {
    MareaTheme {
        HelpScreen(dialerMissing = false, onCall = {}, onBack = {}, contentPadding = PaddingValues())
    }
}
