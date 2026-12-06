package com.ayudaendo.app.ui.screens.settings

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import com.ayudaendo.app.R
import com.ayudaendo.app.data.reminder.ReminderNotifications
import com.ayudaendo.app.data.reminder.WorkManagerReminderScheduler
import com.ayudaendo.app.domain.model.UserProfile
import com.ayudaendo.app.ui.components.EraseConfirmDialog
import com.ayudaendo.app.ui.components.MareaPreviews
import com.ayudaendo.app.ui.components.QuestionTitle
import com.ayudaendo.app.ui.components.ScreenColumn
import com.ayudaendo.app.ui.components.ScreenTitle
import com.ayudaendo.app.ui.components.SecondaryButton
import com.ayudaendo.app.ui.components.SectionCard
import com.ayudaendo.app.ui.components.SupportingText
import com.ayudaendo.app.ui.components.contentLocale
import com.ayudaendo.app.ui.theme.Marea
import com.ayudaendo.app.ui.theme.MareaShapeTokens
import com.ayudaendo.app.ui.theme.MareaTheme
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

object SettingsTags {
    const val REMINDER = "settings_reminder"
    const val REMINDERS = "settings_reminders"
    const val ERASE = "settings_erase"
    const val ERASE_CONFIRM = "settings_erase_confirm"
    const val ERASE_CANCEL = "settings_erase_cancel"
    const val EXPORT = "settings_export"
    const val HELP = "settings_help"
}

/** Requests POST_NOTIFICATIONS (API 33+) only when the user turns the reminder on. */
@Composable
fun SettingsRoute(
    viewModel: SettingsViewModel,
    state: SettingsUiState,
    versionName: String,
    onEditProfile: () -> Unit,
    onReadConsent: () -> Unit,
    onOpenExport: () -> Unit,
    onOpenHelp: () -> Unit,
    onOpenReminders: () -> Unit,
    onBack: () -> Unit,
    contentPadding: PaddingValues,
) {
    val context = LocalContext.current
    var permissionDenied by rememberSaveable { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        permissionDenied = !granted
        if (granted) viewModel.setReminder(true)
    }
    SettingsScreen(
        state = state,
        permissionDenied = permissionDenied,
        versionName = versionName,
        onReminderChange = { enabled ->
            permissionDenied = false
            when {
                !enabled -> viewModel.setReminder(false)
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !ReminderNotifications.canNotify(context) ->
                    launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
                else -> viewModel.setReminder(true)
            }
        },
        onEditProfile = onEditProfile,
        onReadConsent = onReadConsent,
        onOpenExport = onOpenExport,
        onOpenHelp = onOpenHelp,
        onOpenReminders = onOpenReminders,
        onBack = onBack,
        onEraseConfirmed = viewModel::eraseAll,
        contentPadding = contentPadding,
    )
}

@Composable
fun SettingsScreen(
    state: SettingsUiState,
    permissionDenied: Boolean,
    versionName: String,
    onReminderChange: (Boolean) -> Unit,
    onEditProfile: () -> Unit,
    onReadConsent: () -> Unit,
    onOpenExport: () -> Unit,
    onOpenHelp: () -> Unit,
    onOpenReminders: () -> Unit,
    onBack: () -> Unit,
    onEraseConfirmed: () -> Unit,
    contentPadding: PaddingValues,
) {
    var confirmErase by rememberSaveable { mutableStateOf(false) }
    ScreenColumn(contentPadding) {
        ScreenTitle(stringResource(R.string.nav_settings), onBack = onBack)

        state.profile?.let { profile ->
            SectionCard {
                QuestionTitle(stringResource(R.string.settings_profile_title))
                SupportingText(
                    stringResource(
                        R.string.settings_profile_body,
                        pluralStringResource(R.plurals.days_count, profile.cycleLength, profile.cycleLength),
                        pluralStringResource(R.plurals.days_count, profile.periodLength, profile.periodLength),
                    ),
                )
                SecondaryButton(stringResource(R.string.settings_profile_edit), onEditProfile)
            }
        }

        SectionCard {
            QuestionTitle(stringResource(R.string.settings_privacy_title))
            SupportingText(stringResource(R.string.settings_privacy_body))
            SecondaryButton(stringResource(R.string.settings_consent_read), onReadConsent)
        }

        SectionCard {
            QuestionTitle(stringResource(R.string.settings_export_title))
            SupportingText(stringResource(R.string.settings_export_body))
            SecondaryButton(stringResource(R.string.settings_export_open), onOpenExport, modifier = Modifier.testTag(SettingsTags.EXPORT))
        }

        SectionCard {
            QuestionTitle(stringResource(R.string.help_title))
            SupportingText(stringResource(R.string.settings_help_body))
            SecondaryButton(stringResource(R.string.settings_help_open), onOpenHelp, modifier = Modifier.testTag(SettingsTags.HELP))
        }

        SectionCard {
            QuestionTitle(stringResource(R.string.reminders_title))
            SupportingText(stringResource(R.string.reminders_settings_body))
            SecondaryButton(stringResource(R.string.reminders_settings_open), onOpenReminders, modifier = Modifier.testTag(SettingsTags.REMINDERS))
        }

        SectionCard {
            val time = WorkManagerReminderScheduler.REMINDER_TIME.format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(contentLocale()))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = Marea.spacing.touchTarget)
                    .toggleable(value = state.reminderEnabled, role = Role.Switch, onValueChange = onReminderChange)
                    .testTag(SettingsTags.REMINDER),
            ) {
                QuestionTitle(stringResource(R.string.settings_reminder_title), Modifier.weight(1f))
                Spacer(Modifier.width(Marea.spacing.sm))
                Switch(checked = state.reminderEnabled, onCheckedChange = null)
            }
            SupportingText(stringResource(R.string.settings_reminder_body, time))
            if (permissionDenied) {
                Text(stringResource(R.string.settings_reminder_denied), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.error)
            }
        }

        SectionCard {
            QuestionTitle(stringResource(R.string.settings_erase_title))
            SupportingText(stringResource(R.string.settings_erase_body))
            if (state.eraseFailed) {
                Text(stringResource(R.string.erase_failed), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.error)
            }
            Button(
                onClick = { confirmErase = true },
                enabled = !state.erasing,
                shape = MareaShapeTokens.action,
                colors = ButtonDefaults.buttonColors(containerColor = Marea.status.alert, contentColor = Marea.status.onAlert),
                contentPadding = PaddingValues(horizontal = Marea.spacing.lg, vertical = Marea.spacing.md),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = Marea.spacing.touchTarget)
                    .testTag(SettingsTags.ERASE),
            ) {
                Text(stringResource(R.string.settings_erase_action), style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
            }
        }

        SupportingText(stringResource(R.string.settings_about, versionName))
    }

    if (confirmErase) {
        EraseConfirmDialog(
            title = stringResource(R.string.erase_dialog_title),
            body = stringResource(R.string.erase_dialog_body),
            confirmLabel = stringResource(R.string.erase_dialog_confirm),
            onConfirm = {
                confirmErase = false
                onEraseConfirmed()
            },
            onDismiss = { confirmErase = false },
            confirmTag = SettingsTags.ERASE_CONFIRM,
            cancelTag = SettingsTags.ERASE_CANCEL,
        )
    }
}

@MareaPreviews
@Composable
private fun SettingsScreenPreview() {
    MareaTheme {
        SettingsScreen(
            state = SettingsUiState(
                profile = UserProfile(LocalDate.of(2026, 11, 6), 28, 5),
                reminderEnabled = true,
            ),
            permissionDenied = false,
            versionName = "0.1.0",
            onReminderChange = {},
            onEditProfile = {},
            onReadConsent = {},
            onOpenExport = {},
            onOpenHelp = {},
            onOpenReminders = {},
            onBack = {},
            onEraseConfirmed = {},
            contentPadding = PaddingValues(),
        )
    }
}
