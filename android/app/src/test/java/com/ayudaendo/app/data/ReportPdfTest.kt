package com.ayudaendo.app.data

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ayudaendo.app.R
import com.ayudaendo.app.data.report.PdfPages
import com.ayudaendo.app.data.report.ReportBlock
import com.ayudaendo.app.data.report.ReportContent
import com.ayudaendo.app.data.report.ReportPdfWriter
import com.ayudaendo.app.domain.report.MedicalReport
import com.ayudaendo.app.domain.report.ReportDocument
import com.ayudaendo.app.domain.report.entry
import com.ayudaendo.app.fakes.TODAY
import com.ayudaendo.shared.model.BleedingLevel
import com.ayudaendo.shared.model.CheckIn
import com.ayudaendo.shared.model.TrafficLight
import com.ayudaendo.shared.report.ReportDay
import com.ayudaendo.shared.report.ReportRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode
import java.time.Instant
import java.time.LocalDate

/**
 * P9-S5: the PDF text, as the writer draws it on its pages. It states it is a self-tracking summary and not a
 * diagnosis, lists the saved reports by title and date, and never carries a report's recognized text.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ReportPdfTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val resources = context.resources

    private val privateText = "PACIENTE SINTÉTICA DNI 00000000T CA-125 VALOR PRIVADO"
    private val saved = listOf(
        MedicalReport("a", "Ecografía transvaginal", LocalDate.of(2026, 11, 1), privateText, Instant.EPOCH),
        MedicalReport("b", "Analítica de sangre", LocalDate.of(2026, 10, 20), privateText, Instant.EPOCH),
    )

    private fun day(date: LocalDate, pain: Int, light: TrafficLight, emergency: Boolean = false) =
        ReportDay(date.toEpochDay().toInt(), CheckIn(pain, null, 3, 0, BleedingLevel.NONE, emptySet()), light, emergency)

    /** Two weeks: the first has no check-ins, the second has pains 4 and 6 (mean 5.0), one of them an emergency day. */
    private fun document(): ReportDocument {
        val from = TODAY.minusDays(13)
        val summary = ReportRules.summarize(
            from = from.toEpochDay().toInt(),
            to = TODAY.toEpochDay().toInt(),
            lastPeriodStart = null,
            days = listOf(day(TODAY.minusDays(2), 4, TrafficLight.YELLOW), day(TODAY.minusDays(1), 6, TrafficLight.RED, emergency = true)),
        )!!
        return ReportDocument(summary, saved.map { it.entry() }, generatedOn = TODAY)
    }

    /** Every string the writer draws, page by page. */
    private class RecordingPages : PdfPages {
        val pages = mutableListOf<MutableList<String>>()

        override fun begin(number: Int): Canvas {
            val page = mutableListOf<String>().also(pages::add)
            return object : Canvas() {
                override fun drawText(text: String, x: Float, y: Float, paint: Paint) {
                    page += text
                }
            }
        }

        override fun end() = Unit
    }

    private fun drawnText(blocks: List<ReportBlock>): String {
        val pages = RecordingPages()
        ReportPdfWriter.render(blocks, ReportContent.pageLabel(resources), pages)
        return pages.pages.flatten().joinToString(" ")
    }

    private fun String.normalized() = replace(Regex("\\s+"), " ")

    @Test
    fun thePdfStatesItIsNotADiagnosisAndListsReportTitlesAndDatesButNeverTheirText() {
        val text = drawnText(ReportContent.build(resources, document()))

        assertTrue(text.contains(resources.getString(R.string.report_pdf_disclaimer).normalized()))
        assertTrue(text.contains(resources.getString(R.string.report_pdf_title)))
        assertTrue(text.contains("1 de noviembre de 2026: Ecografía transvaginal"))
        assertTrue(text.contains("20 de octubre de 2026: Analítica de sangre"))
        assertFalse(text.contains("PACIENTE"))
        assertFalse(text.contains("VALOR PRIVADO"))
    }

    @Test
    fun painIsShownOnTheTenPointScaleWithADecimalCommaAndWeeksWithoutCheckInsShowADash() {
        val text = drawnText(ReportContent.build(resources, document()))

        assertTrue(text, text.contains("media 5,0 / 10, máximo 6 / 10"))
        assertTrue(text, text.contains("Semana del 15 nov 2026: —"))
        assertTrue(text, text.contains("Periodo: del 15 de noviembre de 2026 al 28 de noviembre de 2026"))
    }

    @Test
    fun trafficLightCountsAreWordsAndTheEmergencyDayIsListed() {
        val blocks = ReportContent.build(resources, document())
        val counts = blocks.filterIsInstance<ReportBlock.LightCount>()

        assertEquals(listOf(TrafficLight.RED, TrafficLight.YELLOW, TrafficLight.GREEN), counts.map { it.light })
        assertEquals(listOf("Día de crisis: 1 día", "Día de cuidado: 1 día", "Día tranquilo: 0 días"), counts.map { it.text })
        assertTrue(drawnText(blocks).contains("27 de noviembre de 2026"))
    }

    @Test
    fun longContentFlowsOntoMorePagesAndEveryPageIsNumbered() {
        val many = (1..80).map { MedicalReport("r$it", "Informe sintético número $it", TODAY.minusDays(it.toLong()), privateText, Instant.EPOCH) }
        val pages = RecordingPages()

        ReportPdfWriter.render(ReportContent.build(resources, document().copy(reports = many.map { it.entry() })), ReportContent.pageLabel(resources), pages)

        assertTrue(pages.pages.size > 1)
        pages.pages.forEachIndexed { index, page -> assertTrue(page.contains("Página ${index + 1}")) }
        assertTrue(pages.pages.flatten().joinToString(" ").contains("Informe sintético número 80"))
    }

    @Test
    fun aWordWiderThanTheLineIsSplitInsteadOfRunningOffThePage() {
        val pages = RecordingPages()
        val word = "x".repeat(400)

        ReportPdfWriter.render(listOf(ReportBlock.Paragraph(word)), ReportContent.pageLabel(resources), pages)

        val lines = pages.pages.single().dropLast(1)
        assertTrue(lines.size > 1)
        assertEquals(word, lines.joinToString(""))
    }
}
