package com.chotodokan.app.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chotodokan.app.data.repository.CustomerRepository
import com.chotodokan.app.data.repository.ReportRepository
import com.chotodokan.app.domain.money.MoneyFormatter
import com.chotodokan.app.domain.report.ChartBar
import com.chotodokan.app.domain.report.ChartPeriod
import com.chotodokan.app.domain.report.DayRange
import com.chotodokan.app.domain.report.SalesChart
import com.chotodokan.app.ui.report.ReportViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import java.time.LocalDate
import java.time.ZoneId

/** One bar of the home graph. */
data class GraphBar(
    /** "আজ", the day of the month ("১৯") or a month's short name ("ডিসে"). */
    val label: String,
    val salesPaisa: Long,
)

/** The home graph (A20): a period's sales, a bar a day (or week, or month), and the bar picked on it. */
data class HomeChart(
    val period: ChartPeriod = ChartPeriod.WEEK,
    /** The days shown; for তারিখ বাছুন also the two date buttons. */
    val days: DayRange? = null,
    /** Oldest first. */
    val bars: List<GraphBar> = emptyList(),
    /** Index of the picked bar; the newest until the owner taps another. */
    val selected: Int = 0,
    /** What the picked bar covers: "আজ, ২০ ডিসেম্বর", "১৪ – ২০ ডিসেম্বর", "ডিসেম্বর ২০২৬". */
    val selectedTitle: String = "",
    /** The picked bar's sales, "৳১,২৫০". */
    val selectedSales: String = "",
    /** The whole period's sales, "৳৫,৬০০". */
    val total: String = "",
    /** The period in words, for তারিখ বাছুন: "১ – ২০ ডিসেম্বর". */
    val rangeTitle: String = "",
    /** No sale in the whole period. */
    val isEmpty: Boolean = true,
    /** What TalkBack reads for the graph: every bar and its sales. */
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
    /** বিক্রির গ্রাফ (A20). */
    val chart: HomeChart = HomeChart(),
    /** The period the owner picked; [chart] can still show the one before for a moment while loading. */
    val chartPeriod: ChartPeriod = ChartPeriod.WEEK,
)

/**
 * হোম dashboard (Milestone 8): আজকের বিক্রি, আজকের লাভ and মোট বাকি, and above them the sales
 * graph (A20) for ৭ দিন, এই মাস or তারিখ বাছুন. Today is worked out each time the screen is
 * (re)opened; the numbers update live while it is open. The period and the picked dates are
 * kept while the app runs (also across a rotation).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModel(
    private val reportRepository: ReportRepository,
    private val customerRepository: CustomerRepository,
    private val clock: () -> Long = System::currentTimeMillis,
    private val zone: () -> ZoneId = ZoneId::systemDefault,
) : ViewModel() {

    private val period = MutableStateFlow(ChartPeriod.WEEK)
    private val customDays = MutableStateFlow(DayRange.defaultCustom(clock(), zone()))

    /** The picked bar; null means the newest. */
    private val selected = MutableStateFlow<Int?>(null)

    private data class Loaded(val period: ChartPeriod, val days: DayRange, val bars: List<ChartBar>)

    val uiState: StateFlow<HomeUiState> = flow { emit(DayRange.dayOf(clock(), zone())) }
        .flatMapLatest { today ->
            val zoneNow = zone()
            val chartFlow = combine(period, customDays) { p, custom -> p to SalesChart.days(p, today, custom) }
                .flatMapLatest { (p, days) ->
                    reportRepository.observeSales(days.millis(zoneNow))
                        .map { sales -> Loaded(p, days, SalesChart.group(sales, days, zoneNow)) }
                }
            combine(
                reportRepository.observeTotals(DayRange(today, today).millis(zoneNow)),
                customerRepository.observeTotalDue(),
                chartFlow,
                selected,
                period,
            ) { totals, due, loaded, picked, requested ->
                val profit = totals.profitPaisa
                HomeUiState(
                    isLoading = false,
                    todaySales = MoneyFormatter.format(totals.salesPaisa),
                    todayProfit = MoneyFormatter.format(if (profit < 0) -profit else profit),
                    isLoss = profit < 0,
                    todayInvoiceCount = ReportViewModel.countText(totals.invoiceCount),
                    totalDue = MoneyFormatter.format(due),
                    chart = chart(loaded.period, loaded.days, loaded.bars, today, picked),
                    chartPeriod = requested,
                )
            }
        }
        .catch { emit(HomeUiState(isLoading = false, failed = true)) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), HomeUiState())

    /** ৭ দিন, এই মাস or তারিখ বাছুন. The newest bar is picked again. */
    fun onPeriodSelected(newPeriod: ChartPeriod) {
        if (period.value == newPeriod) return
        selected.value = null
        period.value = newPeriod
    }

    /** তারিখ বাছুন's first day; the last day moves along when it would be before it. */
    fun onStartPicked(day: LocalDate) {
        selected.value = null
        customDays.value = customDays.value.withStart(day)
    }

    /** তারিখ বাছুন's last day; the first day moves along when it would be after it. */
    fun onEndPicked(day: LocalDate) {
        selected.value = null
        customDays.value = customDays.value.withEnd(day)
    }

    /** The owner tapped a bar on the graph. */
    fun onBarSelected(index: Int) {
        selected.value = index
    }

    /** Today, for the date pickers (no day after it can be picked). */
    fun today(): LocalDate = DayRange.dayOf(clock(), zone())

    /** The picked dates, for the date pickers. */
    fun customDays(): DayRange = customDays.value

    companion object {
        private const val STOP_TIMEOUT_MS = 5_000L

        fun chart(period: ChartPeriod, days: DayRange, bars: List<ChartBar>, today: LocalDate, picked: Int?): HomeChart {
            val step = SalesChart.step(days)
            val index = (picked ?: bars.lastIndex).coerceIn(0, bars.lastIndex)
            val bar = bars[index]
            return HomeChart(
                period = period,
                days = days,
                bars = bars.map { GraphBar(SalesChart.barLabel(it, step, today), it.salesPaisa) },
                selected = index,
                selectedTitle = SalesChart.barTitle(bar, today),
                selectedSales = MoneyFormatter.format(bar.salesPaisa),
                total = MoneyFormatter.format(bars.sumOf { it.salesPaisa }),
                rangeTitle = SalesChart.rangeTitle(days.start, days.end, today),
                isEmpty = bars.all { it.salesPaisa == 0L },
                description = bars.joinToString("; ") {
                    "${SalesChart.barTitle(it, today)}: ${MoneyFormatter.format(it.salesPaisa)}"
                },
            )
        }
    }
}
