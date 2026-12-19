package com.chotodokan.app.ui.settings

import android.os.Bundle
import android.print.PrintAttributes
import android.print.PrintManager
import android.view.View
import android.widget.Toast
import androidx.core.content.getSystemService
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import com.chotodokan.app.R
import com.chotodokan.app.databinding.FragmentPdfSettingsBinding
import com.chotodokan.app.domain.pdf.PdfPaperSize
import com.chotodokan.app.pdf.InvoicePrintAdapter
import com.chotodokan.app.ui.common.appContainer
import com.chotodokan.app.ui.common.savedStateViewModelFactory
import kotlinx.coroutines.launch

/** ইনভয়েস PDF: paper size, what is printed and the closing line. Renders [PdfSettingsViewModel] only. */
class PdfSettingsFragment : Fragment(R.layout.fragment_pdf_settings) {

    private val viewModel: PdfSettingsViewModel by viewModels {
        savedStateViewModelFactory { handle ->
            PdfSettingsViewModel(
                store = appContainer.settingsStore,
                sampleMaker = appContainer.samplePdfMaker,
                defaultClosingNote = getString(R.string.pdf_thanks),
                savedState = handle,
            )
        }
    }

    private var binding: FragmentPdfSettingsBinding? = null

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val b = FragmentPdfSettingsBinding.bind(view)
        binding = b

        b.paperGroup.setOnCheckedChangeListener { _, checkedId ->
            when (checkedId) {
                R.id.paperA4 -> viewModel.onPaperSizeChosen(PdfPaperSize.A4)
                R.id.paperA5 -> viewModel.onPaperSizeChosen(PdfPaperSize.A5)
            }
        }
        b.customerPhoneSwitch.setOnCheckedChangeListener { _, checked -> viewModel.onCustomerPhoneChanged(checked) }
        b.paymentLinesSwitch.setOnCheckedChangeListener { _, checked -> viewModel.onPaymentLinesChanged(checked) }
        b.sampleButton.setOnClickListener { viewModel.onSampleClicked(closingNote()) }
        b.saveButton.setOnClickListener { viewModel.onSaveClicked(closingNote()) }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { viewModel.uiState.collect(::render) }
                launch { viewModel.events.collect(::handle) }
            }
        }
    }

    private fun closingNote(): String = binding?.closingNoteInput?.text?.toString().orEmpty()

    private fun render(state: PdfSettingsUiState) {
        val b = binding ?: return
        val paperId = if (state.paperSize == PdfPaperSize.A5) R.id.paperA5 else R.id.paperA4
        if (b.paperGroup.checkedRadioButtonId != paperId) b.paperGroup.check(paperId)
        if (b.customerPhoneSwitch.isChecked != state.showCustomerPhone) b.customerPhoneSwitch.isChecked = state.showCustomerPhone
        if (b.paymentLinesSwitch.isChecked != state.showPaymentLines) b.paymentLinesSwitch.isChecked = state.showPaymentLines
        b.sampleButton.isEnabled = !state.isMakingSample
        b.sampleButton.setText(if (state.isMakingSample) R.string.pdf_making else R.string.pdf_settings_preview_button)
        b.saveButton.isEnabled = !state.isSaving
    }

    private fun handle(event: PdfSettingsEvent) {
        val b = binding ?: return
        when (event) {
            is PdfSettingsEvent.FillClosingNote -> b.closingNoteInput.setText(event.text)
            is PdfSettingsEvent.ShowMessage -> Toast.makeText(requireContext(), event.messageRes, Toast.LENGTH_LONG).show()
            is PdfSettingsEvent.ShowSample -> showSample(event)
            PdfSettingsEvent.Saved -> findNavController().popBackStack()
        }
    }

    /** The phone's print preview shows the sample's pages; nothing is printed unless the owner asks. */
    private fun showSample(event: PdfSettingsEvent.ShowSample) {
        val printManager = requireActivity().getSystemService<PrintManager>()
        if (printManager == null) {
            Toast.makeText(requireContext(), R.string.pdf_error_no_print, Toast.LENGTH_LONG).show()
            return
        }
        val media = if (event.paperSize == PdfPaperSize.A5) PrintAttributes.MediaSize.ISO_A5 else PrintAttributes.MediaSize.ISO_A4
        val attributes = PrintAttributes.Builder().setMediaSize(media).build()
        try {
            printManager.print(
                InvoicePrintAdapter.jobName(event.file.name),
                InvoicePrintAdapter(event.file, event.title, event.pageCount),
                attributes,
            )
        } catch (e: RuntimeException) {
            Toast.makeText(requireContext(), R.string.pdf_error_no_print, Toast.LENGTH_LONG).show()
        }
    }

    override fun onDestroyView() {
        binding = null
        super.onDestroyView()
    }
}
