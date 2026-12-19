package com.chotodokan.app.ui.backup

import android.os.Bundle
import android.view.View
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import com.chotodokan.app.R
import com.chotodokan.app.databinding.FragmentBackupBinding
import com.chotodokan.app.ui.common.appContainer
import com.chotodokan.app.ui.common.viewModelFactory
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.launch

/**
 * ব্যাকআপ (Milestone 10). The file is saved and picked with the system's own screens (Storage
 * Access Framework, ADR-14), so the app needs no storage permission; the owner can choose a
 * Google Drive folder there. Back is held while a backup or restore runs.
 */
class BackupFragment : Fragment(R.layout.fragment_backup) {

    private val viewModel: BackupViewModel by viewModels {
        viewModelFactory { BackupViewModel(appContainer.backupOperations, appContainer.appRestarter) }
    }

    private val pickSaveLocation = registerForActivityResult(ActivityResultContracts.CreateDocument(ZIP_MIME)) { uri ->
        viewModel.onSaveLocationPicked(uri)
    }

    private val pickBackupFile = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        viewModel.onBackupFilePicked(uri)
    }

    private val holdBack = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() = Unit
    }

    private var question: AlertDialog? = null

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val b = FragmentBackupBinding.bind(view)
        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner, holdBack)
        b.takeBackupButton.setOnClickListener { viewModel.onBackupClicked() }
        b.restoreButton.setOnClickListener { viewModel.onRestoreClicked() }
        b.safetyRestoreButton.setOnClickListener { viewModel.onSafetyRestoreClicked() }
        b.autoBackupButton.setOnClickListener { findNavController().navigate(R.id.action_backup_to_autoBackup) }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { viewModel.uiState.collect { render(b, it) } }
                launch {
                    appContainer.autoBackupStore.changes().collect { auto ->
                        b.autoBackupSummaryText.text = if (auto.enabled && auto.accountName != null) {
                            getString(R.string.auto_backup_summary_on, auto.accountName)
                        } else {
                            getString(R.string.auto_backup_summary_off)
                        }
                    }
                }
                viewModel.events.collect { event ->
                    when (event) {
                        is BackupEvent.PickSaveLocation -> pickSaveLocation.launch(event.fileName)
                        BackupEvent.PickBackupFile -> pickBackupFile.launch(BACKUP_MIME_TYPES)
                    }
                }
            }
        }
    }

    override fun onDestroyView() {
        // Closed without an answer; the next view shows the question again from the state.
        question?.setOnCancelListener(null)
        question?.dismiss()
        question = null
        super.onDestroyView()
    }

    private fun render(b: FragmentBackupBinding, state: BackupUiState) {
        b.lastBackupText.text = state.lastBackup?.let { getString(R.string.backup_last, it) }
            ?: getString(R.string.backup_never)

        val busy = state.busy
        holdBack.isEnabled = busy != null
        b.takeBackupButton.isEnabled = busy == null
        b.restoreButton.isEnabled = busy == null
        b.safetyRestoreButton.isEnabled = busy == null
        b.autoBackupButton.isEnabled = busy == null
        b.safetyExplainText.isVisible = state.safetyCopy != null
        b.safetyRestoreButton.isVisible = state.safetyCopy != null
        b.safetyExplainText.text = state.safetyCopy?.let { getString(R.string.safety_explain, it) }
        b.progressRow.isVisible = busy != null
        b.progressText.text = when (busy) {
            BackupBusy.BACKING_UP -> getString(R.string.backup_working)
            BackupBusy.CHECKING -> getString(R.string.restore_checking)
            BackupBusy.CHECKING_SAFETY_COPY -> getString(R.string.safety_checking)
            BackupBusy.RESTORING -> getString(R.string.restore_working)
            null -> ""
        }

        val message = state.message
        b.messageText.isVisible = message != null
        when (message) {
            is BackupMessage.BackedUp -> {
                b.messageText.text = getString(
                    R.string.backup_done,
                    message.counts.products, message.counts.customers, message.counts.invoices, message.counts.images,
                )
                b.messageText.setTextColor(ContextCompat.getColor(requireContext(), R.color.brand_primary))
            }
            is BackupMessage.Error -> {
                b.messageText.setText(message.textRes)
                b.messageText.setTextColor(ContextCompat.getColor(requireContext(), R.color.error_red))
            }
            null -> b.messageText.text = ""
        }

        val asked = state.question
        if (asked == null) {
            question?.setOnCancelListener(null)
            question?.dismiss()
            question = null
        } else if (question == null) {
            val safety = asked.fromSafetyCopy
            question = MaterialAlertDialogBuilder(requireContext())
                .setTitle(if (safety) R.string.safety_confirm_title else R.string.restore_confirm_title)
                .setMessage(
                    getString(
                        if (safety) R.string.safety_confirm_message else R.string.restore_confirm_message,
                        asked.createdAt, asked.counts.products, asked.counts.customers, asked.counts.invoices, asked.counts.images,
                    ),
                )
                .setPositiveButton(if (safety) R.string.safety_confirm_yes else R.string.restore_confirm_yes) { _, _ ->
                    question = null
                    viewModel.onRestoreConfirmed()
                }
                .setNegativeButton(R.string.dialog_no) { _, _ ->
                    question = null
                    viewModel.onRestoreCancelled()
                }
                .setOnCancelListener {
                    question = null
                    viewModel.onRestoreCancelled()
                }
                .show()
        }
    }

    private companion object {
        const val ZIP_MIME = "application/zip"

        /** Zip files as different apps label them; a backup received over a chat app may be "octet-stream". */
        val BACKUP_MIME_TYPES = arrayOf(ZIP_MIME, "application/x-zip-compressed", "application/x-zip", "application/octet-stream")
    }
}
