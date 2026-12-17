package com.chotodokan.app.ui.report

import androidx.annotation.StringRes
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chotodokan.app.R
import com.chotodokan.app.data.entity.ReportTotals
import com.chotodokan.app.data.repository.ReportRepository
import com.chotodokan.app.domain.BanglaDates
import com.chotodokan.app.domain.BanglaDigits
import com.chotodokan.app.domain.money.MoneyFormatter
import com.chotodokan.app.domain.report.DayRange
import com.chotodokan.app.domain.report.ReportPeriod
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import java.time.LocalDate
import java.time.ZoneId

/** The report's numbers, ready to show (Bengali digits, ৳). */
data class ReportRows(
    /** Number of active invoices, e.g. "১২" or "৫,০০১" (the screen adds "টি"). */
    val invoiceCount: String,
    val sales: String,
    val discount: String,
    val cost: String,
    /** Profit, or the loss as a positive amount when [isLoss]. */
    val profit: String,
    val isLoss: Boolean,
    val duesCreated: String,
    val duesCollected: String,
    /** Cancelled invoices in the period, e.g. "২", or null when there are none. */
    val cancelledCount: String?,
    /** No active invoice and no টাকা জমা in the period. */
    val isEmpty: Boolean,
)

data class ReportUiState(
    val period: ReportPeriod,
    /** The days the report covers. */
    val days: DayRange,
    /** The তারিখ বাছুন days (shown on its two buttons). */
    val customDays: DayRange,
    val isLoading: Boolean = true,
    /** Null until the first numbers for [days] have loaded. */
    val rows: ReportRows? = null,
    @StringRes val errorMessage: Int? = null,
    /** How long the numbers for [days] took to load, in milliseconds (debug log, M8 timing check). */
    val loadMillis: Long? = null,
)

/**
 * রিপোর্ট screen (Milestone 8): আজ / এই মাস / তারিখ বাছুন and the totals of active invoices
 * (A14). The chosen period and the picked days live in the [SavedStateHandle], so they survive
 * process death. Today and this month are worked out each time the screen is (re)opened.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ReportViewModel(
    private val repository: ReportRepository,
    private val savedState: SavedStateHandle,
    private val clock: () -> Long = System::currentTimeMillis,
    private val zone: () -> ZoneId = ZoneId::systemDefault,
    private val nanoTime: () -> Long = System::nanoTime,
) : ViewModel() {

    val uiState: StateFlow<ReportUiState> = combine(
        savedState.getStateFlow(KEY_PERIOD, DEFAULT_PERIOD.name),
        savedState.getStateFlow<Long?>(KEY_START, null),
        savedState.getStateFlow<Long?>(KEY_END, null),
    ) { periodName, _, _ -> periodFrom(periodName) }
        .flatMapLatest { period ->
            val zone = zone()
            val now = clock()
            val custom = customDays(now, zone)
            val days = when (period) {
                ReportPeriod.TODAY -> DayRange.today(now, zone)
                ReportPeriod.THIS_MONTH -> DayRange.thisMonth(now, zone)
                ReportPeriod.CUSTOM -> custom
            }
            val loading = ReportUiState(period, days, custom)
            val started = nanoTime()
            var firstLoad = true
            repository.observeTotals(days.millis(zone))
                .map { totals ->
                    val millis = if (firstLoad) (nanoTime() - started) / NANOS_PER_MILLI else null
                    firstLoad = false
                    loading.copy(isLoading = false, rows = totals.toRows(), loadMillis = millis)
                }
                .onStart { emit(loading) }
                .catch { emit(loading.copy(isLoading = false, errorMessage = R.string.report_load_failed)) }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), initialState())

    /** Today, the latest day the pickers offer. */
    fun today(): LocalDate = DayRange.dayOf(clock(), zone())

    fun onPeriodSelected(period: ReportPeriod) {
        // The period first, so no state in between shows the old period with new days.
        if (currentPeriod() != period) savedState[KEY_PERIOD] = period.name
        if (period == ReportPeriod.CUSTOM && savedState.get<Long>(KEY_START) == null) {
            saveCustom(DayRange.defaultCustom(clock(), zone()))
        }
    }

    /** A new start day; the end day moves along when the start passes it. */
    fun onStartPicked(day: LocalDate) {
        val days = customDays(clock(), zone()).withStart(day)
        onPeriodSelected(ReportPeriod.CUSTOM)
        saveCustom(days)
    }

    /** A new end day; the start day moves along when the end is before it. */
    fun onEndPicked(day: LocalDate) {
        val days = customDays(clock(), zone()).withEnd(day)
        onPeriodSelected(ReportPeriod.CUSTOM)
        saveCustom(days)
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

    private fun currentPeriod(): ReportPeriod = periodFrom(savedState.get<String>(KEY_PERIOD))

    private fun periodFrom(name: String?): ReportPeriod =
        ReportPeriod.entries.firstOrNull { it.name == name } ?: DEFAULT_PERIOD

    private fun initialState(): ReportUiState {
        val zone = zone()
        val now = clock()
        val period = currentPeriod()
        val custom = customDays(now, zone)
        val days = when (period) {
            ReportPeriod.TODAY -> DayRange.today(now, zone)
            ReportPeriod.THIS_MONTH -> DayRange.thisMonth(now, zone)
            ReportPeriod.CUSTOM -> custom
        }
        return ReportUiState(period, days, custom)
    }

    companion object {
        /** আজ: the report opens on today. */
        val DEFAULT_PERIOD = ReportPeriod.TODAY
        private const val KEY_PERIOD = "reportPeriod"
        private const val KEY_START = "reportStartEpochDay"
        private const val KEY_END = "reportEndEpochDay"
        private const val STOP_TIMEOUT_MS = 5_000L
        private const val NANOS_PER_MILLI = 1_000_000L

        /** Day text for the buttons and the heading, "১৭/১২/২০২৬". */
        fun dayText(day: LocalDate): String = BanglaDates.day(day)

        /** A count with Bengali digits and South Asian grouping: 5001 -> "৫,০০১". */
        fun countText(count: Int): String = BanglaDigits.toBangla(MoneyFormatter.groupSouthAsian(count.toString()))

        fun ReportTotals.toRows(): ReportRows {
            val profit = profitPaisa
            return ReportRows(
                invoiceCount = countText(invoiceCount),
                sales = MoneyFormatter.format(salesPaisa),
                discount = MoneyFormatter.format(discountPaisa),
                cost = MoneyFormatter.format(costPaisa),
                profit = MoneyFormatter.format(if (profit < 0) -profit else profit),
                isLoss = profit < 0,
                duesCreated = MoneyFormatter.format(duesCreatedPaisa),
                duesCollected = MoneyFormatter.format(duesCollectedPaisa),
                cancelledCount = if (cancelledCount > 0) countText(cancelledCount) else null,
                isEmpty = invoiceCount == 0 && duesCollectedPaisa == 0L,
            )
        }
    }
}
