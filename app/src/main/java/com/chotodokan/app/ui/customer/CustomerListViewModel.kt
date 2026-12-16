package com.chotodokan.app.ui.customer

import androidx.annotation.StringRes
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chotodokan.app.R
import com.chotodokan.app.data.entity.CustomerWithDue
import com.chotodokan.app.data.repository.CustomerRepository
import com.chotodokan.app.domain.BanglaDigits
import com.chotodokan.app.domain.customer.DueStatus
import com.chotodokan.app.domain.money.MoneyFormatter
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlin.math.absoluteValue

/** One row of the customer list, ready to show. */
data class CustomerRow(
    val id: Long,
    val name: String,
    /** Phone with Bengali digits, or null. */
    val phoneText: String?,
    val dueStatus: DueStatus,
    /** The due without its sign, for example "৳১,২৫০" ([dueStatus] says which way it goes). */
    val dueAmountText: String,
)

data class CustomerListUiState(
    val archived: Boolean,
    val isLoading: Boolean = true,
    val query: String = "",
    val rows: List<CustomerRow> = emptyList(),
    /** Shown instead of the list when it is empty or could not be read. */
    @StringRes val emptyMessage: Int? = null,
)

/**
 * কাস্টমার tab (and the "সরানো কাস্টমার" list when archived), each customer with their
 * current due (Milestone 4). Search text lives in the [SavedStateHandle].
 */
@OptIn(ExperimentalCoroutinesApi::class)
class CustomerListViewModel(
    private val repository: CustomerRepository,
    private val savedState: SavedStateHandle,
) : ViewModel() {

    private val archived: Boolean = savedState[ARG_ARCHIVED] ?: false

    val uiState: StateFlow<CustomerListUiState> = savedState.getStateFlow(KEY_QUERY, "")
        .flatMapLatest { query ->
            val customers = if (archived) repository.observeArchivedWithDue() else repository.observeActiveWithDue(query)
            customers
                .map { list -> loadedState(query, list) }
                .catch { emit(CustomerListUiState(archived, isLoading = false, query = query, emptyMessage = R.string.error_list_failed)) }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), CustomerListUiState(archived))

    fun onQueryChanged(text: String) {
        if (savedState.get<String>(KEY_QUERY) != text) savedState[KEY_QUERY] = text
    }

    private fun loadedState(query: String, customers: List<CustomerWithDue>): CustomerListUiState {
        val rows = customers.map { it.toRow() }
        val emptyMessage = when {
            rows.isNotEmpty() -> null
            archived -> R.string.customer_archived_empty
            query.isNotBlank() -> R.string.customer_list_no_match
            else -> R.string.customer_list_empty
        }
        return CustomerListUiState(archived, isLoading = false, query = query, rows = rows, emptyMessage = emptyMessage)
    }

    companion object {
        /** Navigation argument: show archived customers instead of active ones. */
        const val ARG_ARCHIVED = "archived"
        private const val KEY_QUERY = "query"
        private const val STOP_TIMEOUT_MS = 5_000L
    }
}

internal fun CustomerWithDue.toRow() = CustomerRow(
    id = customer.id,
    name = customer.name,
    phoneText = customer.phone?.let(BanglaDigits::toBangla),
    dueStatus = DueStatus.of(duePaisa),
    dueAmountText = MoneyFormatter.format(duePaisa.absoluteValue),
)
