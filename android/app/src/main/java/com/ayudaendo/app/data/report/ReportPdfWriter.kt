package com.ayudaendo.app.data.report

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
 * Lays the report blocks out on A4 pages (P9-S5, Android `PdfDocument`): text only, wrapped at word boundaries, with
 * [pageLabel] at the foot of every page. It draws only what the blocks say, and the blocks never carry report text.
 */
object ReportPdfWriter {
    /** A4 in PostScript points (1/72 inch), the unit `PdfDocument` pages use. */
    const val PAGE_WIDTH: Int = 595
    const val PAGE_HEIGHT: Int = 842

    private const val MARGIN = 56f
    private const val FOOTER_HEIGHT = 28f
    private const val CONTENT_WIDTH = PAGE_WIDTH - 2 * MARGIN
    private const val CONTENT_BOTTOM = PAGE_HEIGHT - MARGIN - FOOTER_HEIGHT

    fun write(blocks: List<ReportBlock>, pageLabel: (Int) -> String, out: OutputStream) {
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

    fun render(blocks: List<ReportBlock>, pageLabel: (Int) -> String, pages: PdfPages) {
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
        blocks.forEach { block ->
            val paint = styles.paintFor(block)
            val lineHeight = paint.fontSpacing
            if (y > MARGIN) y += styles.spaceBefore(block)
            // A heading never ends a page alone: it moves to the next page with the first line under it.
            val keepTogether = if (block is ReportBlock.Heading) 2 else 1
            if (y + lineHeight * keepTogether > CONTENT_BOTTOM) page = newPage()
            wrap(block.text, paint).forEach { line ->
                if (y + lineHeight > CONTENT_BOTTOM) page = newPage()
                y += lineHeight
                page.drawText(line, MARGIN, y - paint.descent(), paint)
            }
        }
        finishPage()
    }

    /** Greedy word wrap to the content width; a word wider than a line is split by characters. */
    private fun wrap(text: String, paint: Paint): List<String> {
        val lines = mutableListOf<String>()
        var current = ""
        text.split(' ').forEach { word ->
            val candidate = if (current.isEmpty()) word else "$current $word"
            if (paint.measureText(candidate) <= CONTENT_WIDTH) {
                current = candidate
                return@forEach
            }
            if (current.isNotEmpty()) lines += current
            var rest = word
            while (rest.length > 1 && paint.measureText(rest) > CONTENT_WIDTH) {
                val fits = paint.breakText(rest, true, CONTENT_WIDTH, null).coerceIn(1, rest.length - 1)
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
        private val title = paint(20f, Typeface.BOLD)
        private val heading = paint(14f, Typeface.BOLD)
        private val body = paint(11f, Typeface.NORMAL)

        fun paintFor(block: ReportBlock): Paint = when (block) {
            is ReportBlock.Title -> title
            is ReportBlock.Heading -> heading
            is ReportBlock.Paragraph, is ReportBlock.LightCount -> body
        }

        fun spaceBefore(block: ReportBlock): Float = when (block) {
            is ReportBlock.Title -> 0f
            is ReportBlock.Heading -> 16f
            is ReportBlock.Paragraph, is ReportBlock.LightCount -> 4f
        }

        private fun paint(size: Float, style: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = size
            color = Color.BLACK
            typeface = Typeface.create(Typeface.SANS_SERIF, style)
        }
    }
}
