package com.chotodokan.app.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chotodokan.app.data.repository.CustomerRepository
import com.chotodokan.app.data.repository.ReportRepository
import com.chotodokan.app.domain.money.MoneyFormatter
import com.chotodokan.app.domain.report.DayRange
import com.chotodokan.app.domain.report.DaySales
import com.chotodokan.app.domain.report.WeekSales
import com.chotodokan.app.ui.report.ReportViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import java.time.LocalDate
import java.time.ZoneId

/** One bar of the home graph. */
data class WeekBar(
    /** "আজ" or the day of the month, "১৯". */
    val label: String,
    val salesPaisa: Long,
    val isToday: Boolean,
)

/** The home graph: this week's sales a day at a time, and the day picked on it (A20). */
data class WeekChart(
    /** Seven bars, oldest day first, today last. */
    val bars: List<WeekBar> = emptyList(),
    /** Index of the picked bar; today until the owner taps another day. */
    val selected: Int = WeekSales.DAYS - 1,
    /** "আজ, ২০ ডিসেম্বর" or "১৯ ডিসেম্বর, শনিবার". */
    val selectedTitle: String = "",
    /** That day's sales, "৳১,২৫০". */
    val selectedSales: String = "",
    /** The seven days together, "৳৫,৬০০". */
    val weekTotal: String = "",
    /** No sale on any of the seven days. */
    val isEmpty: Boolean = true,
    /** What TalkBack reads for the graph: every day and its sales. */
    val description: String = "",
)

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
    /** গত ৭ দিনের বিক্রি (A20). */
    val chart: WeekChart = WeekChart(),
)

/**
 * হোম dashboard (Milestone 8): আজকের বিক্রি, আজকের লাভ and মোট বাকি, and above them a graph of
 * the last seven days' sales (A20). Today is worked out each time the screen is (re)opened; the
 * numbers update live while it is open.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModel(
    private val reportRepository: ReportRepository,
    private val customerRepository: CustomerRepository,
    private val clock: () -> Long = System::currentTimeMillis,
    private val zone: () -> ZoneId = ZoneId::systemDefault,
) : ViewModel() {

    private val selectedDay = MutableStateFlow(WeekSales.DAYS - 1)

    val uiState: StateFlow<HomeUiState> = flow { emit(DayRange.dayOf(clock(), zone())) }
        .flatMapLatest { today ->
            val zoneNow = zone()
            combine(
                reportRepository.observeTotals(DayRange(today, today).millis(zoneNow)),
                customerRepository.observeTotalDue(),
                reportRepository.observeSales(WeekSales.range(today, zoneNow)),
                selectedDay,
            ) { totals, due, sales, selected ->
                val profit = totals.profitPaisa
                HomeUiState(
                    isLoading = false,
                    todaySales = MoneyFormatter.format(totals.salesPaisa),
                    todayProfit = MoneyFormatter.format(if (profit < 0) -profit else profit),
                    isLoss = profit < 0,
                    todayInvoiceCount = ReportViewModel.countText(totals.invoiceCount),
                    totalDue = MoneyFormatter.format(due),
                    chart = chart(WeekSales.group(sales, today, zoneNow), today, selected),
                )
            }
        }
        .catch { emit(HomeUiState(isLoading = false, failed = true)) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), HomeUiState())

    /** The owner tapped a day on the graph. */
    fun onDaySelected(index: Int) {
        if (index in 0 until WeekSales.DAYS) selectedDay.value = index
    }

    companion object {
        private const val STOP_TIMEOUT_MS = 5_000L

        fun chart(days: List<DaySales>, today: LocalDate, selected: Int): WeekChart {
            val index = selected.coerceIn(0, days.lastIndex)
            val picked = days[index]
            return WeekChart(
                bars = days.map { WeekBar(WeekSales.barLabel(it.day, today), it.salesPaisa, it.day == today) },
                selected = index,
                selectedTitle = WeekSales.dayTitle(picked.day, today),
                selectedSales = MoneyFormatter.format(picked.salesPaisa),
                weekTotal = MoneyFormatter.format(days.sumOf { it.salesPaisa }),
                isEmpty = days.all { it.salesPaisa == 0L },
                description = days.joinToString("; ") {
                    "${WeekSales.dayTitle(it.day, today)}: ${MoneyFormatter.format(it.salesPaisa)}"
                },
            )
        }
    }
}
