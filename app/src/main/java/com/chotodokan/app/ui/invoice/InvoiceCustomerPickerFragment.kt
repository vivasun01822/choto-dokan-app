package com.chotodokan.app.ui.invoice

import android.os.Bundle
import android.view.View
import androidx.core.os.bundleOf
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import com.chotodokan.app.R
import com.chotodokan.app.databinding.FragmentPickListBinding
import com.chotodokan.app.ui.common.appContainer
import com.chotodokan.app.ui.common.savedStateViewModelFactory
import com.chotodokan.app.ui.customer.CustomerFormViewModel
import com.chotodokan.app.ui.customer.CustomerListAdapter
import com.chotodokan.app.ui.customer.CustomerListViewModel
import kotlinx.coroutines.launch

/**
 * কাস্টমার বাছাই for নতুন ইনভয়েস: active customers with their due and search (the same view model
 * and rows as the কাস্টমার tab), plus "সাধারণ ক্রেতা" and "নতুন কাস্টমার". A customer added here
 * appears in the list on return and is tapped like any other.
 */
class InvoiceCustomerPickerFragment : Fragment(R.layout.fragment_pick_list) {

    private val viewModel: CustomerListViewModel by viewModels {
        savedStateViewModelFactory { handle -> CustomerListViewModel(appContainer.customerRepository, handle) }
    }

    private var binding: FragmentPickListBinding? = null

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val b = FragmentPickListBinding.bind(view)
        binding = b
        b.pickHint.setText(R.string.pick_customer_hint)
        b.searchLayout.hint = getString(R.string.customer_search_hint)
        b.customerActions.isVisible = true

        val adapter = CustomerListAdapter(onClick = { row -> pick(row.id) })
        b.pickList.adapter = adapter
        b.searchInput.doAfterTextChanged { viewModel.onQueryChanged(it?.toString().orEmpty()) }
        b.walkInButton.setOnClickListener { pick(NewInvoiceViewModel.WALK_IN) }
        b.newCustomerButton.setOnClickListener {
            findNavController().navigate(
                R.id.action_global_customer_form,
                bundleOf(CustomerFormViewModel.ARG_CUSTOMER_ID to 0L),
            )
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.uiState.collect { state ->
                    adapter.submitList(state.rows)
                    b.emptyText.isVisible = !state.isLoading && state.emptyMessage != null
                    state.emptyMessage?.let { b.emptyText.setText(it) }
                    b.pickList.isVisible = state.rows.isNotEmpty()
                }
            }
        }
    }

    private fun pick(customerId: Long) {
        val navController = findNavController()
        navController.previousBackStackEntry?.savedStateHandle?.set(InvoicePicks.CUSTOMER, customerId)
        navController.popBackStack()
    }

    override fun onDestroyView() {
        binding?.pickList?.adapter = null
        binding = null
        super.onDestroyView()
    }
}
