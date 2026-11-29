package com.ayudaendo.app.data.export

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import java.io.OutputStream

/** Where the writer draws: one canvas per page, finished in order. */
interface PdfPages {
    fun begin(number: Int): Canvas

    fun end()
}

/**
 * Lays the export blocks out on A4 pages (R4, Android `PdfDocument`): text only, wrapped at word boundaries, with
 * [pageLabel] at the foot of every page. A table's header row is drawn again at the top of every page it reaches,
 * and a long cell wraps inside its column.
 */
object ExportPdfWriter {
    /** A4 in PostScript points (1/72 inch), the unit `PdfDocument` pages use. */
    const val PAGE_WIDTH: Int = 595
    const val PAGE_HEIGHT: Int = 842

    private const val MARGIN = 56f
    private const val FOOTER_HEIGHT = 28f
    private const val CONTENT_WIDTH = PAGE_WIDTH - 2 * MARGIN
    private const val CONTENT_BOTTOM = PAGE_HEIGHT - MARGIN - FOOTER_HEIGHT
    private const val CELL_GAP = 6f
    private const val ROW_GAP = 3f

    /** Column widths as parts of the content width: date, the three numbers, flow, traffic light, note. */
    private val COLUMN_WEIGHTS = listOf(1.3f, 1f, 0.9f, 1f, 1.3f, 1.3f, 2.6f)

    fun write(blocks: List<ExportBlock>, pageLabel: (Int) -> String, out: OutputStream) {
        val document = PdfDocument()
        try {
            var page: PdfDocument.Page? = null
            val pages = object : PdfPages {
                override fun begin(number: Int): Canvas =
                    document.startPage(PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, number).create()).also { page = it }.canvas

                override fun end() {
                    page?.let(document::finishPage)
                    page = null
                }
            }
            render(blocks, pageLabel, pages)
            document.writeTo(out)
        } finally {
            document.close()
        }
    }

    fun render(blocks: List<ExportBlock>, pageLabel: (Int) -> String, pages: PdfPages) {
        val styles = Styles()
        var number = 0
        var canvas: Canvas? = null
        var y = 0f

        fun finishPage() {
            val current = canvas ?: return
            current.drawText(pageLabel(number), MARGIN, PAGE_HEIGHT - MARGIN + styles.footer.textSize, styles.footer)
            pages.end()
        }

        fun newPage(): Canvas {
            finishPage()
            number += 1
            y = MARGIN
            return pages.begin(number).also { canvas = it }
        }

        var page = newPage()

        fun drawLines(lines: List<String>, paint: Paint) {
            val lineHeight = paint.fontSpacing
            lines.forEach { line ->
                if (y + lineHeight > CONTENT_BOTTOM) page = newPage()
                y += lineHeight
                page.drawText(line, MARGIN, y - paint.descent(), paint)
            }
        }

        fun drawTable(table: ExportBlock.Table) {
            val widths = columnWidths(table.header.size, table.weights)
            val lineHeight = maxOf(styles.cell.fontSpacing, styles.cellHeader.fontSpacing)
            val header = table.header.mapIndexed { i, text -> wrap(text, styles.cellHeader, widths[i]) }

            fun drawCells(cells: List<List<String>>, paint: Paint, isHeader: Boolean) {
                for (line in 0 until cells.maxOf { it.size }) {
                    if (y + lineHeight > CONTENT_BOTTOM) {
                        page = newPage()
                        // A row that reaches a new page gets the header above it again.
                        if (!isHeader) drawCells(header, styles.cellHeader, isHeader = true)
                    }
                    y += lineHeight
                    var x = MARGIN
                    cells.forEachIndexed { i, cell ->
                        cell.getOrNull(line)?.let { page.drawText(it, x, y - paint.descent(), paint) }
                        x += widths[i] + CELL_GAP
                    }
                }
                y += ROW_GAP
            }

            // The header never ends a page alone: it moves to the next page with the first line under it.
            if (y + (header.maxOf { it.size } + 1) * lineHeight > CONTENT_BOTTOM) page = newPage()
            drawCells(header, styles.cellHeader, isHeader = true)
            table.rows.forEach { row -> drawCells(row.mapIndexed { i, text -> wrap(text, styles.cell, widths[i]) }, styles.cell, isHeader = false) }
        }

        blocks.forEach { block ->
            if (y > MARGIN) y += styles.spaceBefore(block)
            when (block) {
                is ExportBlock.Title -> drawLines(wrap(block.text, styles.title, CONTENT_WIDTH), styles.title)
                is ExportBlock.Paragraph -> drawLines(wrap(block.text, styles.body, CONTENT_WIDTH), styles.body)
                is ExportBlock.Table -> drawTable(block)
            }
        }
        finishPage()
    }

    private fun columnWidths(count: Int, given: List<Float>?): List<Float> {
        val weights = given?.takeIf { it.size == count } ?: if (count == COLUMN_WEIGHTS.size) COLUMN_WEIGHTS else List(count) { 1f }
        val available = CONTENT_WIDTH - CELL_GAP * (count - 1)
        return weights.map { available * it / weights.sum() }
    }

    /** Greedy word wrap to [width]; a word wider than a line is split by characters. A line break in a note is kept. */
    private fun wrap(text: String, paint: Paint, width: Float): List<String> =
        text.split('\n').flatMap { line -> wrapLine(line.replace('\r', ' ').replace('\t', ' '), paint, width) }

    private fun wrapLine(text: String, paint: Paint, width: Float): List<String> {
        val lines = mutableListOf<String>()
        var current = ""
        text.split(' ').forEach { word ->
            val candidate = if (current.isEmpty()) word else "$current $word"
            if (paint.measureText(candidate) <= width) {
                current = candidate
                return@forEach
            }
            if (current.isNotEmpty()) lines += current
            var rest = word
            while (rest.length > 1 && paint.measureText(rest) > width) {
                val fits = paint.breakText(rest, true, width, null).coerceIn(1, rest.length - 1)
                lines += rest.substring(0, fits)
                rest = rest.substring(fits)
            }
            current = rest
        }
        if (current.isNotEmpty() || lines.isEmpty()) lines += current
        return lines
    }

    private class Styles {
        val footer = paint(9f, Typeface.NORMAL).apply { color = Color.DKGRAY }
        val title = paint(20f, Typeface.BOLD)
        val body = paint(11f, Typeface.NORMAL)
        val cellHeader = paint(8.5f, Typeface.BOLD)
        val cell = paint(8.5f, Typeface.NORMAL)

        fun spaceBefore(block: ExportBlock): Float = when (block) {
            is ExportBlock.Title -> 0f
            is ExportBlock.Paragraph -> 6f
            is ExportBlock.Table -> 16f
        }

        private fun paint(size: Float, style: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = size
            color = Color.BLACK
            typeface = Typeface.create(Typeface.SANS_SERIF, style)
        }
    }
}
