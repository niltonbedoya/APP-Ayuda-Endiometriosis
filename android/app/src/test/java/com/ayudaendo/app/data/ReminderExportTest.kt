package com.ayudaendo.app.data

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ayudaendo.app.data.export.CacheReminderLogExporter
import com.ayudaendo.app.data.export.ExportBlock
import com.ayudaendo.app.data.export.ExportContent
import com.ayudaendo.app.data.export.ExportPdfWriter
import com.ayudaendo.app.data.export.PdfPages
import com.ayudaendo.app.data.export.ReminderExportContent
import com.ayudaendo.app.domain.reminder.ReminderLogDocument
import com.ayudaendo.app.fakes.TODAY
import com.ayudaendo.shared.reminder.ReminderLogEntry
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * S4: "Mis recordatorios", the PDF of what was marked as done: a title, the range, and one plain row per entry with
 * "Fecha", "Hora prevista", "Nombre" and "Marcado a las". No summary, percentage or adherence figure. The file follows
 * the records-export rules: one file in the temporary exports folder, every earlier file deleted first.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ReminderExportTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val resources = context.resources
    private val exportsDir = File(context.cacheDir, "exports")
    private val today = Math.toIntExact(TODAY.toEpochDay())

    private val document = ReminderLogDocument(
        from = TODAY.minusDays(13),
        to = TODAY,
        rows = listOf(
            ReminderLogEntry("r-1", "Paseo corto", today - 2, 510, today - 2, 515),
            ReminderLogEntry("r-2", "Beber agua", today - 1, 1_380, today, 10),
        ),
    )

    @After
    fun cleanUp() {
        exportsDir.deleteRecursively()
    }

    private class RecordingPages : PdfPages {
        val text = mutableListOf<String>()

        override fun begin(number: Int): Canvas = object : Canvas() {
            override fun drawText(text: String, x: Float, y: Float, paint: Paint) {
                this@RecordingPages.text += text
            }
        }

        override fun end() = Unit
    }

    @Test
    fun thePdfHasTheTitleTheRangeAndOnePlainRowPerEntry() {
        val blocks = ReminderExportContent.build(resources, document)

        assertEquals(
            listOf(
                ExportBlock.Title("Mis recordatorios"),
                ExportBlock.Paragraph("Del 15 de noviembre de 2026 al 28 de noviembre de 2026."),
            ),
            blocks.take(2),
        )
        val table = blocks.filterIsInstance<ExportBlock.Table>().single()
        assertEquals(listOf("Fecha", "Hora prevista", "Nombre", "Marcado a las"), table.header)
        assertEquals(
            listOf(
                listOf("2026-11-26", "08:30", "Paseo corto", "08:35"),
                listOf("2026-11-27", "23:00", "Beber agua", "2026-11-28 00:10"),
            ),
            table.rows,
        )
        assertEquals(3, blocks.size)
    }

    @Test
    fun theWriterDrawsEveryCellAndNoSummary() {
        val pages = RecordingPages().also { ExportPdfWriter.render(ReminderExportContent.build(resources, document), ExportContent.pageLabel(resources), it) }
        val text = pages.text.joinToString(" ")

        listOf("Mis recordatorios", "Hora prevista", "Marcado a las", "Paseo corto", "Beber agua", "2026-11-28 00:10", "Página 1").forEach {
            assertTrue(text, text.contains(it))
        }
        listOf("%", "total", "Total", "media", "cumpl").forEach { assertFalse(text, text.contains(it)) }
    }

    @Test
    fun theFileReplacesEveryEarlierExportAndIsDiscardedLater() = runTest {
        // Robolectric has no working PdfDocument: the drawing itself is covered by the test above.
        exportsDir.mkdirs()
        val earlier = File(exportsDir, "mis-registros-2026-11-01-2026-11-28.csv").apply { writeText("old") }
        var drawn: List<ExportBlock>? = null
        val exporter = CacheReminderLogExporter(context, shareUri = { file -> file.toURI().toString() }) { blocks, _, out ->
            drawn = blocks
            out.write("%PDF-test".toByteArray())
        }

        val uri = exporter.export(document)

        val file = File(exportsDir, "mis-recordatorios-2026-11-15-2026-11-28.pdf")
        assertEquals(file.toURI().toString(), uri)
        assertFalse(earlier.exists())
        assertEquals(listOf(file.name), exportsDir.list()!!.toList())
        assertEquals("%PDF-test", file.readText())
        assertEquals(ReminderExportContent.build(resources, document), drawn)

        exporter.discard()
        assertFalse(exportsDir.exists())
    }
}
