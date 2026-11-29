package com.ayudaendo.app.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ayudaendo.app.domain.export.ExportFormat
import com.ayudaendo.app.domain.model.DailyCheckIn
import com.ayudaendo.app.fakes.TODAY
import com.ayudaendo.app.ui.navigation.NavTags
import com.ayudaendo.app.ui.screens.export.ExportTags
import com.ayudaendo.app.ui.screens.home.HomeTags
import com.ayudaendo.app.ui.screens.settings.SettingsTags
import com.ayudaendo.shared.model.BleedingLevel
import com.ayudaendo.shared.model.CheckIn
import com.ayudaendo.shared.model.TrafficLight
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode

/** R4 "Exportar mis registros": a destination from Home and Settings, where the report used to be, never a tab. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ExportFlowTest {
    @get:Rule
    val rule = createComposeRule()

    private val container = TestAppContainer().onboarded()

    @After
    fun closeDatabase() = container.database.close()

    private fun noNodes(tag: String) = rule.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().isEmpty()

    private fun back() = rule.onNodeWithContentDescription("Volver").performScrollTo().performClick()

    private fun openFromHome() {
        rule.setMareaApp(container)
        rule.awaitTag(HomeTags.EXPORT)
        rule.onNodeWithTag(HomeTags.EXPORT).performScrollTo().performClick()
        rule.awaitTag(ExportTags.FROM)
    }

    @Test
    fun homeOpensTheExportAsADestinationNotATabAndBackReturnsHome() {
        openFromHome()

        rule.onNode(hasText("Exportar mis registros") and isHeading()).assertIsDisplayed()
        assertTrue(noNodes(NavTags.BAR))
        // The default range: the last 90 days.
        rule.awaitText("Desde: 31 de agosto de 2026")
        rule.awaitText("Hasta: 28 de noviembre de 2026")

        back()
        rule.awaitTag(HomeTags.CHECK_IN)
        rule.onNodeWithTag(NavTags.BAR).assertIsDisplayed()
    }

    @Test
    fun settingsOpensTheExport() {
        rule.setMareaApp(container)
        rule.awaitTag(NavTags.SETTINGS)
        rule.onNodeWithTag(NavTags.SETTINGS).performClick()
        rule.awaitTag(SettingsTags.EXPORT)
        rule.onNodeWithTag(SettingsTags.EXPORT).performScrollTo().performClick()
        rule.awaitTag(ExportTags.FROM)

        back()
        rule.awaitTag(SettingsTags.EXPORT)
    }

    @Test
    fun anEmptyRangeShowsACalmMessageAndOffersNothingToShare() {
        openFromHome()

        rule.awaitTag(ExportTags.EMPTY)
        assertTrue(noNodes(ExportTags.PDF))
        assertTrue(noNodes(ExportTags.CSV))
        assertEquals(0, container.recordExporter.exported.size)
    }

    @Test
    fun bothActionsExportTheStoredDays() {
        val day = DailyCheckIn(TODAY.minusDays(3), CheckIn(4, 3, 1, BleedingLevel.LIGHT), note = "Paseo", trafficLight = TrafficLight.YELLOW)
        runBlocking { container.checkIns.save(day) }
        openFromHome()
        rule.awaitTag(ExportTags.CSV)

        rule.onNodeWithTag(ExportTags.CSV).performScrollTo().performClick()
        rule.waitUntil(5_000) { container.recordExporter.exported.size == 1 }
        rule.onNodeWithTag(ExportTags.PDF).performScrollTo().performClick()
        rule.waitUntil(5_000) { container.recordExporter.exported.size == 2 }

        assertEquals(listOf(ExportFormat.CSV, ExportFormat.PDF), container.recordExporter.exported.map { it.second })
        assertEquals(listOf("Paseo"), container.recordExporter.exported.first().first.rows.map { it.note })
    }
}
