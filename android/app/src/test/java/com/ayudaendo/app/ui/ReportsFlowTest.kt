package com.ayudaendo.app.ui

import android.content.Context
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.test.assertContentDescriptionContains
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ayudaendo.app.R
import com.ayudaendo.app.domain.report.MedicalReport
import com.ayudaendo.app.domain.report.ReportInputError
import com.ayudaendo.app.fakes.TODAY
import com.ayudaendo.app.ui.navigation.NavTags
import com.ayudaendo.app.ui.screens.home.HomeTags
import com.ayudaendo.app.ui.screens.reports.CameraNotice
import com.ayudaendo.app.ui.screens.reports.ReportsTags
import com.ayudaendo.app.ui.screens.reports.ScanActions
import com.ayudaendo.app.ui.screens.reports.ScanReportScreen
import com.ayudaendo.app.ui.screens.reports.ScanStep
import com.ayudaendo.app.ui.screens.reports.ScanUiState
import com.ayudaendo.app.ui.screens.settings.SettingsTags
import com.ayudaendo.app.ui.theme.MareaTheme
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode
import java.time.Instant
import java.time.LocalDate

/** P9 "Informes": a destination from Home and Settings, never a tab; saved reports by title and date; the scan steps. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ReportsFlowTest {
    @get:Rule
    val rule = createComposeRule()

    private val container = TestAppContainer().onboarded()
    private val resources = ApplicationProvider.getApplicationContext<Context>().resources
    private val privateText = "TEXTO PRIVADO SINTÉTICO DEL INFORME"

    @After
    fun closeDatabase() = container.database.close()

    private fun noNodes(tag: String) = rule.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().isEmpty()

    private fun noText(text: String) = rule.onAllNodes(hasText(text, substring = true), useUnmergedTree = true).fetchSemanticsNodes().isEmpty()

    private fun back() = rule.onNodeWithContentDescription("Volver").performScrollTo().performClick()

    private fun openReportsFromHome() {
        rule.setMareaApp(container)
        rule.awaitTag(HomeTags.REPORTS)
        rule.onNodeWithTag(HomeTags.REPORTS).performScrollTo().performClick()
        rule.awaitTag(ReportsTags.SCAN)
    }

    private fun saveReports(vararg reports: MedicalReport) = runBlocking { reports.forEach { container.medicalReports.save(it) } }

    @Test
    fun homeOpensReportsAsADestinationNotATabAndBackReturnsHome() {
        openReportsFromHome()

        rule.onNode(hasText("Informes") and isHeading()).assertIsDisplayed()
        assertTrue(noNodes(NavTags.BAR))
        rule.awaitTag(ReportsTags.EMPTY)

        back()
        rule.awaitTag(HomeTags.CHECK_IN)
        rule.onNodeWithTag(NavTags.BAR).assertIsDisplayed()
    }

    @Test
    fun settingsOpensReports() {
        rule.setMareaApp(container)
        rule.awaitTag(NavTags.SETTINGS)
        rule.onNodeWithTag(NavTags.SETTINGS).performClick()
        rule.awaitTag(SettingsTags.REPORTS)
        rule.onNodeWithTag(SettingsTags.REPORTS).performScrollTo().performClick()
        rule.awaitTag(ReportsTags.SCAN)

        back()
        rule.awaitTag(SettingsTags.REPORTS)
    }

    @Test
    fun savedReportsShowTitleAndDateNeverTheirTextAndDeletingAsksFirst() {
        saveReports(
            MedicalReport("old", "Analítica de sangre", LocalDate.of(2026, 10, 20), privateText, Instant.EPOCH),
            MedicalReport("new", "Ecografía transvaginal", LocalDate.of(2026, 11, 1), privateText, Instant.EPOCH),
        )
        openReportsFromHome()
        rule.awaitTag(ReportsTags.report("new"))

        // TalkBack reads each card's title and date as one item.
        rule.onNodeWithContentDescription("Ecografía transvaginal, 1 de noviembre de 2026").performScrollTo().assertIsDisplayed()
        rule.onNodeWithContentDescription("Analítica de sangre, 20 de octubre de 2026").performScrollTo().assertIsDisplayed()
        val newTop = rule.onNodeWithTag(ReportsTags.report("new")).fetchSemanticsNode().boundsInRoot.top
        val oldTop = rule.onNodeWithTag(ReportsTags.report("old")).performScrollTo().fetchSemanticsNode().boundsInRoot.top
        assertTrue("newest first", newTop < oldTop)
        assertTrue(noText(privateText))

        rule.onNodeWithTag(ReportsTags.delete("new")).performScrollTo()
            .assertContentDescriptionContains("Borrar el informe Ecografía transvaginal")
            .performClick()
        rule.onNodeWithTag(ReportsTags.DELETE_CANCEL).performClick()
        rule.onNodeWithTag(ReportsTags.report("new")).assertExists()

        rule.onNodeWithTag(ReportsTags.delete("new")).performScrollTo().performClick()
        rule.onNodeWithTag(ReportsTags.DELETE_CONFIRM).performClick()
        rule.waitUntil(5_000) { noNodes(ReportsTags.report("new")) }
        rule.onNodeWithTag(ReportsTags.report("old")).assertExists()
    }

    @Test
    fun theGynecologistReportShowsTheDisclaimerAndTheSavedTitlesButNeverTheirText() {
        saveReports(MedicalReport("a", "Ecografía transvaginal", LocalDate.of(2026, 11, 1), privateText, Instant.EPOCH))
        openReportsFromHome()
        rule.onNodeWithTag(ReportsTags.GYNECOLOGIST).performScrollTo().performClick()
        rule.awaitTag(ReportsTags.SHARE)

        rule.awaitText(resources.getString(R.string.report_pdf_disclaimer))
        rule.awaitText("1 de noviembre de 2026: Ecografía transvaginal")
        // The default period: the last 90 days.
        rule.onNodeWithTag(ReportsTags.FROM).performScrollTo().assertIsDisplayed()
        rule.awaitText("Desde: 31 de agosto de 2026")
        assertTrue(noText(privateText))
    }

    private class RecordingScanActions : ScanActions {
        val calls = mutableListOf<String>()

        override fun camera() { calls += "camera" }

        override fun pick() { calls += "pick" }

        override fun retry() { calls += "retry" }

        override fun setTitle(title: String) { calls += "title:$title" }

        override fun setDate(date: LocalDate) { calls += "date:$date" }

        override fun save() { calls += "save" }

        override fun back() { calls += "back" }
    }

    private fun showScan(state: ScanUiState, notice: CameraNotice? = null, actions: ScanActions = RecordingScanActions()) {
        rule.setContent { MareaTheme { ScanReportScreen(state, notice, actions, contentPadding = PaddingValues()) } }
    }

    @Test
    fun choosingOffersTheCameraAndThePickerAndExplainsARefusedCamera() {
        val actions = RecordingScanActions()
        showScan(ScanUiState(today = TODAY), notice = CameraNotice.DENIED, actions = actions)

        rule.onNodeWithTag(ReportsTags.CAMERA_NOTICE).assertIsDisplayed()
        rule.onNodeWithTag(ReportsTags.PICK).performScrollTo().performClick()
        rule.onNodeWithTag(ReportsTags.CAMERA).performScrollTo().performClick()
        assertEquals(listOf("pick", "camera"), actions.calls)
    }

    @Test
    fun anIllegibleScanAsksCalmlyForAClearerPhotoAndOffersARetry() {
        val actions = RecordingScanActions()
        showScan(ScanUiState(today = TODAY, step = ScanStep.ILLEGIBLE), actions = actions)

        rule.awaitText(resources.getString(R.string.scan_illegible_body))
        assertTrue(noNodes(ReportsTags.SAVE))
        rule.onNodeWithTag(ReportsTags.RETRY).performScrollTo().performClick()
        assertEquals(listOf("retry"), actions.calls)
    }

    @Test
    fun theReviewShowsTheTextTheSuggestedDateAndEveryInputError() {
        val suggested = LocalDate.of(2026, 3, 12)
        showScan(
            ScanUiState(
                today = TODAY,
                step = ScanStep.REVIEW,
                text = "Hospital Sintético\nFecha: 12/03/2026",
                date = suggested,
                suggestedDate = suggested,
                errors = setOf(ReportInputError.TITLE_BLANK),
            ),
        )

        rule.onNodeWithTag(ReportsTags.TEXT).assertIsDisplayed()
        rule.onNodeWithTag(ReportsTags.DATE_SUGGESTED).performScrollTo().assertIsDisplayed()
        rule.onNodeWithTag(ReportsTags.TITLE_ERROR).performScrollTo().assertIsDisplayed()
        rule.awaitText("12 de marzo de 2026 · Cambiar")
    }

    @Test
    fun aFutureDateAndASaveInProgressAreShown() {
        showScan(
            ScanUiState(
                today = TODAY,
                step = ScanStep.REVIEW,
                text = "Hospital Sintético",
                title = "Analítica",
                date = TODAY.plusDays(1),
                errors = setOf(ReportInputError.DATE_IN_FUTURE),
                saving = true,
            ),
        )

        rule.awaitText(resources.getString(R.string.scan_date_future))
        assertTrue(noNodes(ReportsTags.DATE_SUGGESTED))
        rule.onNodeWithTag(ReportsTags.SAVE).performScrollTo().assertIsNotEnabled()
    }
}
