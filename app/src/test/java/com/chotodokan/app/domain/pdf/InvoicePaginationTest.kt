package com.chotodokan.app.domain.pdf

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InvoicePaginationTest {

    // Close to the real A4 layout: 842 pt page, 36 pt margins, 24 pt footer.
    private val body = 746f
    private val header = 160f
    private val tableHeader = 26f
    private val totals = 150f

    private fun paginate(rows: List<Float>, totalsHeight: Float = totals) =
        InvoicePagination.paginate(body, header, tableHeader, rows, totalsHeight)

    private fun assertCoversEveryRowOnce(pages: List<InvoicePdfPage>, rowCount: Int) {
        assertEquals((0 until rowCount).toList(), pages.flatMap { it.rows.toList() })
        assertTrue(pages.first().hasHeader)
        assertEquals(1, pages.count { it.hasHeader })
        assertTrue(pages.last().hasTotals)
        assertEquals(1, pages.count { it.hasTotals })
    }

    @Test
    fun shortInvoice_fitsOnOnePage() {
        val pages = paginate(List(3) { 24f })
        assertEquals(listOf(InvoicePdfPage(0, 3, hasHeader = true, hasTotals = true)), pages)
    }

    @Test
    fun fiftyLines_paginate_withEveryRowOnceAndTotalsAtTheEnd() {
        val pages = paginate(List(50) { 24f })
        assertCoversEveryRowOnce(pages, 50)
        assertTrue(pages.size >= 2)
        // Page 1: 746 - 160 - 26 = 560 → 23 rows. Page 2: 746 - 26 = 720 → 27 rows, then 4×24 + 150 fits? no:
        // 26 + 27×24 = 674, 674 + 150 > 746, so totals go to page 3.
        assertEquals(listOf(23, 27, 0), pages.map { it.rowCount })
        assertFalse(pages[2].hasTable)
        pages.forEach { page -> assertTrue(page.hasTable || page.hasTotals) }
    }

    @Test
    fun everyPage_staysWithinTheBody() {
        val rows = List(50) { i -> if (i % 7 == 0) 58f else 24f }   // some names wrap to two or three lines
        val pages = paginate(rows)
        assertCoversEveryRowOnce(pages, 50)
        for (page in pages) {
            var used = if (page.hasHeader) header else 0f
            if (page.hasTable) used += tableHeader + page.rows.sumOf { rows[it].toDouble() }.toFloat()
            if (page.hasTotals) used += totals
            assertTrue("page uses $used of $body", used <= body + 0.01f)
        }
    }

    @Test
    fun totalsThatFitAfterTheLastRow_stayOnTheSamePage() {
        // Page 1: 23 rows; page 2: 2 rows (26 + 48 = 74), totals 150 → 224 fits.
        val pages = paginate(List(25) { 24f })
        assertEquals(listOf(23, 2), pages.map { it.rowCount })
        assertTrue(pages[1].hasTotals)
    }

    @Test
    fun rowExactlyFillingThePage_isKept() {
        // 160 + 26 + 560 = 746 exactly.
        val pages = paginate(listOf(560f), totalsHeight = 0f)
        assertEquals(listOf(InvoicePdfPage(0, 1, hasHeader = true, hasTotals = true)), pages)
    }

    @Test
    fun rowTallerThanAPage_isPlacedAlone_andPaginationFinishes() {
        val pages = paginate(listOf(24f, 900f, 24f))
        assertCoversEveryRowOnce(pages, 3)
        assertEquals(listOf(1, 1, 1), pages.map { it.rowCount })
    }

    @Test
    fun firstRowNotFittingUnderTheHeader_movesToPageTwo() {
        val pages = paginate(listOf(600f))
        assertEquals(InvoicePdfPage(0, 0, hasHeader = true, hasTotals = false), pages[0])
        assertEquals(InvoicePdfPage(0, 1, hasHeader = false, hasTotals = false), pages[1])
        assertTrue(pages.last().hasTotals)
    }

    @Test
    fun noRows_givesOnePageWithHeaderAndTotals() {
        assertEquals(listOf(InvoicePdfPage(0, 0, hasHeader = true, hasTotals = true)), paginate(emptyList()))
    }

    @Test
    fun totalsTallerThanAPage_stillGetAPage() {
        val pages = paginate(List(2) { 24f }, totalsHeight = 2_000f)
        assertEquals(2, pages.size)
        assertTrue(pages[1].hasTotals)
        assertEquals(0, pages[1].rowCount)
    }

    @Test(expected = IllegalArgumentException::class)
    fun zeroBody_isRejected() {
        InvoicePagination.paginate(0f, 0f, 0f, emptyList(), 0f)
    }
}
