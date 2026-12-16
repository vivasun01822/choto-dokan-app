package com.chotodokan.app.ui.invoice

import android.os.Bundle
import android.view.LayoutInflater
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
import com.chotodokan.app.databinding.FragmentInvoiceDetailBinding
import com.chotodokan.app.databinding.ItemInvoiceDetailLineBinding
import com.chotodokan.app.ui.common.appContainer
import com.chotodokan.app.ui.common.savedStateViewModelFactory
import com.chotodokan.app.ui.customer.PaymentViewModel
import kotlinx.coroutines.launch

/** ইনভয়েস বিস্তারিত: lines, totals, payments, the বাতিল details, "টাকা জমা" and "ইনভয়েস বাতিল করুন". */
class InvoiceDetailFragment : Fragment(R.layout.fragment_invoice_detail) {

    private val viewModel: InvoiceDetailViewModel by viewModels {
        savedStateViewModelFactory { handle ->
            InvoiceDetailViewModel(appContainer.invoiceRepository, appContainer.customerRepository, handle)
        }
    }

    private var binding: FragmentInvoiceDetailBinding? = null

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val b = FragmentInvoiceDetailBinding.bind(view)
        binding = b

        b.cancelButton.setOnClickListener {
            findNavController().navigate(
                R.id.action_invoice_detail_to_cancel,
                bundleOf(InvoiceCancelViewModel.ARG_INVOICE_ID to viewModel.invoiceId),
            )
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.uiState.collect(::render)
            }
        }
    }

    private fun render(state: InvoiceDetailUiState) {
        val b = binding ?: return
        val content = state.content
        b.messageText.isVisible = state.message != null
        state.message?.let { b.messageText.setText(it) }
        b.detailScroll.isVisible = content != null
        b.payButton.isVisible = content?.payCustomerId != null
        b.cancelButton.isVisible = content?.canCancel == true
        if (content == null) return

        b.numberText.text = getString(R.string.invoice_detail_number, content.numberText)
        b.cancelledBox.isVisible = content.isCancelled
        b.cancelledAtText.isVisible = content.cancelledAtText != null
        content.cancelledAtText?.let { b.cancelledAtText.text = getString(R.string.invoice_detail_cancelled_at, it) }
        b.cancelReasonText.isVisible = content.cancelReason != null
        content.cancelReason?.let { b.cancelReasonText.text = getString(R.string.invoice_detail_cancel_reason, it) }
        b.refundText.isVisible = content.refundText != null
        content.refundText?.let { b.refundText.text = getString(R.string.invoice_detail_refund, it) }

        b.dateText.text = getString(R.string.invoice_detail_date, content.dateText)
        b.customerText.text = getString(R.string.invoice_detail_customer, content.customerName)
        b.phoneText.isVisible = content.phoneText != null
        content.phoneText?.let { b.phoneText.text = getString(R.string.invoice_detail_phone, it) }

        renderLines(content.lines)

        b.subtotalText.text = row(R.string.summary_subtotal, content.subtotalText)
        b.discountText.text = row(R.string.summary_discount, content.discountText)
        b.totalText.text = row(R.string.summary_total, content.totalText)
        b.paidText.text = row(R.string.summary_paid, content.paidText)
        b.unpaidText.text = row(R.string.invoice_detail_unpaid_at_sale, content.unpaidAtSaleText)
        b.laterPaymentsText.isVisible = content.laterPaymentsText != null
        content.laterPaymentsText?.let { b.laterPaymentsText.text = row(R.string.invoice_detail_later_payments, it) }

        val payCustomerId = content.payCustomerId
        b.payButton.setOnClickListener {
            if (payCustomerId == null) return@setOnClickListener
            findNavController().navigate(
                R.id.action_global_payment,
                bundleOf(
                    PaymentViewModel.ARG_CUSTOMER_ID to payCustomerId,
                    PaymentViewModel.ARG_INVOICE_ID to viewModel.invoiceId,
                ),
            )
        }
    }

    private fun renderLines(lines: List<InvoiceLineRow>) {
        val container = binding?.linesContainer ?: return
        container.removeAllViews()
        val inflater = LayoutInflater.from(container.context)
        for (line in lines) {
            val lineBinding = ItemInvoiceDetailLineBinding.inflate(inflater, container, false)
            lineBinding.detailLineName.text = line.name
            lineBinding.detailLineQuantity.text =
                getString(R.string.invoice_detail_line_quantity, line.quantityText, line.unit, line.unitPriceText)
            lineBinding.detailLineTotal.text = line.lineTotalText
            container.addView(lineBinding.root)
        }
    }

    private fun row(labelRes: Int, amount: String) = getString(R.string.summary_row, getString(labelRes), amount)

    override fun onDestroyView() {
        binding = null
        super.onDestroyView()
    }
}
