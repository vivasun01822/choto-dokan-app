package com.chotodokan.app.ui.customer

import androidx.annotation.StringRes
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chotodokan.app.R
import com.chotodokan.app.data.entity.CustomerWithDue
import com.chotodokan.app.data.entity.InvoiceEntity
import com.chotodokan.app.data.entity.InvoiceStatus
import com.chotodokan.app.data.entity.PaymentWithStatus
import com.chotodokan.app.data.repository.CustomerRepository
import com.chotodokan.app.data.repository.InvoiceRepository
import com.chotodokan.app.domain.BanglaDates
import com.chotodokan.app.domain.BanglaDigits
import com.chotodokan.app.domain.customer.DueStatus
import com.chotodokan.app.domain.money.MoneyFormatter
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import java.time.ZoneId
import kotlin.math.absoluteValue

/** One line of the কাস্টমার বিস্তারিত list. */
sealed interface CustomerDetailItem {
    val key: String

    data class Header(
        val name: String,
        val phoneText: String?,
        val address: String?,
        val isArchived: Boolean,
        val dueStatus: DueStatus,
        val dueAmountText: String,
    ) : CustomerDetailItem {
        override val key: String get() = "header"
    }

    data class Section(@StringRes val titleRes: Int) : CustomerDetailItem {
        override val key: String get() = "section-$titleRes"
    }

    data class Note(@StringRes val textRes: Int) : CustomerDetailItem {
        override val key: String get() = "note-$textRes"
    }

    data class Invoice(
        val id: Long,
        /** Invoice number with Bengali digits, for example "২০২৬-০০০১". */
        val numberText: String,
        val dateText: String,
        val totalText: String,
        /** What was left unpaid at the sale (total − paid then). */
        val unpaidText: String,
        val isCancelled: Boolean,
    ) : CustomerDetailItem {
        override val key: String get() = "invoice-$id"
    }

    data class Payment(
        val id: Long,
        val dateText: String,
        val amountText: String,
        val note: String?,
        /** Number of the invoice it was paid towards, with Bengali digits, or null. */
        val invoiceNumberText: String?,
        /** Paid towards an invoice that was later cancelled; no longer counts (A9). */
        val isVoided: Boolean,
    ) : CustomerDetailItem {
        override val key: String get() = "payment-$id"
    }
}

data class CustomerDetailUiState(
    val isLoading: Boolean = true,
    val items: List<CustomerDetailItem> = emptyList(),
    /** "টাকা জমা" is offered only while the customer owes something. */
    val canPay: Boolean = false,
    /** Shown instead of the list when the customer is missing or could not be read. */
    @StringRes val message: Int? = null,
)

/**
 * কাস্টমার বিস্তারিত (Milestone 4): the due, then every invoice and payment, newest first.
 * Payments towards a cancelled invoice stay listed and are marked as no longer counting.
 */
class CustomerDetailViewModel(
    customerRepository: CustomerRepository,
    invoiceRepository: InvoiceRepository,
    savedState: SavedStateHandle,
    private val zone: () -> ZoneId = ZoneId::systemDefault,
) : ViewModel() {

    val customerId: Long = savedState[ARG_CUSTOMER_ID] ?: 0L

    val uiState: StateFlow<CustomerDetailUiState> = combine(
        customerRepository.observeWithDue(customerId),
        invoiceRepository.observeForCustomer(customerId),
        customerRepository.observePayments(customerId),
    ) { customer, invoices, payments -> loadedState(customer, invoices, payments) }
        .catch { emit(CustomerDetailUiState(isLoading = false, message = R.string.error_list_failed)) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), CustomerDetailUiState())

    private fun loadedState(
        customer: CustomerWithDue?,
        invoices: List<InvoiceEntity>,
        payments: List<PaymentWithStatus>,
    ): CustomerDetailUiState {
        if (customer == null) return CustomerDetailUiState(isLoading = false, message = R.string.customer_not_found)
        val zone = zone()
        val numbers = invoices.associate { it.id to BanglaDigits.toBangla(it.invoiceNumber) }
        val items = buildList {
            add(
                CustomerDetailItem.Header(
                    name = customer.customer.name,
                    phoneText = customer.customer.phone?.let(BanglaDigits::toBangla),
                    address = customer.customer.address,
                    isArchived = !customer.customer.isActive,
                    dueStatus = DueStatus.of(customer.duePaisa),
                    dueAmountText = MoneyFormatter.format(customer.duePaisa.absoluteValue),
                ),
            )
            add(CustomerDetailItem.Section(R.string.customer_invoices_heading))
            if (invoices.isEmpty()) add(CustomerDetailItem.Note(R.string.customer_invoices_empty))
            invoices.sortedWith(compareByDescending<InvoiceEntity> { it.invoiceDate }.thenByDescending { it.id })
                .forEach { invoice ->
                    add(
                        CustomerDetailItem.Invoice(
                            id = invoice.id,
                            numberText = numbers.getValue(invoice.id),
                            dateText = BanglaDates.date(invoice.invoiceDate, zone),
                            totalText = MoneyFormatter.format(invoice.totalPaisa),
                            unpaidText = MoneyFormatter.format(invoice.totalPaisa - invoice.paidPaisa),
                            isCancelled = invoice.status == InvoiceStatus.CANCELLED,
                        ),
                    )
                }
            add(CustomerDetailItem.Section(R.string.customer_payments_heading))
            if (payments.isEmpty()) add(CustomerDetailItem.Note(R.string.customer_payments_empty))
            payments.forEach { row ->
                val payment = row.payment
                add(
                    CustomerDetailItem.Payment(
                        id = payment.id,
                        dateText = BanglaDates.dateTime(payment.paidAt, zone),
                        amountText = MoneyFormatter.format(payment.amountPaisa),
                        note = payment.note,
                        invoiceNumberText = payment.invoiceId?.let { numbers[it] },
                        isVoided = row.isVoided,
                    ),
                )
            }
        }
        return CustomerDetailUiState(isLoading = false, items = items, canPay = customer.duePaisa > 0)
    }

    companion object {
        /** Navigation argument: the customer to show. */
        const val ARG_CUSTOMER_ID = "customerId"
        private const val STOP_TIMEOUT_MS = 5_000L
    }
}
