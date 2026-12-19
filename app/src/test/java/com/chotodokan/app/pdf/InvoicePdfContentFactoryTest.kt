package com.chotodokan.app.pdf

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.chotodokan.app.data.entity.InvoiceEntity
import com.chotodokan.app.data.entity.InvoiceItemEntity
import com.chotodokan.app.data.entity.InvoiceStatus
import com.chotodokan.app.data.local.ShopInfo
import com.chotodokan.app.data.repository.InvoiceDetail
import com.chotodokan.app.domain.pdf.PdfPaperSize
import com.chotodokan.app.domain.pdf.PdfSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.time.LocalDateTime
import java.time.ZoneId

/** What goes on the invoice PDF, with the app's real Bengali strings. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class InvoicePdfContentFactoryTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val zone = ZoneId.of("Asia/Dhaka")
    private val factory = InvoicePdfContentFactory({ id, args -> context.getString(id, *args) }, { zone })
    private val saleTime = LocalDateTime.of(2026, 12, 16, 14, 30).atZone(zone).toInstant().toEpochMilli()

    private fun invoice(
        customerName: String = "রহিম",
        phone: String? = "01711000000",
        subtotal: Long = 24_000,
        discount: Long = 0,
        paid: Long = 10_000,
        status: InvoiceStatus = InvoiceStatus.ACTIVE,
        reason: String? = null,
    ) = InvoiceEntity(
        id = 1,
        invoiceNumber = "2026-0001",
        customerId = 7,
        customerNameSnapshot = customerName,
        customerPhoneSnapshot = phone,
        invoiceDate = saleTime,
        subtotalPaisa = subtotal,
        discountPaisa = discount,
        totalPaisa = subtotal - discount,
        paidPaisa = paid,
        status = status,
        cancelledAt = if (status == InvoiceStatus.CANCELLED) saleTime + 3_600_000 else null,
        cancelReason = reason,
        createdAt = saleTime,
    )

    private fun item(name: String, quantity: Int, price: Long, unit: String = "পিস") = InvoiceItemEntity(
        invoiceId = 1,
        productId = null,
        productNameSnapshot = name,
        unitSnapshot = unit,
        quantity = quantity,
        unitPricePaisa = price,
        unitCostPaisa = 0,
        lineTotalPaisa = quantity * price,
    )

    private fun totals(content: InvoicePdfContent) = content.totals.map { "${it.label} ${it.amount}${if (it.strong) " *" else ""}" }

    @Test
    fun activeInvoice_headerDetailsRowsAndDue() {
        val detail = InvoiceDetail(invoice(), listOf(item("বালতি", 2, 12_000)), laterPaymentsPaisa = 0)
        val content = factory.build(detail, ShopInfo())

        assertEquals("ছোট দোকান", content.shopName)   // no shop name yet: the app's name
        assertEquals(emptyList<String>(), content.shopLines)
        assertEquals("ইনভয়েস", content.title)
        assertEquals(
            listOf("ইনভয়েস নং: ২০২৬-০০০১", "তারিখ: ১৬/১২/২০২৬, ১৪:৩০", "কাস্টমার: রহিম", "মোবাইল: ০১৭১১০০০০০০"),
            content.detailLines,
        )
        assertEquals(listOf("ক্রম", "পণ্য", "পরিমাণ", "দাম", "মোট"), content.columnTitles)
        assertEquals(listOf(PdfItemRow("১", "বালতি", "২ পিস", "৳১২০", "৳২৪০")), content.rows)
        assertEquals(listOf("উপমোট ৳২৪০", "ছাড় ৳০", "মোট ৳২৪০ *", "জমা ৳১০০", "বাকি ৳১৪০ *"), totals(content))
        assertEquals(emptyList<String>(), content.cancelledLines)
        assertNull(content.watermark)
        assertEquals("কেনাকাটার জন্য ধন্যবাদ", content.closingLine)
        assertEquals("পৃষ্ঠা ২ / ১০", content.pageLabel(2, 10))
        assertEquals("invoice-2026-0001.pdf", content.fileName)
        assertEquals("ইনভয়েস ২০২৬-০০০১", content.documentTitle)
        assertEquals(PdfPaperSize.A4, content.paperSize)   // the default PDF settings change nothing
    }

    @Test
    fun pdfSettings_canLeaveOutTheCustomerPhone_andThePaymentLines() {
        val detail = InvoiceDetail(invoice(), listOf(item("বালতি", 2, 12_000)), laterPaymentsPaisa = 0)
        val content = factory.build(
            detail,
            ShopInfo(),
            PdfSettings(paperSize = PdfPaperSize.A5, showCustomerPhone = false, showPaymentLines = false),
        )
        assertEquals(listOf("ইনভয়েস নং: ২০২৬-০০০১", "তারিখ: ১৬/১২/২০২৬, ১৪:৩০", "কাস্টমার: রহিম"), content.detailLines)
        assertEquals(listOf("উপমোট ৳২৪০", "ছাড় ৳০", "মোট ৳২৪০ *"), totals(content))
        assertEquals(PdfPaperSize.A5, content.paperSize)
    }

    @Test
    fun pdfSettings_withoutPaymentLines_leaveOutLaterPaymentsToo_andCancelledKeepsItsRefundBox() {
        val noPayments = PdfSettings(showPaymentLines = false)
        val later = factory.build(InvoiceDetail(invoice(), listOf(item("বালতি", 2, 12_000)), 5_000), ShopInfo(), noPayments)
        assertEquals(listOf("উপমোট ৳২৪০", "ছাড় ৳০", "মোট ৳২৪০ *"), totals(later))

        val cancelled = factory.build(
            InvoiceDetail(invoice(status = InvoiceStatus.CANCELLED, reason = "ভুল"), listOf(item("বালতি", 2, 12_000)), 0),
            ShopInfo(),
            noPayments,
        )
        assertEquals(listOf("উপমোট ৳২৪০", "ছাড় ৳০", "মোট ৳২৪০ *"), totals(cancelled))
        assertTrue(cancelled.cancelledLines.any { it == "ফেরতের টাকা: ৳১০০" })
    }

    @Test
    fun closingNote_ownWords_orNone_andNeverOnACancelledInvoice() {
        val detail = InvoiceDetail(invoice(), listOf(item("বালতি", 2, 12_000)), 0)
        assertEquals("আবার আসবেন", factory.build(detail, ShopInfo(), PdfSettings(closingNote = "আবার আসবেন")).closingLine)
        assertNull(factory.build(detail, ShopInfo(), PdfSettings(closingNote = "")).closingLine)
        assertEquals("কেনাকাটার জন্য ধন্যবাদ", factory.build(detail, ShopInfo(), PdfSettings(closingNote = null)).closingLine)

        val cancelled = InvoiceDetail(invoice(status = InvoiceStatus.CANCELLED, reason = "ভুল"), listOf(item("বালতি", 2, 12_000)), 0)
        assertNull(factory.build(cancelled, ShopInfo(), PdfSettings(closingNote = "আবার আসবেন")).closingLine)
    }

    @Test
    fun shopDetails_whenSet_areUsed_withBengaliDigits() {
        val detail = InvoiceDetail(invoice(), listOf(item("মগ", 1, 5_050)), 0)
        val content = factory.build(detail, ShopInfo(name = "মায়ের দোয়া স্টোর", address = "চকবাজার, ঢাকা", phone = "01811222333"))
        assertEquals("মায়ের দোয়া স্টোর", content.shopName)
        assertEquals(listOf("চকবাজার, ঢাকা", "মোবাইল: ০১৮১১২২২৩৩৩"), content.shopLines)
    }

    @Test
    fun walkIn_withoutPhone_hasNoPhoneLine_andPaisaAreShown() {
        val detail = InvoiceDetail(
            invoice(customerName = "সাধারণ ক্রেতা", phone = null, subtotal = 15_150, paid = 15_150),
            listOf(item("মগ", 3, 5_050)),
            0,
        )
        val content = factory.build(detail, ShopInfo())
        assertEquals(listOf("ইনভয়েস নং: ২০২৬-০০০১", "তারিখ: ১৬/১২/২০২৬, ১৪:৩০", "কাস্টমার: সাধারণ ক্রেতা"), content.detailLines)
        assertEquals(PdfItemRow("১", "মগ", "৩ পিস", "৳৫০.৫০", "৳১৫১.৫০"), content.rows.single())
        assertEquals("বাকি ৳০ *", totals(content).last())
    }

    @Test
    fun laterPayments_showWhatWasPaidAfterTheSale_andTheDueNow() {
        val detail = InvoiceDetail(invoice(subtotal = 50_000, discount = 2_000, paid = 10_000), listOf(item("চাল", 10, 5_000, "কেজি")), 15_000)
        assertEquals(
            listOf("উপমোট ৳৫০০", "ছাড় ৳২০", "মোট ৳৪৮০ *", "জমা ৳১০০", "বিক্রির সময় বাকি ৳৩৮০", "পরে জমা ৳১৫০", "এখন বাকি ৳২৩০ *"),
            totals(factory.build(detail, ShopInfo())),
        )
    }

    @Test
    fun cancelledInvoice_hasWatermarkReasonAndRefund_andNoDue() {
        val detail = InvoiceDetail(
            invoice(status = InvoiceStatus.CANCELLED, reason = "ভুল দাম"),
            listOf(item("বালতি", 2, 12_000)),
            laterPaymentsPaisa = 4_000,
        )
        val content = factory.build(detail, ShopInfo())
        assertEquals("বাতিল ইনভয়েস", content.title)
        assertEquals("বাতিল", content.watermark)
        assertEquals(listOf("উপমোট ৳২৪০", "ছাড় ৳০", "মোট ৳২৪০ *", "জমা ৳১০০"), totals(content))
        assertEquals(
            listOf(
                "এই ইনভয়েস বাতিল করা হয়েছে। এটি বিক্রি বা বাকির হিসাবে গোনা হয় না।",
                "বাতিলের তারিখ: ১৬/১২/২০২৬, ১৫:৩০",
                "কারণ: ভুল দাম",
                "ফেরতের টাকা: ৳১৪০",   // paid at the sale + later payments (A9)
            ),
            content.cancelledLines,
        )
        assertNull(content.closingLine)
    }

    @Test
    fun cancelledInvoice_withNothingPaid_hasNoRefundLine() {
        val detail = InvoiceDetail(invoice(paid = 0, status = InvoiceStatus.CANCELLED, reason = "ভুল"), listOf(item("বালতি", 1, 24_000)), 0)
        assertTrue(factory.build(detail, ShopInfo()).cancelledLines.none { it.startsWith("ফেরতের") })
    }

    @Test
    fun fiftyLines_areNumberedInOrder() {
        val items = (1..50).map { item("পণ্য $it", 1, 1_000) }
        val content = factory.build(InvoiceDetail(invoice(subtotal = 50_000), items, 0), ShopInfo())
        assertEquals(50, content.rows.size)
        assertEquals("৫০", content.rows.last().serial)
        assertEquals("পণ্য 50", content.rows.last().name)
    }

    @Test
    fun fileName_isAsciiOnly() {
        assertEquals("invoice-2026-0001.pdf", InvoicePdfContentFactory.fileNameFor("2026-0001"))
        assertEquals("invoice-__2026_1.pdf", InvoicePdfContentFactory.fileNameFor("২/2026 1"))
    }
}
