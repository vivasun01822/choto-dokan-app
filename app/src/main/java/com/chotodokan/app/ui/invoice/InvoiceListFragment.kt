package com.chotodokan.app.ui.invoice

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
import com.chotodokan.app.ui.common.appContainer
import com.chotodokan.app.ui.common.savedStateViewModelFactory
import kotlinx.coroutines.launch

/** ইনভয়েস tab: আজ / এই মাস / সব, invoice rows and "নতুন ইনভয়েস". */
class InvoiceListFragment : Fragment(R.layout.fragment_invoice_list) {

    private val viewModel: InvoiceListViewModel by viewModels {
        savedStateViewModelFactory { handle -> InvoiceListViewModel(appContainer.invoiceRepository, handle) }
    }

    private var binding: FragmentInvoiceListBinding? = null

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
            when (checkedIds.firstOrNull()) {
                R.id.filterToday -> viewModel.onFilterSelected(InvoiceDateFilter.TODAY)
                R.id.filterMonth -> viewModel.onFilterSelected(InvoiceDateFilter.THIS_MONTH)
                R.id.filterAll -> viewModel.onFilterSelected(InvoiceDateFilter.ALL)
            }
        }
        b.newInvoiceButton.setOnClickListener { findNavController().navigate(R.id.action_global_new_invoice) }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.uiState.collect { state ->
                    val chipId = when (state.filter) {
                        InvoiceDateFilter.TODAY -> R.id.filterToday
                        InvoiceDateFilter.THIS_MONTH -> R.id.filterMonth
                        InvoiceDateFilter.ALL -> R.id.filterAll
                    }
                    if (b.filterGroup.checkedChipId != chipId) b.filterGroup.check(chipId)
                    adapter.submitList(state.rows)
                    b.emptyText.isVisible = !state.isLoading && state.emptyMessage != null
                    state.emptyMessage?.let { b.emptyText.setText(it) }
                    b.invoiceList.isVisible = state.rows.isNotEmpty()
                }
            }
        }
    }

    override fun onDestroyView() {
        binding?.invoiceList?.adapter = null
        binding = null
        super.onDestroyView()
    }
}
