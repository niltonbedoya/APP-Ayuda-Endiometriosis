package com.ayudaendo.app.ui

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ayudaendo.app.ui.screens.home.HomeScreen
import com.ayudaendo.app.ui.screens.home.HomeTags
import com.ayudaendo.app.ui.screens.home.HomeUiState
import com.ayudaendo.app.ui.theme.MareaTheme
import com.ayudaendo.shared.model.CyclePhase
import com.ayudaendo.shared.model.Intensity
import com.ayudaendo.shared.model.LowEnergyWindow
import com.ayudaendo.shared.model.TrafficLight
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** S3: phase, today's status (observed or "previsto"), risk window and confidence copy on Home. */
@RunWith(AndroidJUnit4::class)
class HomeScreenTest {
    @get:Rule
    val rule = createComposeRule()

    private val base = HomeUiState(
        dayOfCycle = 23,
        days = List(28) { null },
        today = TrafficLight.YELLOW,
        todayProjected = false,
        phase = CyclePhase.LUTEAL,
        lowEnergyWindow = LowEnergyWindow(startDay = 4, endDay = 8, intensity = Intensity.MEDIUM),
        lowConfidence = false,
        overdue = false,
    )

    private fun show(state: HomeUiState) {
        rule.setContent { MareaTheme { HomeScreen(state, onCheckIn = {}, onOpenExport = {}, onOpenHelp = {}, contentPadding = PaddingValues()) } }
    }

    private fun assertShown(text: String) {
        rule.onNodeWithText(text).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun showsTheCurrentPhaseInPlainSpanish() {
        show(base)
        assertShown("Fase lútea: antes de la regla")
    }

    @Test
    fun observedStatusIsShownAsRecordedToday() {
        show(base)
        assertShown("Registrado hoy")
        rule.onNodeWithContentDescription("Día moderado").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Previsto para hoy").assertDoesNotExist()
    }

    @Test
    fun projectedStatusIsLabelledAsPrevistoWithIconAndLabel() {
        show(base.copy(todayProjected = true, today = TrafficLight.GREEN))
        assertShown("Aún no has registrado cómo estás hoy")
        assertShown("Previsto para hoy")
        rule.onNodeWithContentDescription("Previsto para hoy: Buen día").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Registrado hoy").assertDoesNotExist()
    }

    @Test
    fun lowEnergyWindowIsPlainCopyCountedFromToday() {
        show(base)
        assertShown("Días de menor energía: dentro de 4 a 8 días")
    }

    @Test
    fun aOneDayLowEnergyWindowReadsAsASingleDay() {
        show(base.copy(lowEnergyWindow = LowEnergyWindow(startDay = 1, endDay = 1, intensity = Intensity.HIGH)))
        assertShown("Día de menor energía: dentro de 1 día")
    }

    @Test
    fun lowConfidenceNoteIsShownOnlyWhenConfidenceIsLow() {
        show(base.copy(lowConfidence = true))
        assertShown("Estimación inicial: mejorará a medida que registres más días.")
    }

    @Test
    fun lowConfidenceNoteIsHiddenOtherwise() {
        show(base)
        rule.onNodeWithTag(HomeTags.LOW_CONFIDENCE).assertDoesNotExist()
        rule.onNodeWithText("Estimación inicial: mejorará a medida que registres más días.").assertDoesNotExist()
    }

    @Test
    fun anOverdueCycleGetsNeutralCopyWithANextStep() {
        show(base.copy(dayOfCycle = 35, days = List(35) { null }, overdue = true))
        assertShown(OVERDUE_COPY)
    }

    @Test
    fun aLowIntensityWindowSaysNoHigherRiskDaysAreExpected() {
        show(base.copy(lowEnergyWindow = LowEnergyWindow(startDay = 1, endDay = 14, intensity = Intensity.LOW)))
        assertShown("No se prevén días de menor energía en las próximas dos semanas.")
        rule.onNodeWithText("Días de menor energía", substring = true).assertDoesNotExist()
    }

    @Test
    fun aVeryLongOverdueCycleAsksToUpdateTheLastPeriod() {
        show(base.copy(dayOfCycle = 201, days = List(45) { null }, overdue = true, longOverdue = true))
        assertShown(LONG_OVERDUE_COPY)
        rule.onNodeWithTag(HomeTags.OVERDUE).assertDoesNotExist()
    }

    @Test
    fun aCycleOnTimeHasNoOverdueCopy() {
        show(base)
        rule.onNodeWithTag(HomeTags.OVERDUE).assertDoesNotExist()
    }

    companion object {
        const val LONG_OVERDUE_COPY =
            "Han pasado más de 45 días desde la última regla registrada. Si ya empezó otra, actualiza la fecha en " +
                "Ajustes, en Editar perfil, y la estimación se ajustará."
        const val OVERDUE_COPY =
            "Este ciclo está durando más de lo estimado, algo que pasa a menudo. Cuando empiece la regla, " +
                "marca el flujo menstrual en tu registro y la estimación se ajustará."
    }
}
