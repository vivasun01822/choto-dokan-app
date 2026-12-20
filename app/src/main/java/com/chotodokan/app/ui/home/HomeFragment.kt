package com.chotodokan.app.ui.home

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
import com.chotodokan.app.R
import com.chotodokan.app.databinding.FragmentHomeBinding
import com.chotodokan.app.ui.common.appContainer
import com.chotodokan.app.ui.common.viewModelFactory
import kotlinx.coroutines.launch

/**
 * হোম (Milestone 8): the গত ৭ দিনের বিক্রি graph (A20), cards for আজকের বিক্রি, আজকের লাভ and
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
        binding.settingsButton.setOnClickListener {
            findNavController().navigate(R.id.action_home_to_settings)
        }
        binding.weekChart.onDaySelected = viewModel::onDaySelected

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.uiState.collect { state -> render(binding, state) }
            }
        }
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
        b.weekChart.setBars(chart.bars, chart.selected)
        b.weekChart.contentDescription = getString(R.string.home_week_graph_description, chart.description)
        b.weekDayTitle.text = chart.selectedTitle
        b.weekDayValue.text = chart.selectedSales
        b.weekTotalText.text = if (chart.isEmpty) {
            getString(R.string.home_week_empty)
        } else {
            getString(R.string.home_week_total, chart.weekTotal)
        }
    }
}
