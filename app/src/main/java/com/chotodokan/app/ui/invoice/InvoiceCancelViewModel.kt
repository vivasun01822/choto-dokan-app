package com.chotodokan.app.ui.invoice

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chotodokan.app.R
import com.chotodokan.app.data.repository.InvalidReason
import com.chotodokan.app.data.repository.InvoiceRepository
import com.chotodokan.app.data.repository.WriteError
import com.chotodokan.app.data.repository.WriteResult
import com.chotodokan.app.domain.BanglaDigits
import com.chotodokan.app.domain.invoice.CancelReason
import com.chotodokan.app.domain.invoice.CancelReasonError
import com.chotodokan.app.domain.money.MoneyFormatter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class InvoiceCancelUiState(
    val isLoading: Boolean = true,
    val numberText: String = "",
    val totalText: String = "",
    /** Money to hand back if cancelled now, or null when nothing was paid (A9). */
    val refundText: String? = null,
    val reasonError: CancelReasonError? = null,
    val isSaving: Boolean = false,
)

sealed interface InvoiceCancelEvent {
    /** Ask "ইনভয়েস … বাতিল করবেন?" before cancelling. */
    data class Confirm(val numberText: String) : InvoiceCancelEvent

    data class ShowMessage(val messageRes: Int) : InvoiceCancelEvent

    /** Cancelled (or could not be): close with a message; [refundText] is filled in when money goes back. */
    data class Finished(val messageRes: Int, val refundText: String? = null) : InvoiceCancelEvent
}

/**
 * ইনভয়েস বাতিল (Milestone 5): shows what the customer gets back, asks for a reason, confirms,
 * then calls [InvoiceRepository.cancelInvoice], which cancels in one transaction and returns
 * the refund. The invoice stays in the list, marked বাতিল, and stops counting in dues (rule 2).
 */
class InvoiceCancelViewModel(
    private val repository: InvoiceRepository,
    savedState: SavedStateHandle,
) : ViewModel() {

    private val invoiceId: Long = savedState[ARG_INVOICE_ID] ?: 0L

    private val _uiState = MutableStateFlow(InvoiceCancelUiState())
    val uiState: StateFlow<InvoiceCancelUiState> = _uiState.asStateFlow()

    private val _events = Channel<InvoiceCancelEvent>(Channel.BUFFERED)
    val events: Flow<InvoiceCancelEvent> = _events.receiveAsFlow()

    /** The reason checked by [onCancelClicked], used once the owner confirms. */
    private var pendingReason: String? = null

    init {
        viewModelScope.launch { load() }
    }

    private suspend fun load() {
        val detail = try {
            repository.observeDetail(invoiceId).first()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: Exception) {
            null
        }
        when {
            detail == null -> _events.send(InvoiceCancelEvent.Finished(R.string.invoice_not_found))
            detail.isCancelled -> _events.send(InvoiceCancelEvent.Finished(R.string.cancel_already))
            else -> _uiState.update {
                it.copy(
                    isLoading = false,
                    numberText = BanglaDigits.toBangla(detail.invoice.invoiceNumber),
                    totalText = MoneyFormatter.format(detail.invoice.totalPaisa),
                    refundText = detail.refundPaisa.takeIf { paid -> paid > 0 }?.let(MoneyFormatter::format),
                )
            }
        }
    }

    fun onReasonEdited() = _uiState.update { it.copy(reasonError = null) }

    fun onCancelClicked(reasonText: String) {
        val state = _uiState.value
        if (state.isLoading || state.isSaving) return
        when (val result = CancelReason.validate(reasonText)) {
            is CancelReason.Result.Invalid -> _uiState.update { it.copy(reasonError = result.error) }
            is CancelReason.Result.Valid -> {
                pendingReason = result.reason
                viewModelScope.launch { _events.send(InvoiceCancelEvent.Confirm(state.numberText)) }
            }
        }
    }

    /** "হ্যাঁ, বাতিল করুন" in the confirmation dialog. */
    fun onConfirmed() {
        val reason = pendingReason ?: return
        if (_uiState.value.isSaving) return
        _uiState.update { it.copy(isSaving = true) }
        viewModelScope.launch {
            when (val result = repository.cancelInvoice(invoiceId, reason)) {
                is WriteResult.Success -> {
                    val refund = result.value.refundPaisa
                    _events.send(
                        if (refund > 0) {
                            InvoiceCancelEvent.Finished(R.string.cancel_done_refund, MoneyFormatter.format(refund))
                        } else {
                            InvoiceCancelEvent.Finished(R.string.cancel_done)
                        },
                    )
                }
                is WriteResult.Failure -> onFailed(result.error)
            }
        }
    }

    private suspend fun onFailed(error: WriteError) {
        when {
            error == WriteError.NotFound -> _events.send(InvoiceCancelEvent.Finished(R.string.invoice_not_found))
            (error as? WriteError.Invalid)?.reason == InvalidReason.INVOICE_ALREADY_CANCELLED ->
                _events.send(InvoiceCancelEvent.Finished(R.string.cancel_already))
            else -> {
                _uiState.update { it.copy(isSaving = false) }
                val message = if (error == WriteError.StorageFull) R.string.error_storage_full else R.string.error_save_failed
                _events.send(InvoiceCancelEvent.ShowMessage(message))
            }
        }
    }

    companion object {
        /** Navigation argument: the invoice to cancel. */
        const val ARG_INVOICE_ID = "invoiceId"
    }
}
