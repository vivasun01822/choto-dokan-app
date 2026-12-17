package com.chotodokan.app.ui.product

import android.content.ActivityNotFoundException
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import com.chotodokan.app.R
import com.chotodokan.app.databinding.FragmentProductFormBinding
import com.chotodokan.app.ui.common.appContainer
import com.chotodokan.app.ui.common.savedStateViewModelFactory
import com.google.android.material.chip.Chip
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.launch

/** পণ্য যোগ / সম্পাদনা: photo, name, prices and unit. Renders [ProductFormViewModel] state only. */
class ProductFormFragment : Fragment(R.layout.fragment_product_form) {

    private val viewModel: ProductFormViewModel by viewModels {
        savedStateViewModelFactory { handle ->
            ProductFormViewModel(appContainer.productRepository, appContainer.imageStore, handle)
        }
    }

    private val takePicture = registerForActivityResult(ActivityResultContracts.TakePicture()) { saved ->
        viewModel.onPhotoTaken(saved)
    }

    private val pickImage = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        viewModel.onGalleryPicked(uri)
    }

    private val recognizeSpeech = registerForActivityResult(VoiceInput.Contract()) { result ->
        viewModel.onVoiceResult(result)
    }

    private var binding: FragmentProductFormBinding? = null

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val b = FragmentProductFormBinding.bind(view)
        binding = b

        b.nameInput.doAfterTextChanged { viewModel.onNameEdited() }
        b.salePriceInput.doAfterTextChanged { onPricesEdited() }
        b.costPriceInput.doAfterTextChanged { onPricesEdited() }

        b.takePhotoButton.setOnClickListener { viewModel.onTakePhotoClicked() }
        b.pickPhotoButton.setOnClickListener {
            try {
                pickImage.launch(IMAGE_TYPES)
            } catch (e: ActivityNotFoundException) {
                viewModel.onGalleryUnavailable()
            }
        }
        b.removePhotoButton.setOnClickListener { viewModel.onRemovePhotoClicked() }
        b.voiceButton.setOnClickListener { startVoice() }
        b.saveButton.setOnClickListener {
            viewModel.onSaveClicked(
                name = b.nameInput.text?.toString().orEmpty(),
                salePriceText = b.salePriceInput.text?.toString().orEmpty(),
                costPriceText = b.costPriceInput.text?.toString().orEmpty(),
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

    /** Opens the system speech recogniser, or says that this phone has none (risk R1). */
    private fun startVoice() {
        if (!VoiceInput.isAvailable(requireContext())) {
            viewModel.onVoiceUnavailable()
            return
        }
        try {
            recognizeSpeech.launch(getString(R.string.product_voice_prompt))
        } catch (e: ActivityNotFoundException) {
            viewModel.onVoiceUnavailable()
        }
    }

    private fun onPricesEdited() {
        val b = binding ?: return
        viewModel.onPricesEdited(b.salePriceInput.text?.toString().orEmpty(), b.costPriceInput.text?.toString().orEmpty())
    }

    private fun render(state: ProductFormUiState) {
        val b = binding ?: return
        b.formHeading.setText(if (state.isNew) R.string.product_form_heading_new else R.string.product_form_heading_edit)
        b.archivedNote.isVisible = state.isArchived
        b.priceChangeNote.isVisible = !state.isNew

        when (val photo = state.photo) {
            is PhotoState.Shown -> {
                b.photoView.setImageBitmap(photo.preview)
                b.photoView.contentDescription = getString(R.string.product_photo_description)
            }
            else -> {
                b.photoView.setImageResource(R.drawable.ic_product_placeholder)
                b.photoView.contentDescription = getString(R.string.product_no_photo_description)
            }
        }
        b.photoMissingText.isVisible = state.photo == PhotoState.Missing && !state.isPhotoBusy
        b.photoBusyText.isVisible = state.isPhotoBusy
        b.takePhotoButton.isEnabled = !state.isPhotoBusy
        b.pickPhotoButton.isEnabled = !state.isPhotoBusy
        b.removePhotoButton.isVisible = state.canRemovePhoto

        b.nameLayout.error = state.nameError?.let(::getString)
        b.salePriceLayout.error = state.salePriceError?.let(::getString)
        b.costPriceLayout.error = state.costPriceError?.let(::getString)
        b.belowCostWarning.isVisible = state.showBelowCostWarning && state.salePriceError == null && state.costPriceError == null
        b.unitError.isVisible = state.unitError != null
        state.unitError?.let { b.unitError.setText(it) }
        renderUnits(state)

        b.voiceResultBox.isVisible = state.voiceStatus != null
        b.voiceHeardText.isVisible = state.voiceHeard != null
        b.voiceHeardText.text = state.voiceHeard?.let { getString(R.string.product_voice_heard, it) }
        b.voiceMessageText.text = voiceMessage(state)
        b.voiceButton.isEnabled = !state.isSaving && !state.isLoading

        val busy = state.isSaving || state.isLoading
        b.saveButton.isEnabled = !busy && !state.isPhotoBusy
        b.archiveButton.isVisible = !state.isNew && !state.isArchived
        b.restoreButton.isVisible = !state.isNew && state.isArchived
        b.archiveButton.isEnabled = !busy
        b.restoreButton.isEnabled = !busy
    }

    /** "বসানো হয়েছে: নাম, বিক্রি দাম আর কেনা দাম। …", or the problem with the last "বলে লিখুন". */
    private fun voiceMessage(state: ProductFormUiState): String? {
        val status = state.voiceStatus ?: return null
        if (status != VoiceStatus.FILLED) return getString(status.messageRes)
        val labels = state.voiceFilled.map { field ->
            if (field == VoiceField.UNIT) getString(field.labelRes, state.selectedUnit) else getString(field.labelRes)
        }
        val list = if (labels.size <= 1) {
            labels.joinToString()
        } else {
            getString(R.string.product_voice_list_and, labels.dropLast(1).joinToString(", "), labels.last())
        }
        val allPrices = state.voiceFilled.containsAll(listOf(VoiceField.NAME, VoiceField.SALE_PRICE, VoiceField.COST_PRICE))
        return getString(if (allPrices) R.string.product_voice_filled_all else status.messageRes, list)
    }

    /** One large chip per unit; rebuilt only when the list of units changes. */
    private fun renderUnits(state: ProductFormUiState) {
        val group = binding?.unitGroup ?: return
        val shown = (0 until group.childCount).map { (group.getChildAt(it) as Chip).text.toString() }
        if (shown != state.units) {
            group.removeAllViews()
            for (unit in state.units) {
                val chip = layoutInflater.inflate(R.layout.item_unit_chip, group, false) as Chip
                chip.text = unit
                chip.id = View.generateViewId()
                chip.setOnClickListener { viewModel.onUnitSelected(unit) }
                group.addView(chip)
            }
        }
        for (i in 0 until group.childCount) {
            val chip = group.getChildAt(i) as Chip
            chip.isChecked = chip.text.toString() == state.selectedUnit
        }
    }

    private fun handle(event: ProductFormEvent) {
        val b = binding ?: return
        when (event) {
            is ProductFormEvent.FillFields -> {
                b.nameInput.setText(event.name)
                b.salePriceInput.setText(event.salePriceText)
                b.costPriceInput.setText(event.costPriceText)
            }
            is ProductFormEvent.FillFromVoice -> {
                event.name?.let { b.nameInput.setText(it) }
                event.salePriceText?.let { b.salePriceInput.setText(it) }
                event.costPriceText?.let { b.costPriceInput.setText(it) }
            }
            is ProductFormEvent.LaunchCamera -> try {
                takePicture.launch(event.uri)
            } catch (e: ActivityNotFoundException) {
                viewModel.onCameraUnavailable()
            }
            is ProductFormEvent.ShowMessage -> Toast.makeText(requireContext(), event.messageRes, Toast.LENGTH_LONG).show()
            is ProductFormEvent.Finished -> {
                Toast.makeText(requireContext(), event.messageRes, Toast.LENGTH_LONG).show()
                findNavController().popBackStack()
            }
        }
    }

    private fun confirmArchive() {
        MaterialAlertDialogBuilder(requireContext())
            .setMessage(R.string.product_archive_confirm_message)
            .setPositiveButton(R.string.product_archive_confirm_yes) { _, _ -> viewModel.onArchiveConfirmed() }
            .setNegativeButton(R.string.dialog_no, null)
            .show()
    }

    override fun onDestroyView() {
        binding = null
        super.onDestroyView()
    }

    private companion object {
        const val IMAGE_TYPES = "image/*"
    }
}
