package com.ayudaendo.app.data

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ayudaendo.app.data.export.ExportBlock
import com.ayudaendo.app.data.export.ExportContent
import com.ayudaendo.app.data.export.ExportPdfWriter
import com.ayudaendo.app.data.export.PdfPages
import com.ayudaendo.app.domain.export.RecordsDocument
import com.ayudaendo.app.fakes.TODAY
import com.ayudaendo.shared.export.ExportDay
import com.ayudaendo.shared.model.BleedingLevel
import com.ayudaendo.shared.model.CheckIn
import com.ayudaendo.shared.model.TrafficLight
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate

/**
 * R4: the "Mis registros" PDF, as the writer draws it on its pages. A title, the range and the wellness sentence,
 * then one plain row per stored day. No summary, average or trend is drawn.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ExportPdfTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val resources = context.resources

    private fun day(date: LocalDate, pain: Int, light: TrafficLight, note: String? = null, flow: BleedingLevel = BleedingLevel.NONE) =
        ExportDay(Math.toIntExact(date.toEpochDay()), CheckIn(pain, 4, 2, flow), light, note)

    private fun document(rows: List<ExportDay> = listOf(
        day(TODAY.minusDays(2), 3, TrafficLight.YELLOW, note = "Paseo corto por la tarde", flow = BleedingLevel.LIGHT),
        day(TODAY.minusDays(1), 8, TrafficLight.RED, flow = BleedingLevel.HEAVY),
    )) = RecordsDocument(from = TODAY.minusDays(13), to = TODAY, rows = rows)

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

    private fun draw(blocks: List<ExportBlock>): RecordingPages =
        RecordingPages().also { ExportPdfWriter.render(blocks, ExportContent.pageLabel(resources), it) }

    private fun drawnText(blocks: List<ExportBlock>): String = draw(blocks).pages.flatten().joinToString(" ")

    @Test
    fun thePdfHasTheTitleTheRangeAndTheWellnessSentence() {
        val blocks = ExportContent.build(resources, document())
        val text = drawnText(blocks)

        assertEquals(ExportBlock.Title("Mis registros"), blocks.first())
        assertTrue(text, text.contains("Del 15 de noviembre de 2026 al 28 de noviembre de 2026."))
        assertTrue(text, text.contains("Registro personal de bienestar. No es un informe médico."))
    }

    @Test
    fun everyDayIsOnePlainRowWithItsLabelsAndNote() {
        val table = ExportContent.build(resources, document()).filterIsInstance<ExportBlock.Table>().single()

        assertEquals(
            listOf("Fecha", "Molestia física (0–10)", "Energía (1–5)", "Hinchazón (0–3)", "Flujo menstrual", "Estado del día", "Nota"),
            table.header,
        )
        assertEquals(
            listOf(
                listOf("26 nov 2026", "3", "4", "2", "Leve", "Día de cuidado", "Paseo corto por la tarde"),
                listOf("27 nov 2026", "8", "4", "2", "Abundante", "Día de crisis", ""),
            ),
            table.rows,
        )
    }

    @Test
    fun nothingIsInterpreted() {
        val text = drawnText(ExportContent.build(resources, document()))

        listOf("media", "máximo", "Semana", "%", "promedio", "tendencia", "resumen", "Resumen", "ginecóloga").forEach { word ->
            assertFalse("'$word' in $text", text.contains(word))
        }
    }

    @Test
    fun aLongTableFlowsOntoMorePagesWithTheHeaderAndANumberOnEachPage() {
        val many = (1..120).map { day(TODAY.minusDays(it.toLong()), it % 11, TrafficLight.GREEN, note = "Nota $it") }
        val pages = draw(ExportContent.build(resources, document(many.reversed()))).pages

        assertTrue(pages.size > 1)
        pages.forEachIndexed { index, page ->
            assertTrue(page.contains("Página ${index + 1}"))
            assertTrue("page ${index + 1} repeats the header", page.contains("Fecha"))
        }
        assertTrue(pages.flatten().contains("Nota 120"))
        assertTrue(pages.flatten().contains("Nota 1"))
    }

    @Test
    fun aLongNoteWrapsInsideItsColumnAndKeepsEveryWord() {
        val note = (1..60).joinToString(" ") { "palabra$it" }
        val drawn = draw(ExportContent.build(resources, document(listOf(day(TODAY, 1, TrafficLight.GREEN, note = note))))).pages.flatten()

        assertFalse("the note is split into lines", drawn.contains(note))
        (1..60).forEach { assertTrue(drawn.any { line -> line.split(' ').contains("palabra$it") }) }
    }

    @Test
    fun aWordWiderThanTheLineIsSplitInsteadOfRunningOffThePage() {
        val word = "x".repeat(400)
        val lines = draw(listOf(ExportBlock.Paragraph(word))).pages.single().dropLast(1)

        assertTrue(lines.size > 1)
        assertEquals(word, lines.joinToString(""))
    }
}
