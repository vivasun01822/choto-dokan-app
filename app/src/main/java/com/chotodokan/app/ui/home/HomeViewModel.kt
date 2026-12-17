package com.chotodokan.app.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chotodokan.app.data.repository.CustomerRepository
import com.chotodokan.app.data.repository.ReportRepository
import com.chotodokan.app.domain.money.MoneyFormatter
import com.chotodokan.app.domain.report.DayRange
import com.chotodokan.app.ui.report.ReportViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import java.time.ZoneId

data class HomeUiState(
    val isLoading: Boolean = true,
    val failed: Boolean = false,
    /** আজকের বিক্রি, e.g. "৳১,২৫০". */
    val todaySales: String = "",
    /** আজকের লাভ, or the loss as a positive amount when [isLoss]. */
    val todayProfit: String = "",
    val isLoss: Boolean = false,
    /** Today's active invoices, e.g. "৩". */
    val todayInvoiceCount: String = "",
    /** মোট বাকি: what customers owe (dues above zero only, A14). */
    val totalDue: String = "",
)

/**
 * হোম dashboard (Milestone 8): আজকের বিক্রি, আজকের লাভ and মোট বাকি. Today is worked out each
 * time the screen is (re)opened; the numbers update live while it is open.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModel(
    private val reportRepository: ReportRepository,
    private val customerRepository: CustomerRepository,
    private val clock: () -> Long = System::currentTimeMillis,
    private val zone: () -> ZoneId = ZoneId::systemDefault,
) : ViewModel() {

    val uiState: StateFlow<HomeUiState> = flow { emit(DayRange.today(clock(), zone()).millis(zone())) }
        .flatMapLatest { today ->
            combine(reportRepository.observeTotals(today), customerRepository.observeTotalDue()) { totals, due ->
                val profit = totals.profitPaisa
                HomeUiState(
                    isLoading = false,
                    todaySales = MoneyFormatter.format(totals.salesPaisa),
                    todayProfit = MoneyFormatter.format(if (profit < 0) -profit else profit),
                    isLoss = profit < 0,
                    todayInvoiceCount = ReportViewModel.countText(totals.invoiceCount),
                    totalDue = MoneyFormatter.format(due),
                )
            }
        }
        .catch { emit(HomeUiState(isLoading = false, failed = true)) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), HomeUiState())

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}
