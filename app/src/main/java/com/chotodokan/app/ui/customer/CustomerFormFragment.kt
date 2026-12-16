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
import com.chotodokan.app.databinding.FragmentCustomerFormBinding
import com.chotodokan.app.ui.common.appContainer
import com.chotodokan.app.ui.common.savedStateViewModelFactory
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.launch

/** কাস্টমার যোগ / সম্পাদনা: name, phone and address. Renders [CustomerFormViewModel] state only. */
class CustomerFormFragment : Fragment(R.layout.fragment_customer_form) {

    private val viewModel: CustomerFormViewModel by viewModels {
        savedStateViewModelFactory { handle -> CustomerFormViewModel(appContainer.customerRepository, handle) }
    }

    private var binding: FragmentCustomerFormBinding? = null

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val b = FragmentCustomerFormBinding.bind(view)
        binding = b

        b.nameInput.doAfterTextChanged { viewModel.onNameEdited() }
        b.phoneInput.doAfterTextChanged { viewModel.onPhoneEdited() }
        b.addressInput.doAfterTextChanged { viewModel.onAddressEdited() }
        b.saveButton.setOnClickListener {
            viewModel.onSaveClicked(
                name = b.nameInput.text?.toString().orEmpty(),
                phone = b.phoneInput.text?.toString().orEmpty(),
                address = b.addressInput.text?.toString().orEmpty(),
            )
        }
        b.archiveButton.setOnClickListener { confirmArchive() }
        b.restoreButton.setOnClickListener { viewModel.onRestoreClicked() }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { viewModel.uiState.collect(::render) }
                launch { viewModel.events.collect(::handle) }
            }
        }
    }

    private fun render(state: CustomerFormUiState) {
        val b = binding ?: return
        b.formHeading.setText(if (state.isNew) R.string.customer_form_heading_new else R.string.customer_form_heading_edit)
        b.archivedNote.isVisible = state.isArchived
        b.nameLayout.error = state.nameError?.let(::getString)
        b.phoneLayout.error = state.phoneError?.let(::getString)
        b.addressLayout.error = state.addressError?.let(::getString)

        val busy = state.isSaving || state.isLoading
        b.saveButton.isEnabled = !busy
        b.archiveButton.isVisible = !state.isNew && !state.isArchived
        b.restoreButton.isVisible = !state.isNew && state.isArchived
        b.archiveButton.isEnabled = !busy
        b.restoreButton.isEnabled = !busy
    }

    private fun handle(event: CustomerFormEvent) {
        val b = binding ?: return
        when (event) {
            is CustomerFormEvent.FillFields -> {
                b.nameInput.setText(event.name)
                b.phoneInput.setText(event.phone)
                b.addressInput.setText(event.address)
            }
            is CustomerFormEvent.ShowMessage -> Toast.makeText(requireContext(), event.messageRes, Toast.LENGTH_LONG).show()
            is CustomerFormEvent.Finished -> {
                Toast.makeText(requireContext(), event.messageRes, Toast.LENGTH_LONG).show()
                findNavController().popBackStack()
            }
        }
    }

    private fun confirmArchive() {
        MaterialAlertDialogBuilder(requireContext())
            .setMessage(R.string.customer_archive_confirm_message)
            .setPositiveButton(R.string.customer_archive_confirm_yes) { _, _ -> viewModel.onArchiveConfirmed() }
            .setNegativeButton(R.string.dialog_no, null)
            .show()
    }

    override fun onDestroyView() {
        binding = null
        super.onDestroyView()
    }
}
