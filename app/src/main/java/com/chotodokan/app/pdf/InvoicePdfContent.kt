package com.chotodokan.app.pdf

import androidx.annotation.StringRes
import com.chotodokan.app.R
import com.chotodokan.app.data.local.ShopInfo
import com.chotodokan.app.data.repository.InvoiceDetail
import com.chotodokan.app.domain.BanglaDates
import com.chotodokan.app.domain.BanglaDigits
import com.chotodokan.app.domain.money.MoneyFormatter
import com.chotodokan.app.domain.pdf.PdfPaperSize
import com.chotodokan.app.domain.pdf.PdfSettings
import java.time.ZoneId

/** One item row of the PDF's table, already formatted. */
data class PdfItemRow(
    val serial: String,
    val name: String,
    val quantity: String,
    val unitPrice: String,
    val total: String,
)

/** One line of the totals block. [strong] lines are bold (মোট, এখন বাকি). */
data class PdfTotalRow(val label: String, val amount: String, val strong: Boolean = false)

/**
 * Everything printed on an invoice PDF, as text. Built from the invoice's snapshot columns only
 * (docs/03-database-schema.md rule 4), so a later product or customer change never alters it.
 */
data class InvoicePdfContent(
    val shopName: String,
    val shopLines: List<String>,
    val title: String,
    val detailLines: List<String>,
    val columnTitles: List<String>,
    val rows: List<PdfItemRow>,
    val totals: List<PdfTotalRow>,
    /** The red box for a cancelled invoice; empty for an active one. */
    val cancelledLines: List<String>,
    /** Large diagonal word on every page of a cancelled invoice, or null. */
    val watermark: String?,
    val closingLine: String?,
    /** "পৃষ্ঠা ১ / ২": filled in by the renderer once the page count is known. */
    val pageLabel: (page: Int, pageCount: Int) -> String,
    /** ASCII file name, for example `invoice-2026-0001.pdf`. */
    val fileName: String,
    /** Shown in the share sheet and as the print job's name. */
    val documentTitle: String,
    /** The paper the pages are drawn for (M11 PDF settings). */
    val paperSize: PdfPaperSize = PdfPaperSize.A4,
)

/**
 * Turns an [InvoiceDetail] into [InvoicePdfContent]. [text] reads strings.xml, so all wording
 * stays in resources; tests pass a fake.
 */
class InvoicePdfContentFactory(
    private val text: (resId: Int, args: Array<out Any>) -> String,
    private val zone: () -> ZoneId = ZoneId::systemDefault,
) {

    private fun s(@StringRes resId: Int, vararg args: Any): String = text(resId, args)

    /** [pdf] holds the owner's PDF choices (M11); the defaults print the PDF as before them. */
    fun build(detail: InvoiceDetail, shop: ShopInfo, pdf: PdfSettings = PdfSettings()): InvoicePdfContent {
        val invoice = detail.invoice
        val zone = zone()
        val number = BanglaDigits.toBangla(invoice.invoiceNumber)

        val shopLines = buildList {
            shop.address?.let { add(it) }
            shop.phone?.let { add(s(R.string.pdf_shop_phone, BanglaDigits.toBangla(it))) }
        }

        val detailLines = buildList {
            add(s(R.string.pdf_invoice_number, number))
            add(s(R.string.invoice_detail_date, BanglaDates.dateTime(invoice.invoiceDate, zone)))
            add(s(R.string.invoice_detail_customer, invoice.customerNameSnapshot))
            if (pdf.showCustomerPhone) {
                invoice.customerPhoneSnapshot?.let { add(s(R.string.invoice_detail_phone, BanglaDigits.toBangla(it))) }
            }
        }

        val rows = detail.items.mapIndexed { index, item ->
            PdfItemRow(
                serial = BanglaDigits.toBangla(index + 1),
                name = item.productNameSnapshot,
                quantity = s(R.string.pdf_quantity, BanglaDigits.toBangla(item.quantity), item.unitSnapshot),
                unitPrice = MoneyFormatter.format(item.unitPricePaisa),
                total = MoneyFormatter.format(item.lineTotalPaisa),
            )
        }

        val totals = buildList {
            add(PdfTotalRow(s(R.string.summary_subtotal), MoneyFormatter.format(invoice.subtotalPaisa)))
            add(PdfTotalRow(s(R.string.summary_discount), MoneyFormatter.format(invoice.discountPaisa)))
            add(PdfTotalRow(s(R.string.summary_total), MoneyFormatter.format(invoice.totalPaisa), strong = true))
            if (pdf.showPaymentLines) add(PdfTotalRow(s(R.string.summary_paid), MoneyFormatter.format(invoice.paidPaisa)))
            if (pdf.showPaymentLines && !detail.isCancelled) {
                if (detail.laterPaymentsPaisa > 0) {
                    add(PdfTotalRow(s(R.string.invoice_detail_unpaid_at_sale), MoneyFormatter.format(detail.unpaidAtSalePaisa)))
                    add(PdfTotalRow(s(R.string.pdf_later_payments), MoneyFormatter.format(detail.laterPaymentsPaisa)))
                    val dueNow = (detail.unpaidAtSalePaisa - detail.laterPaymentsPaisa).coerceAtLeast(0)
                    add(PdfTotalRow(s(R.string.pdf_due_now), MoneyFormatter.format(dueNow), strong = true))
                } else {
                    add(PdfTotalRow(s(R.string.summary_due), MoneyFormatter.format(detail.unpaidAtSalePaisa), strong = true))
                }
            }
        }

        val cancelledLines = if (!detail.isCancelled) emptyList() else buildList {
            add(s(R.string.pdf_cancelled_note))
            invoice.cancelledAt?.let { add(s(R.string.invoice_detail_cancelled_at, BanglaDates.dateTime(it, zone))) }
            invoice.cancelReason?.let { add(s(R.string.invoice_detail_cancel_reason, it)) }
            if (detail.refundPaisa > 0) add(s(R.string.pdf_refund, MoneyFormatter.format(detail.refundPaisa)))
        }

        val title = s(if (detail.isCancelled) R.string.pdf_cancelled_title else R.string.pdf_title)
        return InvoicePdfContent(
            shopName = shop.name ?: s(R.string.app_name),
            shopLines = shopLines,
            title = title,
            detailLines = detailLines,
            columnTitles = listOf(
                s(R.string.pdf_column_serial),
                s(R.string.pdf_column_item),
                s(R.string.pdf_column_quantity),
                s(R.string.pdf_column_price),
                s(R.string.pdf_column_total),
            ),
            rows = rows,
            totals = totals,
            cancelledLines = cancelledLines,
            watermark = if (detail.isCancelled) s(R.string.pdf_watermark) else null,
            closingLine = if (detail.isCancelled) null else (pdf.closingNote ?: s(R.string.pdf_thanks)).takeIf { it.isNotBlank() },
            pageLabel = { page, count -> s(R.string.pdf_page, BanglaDigits.toBangla(page), BanglaDigits.toBangla(count)) },
            fileName = fileNameFor(invoice.invoiceNumber),
            documentTitle = s(R.string.invoice_detail_number, number),
            paperSize = pdf.paperSize,
        )
    }

    companion object {
        /** `invoice-2026-0001.pdf`: ASCII only, so every sharing app and file manager can show it. */
        fun fileNameFor(invoiceNumber: String): String {
            val safe = invoiceNumber.map { if (it.isLetterOrDigit() && it.code < 128 || it == '-') it else '_' }.joinToString("")
            return "invoice-$safe.pdf"
        }
    }
}
