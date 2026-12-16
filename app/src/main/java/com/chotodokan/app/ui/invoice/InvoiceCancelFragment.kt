package com.chotodokan.app.ui.invoice

import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import com.chotodokan.app.R
import com.chotodokan.app.databinding.FragmentInvoiceCancelBinding
import com.chotodokan.app.domain.invoice.CancelReasonError
import com.chotodokan.app.ui.common.appContainer
import com.chotodokan.app.ui.common.savedStateViewModelFactory
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.launch

/** ইনভয়েস বাতিল: what goes back to the customer, a required reason, and a confirmation. */
class InvoiceCancelFragment : Fragment(R.layout.fragment_invoice_cancel) {

    private val viewModel: InvoiceCancelViewModel by viewModels {
        savedStateViewModelFactory { handle -> InvoiceCancelViewModel(appContainer.invoiceRepository, handle) }
    }

    private var binding: FragmentInvoiceCancelBinding? = null

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val b = FragmentInvoiceCancelBinding.bind(view)
        binding = b

        b.reasonInput.doAfterTextChanged { viewModel.onReasonEdited() }
        b.cancelButton.setOnClickListener { viewModel.onCancelClicked(b.reasonInput.text?.toString().orEmpty()) }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { viewModel.uiState.collect(::render) }
                launch { viewModel.events.collect(::handle) }
            }
        }
    }

    private fun render(state: InvoiceCancelUiState) {
        val b = binding ?: return
        b.contentBox.isVisible = !state.isLoading
        b.cancelHeading.text = getString(R.string.cancel_heading, state.numberText)
        b.cancelTotal.text = getString(R.string.summary_row, getString(R.string.summary_total), state.totalText)
        b.refundText.text = state.refundText?.let { getString(R.string.cancel_refund, it) } ?: getString(R.string.cancel_no_refund)
        b.reasonLayout.error = when (state.reasonError) {
            CancelReasonError.EMPTY -> getString(R.string.cancel_reason_empty)
            CancelReasonError.TOO_LONG -> getString(R.string.cancel_reason_too_long)
            null -> null
        }
        b.cancelButton.isEnabled = !state.isLoading && !state.isSaving
    }

    private fun handle(event: InvoiceCancelEvent) {
        when (event) {
            is InvoiceCancelEvent.Confirm -> MaterialAlertDialogBuilder(requireContext())
                .setMessage(getString(R.string.cancel_confirm_message, event.numberText))
                .setPositiveButton(R.string.cancel_confirm_yes) { _, _ -> viewModel.onConfirmed() }
                .setNegativeButton(R.string.dialog_no, null)
                .show()
            is InvoiceCancelEvent.ShowMessage -> Toast.makeText(requireContext(), event.messageRes, Toast.LENGTH_LONG).show()
            is InvoiceCancelEvent.Finished -> {
                val message = event.refundText?.let { getString(event.messageRes, it) } ?: getString(event.messageRes)
                Toast.makeText(requireContext(), message, Toast.LENGTH_LONG).show()
                findNavController().popBackStack()
            }
        }
    }

    override fun onDestroyView() {
        binding = null
        super.onDestroyView()
    }
}
