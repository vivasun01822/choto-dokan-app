package com.chotodokan.app.domain.pdf

/**
 * One page of an invoice PDF: the shop header (first page only), a run of item rows with the
 * table's column titles above them, and the totals block (last page only).
 *
 * Rows are [firstRow] until `firstRow + rowCount`, indexes into the invoice's lines.
 */
data class InvoicePdfPage(
    val firstRow: Int,
    val rowCount: Int,
    val hasHeader: Boolean,
    val hasTotals: Boolean,
) {
    val hasTable: Boolean get() = rowCount > 0
    val rows: IntRange get() = firstRow until firstRow + rowCount
}

/**
 * Splits an invoice into pages (Milestone 6). Plain Kotlin: heights are measured by the
 * renderer and passed in, in PDF points.
 *
 * - The shop header and invoice details open the first page.
 * - Every page that has rows repeats the table's column titles above them.
 * - Rows are never split. A row that does not fit goes to the next page; a row taller than an
 *   empty page is still placed on its own page, so pagination always finishes.
 * - The totals block follows the last row, or starts a new page when it does not fit.
 */
object InvoicePagination {

    /** Rounding slack, so a row that fits to within a hair is not pushed to the next page. */
    private const val EPSILON = 0.01f

    fun paginate(
        bodyHeight: Float,
        headerHeight: Float,
        tableHeaderHeight: Float,
        rowHeights: List<Float>,
        totalsHeight: Float,
    ): List<InvoicePdfPage> {
        require(bodyHeight > 0f) { "bodyHeight must be positive" }
        require(headerHeight >= 0f && tableHeaderHeight >= 0f && totalsHeight >= 0f) { "heights must not be negative" }
        require(rowHeights.all { it >= 0f }) { "row heights must not be negative" }

        val pages = mutableListOf<InvoicePdfPage>()
        var hasHeader = true
        var used = headerHeight
        var firstRow = 0
        var count = 0

        fun closePage(withTotals: Boolean) {
            pages += InvoicePdfPage(firstRow, count, hasHeader, withTotals)
            firstRow += count
            count = 0
            hasHeader = false
            used = 0f
        }

        var index = 0
        while (index < rowHeights.size) {
            val needed = rowHeights[index] + if (count == 0) tableHeaderHeight else 0f
            val pageIsEmpty = count == 0 && !hasHeader
            if (used + needed <= bodyHeight + EPSILON || pageIsEmpty) {
                used += needed
                count++
                index++
            } else {
                closePage(withTotals = false)
            }
        }

        val pageIsEmpty = count == 0 && !hasHeader
        if (used + totalsHeight > bodyHeight + EPSILON && !pageIsEmpty) {
            closePage(withTotals = false)
        }
        closePage(withTotals = true)
        return pages
    }
}
