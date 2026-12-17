package com.chotodokan.app.ui.report

import android.app.DatePickerDialog
import android.content.pm.ApplicationInfo
import android.os.Bundle
import android.util.Log
import android.view.View
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.chotodokan.app.R
import com.chotodokan.app.databinding.FragmentReportBinding
import com.chotodokan.app.domain.BanglaDigits
import com.chotodokan.app.domain.report.DayRange
import com.chotodokan.app.domain.report.ReportPeriod
import com.chotodokan.app.ui.common.appContainer
import com.chotodokan.app.ui.common.savedStateViewModelFactory
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId

/** রিপোর্ট (Milestone 8): period chips, date buttons for তারিখ বাছুন and the totals table. */
class ReportFragment : Fragment(R.layout.fragment_report) {

    private val viewModel: ReportViewModel by viewModels {
        savedStateViewModelFactory { handle -> ReportViewModel(appContainer.reportRepository, handle) }
    }

    private var binding: FragmentReportBinding? = null

    /** True while [render] checks a chip, so that is not taken as the owner's tap. */
    private var renderingPeriod = false

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val b = FragmentReportBinding.bind(view)
        binding = b

        b.periodGroup.setOnCheckedStateChangeListener { _, checkedIds ->
            if (renderingPeriod) return@setOnCheckedStateChangeListener
            when (checkedIds.firstOrNull()) {
                R.id.periodToday -> viewModel.onPeriodSelected(ReportPeriod.TODAY)
                R.id.periodMonth -> viewModel.onPeriodSelected(ReportPeriod.THIS_MONTH)
                R.id.periodCustom -> viewModel.onPeriodSelected(ReportPeriod.CUSTOM)
            }
        }
        b.startDateButton.setOnClickListener {
            pickDay(R.string.report_pick_start_title, viewModel.uiState.value.customDays.start, viewModel::onStartPicked)
        }
        b.endDateButton.setOnClickListener {
            pickDay(R.string.report_pick_end_title, viewModel.uiState.value.customDays.end, viewModel::onEndPicked)
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.uiState.collect { render(b, it) }
            }
        }
    }

    private fun render(b: FragmentReportBinding, state: ReportUiState) {
        val chipId = when (state.period) {
            ReportPeriod.TODAY -> R.id.periodToday
            ReportPeriod.THIS_MONTH -> R.id.periodMonth
            ReportPeriod.CUSTOM -> R.id.periodCustom
        }
        if (b.periodGroup.checkedChipId != chipId) {
            // A state from before the owner's tap must not switch the period back.
            renderingPeriod = true
            b.periodGroup.check(chipId)
            renderingPeriod = false
        }

        b.customBox.isVisible = state.period == ReportPeriod.CUSTOM
        b.startDateButton.text = getString(R.string.report_start_button, ReportViewModel.dayText(state.customDays.start))
        b.endDateButton.text = getString(R.string.report_end_button, ReportViewModel.dayText(state.customDays.end))
        b.periodText.text = periodText(state.days)

        val rows = state.rows
        when {
            state.errorMessage != null -> {
                b.statusText.setText(state.errorMessage)
                b.statusText.isVisible = true
                b.totalsTable.isVisible = false
            }
            rows == null -> {
                // Still loading the first numbers for these days.
                b.statusText.setText(R.string.report_loading)
                b.statusText.isVisible = true
                b.totalsTable.isVisible = false
            }
            else -> {
                b.statusText.setText(R.string.report_empty)
                b.statusText.isVisible = rows.isEmpty
                b.totalsTable.isVisible = true
                b.invoiceCountValue.text = getString(R.string.report_count_value, rows.invoiceCount)
                b.salesValue.text = rows.sales
                b.discountValue.text = rows.discount
                b.costValue.text = rows.cost
                b.profitLabel.setText(if (rows.isLoss) R.string.report_loss_label else R.string.report_profit_label)
                b.profitValue.text = rows.profit
                // A loss is said in words (লোকসান) and shown in red, never by colour alone.
                val profitColor = if (rows.isLoss) R.color.error_red else R.color.brand_primary
                b.profitValue.setTextColor(ContextCompat.getColor(requireContext(), profitColor))
                b.duesCreatedValue.text = rows.duesCreated
                b.duesCollectedValue.text = rows.duesCollected
                b.cancelledNote.isVisible = rows.cancelledCount != null
                rows.cancelledCount?.let {
                    b.cancelledNote.text = getString(R.string.report_cancelled_note, getString(R.string.report_count_value, it))
                }
                state.loadMillis?.let { logLoadTime(state, it) }
            }
        }
    }

    private fun periodText(days: DayRange): String =
        if (days.isSingleDay) {
            getString(R.string.report_one_day, ReportViewModel.dayText(days.start))
        } else {
            getString(R.string.report_day_range, ReportViewModel.dayText(days.start), ReportViewModel.dayText(days.end))
        }

    /** The system date picker on [initial]; days after today cannot be picked. */
    private fun pickDay(title: Int, initial: LocalDate, onPicked: (LocalDate) -> Unit) {
        val dialog = DatePickerDialog(
            requireContext(),
            { _, year, month, dayOfMonth -> onPicked(LocalDate.of(year, month + 1, dayOfMonth)) },
            initial.year,
            initial.monthValue - 1,
            initial.dayOfMonth,
        )
        val endOfToday = viewModel.today().plusDays(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli() - 1
        dialog.datePicker.maxDate = endOfToday
        dialog.setTitle(title)
        dialog.show()
    }

    /**
     * Debug builds only: one log line per loaded period, read by the emulator check that
     * 5,000 invoices load in under a second (docs/05-milestones.md, M8). Nothing about the
     * shop is logged, only the period, the invoice count and the time.
     */
    private fun logLoadTime(state: ReportUiState, millis: Long) {
        val debuggable = requireContext().applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
        if (!debuggable || millis == lastLoggedMillis && state.days == lastLoggedDays) return
        lastLoggedMillis = millis
        lastLoggedDays = state.days
        Log.i(LOG_TAG, "period=${state.period} days=${state.days.start}..${state.days.end} invoices=${state.rows?.invoiceCount?.let(BanglaDigits::toAscii)?.replace(",", "")} loadMs=$millis")
    }

    private var lastLoggedMillis: Long? = null
    private var lastLoggedDays: DayRange? = null

    override fun onDestroyView() {
        binding = null
        super.onDestroyView()
    }

    companion object {
        const val LOG_TAG = "ChotoDokanReport"
    }
}
