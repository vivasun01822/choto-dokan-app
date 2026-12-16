package com.chotodokan.app.ui.invoice

import android.os.Bundle
import android.text.InputType
import android.text.method.DigitsKeyListener
import android.view.LayoutInflater
import android.view.View
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.annotation.StringRes
import androidx.appcompat.app.AlertDialog
import androidx.core.os.bundleOf
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.NavOptions
import androidx.navigation.fragment.findNavController
import com.chotodokan.app.R
import com.chotodokan.app.databinding.DialogTextInputBinding
import com.chotodokan.app.databinding.FragmentNewInvoiceBinding
import com.chotodokan.app.domain.invoice.InvoiceAmountError
import com.chotodokan.app.ui.common.appContainer
import com.chotodokan.app.ui.common.savedStateViewModelFactory
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.launch

/**
 * নতুন ইনভয়েস: renders [NewInvoiceViewModel] state, opens the pickers and the quantity / price
 * dialogs, and asks before leaving a started invoice unsaved.
 */
class NewInvoiceFragment : Fragment(R.layout.fragment_new_invoice), DraftLineActions {

    private val viewModel: NewInvoiceViewModel by viewModels {
        savedStateViewModelFactory { handle ->
            NewInvoiceViewModel(
                appContainer.invoiceRepository,
                appContainer.productRepository,
                appContainer.customerRepository,
                handle,
            )
        }
    }

    private var binding: FragmentNewInvoiceBinding? = null

    private val discardCallback = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() = confirmDiscard()
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val b = FragmentNewInvoiceBinding.bind(view)
        binding = b
        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner, discardCallback)

        val adapter = DraftLineAdapter(this)
        b.lineList.adapter = adapter
        b.lineList.itemAnimator = null

        b.chooseCustomerButton.setOnClickListener { findNavController().navigate(R.id.action_new_invoice_to_pick_customer) }
        b.addProductButton.setOnClickListener { findNavController().navigate(R.id.action_new_invoice_to_pick_product) }
        b.discountInput.doAfterTextChanged { viewModel.onDiscountChanged(it?.toString().orEmpty()) }
        b.paidInput.doAfterTextChanged { viewModel.onPaidChanged(it?.toString().orEmpty()) }
        b.fullPaidButton.setOnClickListener { viewModel.onFullPaidClicked() }
        b.createButton.setOnClickListener { viewModel.onSaveClicked() }

        observePicks()

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { viewModel.uiState.collect { render(it, adapter) } }
                launch { viewModel.events.collect(::handle) }
            }
        }
    }

    /** Choices handed back by the pickers through this entry's SavedStateHandle. */
    private fun observePicks() {
        val handle = findNavController().getBackStackEntry(R.id.newInvoiceFragment).savedStateHandle
        handle.getLiveData<Long>(InvoicePicks.PRODUCT).observe(viewLifecycleOwner) { id ->
            if (id != null) {
                handle.remove<Long>(InvoicePicks.PRODUCT)
                viewModel.onProductPicked(id)
            }
        }
        handle.getLiveData<Long>(InvoicePicks.CUSTOMER).observe(viewLifecycleOwner) { id ->
            if (id != null) {
                handle.remove<Long>(InvoicePicks.CUSTOMER)
                viewModel.onCustomerPicked(id)
            }
        }
    }

    private fun render(state: NewInvoiceUiState, adapter: DraftLineAdapter) {
        val b = binding ?: return
        b.customerNameText.text = state.customerName ?: getString(R.string.invoice_walk_in)
        b.walkInNote.isVisible = state.isWalkIn
        b.chooseCustomerButton.setText(
            if (state.isWalkIn) R.string.invoice_choose_customer_button else R.string.invoice_change_customer_button,
        )

        adapter.submitList(state.lines)
        b.noLinesText.isVisible = state.lines.isEmpty()
        b.lineList.isVisible = state.lines.isNotEmpty()
        b.linesError.isVisible = state.errors.noLines
        if (state.errors.noLines) b.linesError.setText(R.string.invoice_error_no_lines)

        // A walk-in always pays the full total (A5): the জমা field is not used.
        b.paidLayout.isVisible = !state.isWalkIn
        b.fullPaidButton.isVisible = !state.isWalkIn
        b.discountLayout.error = state.errors.discount?.let(::amountMessage)
        b.paidLayout.error = state.errors.paid?.let(::amountMessage)

        val summary = state.summary
        b.summaryBox.isVisible = summary != null
        b.tooLargeError.isVisible = summary == null || state.errors.tooLarge
        if (summary != null) {
            b.subtotalText.text = getString(R.string.summary_row, getString(R.string.summary_subtotal), summary.subtotal)
            b.discountText.text = getString(R.string.summary_row, getString(R.string.summary_discount), summary.discount)
            b.totalText.text = getString(R.string.summary_row, getString(R.string.summary_total), summary.total)
            b.paidText.text = getString(R.string.summary_row, getString(R.string.summary_paid), summary.paid)
            b.dueText.text = getString(R.string.summary_row, getString(R.string.summary_due), summary.due)
        }
        b.createButton.isEnabled = !state.isSaving
        discardCallback.isEnabled = state.hasChanges && !state.isSaving
    }

    private fun amountMessage(error: InvoiceAmountError): String = getString(
        when (error) {
            InvoiceAmountError.EMPTY -> R.string.invoice_error_paid_empty
            InvoiceAmountError.INVALID, InvoiceAmountError.TOO_MANY_DECIMALS -> R.string.invoice_error_amount_invalid
            InvoiceAmountError.TOO_LARGE -> R.string.invoice_error_amount_too_large
            InvoiceAmountError.DISCOUNT_EXCEEDS_SUBTOTAL -> R.string.invoice_error_discount_exceeds
            InvoiceAmountError.PAID_EXCEEDS_TOTAL -> R.string.invoice_error_paid_exceeds
        },
    )

    private fun handle(event: NewInvoiceEvent) {
        when (event) {
            is NewInvoiceEvent.ShowMessage -> Toast.makeText(requireContext(), event.messageRes, Toast.LENGTH_LONG).show()
            is NewInvoiceEvent.FillPaid -> binding?.paidInput?.let {
                it.setText(event.text)
                it.setSelection(it.length())
            }
            is NewInvoiceEvent.Saved -> {
                Toast.makeText(requireContext(), R.string.invoice_saved, Toast.LENGTH_LONG).show()
                discardCallback.isEnabled = false
                findNavController().navigate(
                    R.id.invoiceDetailFragment,
                    bundleOf(InvoiceDetailViewModel.ARG_INVOICE_ID to event.invoiceId),
                    NavOptions.Builder().setPopUpTo(R.id.newInvoiceFragment, inclusive = true).build(),
                )
            }
        }
    }

    // --- Line actions ---

    override fun onDecrement(index: Int) = viewModel.onDecrement(index)

    override fun onIncrement(index: Int) = viewModel.onIncrement(index)

    override fun onRemove(index: Int) = viewModel.onRemove(index)

    override fun onEditQuantity(index: Int) = showInputDialog(
        titleRes = R.string.invoice_quantity_dialog_title,
        labelRes = R.string.invoice_quantity_label,
        noteRes = null,
        initialText = viewModel.quantityInputText(index),
        wholeNumber = true,
    ) { text -> viewModel.onQuantityEntered(index, text) }

    override fun onEditPrice(index: Int) = showInputDialog(
        titleRes = R.string.invoice_price_dialog_title,
        labelRes = R.string.invoice_price_label,
        noteRes = R.string.invoice_price_dialog_note,
        initialText = viewModel.priceInputText(index),
        wholeNumber = false,
    ) { text -> viewModel.onPriceEntered(index, text) }

    /** A one-field dialog. [apply] returns a message to show, or null to close the dialog. */
    private fun showInputDialog(
        @StringRes titleRes: Int,
        @StringRes labelRes: Int,
        @StringRes noteRes: Int?,
        initialText: String,
        wholeNumber: Boolean,
        apply: (String) -> Int?,
    ) {
        val dialogBinding = DialogTextInputBinding.inflate(LayoutInflater.from(requireContext()))
        dialogBinding.dialogNote.isVisible = noteRes != null
        noteRes?.let { dialogBinding.dialogNote.setText(it) }
        dialogBinding.dialogInputLayout.hint = getString(labelRes)
        if (wholeNumber) {
            // Whole numbers only (A2): no decimal point, ASCII or Bengali digits, number keyboard.
            dialogBinding.dialogInput.keyListener = DigitsKeyListener.getInstance(WHOLE_NUMBER_DIGITS)
            dialogBinding.dialogInput.setRawInputType(InputType.TYPE_CLASS_NUMBER)
        }
        dialogBinding.dialogInput.setText(initialText)
        dialogBinding.dialogInput.selectAll()
        dialogBinding.dialogInput.doAfterTextChanged { dialogBinding.dialogInputLayout.error = null }

        val dialog = MaterialAlertDialogBuilder(requireContext())
            .setTitle(titleRes)
            .setView(dialogBinding.root)
            .setPositiveButton(R.string.dialog_ok, null)
            .setNegativeButton(R.string.dialog_cancel, null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val error = apply(dialogBinding.dialogInput.text?.toString().orEmpty())
                if (error == null) dialog.dismiss() else dialogBinding.dialogInputLayout.error = getString(error)
            }
        }
        dialog.show()
        dialogBinding.dialogInput.requestFocus()
    }

    private fun confirmDiscard() {
        MaterialAlertDialogBuilder(requireContext())
            .setMessage(R.string.invoice_discard_message)
            .setPositiveButton(R.string.invoice_discard_yes) { _, _ ->
                discardCallback.isEnabled = false
                findNavController().popBackStack()
            }
            .setNegativeButton(R.string.invoice_discard_no, null)
            .show()
    }

    override fun onDestroyView() {
        binding?.lineList?.adapter = null
        binding = null
        super.onDestroyView()
    }

    private companion object {
        const val WHOLE_NUMBER_DIGITS = "0123456789০১২৩৪৫৬৭৮৯"
    }
}
