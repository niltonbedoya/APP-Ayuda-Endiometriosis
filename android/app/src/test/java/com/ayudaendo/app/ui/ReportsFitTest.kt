package com.ayudaendo.app.ui

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ayudaendo.app.domain.report.MedicalReport
import com.ayudaendo.app.domain.report.ReportEntry
import com.ayudaendo.app.domain.report.ReportInputError
import com.ayudaendo.app.fakes.TODAY
import com.ayudaendo.app.ui.screens.reports.GynecologistReportActions
import com.ayudaendo.app.ui.screens.reports.GynecologistReportScreen
import com.ayudaendo.app.ui.screens.reports.GynecologistReportUiState
import com.ayudaendo.app.ui.screens.reports.ReportsActions
import com.ayudaendo.app.ui.screens.reports.ReportsScreen
import com.ayudaendo.app.ui.screens.reports.ReportsTags
import com.ayudaendo.app.ui.screens.reports.ReportsUiState
import com.ayudaendo.app.ui.screens.reports.ScanActions
import com.ayudaendo.app.ui.screens.reports.ScanReportScreen
import com.ayudaendo.app.ui.screens.reports.ScanStep
import com.ayudaendo.app.ui.screens.reports.ScanUiState
import com.ayudaendo.app.ui.theme.MareaTheme
import com.ayudaendo.shared.model.BleedingLevel
import com.ayudaendo.shared.model.CheckIn
import com.ayudaendo.shared.model.TrafficLight
import com.ayudaendo.shared.report.ReportDay
import com.ayudaendo.shared.report.ReportRules
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Instant
import java.time.LocalDate

/**
 * P9-S6 / S7 for the report screens: a 320 dp phone at 200 % text. Every button stays inside the screen and at least
 * 48 dp tall, and every message renders without clipping.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w320dp-h568dp")
class ReportsFitTest {
    @get:Rule
    val rule = createComposeRule()

    private fun show(screen: @Composable () -> Unit) {
        rule.setContent { WithFontScale(LARGE_FONT_SCALE) { MareaTheme { screen() } } }
    }

    private fun assertTarget(tag: String) {
        rule.onNodeWithTag(tag).performScrollTo().assertIsDisplayed().assertHorizontallyInside(rule).assertHeightIsAtLeast(48.dp)
    }

    private fun assertTextFits(tag: String) {
        rule.onNodeWithTag(tag, useUnmergedTree = true).performScrollTo().assertIsDisplayed().assertHorizontallyInside(rule).assertTextFits()
    }

    private object NoReportsActions : ReportsActions {
        override fun scan() = Unit
        override fun openGynecologistReport() = Unit
        override fun delete(id: String) = Unit
        override fun back() = Unit
    }

    private object NoScanActions : ScanActions {
        override fun camera() = Unit
        override fun pick() = Unit
        override fun retry() = Unit
        override fun setTitle(title: String) = Unit
        override fun setDate(date: LocalDate) = Unit
        override fun save() = Unit
        override fun back() = Unit
    }

    private object NoReportActions : GynecologistReportActions {
        override fun setFrom(date: LocalDate) = Unit
        override fun setTo(date: LocalDate) = Unit
        override fun share() = Unit
        override fun back() = Unit
    }

    @Test
    fun theReportsListFitsWithLargeText() {
        val reports = listOf(
            MedicalReport("a", "Ecografía transvaginal de control con un título largo", TODAY, "texto", Instant.EPOCH),
            MedicalReport("b", "Analítica", TODAY.minusDays(9), "texto", Instant.EPOCH),
        )
        show { ReportsScreen(ReportsUiState(loading = false, reports = reports, deleteFailed = true), NoReportsActions, PaddingValues()) }

        assertTarget(ReportsTags.SCAN)
        assertTarget(ReportsTags.GYNECOLOGIST)
        assertTextFits(ReportsTags.DELETE_FAILED)
        reports.forEach {
            rule.onNodeWithTag(ReportsTags.report(it.id)).performScrollTo().assertHorizontallyInside(rule)
            assertTarget(ReportsTags.delete(it.id))
        }
    }

    @Test
    fun theScanStepsFitWithLargeText() {
        show { ScanReportScreen(ScanUiState(today = TODAY, step = ScanStep.ILLEGIBLE), null, NoScanActions, PaddingValues()) }
        assertTextFits(ReportsTags.ILLEGIBLE)
        assertTarget(ReportsTags.RETRY)
    }

    @Test
    fun theScanReviewFitsWithLargeText() {
        val date = LocalDate.of(2026, 3, 12)
        show {
            ScanReportScreen(
                ScanUiState(
                    today = TODAY,
                    step = ScanStep.REVIEW,
                    text = "Hospital Sintético · Servicio de Ginecología\nFecha: 12/03/2026",
                    date = date,
                    suggestedDate = date,
                    errors = setOf(ReportInputError.TITLE_BLANK, ReportInputError.DATE_IN_FUTURE),
                    saveFailed = true,
                ),
                null,
                NoScanActions,
                PaddingValues(),
            )
        }
        assertTextFits(ReportsTags.TEXT)
        assertTarget(ReportsTags.TITLE)
        assertTextFits(ReportsTags.TITLE_ERROR)
        assertTarget(ReportsTags.DATE)
        assertTextFits(ReportsTags.DATE_SUGGESTED)
        assertTextFits(ReportsTags.DATE_ERROR)
        assertTextFits(ReportsTags.SAVE_FAILED)
        assertTarget(ReportsTags.SAVE)
    }

    @Test
    fun theGynecologistReportPreviewFitsWithLargeText() {
        val from = TODAY.minusDays(20)
        val day = { offset: Long, pain: Int, light: TrafficLight ->
            ReportDay(TODAY.minusDays(offset).toEpochDay().toInt(), CheckIn(pain, null, 3, 0, BleedingLevel.MODERATE, emptySet()), light, false)
        }
        val summary = ReportRules.summarize(
            from.toEpochDay().toInt(),
            TODAY.toEpochDay().toInt(),
            from.toEpochDay().toInt(),
            listOf(day(3, 7, TrafficLight.RED), day(2, 4, TrafficLight.YELLOW), day(1, 1, TrafficLight.GREEN)),
        )
        val state = GynecologistReportUiState(
            today = TODAY,
            from = from,
            to = TODAY,
            loading = false,
            summary = summary,
            reports = listOf(ReportEntry("Ecografía transvaginal de control", LocalDate.of(2026, 11, 1))),
            exportFailed = true,
        )
        show { GynecologistReportScreen(state, NoReportActions, PaddingValues()) }

        assertTarget(ReportsTags.FROM)
        assertTarget(ReportsTags.TO)
        assertTarget(ReportsTags.SHARE)
        assertTextFits(ReportsTags.EXPORT_FAILED)
        // Every preview block: the title, headings, paragraphs and the three traffic-light counts.
        (0 until 40).forEach { index ->
            if (rule.onAllNodes(androidx.compose.ui.test.hasTestTag(ReportsTags.block(index)), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()) {
                assertTextFits(ReportsTags.block(index))
            }
        }
    }
}
