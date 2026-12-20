package com.chotodokan.app.share

import androidx.annotation.StringRes
import com.chotodokan.app.R
import com.chotodokan.app.data.local.ShopInfo
import com.chotodokan.app.data.repository.InvoiceDetail
import com.chotodokan.app.domain.BanglaDates
import com.chotodokan.app.domain.BanglaDigits
import com.chotodokan.app.domain.money.MoneyFormatter
import com.chotodokan.app.domain.pdf.PdfSettings
import java.time.ZoneId

/**
 * The short text sent by SMS when the PDF cannot go (ADR-20): a text message carries no file,
 * so the customer gets the shop's name, the invoice number and date, the total and, when the
 * owner prints them on the PDF, জমা and বাকি. A cancelled invoice says so, with the money to
 * hand back. It follows the same PDF choices (A18), so the SMS never says more than the PDF.
 * [text] reads strings.xml; tests pass the real resources.
 */
class InvoiceSmsText(
    private val text: (resId: Int, args: Array<out Any>) -> String,
    private val zone: () -> ZoneId = ZoneId::systemDefault,
) {

    private fun s(@StringRes resId: Int, vararg args: Any): String = text(resId, args)

    fun build(detail: InvoiceDetail, shop: ShopInfo, pdf: PdfSettings = PdfSettings()): String {
        val invoice = detail.invoice
        val lines = buildList {
            add(shop.name ?: s(R.string.app_name))
            add(s(R.string.pdf_invoice_number, BanglaDigits.toBangla(invoice.invoiceNumber)))
            add(s(R.string.invoice_detail_date, BanglaDates.date(invoice.invoiceDate, zone())))
            add(amount(R.string.summary_total, invoice.totalPaisa))
            if (detail.isCancelled) {
                add(s(R.string.send_sms_cancelled))
                if (detail.refundPaisa > 0) add(s(R.string.pdf_refund, MoneyFormatter.format(detail.refundPaisa)))
            } else {
                if (pdf.showPaymentLines) {
                    add(amount(R.string.summary_paid, invoice.paidPaisa + detail.laterPaymentsPaisa))
                    val dueNow = (detail.unpaidAtSalePaisa - detail.laterPaymentsPaisa).coerceAtLeast(0)
                    add(amount(R.string.summary_due, dueNow))
                }
                (pdf.closingNote ?: s(R.string.pdf_thanks)).takeIf { it.isNotBlank() }?.let { add(it) }
            }
        }
        return lines.joinToString("\n")
    }

    private fun amount(@StringRes label: Int, paisa: Long): String =
        s(R.string.summary_row, s(label), MoneyFormatter.format(paisa))
}
