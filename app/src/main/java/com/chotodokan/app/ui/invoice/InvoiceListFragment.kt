package com.chotodokan.app.ui.invoice

import android.app.DatePickerDialog
import android.os.Bundle
import android.view.View
import androidx.core.os.bundleOf
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import com.chotodokan.app.R
import com.chotodokan.app.databinding.FragmentInvoiceListBinding
import com.chotodokan.app.domain.invoice.InvoiceDateFilter
import com.chotodokan.app.domain.report.DayRange
import com.chotodokan.app.ui.common.appContainer
import com.chotodokan.app.ui.common.savedStateViewModelFactory
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId

/**
 * ইনভয়েস tab: the date filter chips (A21), the live count and sales total for the days shown,
 * invoice rows and "নতুন ইনভয়েস". Tapping তারিখ বাছুন asks for the first day and then the last.
 */
class InvoiceListFragment : Fragment(R.layout.fragment_invoice_list) {

    private val viewModel: InvoiceListViewModel by viewModels {
        savedStateViewModelFactory { handle -> InvoiceListViewModel(appContainer.invoiceRepository, handle) }
    }

    private var binding: FragmentInvoiceListBinding? = null

    /** True while [render] checks a chip, so that is not taken as the owner's tap. */
    private var renderingFilter = false

    /** The filter of the rows on screen, to go back to the top when another filter is picked. */
    private var shownFilter: InvoiceDateFilter? = null

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val b = FragmentInvoiceListBinding.bind(view)
        binding = b

        val adapter = InvoiceListAdapter(onClick = { row ->
            findNavController().navigate(
                R.id.action_global_invoice_detail,
                bundleOf(InvoiceDetailViewModel.ARG_INVOICE_ID to row.id),
            )
        })
        b.invoiceList.adapter = adapter

        b.filterGroup.setOnCheckedStateChangeListener { _, checkedIds ->
            if (renderingFilter) return@setOnCheckedStateChangeListener
            val filter = CHIPS.entries.firstOrNull { it.value == checkedIds.firstOrNull() }?.key
                ?: return@setOnCheckedStateChangeListener
            viewModel.onFilterSelected(filter)
            // তারিখ বাছুন goes straight on to the first day, then the last.
            if (filter == InvoiceDateFilter.CUSTOM) pickRange()
        }
        b.invoiceStartButton.setOnClickListener { pickStart(thenEnd = false) }
        b.invoiceEndButton.setOnClickListener { pickEnd() }
        b.showAllButton.setOnClickListener { viewModel.onFilterSelected(InvoiceDateFilter.ALL) }
        b.newInvoiceButton.setOnClickListener { findNavController().navigate(R.id.action_global_new_invoice) }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.uiState.collect { state -> render(b, adapter, state) }
            }
        }
    }

    private fun render(b: FragmentInvoiceListBinding, adapter: InvoiceListAdapter, state: InvoiceListUiState) {
        val chipId = CHIPS.getValue(state.filter)
        if (b.filterGroup.checkedChipId != chipId) {
            // A state from before the owner's tap must not switch the filter back.
            renderingFilter = true
            b.filterGroup.check(chipId)
            renderingFilter = false
        }
        showChip(b, chipId)

        b.customBox.isVisible = state.filter == InvoiceDateFilter.CUSTOM
        b.invoiceStartButton.text =
            getString(R.string.invoice_start_button, InvoiceListViewModel.dayText(state.customDays.start))
        b.invoiceEndButton.text =
            getString(R.string.invoice_end_button, InvoiceListViewModel.dayText(state.customDays.end))

        b.rangeText.text = rangeText(state.days)
        val summary = state.summary
        b.summaryText.text = summary?.let { getString(R.string.invoice_summary, it.countText, it.salesText) } ?: ""
        b.cancelledText.isVisible = summary?.cancelledText != null
        summary?.cancelledText?.let { b.cancelledText.text = getString(R.string.invoice_summary_cancelled, it) }

        val filterChanged = shownFilter != null && shownFilter != state.filter
        if (!state.isLoading) shownFilter = state.filter
        adapter.submitList(state.rows) {
            // A new filter starts from its newest invoice, not halfway down the old list.
            if (filterChanged) binding?.invoiceList?.scrollToPosition(0)
        }
        val empty = !state.isLoading && state.emptyMessage != null
        b.emptyBox.isVisible = empty
        b.emptyText.isVisible = empty
        state.emptyMessage?.let { b.emptyText.setText(it) }
        b.showAllButton.isVisible = state.showAllButton
        b.invoiceList.isVisible = state.rows.isNotEmpty()
    }

    /** Slides the chip row so the picked chip is fully in view (তারিখ বাছুন sits at the end). */
    private fun showChip(b: FragmentInvoiceListBinding, chipId: Int) {
        b.filterScroll.post {
            val scroll = binding?.filterScroll ?: return@post
            val chip = scroll.findViewById<View>(chipId) ?: return@post
            val visibleWidth = scroll.width - scroll.paddingStart - scroll.paddingEnd
            val target = when {
                chip.left < scroll.scrollX -> chip.left
                chip.right > scroll.scrollX + visibleWidth -> chip.right - visibleWidth
                else -> return@post
            }
            scroll.smoothScrollTo(target, 0)
        }
    }

    private fun rangeText(days: DayRange?): String = when {
        days == null -> getString(R.string.invoice_range_all)
        days.isSingleDay -> getString(R.string.invoice_range_one_day, InvoiceListViewModel.dayText(days.start))
        else -> getString(
            R.string.invoice_range_days,
            InvoiceListViewModel.dayText(days.start),
            InvoiceListViewModel.dayText(days.end),
        )
    }

    /** তারিখ বাছুন: the first day, then the last; backing out of either keeps what is shown. */
    private fun pickRange() = pickStart(thenEnd = true)

    private fun pickStart(thenEnd: Boolean) {
        pickDay(R.string.report_pick_start_title, viewModel.customDays().start, minDay = null) { day ->
            viewModel.onStartPicked(day)
            if (thenEnd) pickEnd()
        }
    }

    private fun pickEnd() {
        val custom = viewModel.customDays()
        pickDay(R.string.report_pick_end_title, custom.end, minDay = custom.start, onPicked = viewModel::onEndPicked)
    }

    /** The system date picker on [initial]; days after today, or before [minDay], cannot be picked. */
    private fun pickDay(title: Int, initial: LocalDate, minDay: LocalDate?, onPicked: (LocalDate) -> Unit) {
        if (!isAdded) return
        val dialog = DatePickerDialog(
            requireContext(),
            { _, year, month, dayOfMonth -> onPicked(LocalDate.of(year, month + 1, dayOfMonth)) },
            initial.year,
            initial.monthValue - 1,
            initial.dayOfMonth,
        )
        val zone = ZoneId.systemDefault()
        dialog.datePicker.maxDate = viewModel.today().plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli() - 1
        minDay?.let { dialog.datePicker.minDate = it.atStartOfDay(zone).toInstant().toEpochMilli() }
        dialog.setTitle(title)
        dialog.show()
    }

    override fun onDestroyView() {
        binding?.invoiceList?.adapter = null
        binding = null
        super.onDestroyView()
    }

    private companion object {
        /** Each filter's chip, in the order of the row. */
        val CHIPS = linkedMapOf(
            InvoiceDateFilter.TODAY to R.id.filterToday,
            InvoiceDateFilter.YESTERDAY to R.id.filterYesterday,
            InvoiceDateFilter.LAST_7_DAYS to R.id.filterWeek,
            InvoiceDateFilter.THIS_MONTH to R.id.filterMonth,
            InvoiceDateFilter.LAST_MONTH to R.id.filterLastMonth,
            InvoiceDateFilter.ALL to R.id.filterAll,
            InvoiceDateFilter.CUSTOM to R.id.filterCustom,
        )
    }
}
