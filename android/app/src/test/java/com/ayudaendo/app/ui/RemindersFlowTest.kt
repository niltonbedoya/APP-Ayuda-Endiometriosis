package com.ayudaendo.app.ui

import android.Manifest
import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ayudaendo.app.fakes.TODAY
import com.ayudaendo.app.ui.components.TimePickerTags
import com.ayudaendo.app.ui.navigation.NavTags
import com.ayudaendo.app.ui.screens.export.ExportTags
import com.ayudaendo.app.ui.screens.reminders.ReminderEditorTags
import com.ayudaendo.app.ui.screens.reminders.ReminderExportTags
import com.ayudaendo.app.ui.screens.reminders.RemindersTags
import com.ayudaendo.app.ui.screens.settings.SettingsTags
import com.ayudaendo.shared.reminder.AlertOffset
import com.ayudaendo.shared.reminder.Reminder
import com.ayudaendo.shared.reminder.ReminderLog
import com.ayudaendo.shared.reminder.ReminderLogEntry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.GraphicsMode

/** S2, S3 end to end on Saturday 2026-11-28 at 10:00: create, see in "Hoy", mark "Hecho", undo, edit and delete. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class RemindersFlowTest {
    @get:Rule
    val rule = createComposeRule()

    private val container = TestAppContainer().onboarded()
    private val today = Math.toIntExact(TODAY.toEpochDay())

    @Before
    fun allowNotifications() = shadowOf(ApplicationProvider.getApplicationContext<Application>()).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)

    @After
    fun closeDatabase() = container.database.close()

    private fun noNodes(tag: String) = rule.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().isEmpty()

    private fun click(tag: String) = rule.onNodeWithTag(tag).performScrollTo().performClick()

    private fun openReminders() {
        rule.setMareaApp(container)
        rule.awaitTag(NavTags.SETTINGS)
        rule.onNodeWithTag(NavTags.SETTINGS).performClick()
        rule.awaitTag(SettingsTags.REMINDERS)
        click(SettingsTags.REMINDERS)
        rule.awaitTag(RemindersTags.ADD)
        // Loaded: the cards are in place, so a later scroll and tap land where they aim.
        rule.awaitTag(RemindersTags.TODAY)
        rule.waitForIdle()
    }

    /** Adds a time through the picker dialog, typed into its "HH:MM" field (the compact picker of a 320 dp window). */
    private fun addTime(time: String) {
        click(ReminderEditorTags.ADD_TIME)
        rule.awaitTag(TimePickerTags.CONFIRM)
        rule.onNodeWithTag(TimePickerTags.FIELD).performTextReplacement(time)
        rule.onNodeWithTag(TimePickerTags.CONFIRM).performClick()
        rule.waitUntil(5_000) { rule.onAllNodes(isDialog()).fetchSemanticsNodes().isEmpty() }
    }

    @Test
    fun settingsOpensTheRemindersScreenAndBackReturns() {
        openReminders()

        rule.onNode(hasText("Recordatorios") and isHeading()).assertIsDisplayed()
        assertTrue(noNodes(NavTags.BAR))
        rule.awaitTag(RemindersTags.TODAY_EMPTY)
        rule.awaitTag(RemindersTags.LIST_EMPTY)

        rule.onNodeWithContentDescription("Volver").performClick()
        rule.awaitTag(SettingsTags.REMINDERS)
    }

    @Test
    fun aReminderWithTwoTimesAndThreeDaysShowsTodayAndCanBeMarkedAndUndone() {
        openReminders()
        click(RemindersTags.ADD)
        rule.awaitTag(ReminderEditorTags.NAME)

        rule.onNodeWithTag(ReminderEditorTags.NAME).performTextInput("Paseo corto")
        addTime("20:00")
        addTime("0830")
        listOf(1, 3, 6).forEach { click(ReminderEditorTags.day(it)) }
        rule.onNodeWithText("10 min antes").performScrollTo().performClick()
        click(ReminderEditorTags.SAVE)

        rule.awaitTag(RemindersTags.ADD)
        val saved = runBlocking { container.reminders.getAll() }.single()
        assertEquals(listOf("Paseo corto", "[510, 1200]", "[1, 3, 6]", "MIN_10"), listOf(saved.name, "${saved.times}", "${saved.days}", saved.alertOffset.name))
        assertEquals(setOf(saved.id), container.reminderAlarms.scheduled.keys)
        rule.awaitTag(RemindersTags.reminder(saved.id))
        rule.onNodeWithText("Horas: 08:30 · 20:00").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Días: L, X, S").performScrollTo().assertIsDisplayed()
        rule.onNodeWithContentDescription("Días: lunes, miércoles, sábado").performScrollTo().assertIsDisplayed()

        // Saturday is one of its days: both times are in "Hoy", in order.
        val morning = ReminderLog.occurrenceKey(saved.id, today, 510)
        val evening = ReminderLog.occurrenceKey(saved.id, today, 1_200)
        rule.awaitTag(RemindersTags.done(morning))
        rule.awaitTag(RemindersTags.done(evening))
        val top = { tag: String -> rule.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot.top }
        assertTrue(top(RemindersTags.done(morning)) < top(RemindersTags.done(evening)))

        click(RemindersTags.done(morning))
        rule.awaitTag(RemindersTags.marked(morning))
        rule.onNodeWithText("Hecho a las 10:00").performScrollTo().assertIsDisplayed()
        assertEquals(
            listOf(ReminderLogEntry(saved.id, "Paseo corto", today, 510, today, 600)),
            runBlocking { container.reminderLog.observeDay(today).first() },
        )

        click(RemindersTags.undo(morning))
        rule.awaitTag(RemindersTags.done(morning))
        assertEquals(emptyList<ReminderLogEntry>(), runBlocking { container.reminderLog.observeDay(today).first() })
    }

    @Test
    fun savingWithoutAnythingShowsEveryErrorInCalmWords() {
        openReminders()
        click(RemindersTags.ADD)
        rule.awaitTag(ReminderEditorTags.SAVE)

        click(ReminderEditorTags.SAVE)

        rule.awaitTag(ReminderEditorTags.ERRORS)
        listOf("Escribe un nombre para el recordatorio.", "Añade al menos una hora.", "Elige al menos un día.").forEach {
            rule.onNodeWithText(it).performScrollTo().assertIsDisplayed()
        }
        assertEquals(emptyList<Reminder>(), runBlocking { container.reminders.getAll() })
    }

    @Test
    fun editingAndDeletingAReminderCancelsItsAlertsAndKeepsItsLog() {
        val reminder = Reminder("r-1", "Paseo", listOf(510), listOf(1), AlertOffset.AT_TIME)
        runBlocking {
            container.reminders.save(reminder)
            container.reminderLog.add(ReminderLogEntry("r-1", "Paseo", today - 5, 510, today - 5, 512))
        }
        container.reminderAlarms.schedule(reminder)
        openReminders()
        rule.awaitTag(RemindersTags.reminder("r-1"))

        click(RemindersTags.reminder("r-1"))
        rule.awaitTag(ReminderEditorTags.DELETE)
        rule.awaitText("Paseo")
        click(ReminderEditorTags.DELETE)
        rule.awaitTag(ReminderEditorTags.DELETE_CONFIRM)
        rule.onNodeWithTag(ReminderEditorTags.DELETE_CONFIRM).performClick()

        rule.awaitTag(RemindersTags.LIST_EMPTY)
        assertEquals(emptyMap<String, Reminder>(), container.reminderAlarms.scheduled)
        assertEquals(1, runBlocking { container.reminderLog.observeDay(today - 5).first() }.size)
    }

    @Test
    fun aTappedNotificationOpensTheRemindersScreen() {
        rule.setMareaApp(container, openReminders = true)

        rule.awaitTag(RemindersTags.ADD)
        // Loaded and settled: during the navigation transition the previous screen can still be in the tree.
        rule.awaitTag(RemindersTags.TODAY)
        rule.waitForIdle()
        rule.onNode(hasText("Recordatorios") and isHeading()).assertIsDisplayed()
        rule.onAllNodesWithTag(RemindersTags.TODAY)[0].performScrollTo().assertIsDisplayed()
    }

    @Test
    fun withoutNotificationPermissionACalmNoteSaysWhereToAllowThem() {
        shadowOf(ApplicationProvider.getApplicationContext<Application>()).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        openReminders()

        rule.awaitTag(RemindersTags.NOTIFICATIONS_NOTE)
        rule.onNodeWithText(
            "Las notificaciones de Marea están desactivadas. Puedes activarlas en los ajustes del teléfono; mientras tanto, tus recordatorios siguen aquí.",
        ).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun whenExactAlarmsAreOffACalmNoteOffersTheSystemSetting() {
        container.reminderAlarms.exactAllowed = false
        runBlocking { container.reminders.save(Reminder("r-1", "Paseo", listOf(510), listOf(1), AlertOffset.AT_TIME)) }
        openReminders()

        rule.awaitTag(RemindersTags.EXACT_OPEN)
        click(RemindersTags.EXACT_OPEN)
        val started = shadowOf(ApplicationProvider.getApplicationContext<Application>()).nextStartedActivity
        assertEquals(android.provider.Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, started.action)
    }

    /** S4: "Exportar recordatorios" lists the last 90 days and shares "Mis recordatorios" through the share sheet. */
    @Test
    fun exportSharesMisRecordatoriosThroughTheShareSheet() {
        val entry = ReminderLogEntry("r-1", "Paseo", today - 1, 510, today - 1, 512)
        runBlocking { container.reminderLog.add(entry) }
        openReminders()
        click(RemindersTags.EXPORT)

        rule.awaitTag(ReminderExportTags.PDF)
        rule.onNode(hasText("Exportar recordatorios") and isHeading()).assertIsDisplayed()
        rule.awaitText("Desde: 31 de agosto de 2026")
        rule.awaitText("Hasta: 28 de noviembre de 2026")
        click(ReminderExportTags.PDF)

        rule.waitUntil(5_000) { container.reminderExporter.exported.size == 1 }
        assertEquals(listOf(entry), container.reminderExporter.exported.single().rows)
        val app = shadowOf(ApplicationProvider.getApplicationContext<Application>())
        rule.waitUntil(5_000) { app.peekNextStartedActivity() != null }
        val chooser = app.nextStartedActivity
        assertEquals(Intent.ACTION_CHOOSER, chooser.action)
        assertEquals("Exportar recordatorios", chooser.getStringExtra(Intent.EXTRA_TITLE))
        val send = chooser.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)!!
        assertEquals(listOf(Intent.ACTION_SEND, "application/pdf"), listOf(send.action, send.type))
        assertEquals(container.reminderExporter.uri, send.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java).toString())

        rule.onNodeWithContentDescription("Volver").performClick()
        rule.awaitTag(RemindersTags.ADD)
    }

    @Test
    fun anEmptyRangeSaysSoCalmlyAndOffersNothingToShare() {
        openReminders()
        click(RemindersTags.EXPORT)

        rule.awaitTag(ReminderExportTags.EMPTY)
        rule.onNodeWithText("No hay recordatorios marcados como hechos en estas fechas.").performScrollTo().assertIsDisplayed()
        assertTrue(noNodes(ReminderExportTags.PDF))
        assertEquals(0, container.reminderExporter.exported.size)
    }

    /** S4: what is marked as done never enters "Exportar mis registros". */
    @Test
    fun theRecordsExportNeverListsReminders() {
        runBlocking { container.reminderLog.add(ReminderLogEntry("r-1", "Paseo", today - 1, 510, today - 1, 512)) }
        rule.setMareaApp(container)
        rule.awaitTag(NavTags.SETTINGS)
        rule.onNodeWithTag(NavTags.SETTINGS).performClick()
        rule.awaitTag(SettingsTags.EXPORT)
        click(SettingsTags.EXPORT)

        rule.awaitTag(ExportTags.EMPTY)
        assertTrue(noNodes(ExportTags.PDF))
    }
}
