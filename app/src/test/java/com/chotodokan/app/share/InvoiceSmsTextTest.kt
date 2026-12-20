package com.chotodokan.app.share

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.chotodokan.app.data.entity.InvoiceEntity
import com.chotodokan.app.data.entity.InvoiceItemEntity
import com.chotodokan.app.data.entity.InvoiceStatus
import com.chotodokan.app.data.local.ShopInfo
import com.chotodokan.app.data.repository.InvoiceDetail
import com.chotodokan.app.domain.pdf.PdfSettings
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.time.LocalDateTime
import java.time.ZoneId

/** The SMS sent in place of the PDF (ADR-20), with the app's real Bengali strings. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class InvoiceSmsTextTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val zone = ZoneId.of("Asia/Dhaka")
    private val sms = InvoiceSmsText({ id, args -> context.getString(id, *args) }, { zone })
    private val saleTime = LocalDateTime.of(2026, 12, 16, 14, 30).atZone(zone).toInstant().toEpochMilli()

    private fun detail(
        paid: Long = 10_000,
        later: Long = 0,
        status: InvoiceStatus = InvoiceStatus.ACTIVE,
    ) = InvoiceDetail(
        InvoiceEntity(
            id = 1,
            invoiceNumber = "2026-0001",
            customerId = 7,
            customerNameSnapshot = "রহিম",
            customerPhoneSnapshot = "01711000000",
            invoiceDate = saleTime,
            subtotalPaisa = 25_000,
            discountPaisa = 1_000,
            totalPaisa = 24_000,
            paidPaisa = paid,
            status = status,
            cancelledAt = if (status == InvoiceStatus.CANCELLED) saleTime + 3_600_000 else null,
            cancelReason = if (status == InvoiceStatus.CANCELLED) "ভুল" else null,
            createdAt = saleTime,
        ),
        listOf(
            InvoiceItemEntity(
                invoiceId = 1, productId = null, productNameSnapshot = "বালতি", unitSnapshot = "পিস",
                quantity = 2, unitPricePaisa = 12_500, unitCostPaisa = 0, lineTotalPaisa = 25_000,
            ),
        ),
        laterPaymentsPaisa = later,
    )

    @Test
    fun activeInvoice_givesShopNumberDateTotalPaidAndDue() {
        assertEquals(
            listOf(
                "ছোট দোকান",
                "ইনভয়েস নং: ২০২৬-০০০১",
                "তারিখ: ১৬/১২/২০২৬",
                "মোট: ৳২৪০",
                "জমা: ৳১০০",
                "বাকি: ৳১৪০",
                "কেনাকাটার জন্য ধন্যবাদ",
            ).joinToString("\n"),
            sms.build(detail(), ShopInfo()),
        )
    }

    @Test
    fun laterPayments_countAsPaid_andTheDueIsWhatIsLeftNow() {
        val text = sms.build(detail(later = 4_000), ShopInfo(name = "রহমান স্টোর"))
        assertEquals("রহমান স্টোর", text.lines().first())
        assertEquals(listOf("মোট: ৳২৪০", "জমা: ৳১৪০", "বাকি: ৳১০০"), text.lines().subList(3, 6))
    }

    @Test
    fun fullyPaid_saysNothingIsDue() {
        assertEquals("বাকি: ৳০", sms.build(detail(paid = 24_000), ShopInfo()).lines()[5])
    }

    @Test
    fun followsThePdfChoices_paymentLinesOff_andOwnClosingLine() {
        val text = sms.build(detail(), ShopInfo(), PdfSettings(showPaymentLines = false, closingNote = "আবার আসবেন"))
        assertEquals(
            listOf("ছোট দোকান", "ইনভয়েস নং: ২০২৬-০০০১", "তারিখ: ১৬/১২/২০২৬", "মোট: ৳২৪০", "আবার আসবেন"),
            text.lines(),
        )
        val noClosing = sms.build(detail(), ShopInfo(), PdfSettings(closingNote = ""))
        assertEquals("বাকি: ৳১৪০", noClosing.lines().last())
    }

    @Test
    fun cancelledInvoice_saysSo_withTheMoneyToHandBack_andNoDue() {
        val text = sms.build(detail(later = 2_000, status = InvoiceStatus.CANCELLED), ShopInfo())
        assertEquals(
            listOf(
                "ছোট দোকান",
                "ইনভয়েস নং: ২০২৬-০০০১",
                "তারিখ: ১৬/১২/২০২৬",
                "মোট: ৳২৪০",
                "এই ইনভয়েস বাতিল করা হয়েছে।",
                "ফেরতের টাকা: ৳১২০",
            ),
            text.lines(),
        )
    }
}
