package com.chotodokan.app.pdf

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.content.res.ResourcesCompat
import com.chotodokan.app.R
import com.chotodokan.app.domain.pdf.InvoicePagination
import java.io.OutputStream

/**
 * Draws an invoice as an A4 PDF with the platform's [PdfDocument] (ADR-10, no PDF library).
 *
 * Text goes through [StaticLayout] with the bundled Noto Sans Bengali font, so Bengali is shaped
 * by the platform (HarfBuzz/Minikin) exactly as on screen: conjuncts and vowel signs come out as
 * the font's own glyphs (risk R3). Characters the font lacks (Latin letters, ':' and '-') fall
 * back to the phone's system font, as in the app.
 *
 * Units are PDF points (1/72 inch). Page layout: shop header and invoice details on page 1, the
 * item table with its column titles repeated on every page, totals after the last row, a page
 * number at the bottom of each page, and a diagonal "বাতিল" across every page of a cancelled
 * invoice. Which rows go on which page is decided by [InvoicePagination].
 */
class InvoicePdfRenderer(context: Context) {

    private val regular: Typeface =
        ResourcesCompat.getFont(context, R.font.noto_sans_bengali_regular) ?: Typeface.DEFAULT
    private val bold: Typeface =
        ResourcesCompat.getFont(context, R.font.noto_sans_bengali_bold) ?: Typeface.DEFAULT_BOLD

    private fun paint(typeface: Typeface, size: Float, color: Int = INK) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        this.typeface = typeface
        textSize = size
        this.color = color
    }

    private val shopNamePaint = paint(bold, 20f)
    private val shopLinePaint = paint(regular, 11f, MUTED)
    private val titlePaint = paint(bold, 15f)
    private val detailPaint = paint(regular, 12f)
    private val columnPaint = paint(bold, 11f)
    private val cellPaint = paint(regular, 11.5f)
    private val totalPaint = paint(regular, 12f)
    private val totalStrongPaint = paint(bold, 12.5f)
    private val cancelPaint = paint(regular, 12f, CANCEL_RED)
    private val closingPaint = paint(regular, 11f, MUTED)
    private val footerPaint = paint(regular, 9f, MUTED)
    private val watermarkPaint = paint(bold, 130f, Color.argb(56, 198, 40, 40))
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = RULE; strokeWidth = 0.6f }
    private val boxPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = CANCEL_RED
        strokeWidth = 1f
        style = Paint.Style.STROKE
    }
    private val headerFill = Paint().apply { color = HEADER_FILL; style = Paint.Style.FILL }

    /** Writes the PDF to [out] and returns its page count. Does not close [out]. */
    fun render(content: InvoicePdfContent, out: OutputStream): Int {
        val header = HeaderBlock(content)
        val table = TableLayouts(content)
        val totals = TotalsBlock(content)
        val pages = InvoicePagination.paginate(
            bodyHeight = BODY_HEIGHT,
            headerHeight = header.height,
            tableHeaderHeight = table.headerHeight,
            rowHeights = table.rowHeights,
            totalsHeight = totals.height,
        )

        val document = PdfDocument()
        try {
            pages.forEachIndexed { index, page ->
                val info = PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, index + 1).create()
                val pdfPage = document.startPage(info)
                val canvas = pdfPage.canvas
                var y = MARGIN.toFloat()
                if (page.hasHeader) {
                    header.draw(canvas, y)
                    y += header.height
                }
                if (page.hasTable) {
                    y = table.drawHeader(canvas, y)
                    for (row in page.rows) y = table.drawRow(canvas, row, y)
                }
                if (page.hasTotals) totals.draw(canvas, y)
                drawFooter(canvas, content.pageLabel(index + 1, pages.size))
                content.watermark?.let { drawWatermark(canvas, it) }
                document.finishPage(pdfPage)
            }
            document.writeTo(out)
        } finally {
            document.close()
        }
        return pages.size
    }

    private fun layout(
        text: CharSequence,
        paint: TextPaint,
        width: Int,
        alignment: Layout.Alignment = Layout.Alignment.ALIGN_NORMAL,
    ): StaticLayout = StaticLayout.Builder.obtain(text, 0, text.length, paint, width.coerceAtLeast(1))
        .setAlignment(alignment)
        // Keep room for vowel signs above and below the line (ি, ু, ৃ), which reach past the
        // font's ascent and descent.
        .setIncludePad(true)
        .build()

    private fun Canvas.drawLayout(layout: StaticLayout, x: Float, y: Float) {
        save()
        translate(x, y)
        layout.draw(this)
        restore()
    }

    /** Shop name, address and phone, the title and the invoice details. */
    private inner class HeaderBlock(content: InvoicePdfContent) {
        private val parts: List<Pair<StaticLayout, Float>> = buildList {
            add(layout(content.shopName, shopNamePaint, CONTENT_WIDTH, Layout.Alignment.ALIGN_CENTER) to 0f)
            for (line in content.shopLines) {
                add(layout(line, shopLinePaint, CONTENT_WIDTH, Layout.Alignment.ALIGN_CENTER) to 1f)
            }
            add(layout(content.title, titlePaint, CONTENT_WIDTH, Layout.Alignment.ALIGN_CENTER) to 10f)
            add(layout(content.detailLines.joinToString("\n"), detailPaint, CONTENT_WIDTH) to 8f)
        }

        val height: Float = parts.sumOf { (layout, gapAbove) -> (layout.height + gapAbove).toDouble() }.toFloat() + 12f

        fun draw(canvas: Canvas, top: Float) {
            var y = top
            for ((layout, gapAbove) in parts) {
                y += gapAbove
                canvas.drawLayout(layout, MARGIN.toFloat(), y)
                y += layout.height
            }
        }
    }

    /** Column titles and every item row, measured once. */
    private inner class TableLayouts(content: InvoicePdfContent) {
        private val widths = intArrayOf(
            SERIAL_WIDTH,
            CONTENT_WIDTH - SERIAL_WIDTH - QUANTITY_WIDTH - PRICE_WIDTH - TOTAL_WIDTH,
            QUANTITY_WIDTH,
            PRICE_WIDTH,
            TOTAL_WIDTH,
        )
        private val alignments = arrayOf(
            Layout.Alignment.ALIGN_CENTER,
            Layout.Alignment.ALIGN_NORMAL,
            Layout.Alignment.ALIGN_OPPOSITE,
            Layout.Alignment.ALIGN_OPPOSITE,
            Layout.Alignment.ALIGN_OPPOSITE,
        )

        private fun cells(texts: List<String>, paint: TextPaint): List<StaticLayout> =
            texts.mapIndexed { i, text -> layout(text, paint, widths[i] - 2 * CELL_PAD_X, alignments[i]) }

        private val headerCells = cells(content.columnTitles, columnPaint)
        private val rowCells = content.rows.map { cells(listOf(it.serial, it.name, it.quantity, it.unitPrice, it.total), cellPaint) }

        private fun heightOf(cells: List<StaticLayout>) = cells.maxOf { it.height } + 2 * CELL_PAD_Y

        val headerHeight: Float = heightOf(headerCells)
        val rowHeights: List<Float> = rowCells.map { heightOf(it) }

        fun drawHeader(canvas: Canvas, top: Float): Float {
            val bottom = top + headerHeight
            canvas.drawRect(MARGIN.toFloat(), top, (MARGIN + CONTENT_WIDTH).toFloat(), bottom, headerFill)
            drawCells(canvas, headerCells, top)
            canvas.drawLine(MARGIN.toFloat(), bottom, (MARGIN + CONTENT_WIDTH).toFloat(), bottom, linePaint)
            return bottom
        }

        fun drawRow(canvas: Canvas, index: Int, top: Float): Float {
            val bottom = top + rowHeights[index]
            drawCells(canvas, rowCells[index], top)
            canvas.drawLine(MARGIN.toFloat(), bottom, (MARGIN + CONTENT_WIDTH).toFloat(), bottom, linePaint)
            return bottom
        }

        private fun drawCells(canvas: Canvas, cells: List<StaticLayout>, top: Float) {
            var x = MARGIN.toFloat()
            cells.forEachIndexed { i, cell ->
                canvas.drawLayout(cell, x + CELL_PAD_X, top + CELL_PAD_Y)
                x += widths[i]
            }
        }
    }

    /** Totals, the cancelled box and the closing line, kept together after the last row. */
    private inner class TotalsBlock(content: InvoicePdfContent) {
        private val rows: List<Pair<StaticLayout, StaticLayout>> = content.totals.map { row ->
            val paint = if (row.strong) totalStrongPaint else totalPaint
            layout(row.label, paint, TOTAL_LABEL_WIDTH) to
                layout(row.amount, paint, TOTAL_AMOUNT_WIDTH, Layout.Alignment.ALIGN_OPPOSITE)
        }
        private val cancelled: StaticLayout? = content.cancelledLines.takeIf { it.isNotEmpty() }
            ?.let { layout(it.joinToString("\n"), cancelPaint, CONTENT_WIDTH - 2 * BOX_PAD) }
        private val closing: StaticLayout? = content.closingLine
            ?.let { layout(it, closingPaint, CONTENT_WIDTH, Layout.Alignment.ALIGN_CENTER) }

        private fun rowHeight(row: Pair<StaticLayout, StaticLayout>) = maxOf(row.first.height, row.second.height) + TOTAL_ROW_GAP

        val height: Float = TOTALS_GAP_ABOVE +
            rows.sumOf { rowHeight(it).toDouble() }.toFloat() +
            (cancelled?.let { BOX_GAP_ABOVE + it.height + 2 * BOX_PAD } ?: 0f) +
            (closing?.let { CLOSING_GAP_ABOVE + it.height } ?: 0f)

        fun draw(canvas: Canvas, top: Float) {
            var y = top + TOTALS_GAP_ABOVE
            val left = (MARGIN + CONTENT_WIDTH - TOTAL_LABEL_WIDTH - TOTAL_AMOUNT_WIDTH).toFloat()
            for (row in rows) {
                canvas.drawLayout(row.first, left, y)
                canvas.drawLayout(row.second, left + TOTAL_LABEL_WIDTH, y)
                y += rowHeight(row)
            }
            cancelled?.let {
                y += BOX_GAP_ABOVE
                val boxBottom = y + it.height + 2 * BOX_PAD
                canvas.drawRect(MARGIN.toFloat(), y, (MARGIN + CONTENT_WIDTH).toFloat(), boxBottom, boxPaint)
                canvas.drawLayout(it, (MARGIN + BOX_PAD).toFloat(), y + BOX_PAD)
                y = boxBottom
            }
            closing?.let {
                y += CLOSING_GAP_ABOVE
                canvas.drawLayout(it, MARGIN.toFloat(), y)
            }
        }
    }

    private fun drawFooter(canvas: Canvas, label: String) {
        val footer = layout(label, footerPaint, CONTENT_WIDTH, Layout.Alignment.ALIGN_CENTER)
        canvas.drawLayout(footer, MARGIN.toFloat(), (PAGE_HEIGHT - MARGIN - footer.height).toFloat())
    }

    private fun drawWatermark(canvas: Canvas, text: String) {
        val width = watermarkPaint.measureText(text)
        canvas.save()
        canvas.rotate(-35f, PAGE_WIDTH / 2f, PAGE_HEIGHT / 2f)
        canvas.drawText(text, (PAGE_WIDTH - width) / 2f, PAGE_HEIGHT / 2f + watermarkPaint.textSize / 3f, watermarkPaint)
        canvas.restore()
    }

    companion object {
        /** A4 in points. */
        const val PAGE_WIDTH = 595
        const val PAGE_HEIGHT = 842
        const val MARGIN = 36
        const val FOOTER_HEIGHT = 24
        const val CONTENT_WIDTH = PAGE_WIDTH - 2 * MARGIN
        val BODY_HEIGHT = (PAGE_HEIGHT - 2 * MARGIN - FOOTER_HEIGHT).toFloat()

        private const val SERIAL_WIDTH = 34
        private const val QUANTITY_WIDTH = 80
        private const val PRICE_WIDTH = 84
        private const val TOTAL_WIDTH = 92
        private const val CELL_PAD_X = 4
        private const val CELL_PAD_Y = 4f

        private const val TOTAL_LABEL_WIDTH = 150
        private const val TOTAL_AMOUNT_WIDTH = 110
        private const val TOTAL_ROW_GAP = 2f
        private const val TOTALS_GAP_ABOVE = 10f
        private const val BOX_GAP_ABOVE = 12f
        private const val BOX_PAD = 8
        private const val CLOSING_GAP_ABOVE = 16f

        private val INK = Color.rgb(33, 33, 33)
        private val MUTED = Color.rgb(97, 97, 97)
        private val RULE = Color.rgb(189, 189, 189)
        private val HEADER_FILL = Color.rgb(238, 238, 238)
        private val CANCEL_RED = Color.rgb(198, 40, 40)
    }
}
