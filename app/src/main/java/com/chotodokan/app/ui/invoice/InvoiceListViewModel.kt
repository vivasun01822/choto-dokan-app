package com.chotodokan.app.ui.invoice

import androidx.annotation.StringRes
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chotodokan.app.R
import com.chotodokan.app.data.entity.InvoiceEntity
import com.chotodokan.app.data.entity.InvoiceStatus
import com.chotodokan.app.data.repository.InvoiceRepository
import com.chotodokan.app.domain.BanglaDates
import com.chotodokan.app.domain.BanglaDigits
import com.chotodokan.app.domain.invoice.InvoiceDateFilter
import com.chotodokan.app.domain.money.MoneyFormatter
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import java.time.ZoneId

/** One row of the ইনভয়েস list, ready to show. */
data class InvoiceRow(
    val id: Long,
    /** Invoice number with Bengali digits, for example "২০২৬-০০০১". */
    val numberText: String,
    val dateText: String,
    /** Name saved on the invoice (also for a customer archived since). */
    val customerName: String,
    val totalText: String,
    val isCancelled: Boolean,
)

data class InvoiceListUiState(
    val filter: InvoiceDateFilter,
    val isLoading: Boolean = true,
    val rows: List<InvoiceRow> = emptyList(),
    @StringRes val emptyMessage: Int? = null,
)

/**
 * ইনভয়েস tab (Milestone 5): invoices newest first, filtered by আজ / এই মাস / সব. The filter lives
 * in the [SavedStateHandle]. Cancelled invoices stay in the list, marked বাতিল (rule 3).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class InvoiceListViewModel(
    private val repository: InvoiceRepository,
    private val savedState: SavedStateHandle,
    private val clock: () -> Long = System::currentTimeMillis,
    private val zone: () -> ZoneId = ZoneId::systemDefault,
) : ViewModel() {

    val uiState: StateFlow<InvoiceListUiState> = savedState.getStateFlow(KEY_FILTER, DEFAULT_FILTER.name)
        .map { name -> InvoiceDateFilter.entries.firstOrNull { it.name == name } ?: DEFAULT_FILTER }
        .flatMapLatest { filter ->
            // The day and month are worked out each time the list is (re)opened.
            repository.observeInRange(filter.range(clock(), zone()))
                .map { invoices -> loadedState(filter, invoices) }
                .catch { emit(InvoiceListUiState(filter, isLoading = false, emptyMessage = R.string.error_list_failed)) }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), InvoiceListUiState(currentFilter()))

    fun onFilterSelected(filter: InvoiceDateFilter) {
        if (currentFilter() != filter) savedState[KEY_FILTER] = filter.name
    }

    private fun currentFilter(): InvoiceDateFilter =
        InvoiceDateFilter.entries.firstOrNull { it.name == savedState.get<String>(KEY_FILTER) } ?: DEFAULT_FILTER

    private fun loadedState(filter: InvoiceDateFilter, invoices: List<InvoiceEntity>): InvoiceListUiState {
        val zone = zone()
        val rows = invoices.map { it.toRow(zone) }
        val emptyMessage = when {
            rows.isNotEmpty() -> null
            filter == InvoiceDateFilter.TODAY -> R.string.invoice_list_empty_today
            filter == InvoiceDateFilter.THIS_MONTH -> R.string.invoice_list_empty_month
            else -> R.string.invoice_list_empty
        }
        return InvoiceListUiState(filter, isLoading = false, rows = rows, emptyMessage = emptyMessage)
    }

    private fun InvoiceEntity.toRow(zone: ZoneId) = InvoiceRow(
        id = id,
        numberText = BanglaDigits.toBangla(invoiceNumber),
        dateText = BanglaDates.date(invoiceDate, zone),
        customerName = customerNameSnapshot,
        totalText = MoneyFormatter.format(totalPaisa),
        isCancelled = status == InvoiceStatus.CANCELLED,
    )

    companion object {
        /** আজ: the list opens on today's sales. */
        val DEFAULT_FILTER = InvoiceDateFilter.TODAY
        private const val KEY_FILTER = "dateFilter"
        private const val STOP_TIMEOUT_MS = 5_000L
    }
}
