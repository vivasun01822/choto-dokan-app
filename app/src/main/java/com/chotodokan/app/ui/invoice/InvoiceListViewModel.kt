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
import com.chotodokan.app.domain.report.DayRange
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import java.time.LocalDate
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

/**
 * The totals line over the list: active invoices and their sales after discount (as on
 * রিপোর্ট, A14). Cancelled invoices stay in the list but are only counted apart.
 */
data class InvoiceListTotals(val activeCount: Int, val salesPaisa: Long, val cancelledCount: Int) {
    companion object {
        fun of(invoices: List<InvoiceEntity>): InvoiceListTotals {
            val active = invoices.filter { it.status == InvoiceStatus.ACTIVE }
            return InvoiceListTotals(active.size, active.sumOf { it.totalPaisa }, invoices.size - active.size)
        }
    }
}

/** The totals line as text: "৫" and "৳১২,৫০০"; [cancelledText] is null when none is cancelled. */
data class InvoiceSummary(val countText: String, val salesText: String, val cancelledText: String?)

data class InvoiceListUiState(
    val filter: InvoiceDateFilter,
    /** The days shown, both ends included; null for সব. */
    val days: DayRange?,
    /** The days তারিখ বাছুন uses, shown on its two buttons. */
    val customDays: DayRange,
    val isLoading: Boolean = true,
    val rows: List<InvoiceRow> = emptyList(),
    val summary: InvoiceSummary? = null,
    @StringRes val emptyMessage: Int? = null,
) {
    /** "সব ইনভয়েস দেখুন" under an empty list, when another filter could show something. */
    val showAllButton: Boolean get() = emptyMessage != null && filter != InvoiceDateFilter.ALL
}

/**
 * ইনভয়েস tab (Milestone 5, date filter A21): invoices newest first, for আজ / গতকাল / ৭ দিন /
 * এই মাস / গত মাস / সব / তারিখ বাছুন, with a live count and sales total for those days. The
 * filter and the picked days live in the [SavedStateHandle]. Cancelled invoices stay in the
 * list, marked বাতিল (rule 3), and are left out of the sales total.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class InvoiceListViewModel(
    private val repository: InvoiceRepository,
    private val savedState: SavedStateHandle,
    private val clock: () -> Long = System::currentTimeMillis,
    private val zone: () -> ZoneId = ZoneId::systemDefault,
) : ViewModel() {

    val uiState: StateFlow<InvoiceListUiState> = combine(
        savedState.getStateFlow(KEY_FILTER, DEFAULT_FILTER.name),
        savedState.getStateFlow<Long?>(KEY_START, null),
        savedState.getStateFlow<Long?>(KEY_END, null),
    ) { name, _, _ -> filterFrom(name) }
        .flatMapLatest { filter ->
            // The day and month are worked out each time the list is (re)opened.
            val zone = zone()
            val now = clock()
            val custom = customDays(now, zone)
            val days = filter.days(now, zone, custom)
            val base = InvoiceListUiState(filter, days, custom)
            repository.observeInRange(days?.millis(zone))
                .map { invoices -> loadedState(base, invoices, zone) }
                .catch { emit(base.copy(isLoading = false, emptyMessage = R.string.error_list_failed)) }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), initialState())

    /** Today, the latest day the pickers offer. */
    fun today(): LocalDate = DayRange.dayOf(clock(), zone())

    /** The days তারিখ বাছুন uses now (also before it is first picked). */
    fun customDays(): DayRange = customDays(clock(), zone())

    fun onFilterSelected(filter: InvoiceDateFilter) {
        if (filter == InvoiceDateFilter.CUSTOM && savedState.get<Long>(KEY_START) == null) {
            saveCustom(DayRange.defaultCustom(clock(), zone()))
        }
        if (currentFilter() != filter) savedState[KEY_FILTER] = filter.name
    }

    /** A new first day for তারিখ বাছুন; the last day moves along when the first passes it. */
    fun onStartPicked(day: LocalDate) {
        saveCustom(customDays().withStart(day))
        onFilterSelected(InvoiceDateFilter.CUSTOM)
    }

    /** A new last day for তারিখ বাছুন; the first day moves along when the last is before it. */
    fun onEndPicked(day: LocalDate) {
        saveCustom(customDays().withEnd(day))
        onFilterSelected(InvoiceDateFilter.CUSTOM)
    }

    private fun saveCustom(days: DayRange) {
        savedState[KEY_START] = days.start.toEpochDay()
        savedState[KEY_END] = days.end.toEpochDay()
    }

    private fun customDays(now: Long, zone: ZoneId): DayRange {
        val start = savedState.get<Long>(KEY_START)
        val end = savedState.get<Long>(KEY_END)
        if (start == null || end == null || start > end) return DayRange.defaultCustom(now, zone)
        return DayRange(LocalDate.ofEpochDay(start), LocalDate.ofEpochDay(end))
    }

    private fun currentFilter(): InvoiceDateFilter = filterFrom(savedState.get<String>(KEY_FILTER))

    private fun filterFrom(name: String?): InvoiceDateFilter =
        InvoiceDateFilter.entries.firstOrNull { it.name == name } ?: DEFAULT_FILTER

    private fun initialState(): InvoiceListUiState {
        val zone = zone()
        val now = clock()
        val filter = currentFilter()
        val custom = customDays(now, zone)
        return InvoiceListUiState(filter, filter.days(now, zone, custom), custom)
    }

    private fun loadedState(base: InvoiceListUiState, invoices: List<InvoiceEntity>, zone: ZoneId): InvoiceListUiState {
        val rows = invoices.map { it.toRow(zone) }
        val totals = InvoiceListTotals.of(invoices)
        val summary = InvoiceSummary(
            countText = countText(totals.activeCount),
            salesText = MoneyFormatter.format(totals.salesPaisa),
            cancelledText = totals.cancelledCount.takeIf { it > 0 }?.let(::countText),
        )
        val emptyMessage = when {
            rows.isNotEmpty() -> null
            base.filter == InvoiceDateFilter.TODAY -> R.string.invoice_list_empty_today
            base.filter == InvoiceDateFilter.THIS_MONTH -> R.string.invoice_list_empty_month
            base.filter == InvoiceDateFilter.ALL -> R.string.invoice_list_empty
            else -> R.string.invoice_list_empty_range
        }
        return base.copy(isLoading = false, rows = rows, summary = summary, emptyMessage = emptyMessage)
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
        private const val KEY_START = "invoiceStartEpochDay"
        private const val KEY_END = "invoiceEndEpochDay"
        private const val STOP_TIMEOUT_MS = 5_000L

        /** A count with Bengali digits and South Asian grouping: 1234 -> "১,২৩৪". */
        fun countText(count: Int): String = BanglaDigits.toBangla(MoneyFormatter.groupSouthAsian(count.toString()))

        /** "২১/১২/২০২৬". */
        fun dayText(day: LocalDate): String = BanglaDates.day(day)
    }
}
