package com.chotodokan.app.ui.customer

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
import com.chotodokan.app.databinding.FragmentCustomerListBinding
import com.chotodokan.app.ui.common.appContainer
import com.chotodokan.app.ui.common.savedStateViewModelFactory
import kotlinx.coroutines.launch

/**
 * কাস্টমার tab: search, customers with their due, and "নতুন কাস্টমার". Opened with
 * `archived = true`, it lists customers removed from the list so they can be seen or brought back.
 */
class CustomerListFragment : Fragment(R.layout.fragment_customer_list) {

    private val viewModel: CustomerListViewModel by viewModels {
        savedStateViewModelFactory { handle -> CustomerListViewModel(appContainer.customerRepository, handle) }
    }

    private var binding: FragmentCustomerListBinding? = null

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val b = FragmentCustomerListBinding.bind(view)
        binding = b
        val archived = arguments?.getBoolean(CustomerListViewModel.ARG_ARCHIVED) ?: false

        val adapter = CustomerListAdapter(onClick = { row -> openDetail(row.id) })
        b.customerList.adapter = adapter

        b.searchLayout.isVisible = !archived
        b.archivedHint.isVisible = archived
        b.showArchivedButton.isVisible = !archived
        b.newCustomerButton.isVisible = !archived

        b.searchInput.doAfterTextChanged { viewModel.onQueryChanged(it?.toString().orEmpty()) }
        b.newCustomerButton.setOnClickListener {
            findNavController().navigate(
                R.id.action_global_customer_form,
                bundleOf(CustomerFormViewModel.ARG_CUSTOMER_ID to NEW_CUSTOMER),
            )
        }
        b.showArchivedButton.setOnClickListener {
            findNavController().navigate(R.id.action_customers_to_archived)
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.uiState.collect { state ->
                    adapter.submitList(state.rows)
                    b.emptyText.isVisible = !state.isLoading && state.emptyMessage != null
                    state.emptyMessage?.let { b.emptyText.setText(it) }
                    b.customerList.isVisible = state.rows.isNotEmpty()
                }
            }
        }
    }

    private fun openDetail(customerId: Long) {
        findNavController().navigate(
            R.id.action_global_customer_detail,
            bundleOf(CustomerDetailViewModel.ARG_CUSTOMER_ID to customerId),
        )
    }

    override fun onDestroyView() {
        binding?.customerList?.adapter = null
        binding = null
        super.onDestroyView()
    }

    private companion object {
        const val NEW_CUSTOMER = 0L
    }
}
