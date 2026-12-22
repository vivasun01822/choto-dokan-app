package com.chotodokan.app.ui.home

import android.app.DatePickerDialog
import android.os.Bundle
import android.view.View
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import com.chotodokan.app.MainActivity
import com.chotodokan.app.R
import com.chotodokan.app.databinding.FragmentHomeBinding
import com.chotodokan.app.domain.report.ChartPeriod
import com.chotodokan.app.ui.common.appContainer
import com.chotodokan.app.ui.common.viewModelFactory
import com.chotodokan.app.ui.report.ReportViewModel
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId

/**
 * হোম (Milestone 8): the বিক্রির গ্রাফ (A20: ৭ দিন, এই মাস or তারিখ বাছুন), cards for আজকের বিক্রি, আজকের লাভ and
 * মোট বাকি, then the big buttons নতুন ইনভয়েস, রিপোর্ট, হিসাব (M9), ব্যাকআপ (M10) and সেটিংস.
 */
class HomeFragment : Fragment(R.layout.fragment_home) {

    private val viewModel: HomeViewModel by viewModels {
        viewModelFactory { HomeViewModel(appContainer.reportRepository, appContainer.customerRepository) }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val binding = FragmentHomeBinding.bind(view)
        binding.newInvoiceButton.setOnClickListener {
            findNavController().navigate(R.id.action_global_new_invoice)
        }
        binding.reportButton.setOnClickListener {
            findNavController().navigate(R.id.action_home_to_report)
        }
        binding.calculatorButton.setOnClickListener {
            findNavController().navigate(R.id.action_home_to_calculator)
        }
        binding.backupButton.setOnClickListener {
            findNavController().navigate(R.id.action_home_to_backup)
        }
        // সেটিংস is a bottom tab since A22; the tile opens that tab, as tapping it would.
        binding.settingsButton.setOnClickListener {
            (activity as? MainActivity)?.openTab(R.id.settingsFragment)
        }
        binding.chartView.onBarSelected = viewModel::onBarSelected
        binding.chartPeriodGroup.setOnCheckedStateChangeListener { _, checked ->
            when (checked.firstOrNull()) {
                R.id.chartWeek -> viewModel.onPeriodSelected(ChartPeriod.WEEK)
                R.id.chartMonth -> viewModel.onPeriodSelected(ChartPeriod.MONTH)
                R.id.chartCustom -> viewModel.onPeriodSelected(ChartPeriod.CUSTOM)
            }
        }
        binding.chartStartButton.setOnClickListener {
            pickDay(R.string.report_pick_start_title, viewModel.customDays().start, viewModel::onStartPicked)
        }
        binding.chartEndButton.setOnClickListener {
            pickDay(R.string.report_pick_end_title, viewModel.customDays().end, viewModel::onEndPicked)
        }

        // The date buttons say their days from the start, before the numbers have loaded.
        showCustomDays(binding)

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.uiState.collect { state -> render(binding, state) }
            }
        }
    }

    /** The system date picker on [initial]; days after today cannot be picked (as on রিপোর্ট). */
    private fun pickDay(title: Int, initial: LocalDate, onPicked: (LocalDate) -> Unit) {
        val dialog = DatePickerDialog(
            requireContext(),
            { _, year, month, dayOfMonth -> onPicked(LocalDate.of(year, month + 1, dayOfMonth)) },
            initial.year,
            initial.monthValue - 1,
            initial.dayOfMonth,
        )
        dialog.datePicker.maxDate =
            viewModel.today().plusDays(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli() - 1
        dialog.setTitle(title)
        dialog.show()
    }

    private fun showCustomDays(b: FragmentHomeBinding) {
        val custom = viewModel.customDays()
        b.chartStartButton.text = getString(R.string.report_start_button, ReportViewModel.dayText(custom.start))
        b.chartEndButton.text = getString(R.string.report_end_button, ReportViewModel.dayText(custom.end))
    }

    private fun render(b: FragmentHomeBinding, state: HomeUiState) {
        b.statusText.isVisible = state.isLoading || state.failed
        b.statusText.setText(if (state.failed) R.string.home_load_failed else R.string.home_loading)
        b.cards.isVisible = !state.isLoading && !state.failed
        if (state.isLoading || state.failed) return

        b.todaySalesValue.text = state.todaySales
        b.todayInvoicesText.text = getString(
            R.string.home_today_invoices,
            getString(R.string.report_count_value, state.todayInvoiceCount),
        )
        b.todayProfitLabel.setText(if (state.isLoss) R.string.home_today_loss_label else R.string.home_today_profit_label)
        b.todayProfitValue.text = state.todayProfit
        // A loss is said in words (লোকসান) and shown in red, never by colour alone.
        val profitColor = if (state.isLoss) R.color.error_red else R.color.brand_primary
        b.todayProfitValue.setTextColor(ContextCompat.getColor(requireContext(), profitColor))
        b.totalDueValue.text = state.totalDue

        val chart = state.chart
        // The chips follow the picked period, never a graph still loading for the one before.
        val chipId = when (state.chartPeriod) {
            ChartPeriod.WEEK -> R.id.chartWeek
            ChartPeriod.MONTH -> R.id.chartMonth
            ChartPeriod.CUSTOM -> R.id.chartCustom
        }
        if (b.chartPeriodGroup.checkedChipId != chipId) b.chartPeriodGroup.check(chipId)
        b.chartCustomBox.isVisible = state.chartPeriod == ChartPeriod.CUSTOM
        showCustomDays(b)
        b.chartView.setBars(chart.bars, chart.selected)
        b.chartView.contentDescription = getString(R.string.home_chart_description, chart.description)
        b.chartBarTitle.text = chart.selectedTitle
        b.chartBarValue.text = chart.selectedSales
        b.chartTotalText.text = when {
            chart.isEmpty -> getString(R.string.home_chart_empty)
            chart.period == ChartPeriod.WEEK -> getString(R.string.home_chart_total_week, chart.total)
            chart.period == ChartPeriod.MONTH -> getString(R.string.home_chart_total_month, chart.total)
            else -> getString(R.string.home_chart_total_custom, chart.rangeTitle, chart.total)
        }
    }
}
