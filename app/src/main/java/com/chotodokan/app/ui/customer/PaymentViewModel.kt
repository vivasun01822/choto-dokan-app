package com.chotodokan.app.ui.customer

import androidx.annotation.StringRes
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chotodokan.app.R
import com.chotodokan.app.data.repository.CustomerRepository
import com.chotodokan.app.data.repository.InvalidReason
import com.chotodokan.app.data.repository.InvoiceRepository
import com.chotodokan.app.data.repository.WriteError
import com.chotodokan.app.data.repository.WriteResult
import com.chotodokan.app.domain.BanglaDigits
import com.chotodokan.app.domain.customer.PaymentInputError
import com.chotodokan.app.domain.customer.PaymentInputResult
import com.chotodokan.app.domain.customer.PaymentInputValidator
import com.chotodokan.app.domain.money.MoneyFormatter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class PaymentUiState(
    val isLoading: Boolean = true,
    val customerName: String = "",
    /** Invoice number with Bengali digits when paying towards one invoice. */
    val invoiceNumberText: String? = null,
    /** The most that may be paid now, in paisa (0 or less: nothing to pay). */
    val limitPaisa: Long = 0,
    /** [limitPaisa] formatted, for example "৳১,২৫০". */
    val limitText: String = "",
    val amountError: PaymentInputError? = null,
    val isSaving: Boolean = false,
)

sealed interface PaymentEvent {
    data class ShowMessage(@StringRes val messageRes: Int) : PaymentEvent

    /** "৳… এর বেশি জমা নেওয়া যাবে না" as a message, with the limit filled in. */
    data class ShowExceedsDue(val limitText: String) : PaymentEvent

    /** Close the screen and show [messageRes]. */
    data class Finished(@StringRes val messageRes: Int) : PaymentEvent
}

/**
 * টাকা জমা (Milestone 4): records money a customer pays towards their due, optionally towards
 * one invoice (`invoiceId`, used from the invoice screens in Milestone 5). An amount above the
 * due is rejected here with a message, and again by [CustomerRepository.recordPayment] inside
 * its transaction, in case the due changed while the screen was open.
 */
class PaymentViewModel(
    private val customerRepository: CustomerRepository,
    private val invoiceRepository: InvoiceRepository,
    savedState: SavedStateHandle,
    private val clock: () -> Long = System::currentTimeMillis,
) : ViewModel() {

    private val customerId: Long = savedState[ARG_CUSTOMER_ID] ?: 0L
    private val invoiceId: Long? = (savedState.get<Long>(ARG_INVOICE_ID) ?: 0L).takeIf { it != 0L }

    private val _uiState = MutableStateFlow(PaymentUiState())
    val uiState: StateFlow<PaymentUiState> = _uiState.asStateFlow()

    private val _events = Channel<PaymentEvent>(Channel.BUFFERED)
    val events: Flow<PaymentEvent> = _events.receiveAsFlow()

    init {
        viewModelScope.launch { load() }
    }

    private suspend fun load() {
        val loaded = try {
            val customer = customerRepository.getById(customerId)
            val limit = customerRepository.paymentLimit(customerId, invoiceId)
            val invoiceNumber = invoiceId?.let { invoiceRepository.getWithItems(it)?.invoice?.invoiceNumber }
            if (customer == null || limit == null || (invoiceId != null && invoiceNumber == null)) {
                null
            } else {
                Triple(customer.name, limit, invoiceNumber)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: Exception) {
            null
        }
        if (loaded == null) {
            _events.send(PaymentEvent.Finished(R.string.customer_not_found))
            return
        }
        val (name, limit, invoiceNumber) = loaded
        _uiState.update {
            it.copy(
                isLoading = false,
                customerName = name,
                invoiceNumberText = invoiceNumber?.let(BanglaDigits::toBangla),
                limitPaisa = limit,
                limitText = MoneyFormatter.format(limit.coerceAtLeast(0)),
            )
        }
    }

    fun onAmountEdited() = _uiState.update { it.copy(amountError = null) }

    fun onSaveClicked(amountText: String, note: String) {
        val state = _uiState.value
        if (state.isSaving || state.isLoading) return
        when (val result = PaymentInputValidator.validate(amountText, state.limitPaisa)) {
            is PaymentInputResult.Invalid -> _uiState.update { it.copy(amountError = result.error) }
            is PaymentInputResult.Valid -> save(result.amountPaisa, note)
        }
    }

    private fun save(amountPaisa: Long, note: String) {
        _uiState.update { it.copy(isSaving = true) }
        viewModelScope.launch {
            val result = customerRepository.recordPayment(
                customerId = customerId,
                amountPaisa = amountPaisa,
                paidAt = clock(),
                invoiceId = invoiceId,
                note = note,
            )
            when (result) {
                is WriteResult.Success -> _events.send(PaymentEvent.Finished(R.string.payment_saved))
                is WriteResult.Failure -> onSaveFailed(result.error)
            }
        }
    }

    private suspend fun onSaveFailed(error: WriteError) {
        _uiState.update { it.copy(isSaving = false) }
        val reason = (error as? WriteError.Invalid)?.reason
        if (reason == InvalidReason.PAYMENT_EXCEEDS_DUE || reason == InvalidReason.PAYMENT_EXCEEDS_INVOICE_DUE) {
            // The due changed while the screen was open: show the new limit.
            load()
            val limit = _uiState.value
            val inputError = if (limit.limitPaisa <= 0) PaymentInputError.NO_DUE else PaymentInputError.EXCEEDS_DUE
            _uiState.update { it.copy(amountError = inputError) }
            if (inputError == PaymentInputError.EXCEEDS_DUE) _events.send(PaymentEvent.ShowExceedsDue(limit.limitText))
            return
        }
        val message = when {
            error == WriteError.StorageFull -> R.string.error_storage_full
            error == WriteError.NotFound -> R.string.customer_not_found
            reason == InvalidReason.PAYMENT_INVOICE_CANCELLED -> R.string.payment_error_no_due
            else -> R.string.error_save_failed
        }
        _events.send(PaymentEvent.ShowMessage(message))
    }

    companion object {
        /** Navigation argument: the customer who pays. */
        const val ARG_CUSTOMER_ID = "customerId"

        /** Navigation argument: the invoice the payment is towards, or 0 for the due in general. */
        const val ARG_INVOICE_ID = "invoiceId"
    }
}
