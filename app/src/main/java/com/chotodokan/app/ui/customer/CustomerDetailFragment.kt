package com.chotodokan.app.ui.customer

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
import com.chotodokan.app.databinding.FragmentCustomerDetailBinding
import com.chotodokan.app.ui.common.appContainer
import com.chotodokan.app.ui.common.savedStateViewModelFactory
import com.chotodokan.app.ui.invoice.InvoiceDetailViewModel
import kotlinx.coroutines.launch

/** কাস্টমার বিস্তারিত: due, invoice and payment history (an invoice row opens it), "টাকা জমা" and "তথ্য বদলান". */
class CustomerDetailFragment : Fragment(R.layout.fragment_customer_detail) {

    private val viewModel: CustomerDetailViewModel by viewModels {
        savedStateViewModelFactory { handle ->
            CustomerDetailViewModel(appContainer.customerRepository, appContainer.invoiceRepository, handle)
        }
    }

    private var binding: FragmentCustomerDetailBinding? = null

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val b = FragmentCustomerDetailBinding.bind(view)
        binding = b
        val adapter = CustomerDetailAdapter(onInvoiceClick = { invoiceId ->
            findNavController().navigate(
                R.id.action_global_invoice_detail,
                bundleOf(InvoiceDetailViewModel.ARG_INVOICE_ID to invoiceId),
            )
        })
        b.detailList.adapter = adapter

        b.editButton.setOnClickListener {
            findNavController().navigate(
                R.id.action_global_customer_form,
                bundleOf(CustomerFormViewModel.ARG_CUSTOMER_ID to viewModel.customerId),
            )
        }
        b.payButton.setOnClickListener {
            findNavController().navigate(
                R.id.action_global_payment,
                bundleOf(PaymentViewModel.ARG_CUSTOMER_ID to viewModel.customerId),
            )
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.uiState.collect { state ->
                    adapter.submitList(state.items)
                    b.detailList.isVisible = state.items.isNotEmpty()
                    b.messageText.isVisible = state.message != null
                    state.message?.let { b.messageText.setText(it) }
                    val found = !state.isLoading && state.message == null
                    b.editButton.isVisible = found
                    b.payButton.isVisible = found && state.canPay
                }
            }
        }
    }

    override fun onDestroyView() {
        binding?.detailList?.adapter = null
        binding = null
        super.onDestroyView()
    }
}
