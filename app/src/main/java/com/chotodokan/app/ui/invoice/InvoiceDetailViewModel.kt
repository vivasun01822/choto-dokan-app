package com.chotodokan.app.ui.invoice

import androidx.annotation.StringRes
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chotodokan.app.R
import com.chotodokan.app.data.repository.CustomerRepository
import com.chotodokan.app.data.repository.InvoiceDetail
import com.chotodokan.app.data.repository.InvoiceRepository
import com.chotodokan.app.domain.BanglaDates
import com.chotodokan.app.domain.BanglaDigits
import com.chotodokan.app.domain.money.MoneyFormatter
import com.chotodokan.app.pdf.InvoicePdfMaker
import com.chotodokan.app.pdf.PdfError
import com.chotodokan.app.pdf.PdfResult
import com.chotodokan.app.domain.share.WhatsAppNumber
import com.chotodokan.app.share.SendApp
import com.chotodokan.app.share.WhatsAppAccountChecker
import com.chotodokan.app.share.WhatsAppAccountStatus
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File
import java.time.ZoneId

/** One line of a saved invoice, from its snapshot columns. */
data class InvoiceLineRow(
    val name: String,
    val quantityText: String,
    val unit: String,
    val unitPriceText: String,
    val lineTotalText: String,
)

data class InvoiceDetailContent(
    val numberText: String,
    val dateText: String,
    val customerName: String,
    val phoneText: String?,
    val lines: List<InvoiceLineRow>,
    val subtotalText: String,
    val discountText: String,
    val totalText: String,
    val paidText: String,
    val unpaidAtSaleText: String,
    /** Payments towards this invoice after the sale, or null when there were none. */
    val laterPaymentsText: String?,
    val isCancelled: Boolean,
    val cancelledAtText: String?,
    val cancelReason: String?,
    /** Money to hand back for a cancelled invoice, or null when nothing was paid. */
    val refundText: String?,
    /** The customer who can pay towards this invoice, when "টাকা জমা" applies. */
    val payCustomerId: Long?,
    val canCancel: Boolean,
    /**
     * The number "কাস্টমারের নম্বরে পাঠান" sends to (ADR-20), ASCII digits: the customer's number
     * now, or for a walk-in or removed customer the number saved with the sale. Null hides the button.
     */
    val sendPhone: String? = null,
    /** [sendPhone] in Bengali digits, for the send choices. */
    val sendPhoneText: String? = null,
    /** [sendPhone] as WhatsApp needs it ("8801711…"), or null when WhatsApp cannot reach it. */
    val whatsAppNumber: String? = null,
)

data class InvoiceDetailUiState(
    val isLoading: Boolean = true,
    val content: InvoiceDetailContent? = null,
    @StringRes val message: Int? = null,
    /** True while the PDF is being made; the share and print buttons are disabled meanwhile. */
    val isMakingPdf: Boolean = false,
)

/** What the PDF is for (M6). */
enum class PdfPurpose { SHARE, PRINT }

/** One-off actions for the screen to carry out. */
sealed interface InvoiceDetailEvent {
    data class SharePdf(val file: File, val title: String) : InvoiceDetailEvent
    data class PrintPdf(val file: File, val title: String, val pageCount: Int) : InvoiceDetailEvent
    data class ShowMessage(@StringRes val message: Int) : InvoiceDetailEvent

    /** The PDF to [app] (WhatsApp or WhatsApp Business), into the chat [jid] (ADR-20). */
    data class SendWhatsApp(val app: SendApp, val file: File, val title: String, val jid: String) : InvoiceDetailEvent

    /** The messages app, to [phone], with [text] typed in (ADR-20). */
    data class SendSms(val phone: String, val text: String) : InvoiceDetailEvent
}

/**
 * ইনভয়েস বিস্তারিত (Milestone 5). Everything shown comes from the invoice's own snapshot
 * columns, so a later product price change or customer rename leaves it unchanged. Updates live
 * after a payment or a cancel.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class InvoiceDetailViewModel(
    private val invoiceRepository: InvoiceRepository,
    private val customerRepository: CustomerRepository,
    private val pdfMaker: InvoicePdfMaker,
    /** The SMS text for an invoice ([com.chotodokan.app.share.InvoiceSmsText] with the saved shop and PDF choices). */
    private val smsText: (InvoiceDetail) -> String,
    savedState: SavedStateHandle,
    /** Looks up the customer's WhatsApp account in the phone's contacts (ADR-21). */
    private val whatsAppAccount: WhatsAppAccountChecker = WhatsAppAccountChecker { _, _ -> WhatsAppAccountStatus.NOT_ALLOWED },
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val zone: () -> ZoneId = ZoneId::systemDefault,
) : ViewModel() {

    val invoiceId: Long = savedState[ARG_INVOICE_ID] ?: 0L

    private val makingPdf = MutableStateFlow(false)

    /** The invoice as last shown, for the SMS text. */
    private var lastDetail: InvoiceDetail? = null
    private val events = Channel<InvoiceDetailEvent>(Channel.BUFFERED)

    /** Share sheet, print and messages, delivered once each. */
    val eventFlow: Flow<InvoiceDetailEvent> = events.receiveAsFlow()

    private val detailState: Flow<InvoiceDetailUiState> = invoiceRepository.observeDetail(invoiceId)
        .mapLatest { detail ->
            if (detail == null) {
                InvoiceDetailUiState(isLoading = false, message = R.string.invoice_not_found)
            } else {
                lastDetail = detail
                InvoiceDetailUiState(isLoading = false, content = detail.toContent(canPay(detail), sendPhone(detail)))
            }
        }
        .catch { emit(InvoiceDetailUiState(isLoading = false, message = R.string.error_list_failed)) }

    val uiState: StateFlow<InvoiceDetailUiState> = combine(detailState, makingPdf) { state, making ->
        state.copy(isMakingPdf = making)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), InvoiceDetailUiState())

    /**
     * Makes the invoice PDF, then asks the screen to share or print it. A second tap while the
     * first PDF is still being made is ignored.
     */
    fun onPdfRequested(purpose: PdfPurpose) = withPdf { result ->
        when (purpose) {
            PdfPurpose.SHARE -> InvoiceDetailEvent.SharePdf(result.file, result.title)
            PdfPurpose.PRINT -> InvoiceDetailEvent.PrintPdf(result.file, result.title, result.pageCount)
        }
    }

    /**
     * "কাস্টমারের নম্বরে পাঠান" (ADR-20): WhatsApp gets the PDF for the customer's chat; SMS gets
     * a short text, since a text message carries no file. Does nothing when there is no number.
     */
    fun onSendToCustomer(app: SendApp) {
        val content = uiState.value.content ?: return
        val phone = content.sendPhone ?: return
        when (app) {
            SendApp.SMS -> {
                val detail = lastDetail ?: return
                viewModelScope.launch { events.send(InvoiceDetailEvent.SendSms(phone, smsText(detail))) }
            }
            SendApp.WHATSAPP, SendApp.WHATSAPP_BUSINESS -> {
                val number = content.whatsAppNumber ?: return
                withPdf { result -> InvoiceDetailEvent.SendWhatsApp(app, result.file, result.title, WhatsAppNumber.jid(number)) }
            }
        }
    }

    /**
     * What the phone's contacts say about the customer's WhatsApp account (ADR-21), or null when
     * the number cannot be on WhatsApp. Reads the contacts off the main thread.
     */
    suspend fun lookUpWhatsApp(): WhatsAppAccountStatus? {
        val content = uiState.value.content ?: return null
        val phone = content.sendPhone ?: return null
        val number = content.whatsAppNumber ?: return null
        return withContext(ioDispatcher) { whatsAppAccount.check(phone, WhatsAppNumber.jid(number)) }
    }

    /** Makes the PDF, then sends the event [ready] gives. A tap while a PDF is being made is ignored. */
    private fun withPdf(ready: (PdfResult.Ready) -> InvoiceDetailEvent) {
        if (makingPdf.value) return
        makingPdf.value = true
        viewModelScope.launch {
            val event = try {
                when (val result = pdfMaker.make(invoiceId)) {
                    is PdfResult.Ready -> ready(result)
                    is PdfResult.Failed -> InvoiceDetailEvent.ShowMessage(messageFor(result.error))
                }
            } finally {
                makingPdf.value = false
            }
            events.send(event)
        }
    }

    /**
     * The number to send to: a saved customer's number as it is now (so a number added or
     * changed after the sale is used, and a number taken off means no sending), otherwise the
     * number saved with the sale. Walk-in sales have none.
     */
    private suspend fun sendPhone(detail: InvoiceDetail): String? {
        val customerId = detail.invoice.customerId ?: return detail.invoice.customerPhoneSnapshot
        val customer = try {
            customerRepository.getById(customerId)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: Exception) {
            null
        }
        return if (customer != null) customer.phone else detail.invoice.customerPhoneSnapshot
    }

    private fun messageFor(error: PdfError): Int = when (error) {
        PdfError.NOT_FOUND -> R.string.invoice_not_found
        PdfError.STORAGE_FULL -> R.string.error_storage_full
        PdfError.FAILED -> R.string.pdf_error_failed
    }

    /** "টাকা জমা" only for an active invoice of a saved customer, while something is still owed on it. */
    private suspend fun canPay(detail: InvoiceDetail): Boolean {
        val customerId = detail.invoice.customerId ?: return false
        if (detail.isCancelled) return false
        return try {
            (customerRepository.paymentLimit(customerId, detail.invoice.id) ?: 0L) > 0L
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: Exception) {
            false
        }
    }

    private fun InvoiceDetail.toContent(canPay: Boolean, sendPhone: String?): InvoiceDetailContent {
        val zone = zone()
        return InvoiceDetailContent(
            numberText = BanglaDigits.toBangla(invoice.invoiceNumber),
            dateText = BanglaDates.dateTime(invoice.invoiceDate, zone),
            customerName = invoice.customerNameSnapshot,
            phoneText = invoice.customerPhoneSnapshot?.let(BanglaDigits::toBangla),
            lines = items.map {
                InvoiceLineRow(
                    name = it.productNameSnapshot,
                    quantityText = BanglaDigits.toBangla(it.quantity),
                    unit = it.unitSnapshot,
                    unitPriceText = MoneyFormatter.format(it.unitPricePaisa),
                    lineTotalText = MoneyFormatter.format(it.lineTotalPaisa),
                )
            },
            subtotalText = MoneyFormatter.format(invoice.subtotalPaisa),
            discountText = MoneyFormatter.format(invoice.discountPaisa),
            totalText = MoneyFormatter.format(invoice.totalPaisa),
            paidText = MoneyFormatter.format(invoice.paidPaisa),
            unpaidAtSaleText = MoneyFormatter.format(unpaidAtSalePaisa),
            laterPaymentsText = laterPaymentsPaisa.takeIf { it > 0 }?.let(MoneyFormatter::format),
            isCancelled = isCancelled,
            cancelledAtText = invoice.cancelledAt?.let { BanglaDates.dateTime(it, zone) },
            cancelReason = invoice.cancelReason,
            refundText = if (isCancelled && refundPaisa > 0) MoneyFormatter.format(refundPaisa) else null,
            payCustomerId = if (canPay) invoice.customerId else null,
            canCancel = !isCancelled,
            sendPhone = sendPhone?.takeIf { it.isNotEmpty() },
            sendPhoneText = sendPhone?.takeIf { it.isNotEmpty() }?.let(BanglaDigits::toBangla),
            whatsAppNumber = WhatsAppNumber.of(sendPhone),
        )
    }

    companion object {
        /** Navigation argument: the invoice to show. */
        const val ARG_INVOICE_ID = "invoiceId"
        private const val STOP_TIMEOUT_MS = 5_000L
    }
}
