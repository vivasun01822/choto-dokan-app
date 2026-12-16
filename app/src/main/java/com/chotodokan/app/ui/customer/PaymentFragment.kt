package com.chotodokan.app.ui.customer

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
import com.chotodokan.app.databinding.FragmentPaymentBinding
import com.chotodokan.app.domain.customer.PaymentInputError
import com.chotodokan.app.ui.common.appContainer
import com.chotodokan.app.ui.common.savedStateViewModelFactory
import kotlinx.coroutines.launch

/** টাকা জমা: amount (at most the due) and an optional note. Renders [PaymentViewModel] state only. */
class PaymentFragment : Fragment(R.layout.fragment_payment) {

    private val viewModel: PaymentViewModel by viewModels {
        savedStateViewModelFactory { handle ->
            PaymentViewModel(appContainer.customerRepository, appContainer.invoiceRepository, handle)
        }
    }

    private var binding: FragmentPaymentBinding? = null

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val b = FragmentPaymentBinding.bind(view)
        binding = b

        b.amountInput.doAfterTextChanged { viewModel.onAmountEdited() }
        b.saveButton.setOnClickListener {
            viewModel.onSaveClicked(
                amountText = b.amountInput.text?.toString().orEmpty(),
                note = b.noteInput.text?.toString().orEmpty(),
            )
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { viewModel.uiState.collect(::render) }
                launch { viewModel.events.collect(::handle) }
            }
        }
    }

    private fun render(state: PaymentUiState) {
        val b = binding ?: return
        b.paymentHeading.text = getString(R.string.payment_heading, state.customerName)
        b.paymentHeading.isVisible = !state.isLoading
        b.invoiceText.isVisible = state.invoiceNumberText != null
        state.invoiceNumberText?.let { b.invoiceText.text = getString(R.string.payment_for_invoice, it) }
        b.limitText.isVisible = !state.isLoading
        b.limitText.text = if (state.limitPaisa > 0) {
            getString(R.string.payment_limit, state.limitText)
        } else {
            getString(R.string.payment_error_no_due)
        }
        b.amountLayout.error = state.amountError?.let { amountMessage(it, state.limitText) }
        b.saveButton.isEnabled = !state.isLoading && !state.isSaving
    }

    private fun amountMessage(error: PaymentInputError, limitText: String): String = when (error) {
        PaymentInputError.EMPTY -> getString(R.string.payment_error_empty)
        PaymentInputError.INVALID -> getString(R.string.payment_error_invalid)
        PaymentInputError.TOO_MANY_DECIMALS -> getString(R.string.payment_error_decimals)
        PaymentInputError.ZERO -> getString(R.string.payment_error_zero)
        PaymentInputError.NO_DUE -> getString(R.string.payment_error_no_due)
        PaymentInputError.EXCEEDS_DUE -> getString(R.string.payment_error_exceeds_due, limitText)
    }

    private fun handle(event: PaymentEvent) {
        when (event) {
            is PaymentEvent.ShowMessage -> Toast.makeText(requireContext(), event.messageRes, Toast.LENGTH_LONG).show()
            is PaymentEvent.ShowExceedsDue -> Toast.makeText(
                requireContext(),
                getString(R.string.payment_error_exceeds_due, event.limitText),
                Toast.LENGTH_LONG,
            ).show()
            is PaymentEvent.Finished -> {
                Toast.makeText(requireContext(), event.messageRes, Toast.LENGTH_LONG).show()
                findNavController().popBackStack()
            }
        }
    }

    override fun onDestroyView() {
        binding = null
        super.onDestroyView()
    }
}
