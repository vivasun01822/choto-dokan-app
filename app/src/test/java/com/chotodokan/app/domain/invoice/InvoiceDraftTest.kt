package com.chotodokan.app.domain.invoice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class InvoiceDraftTest {

    private val bucket = DraftLine(productId = 1, name = "বালতি", unit = "পিস", quantity = 1, unitPricePaisa = 12_000, unitCostPaisa = 9_000)

    private fun draftWithBucket() = InvoiceDraft().addProduct(1, "বালতি", "পিস", 12_000, 9_000)

    @Test
    fun addProduct_addsOneLineWithTheProductSnapshot() {
        val draft = draftWithBucket()
        assertEquals(listOf(bucket), draft.lines)
        assertFalse(draft.isEmpty)
    }

    @Test
    fun addProduct_sameProductAgain_raisesQuantityInsteadOfASecondLine() {
        val draft = draftWithBucket().addProduct(2, "মগ", "পিস", 5_000, 3_000).addProduct(1, "বালতি", "পিস", 12_000, 9_000)
        assertEquals(2, draft.lines.size)
        assertEquals(2, draft.lines[0].quantity)
        assertEquals(1, draft.lines[1].quantity)
    }

    @Test
    fun addProduct_again_keepsThePriceAlreadyOnTheInvoice() {
        // The price was changed for this invoice; adding the product again must not reset it.
        val draft = draftWithBucket().setPrice(0, 11_000).addProduct(1, "বালতি", "পিস", 12_000, 9_000)
        assertEquals(11_000, draft.lines[0].unitPricePaisa)
        assertEquals(2, draft.lines[0].quantity)
    }

    @Test
    fun incrementAndDecrement_stayWithinOneAndMax() {
        var draft = draftWithBucket().increment(0).increment(0)
        assertEquals(3, draft.lines[0].quantity)
        draft = draft.decrement(0).decrement(0).decrement(0).decrement(0)
        assertEquals("never below 1; removing is a separate action", 1, draft.lines[0].quantity)

        draft = draft.setQuantity(0, InvoiceDraft.MAX_QUANTITY).increment(0)
        assertEquals(InvoiceDraft.MAX_QUANTITY, draft.lines[0].quantity)
    }

    @Test
    fun setQuantity_clampsOutOfRangeValues() {
        assertEquals(1, draftWithBucket().setQuantity(0, 0).lines[0].quantity)
        assertEquals(1, draftWithBucket().setQuantity(0, -5).lines[0].quantity)
        assertEquals(InvoiceDraft.MAX_QUANTITY, draftWithBucket().setQuantity(0, Int.MAX_VALUE).lines[0].quantity)
        assertEquals(7, draftWithBucket().setQuantity(0, 7).lines[0].quantity)
    }

    @Test
    fun setPrice_changesOnlyThisLine_andIgnoresNegative() {
        val draft = draftWithBucket().addProduct(2, "মগ", "পিস", 5_000, 3_000).setPrice(1, 4_550)
        assertEquals(12_000, draft.lines[0].unitPricePaisa)
        assertEquals(4_550, draft.lines[1].unitPricePaisa)
        assertSame(draft, draft.setPrice(0, -1))
        assertEquals(0, draft.setPrice(0, 0).lines[0].unitPricePaisa)
    }

    @Test
    fun belowCost_isFlagged() {
        val draft = draftWithBucket()
        assertFalse(draft.lines[0].isBelowCost)
        assertTrue(draft.setPrice(0, 8_999).lines[0].isBelowCost)
        assertFalse(draft.setPrice(0, 9_000).lines[0].isBelowCost)
    }

    @Test
    fun remove_dropsTheLine_andBadIndexesChangeNothing() {
        val draft = draftWithBucket().addProduct(2, "মগ", "পিস", 5_000, 3_000)
        assertEquals(listOf("মগ"), draft.remove(0).lines.map { it.name })
        assertTrue(draft.remove(0).remove(0).isEmpty)
        assertSame(draft, draft.remove(5))
        assertSame(draft, draft.setQuantity(-1, 3))
        assertSame(draft, draft.setPrice(9, 100))
    }

    @Test
    fun calculatorLines_matchTheDraft() {
        val draft = draftWithBucket().increment(0).addProduct(2, "মগ", "পিস", 5_000, 3_000)
        assertEquals(
            listOf(InvoiceLineInput(2, 12_000, 9_000), InvoiceLineInput(1, 5_000, 3_000)),
            draft.calculatorLines(),
        )
    }
}
