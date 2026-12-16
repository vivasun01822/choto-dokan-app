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
    savedState: SavedStateHandle,
    private val zone: () -> ZoneId = ZoneId::systemDefault,
) : ViewModel() {

    val invoiceId: Long = savedState[ARG_INVOICE_ID] ?: 0L

    private val makingPdf = MutableStateFlow(false)
    private val events = Channel<InvoiceDetailEvent>(Channel.BUFFERED)

    /** Share sheet, print and messages, delivered once each. */
    val eventFlow: Flow<InvoiceDetailEvent> = events.receiveAsFlow()

    private val detailState: Flow<InvoiceDetailUiState> = invoiceRepository.observeDetail(invoiceId)
        .mapLatest { detail ->
            if (detail == null) {
                InvoiceDetailUiState(isLoading = false, message = R.string.invoice_not_found)
            } else {
                InvoiceDetailUiState(isLoading = false, content = detail.toContent(canPay(detail)))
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
    fun onPdfRequested(purpose: PdfPurpose) {
        if (makingPdf.value) return
        makingPdf.value = true
        viewModelScope.launch {
            val event = try {
                when (val result = pdfMaker.make(invoiceId)) {
                    is PdfResult.Ready -> when (purpose) {
                        PdfPurpose.SHARE -> InvoiceDetailEvent.SharePdf(result.file, result.title)
                        PdfPurpose.PRINT -> InvoiceDetailEvent.PrintPdf(result.file, result.title, result.pageCount)
                    }
                    is PdfResult.Failed -> InvoiceDetailEvent.ShowMessage(messageFor(result.error))
                }
            } finally {
                makingPdf.value = false
            }
            events.send(event)
        }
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

    private fun InvoiceDetail.toContent(canPay: Boolean): InvoiceDetailContent {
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
        )
    }

    companion object {
        /** Navigation argument: the invoice to show. */
        const val ARG_INVOICE_ID = "invoiceId"
        private const val STOP_TIMEOUT_MS = 5_000L
    }
}
