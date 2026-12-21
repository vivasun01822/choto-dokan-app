package com.chotodokan.app.ui.invoice

import android.content.ActivityNotFoundException
import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import com.chotodokan.app.share.SendChoices
import android.content.ClipData
import android.content.Intent
import android.os.Bundle
import android.print.PrintAttributes
import android.print.PrintManager
import android.widget.Toast
import android.view.LayoutInflater
import android.view.View
import androidx.core.content.FileProvider
import androidx.core.content.getSystemService
import androidx.core.os.bundleOf
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import com.chotodokan.app.R
import com.chotodokan.app.databinding.DialogSendInvoiceBinding
import com.chotodokan.app.databinding.FragmentInvoiceDetailBinding
import com.chotodokan.app.databinding.ItemInvoiceDetailLineBinding
import com.chotodokan.app.pdf.InvoicePrintAdapter
import com.chotodokan.app.share.CustomerSend
import com.chotodokan.app.share.InvoiceSmsText
import com.chotodokan.app.share.SendApp
import com.chotodokan.app.share.SendChoiceRules
import com.chotodokan.app.share.SendNote
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.chotodokan.app.ui.common.appContainer
import com.chotodokan.app.ui.common.savedStateViewModelFactory
import com.chotodokan.app.ui.customer.PaymentViewModel
import kotlinx.coroutines.launch
import java.io.File

/**
 * ইনভয়েস বিস্তারিত: lines, totals, payments, the বাতিল details, "টাকা জমা", "ইনভয়েস বাতিল করুন",
 * (M6) "PDF শেয়ার করুন" and "প্রিন্ট করুন", and (ADR-20) "কাস্টমারের নম্বরে পাঠান".
 */
class InvoiceDetailFragment : Fragment(R.layout.fragment_invoice_detail) {

    private val viewModel: InvoiceDetailViewModel by viewModels {
        savedStateViewModelFactory { handle ->
            InvoiceDetailViewModel(
                appContainer.invoiceRepository,
                appContainer.customerRepository,
                appContainer.invoicePdfMaker,
                smsText = { detail ->
                    val settings = appContainer.settingsStore
                    InvoiceSmsText({ id, args -> getString(id, *args) })
                        .build(detail, settings.shopInfo(), settings.pdfSettings())
                },
                savedState = handle,
                whatsAppAccount = appContainer.whatsAppAccountChecker,
            )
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

        b.shareButton.setOnClickListener { viewModel.onPdfRequested(PdfPurpose.SHARE) }
        b.printButton.setOnClickListener { viewModel.onPdfRequested(PdfPurpose.PRINT) }
        b.sendCustomerButton.setOnClickListener { onSendClicked() }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { viewModel.uiState.collect(::render) }
                launch { viewModel.eventFlow.collect(::handle) }
            }
        }
    }

    private fun handle(event: InvoiceDetailEvent) {
        when (event) {
            is InvoiceDetailEvent.SharePdf -> sharePdf(event.file, event.title)
            is InvoiceDetailEvent.PrintPdf -> printPdf(event.file, event.title, event.pageCount)
            is InvoiceDetailEvent.ShowMessage -> showMessage(event.message)
            is InvoiceDetailEvent.SendWhatsApp -> sendWhatsApp(event)
            is InvoiceDetailEvent.SendSms -> open(CustomerSend.sms(event.phone, event.text))
        }
    }

    /** Answer to Android's own "allow contacts?" question; the send list opens either way. */
    private val contactsPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted && openSettingsIfBlocked && !shouldShowRequestPermissionRationale(Manifest.permission.READ_CONTACTS)) {
            // Turned down for good earlier: only the phone's app settings can allow it now.
            showMessage(R.string.send_contacts_blocked)
            openAppSettings()
        } else {
            showSendChoices()
        }
        openSettingsIfBlocked = false
    }
    private var openSettingsIfBlocked = false

    /**
     * "কাস্টমারের নম্বরে পাঠান" (ADR-20, ADR-21). The first time WhatsApp could be used, the app
     * says why it would like to read the contacts and asks once; the send list opens either way.
     */
    private fun onSendClicked() {
        val content = viewModel.uiState.value.content ?: return
        val phone = content.sendPhone ?: return
        val canUseWhatsApp = content.whatsAppNumber != null &&
            CustomerSend.installed(requireContext().packageManager, phone).any { it != SendApp.SMS }
        val send = appContainer.sendSettings
        if (canUseWhatsApp && !contactsAllowed() && !send.contactsAsked) {
            MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.send_contacts_title)
                .setMessage(R.string.send_contacts_message)
                .setPositiveButton(R.string.send_contacts_allow) { _, _ ->
                    send.setContactsAsked()
                    contactsPermission.launch(Manifest.permission.READ_CONTACTS)
                }
                .setNegativeButton(R.string.send_contacts_later) { _, _ ->
                    send.setContactsAsked()
                    showSendChoices()
                }
                .show()
            return
        }
        showSendChoices()
    }

    private fun contactsAllowed(): Boolean =
        ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED

    private fun openAppSettings() {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", requireContext().packageName, null))
        try {
            startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            // Nothing more to offer; the message above already says where to look.
        }
    }

    /**
     * The ways this phone can send to the customer's number (ADR-20), from [SendChoiceRules]:
     * WhatsApp when the phone has it and the number is a mobile number, SMS only when the owner
     * turned it on in সেটিংস. The list always opens, so its note can say why WhatsApp is missing
     * and what the contacts say about the number's WhatsApp account (ADR-21).
     */
    private fun showSendChoices() {
        val content = viewModel.uiState.value.content ?: return
        val phone = content.sendPhone ?: return
        val installed = CustomerSend.installed(requireContext().packageManager, phone)
        val canUseWhatsApp = content.whatsAppNumber != null && installed.any { it != SendApp.SMS }
        viewLifecycleOwner.lifecycleScope.launch {
            val account = if (canUseWhatsApp) viewModel.lookUpWhatsApp() else null
            val choices = SendChoiceRules.choose(
                installed = installed,
                whatsAppNumber = content.whatsAppNumber,
                smsEnabled = appContainer.sendSettings.smsEnabled.value,
                account = account,
            )
            if (binding == null) return@launch
            showSendList(content.sendPhoneText, choices)
        }
    }

    private fun showSendList(phoneText: String?, choices: SendChoices) {
        val dialogBinding = DialogSendInvoiceBinding.inflate(LayoutInflater.from(requireContext()))
        dialogBinding.sendNumberText.text = getString(R.string.send_dialog_number, phoneText)
        dialogBinding.sendNoteText.text = choices.notes.joinToString(" ") { getString(noteText(it)) }
        val dialog = MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.send_dialog_title)
            .setView(dialogBinding.root)
            .setNegativeButton(R.string.send_dialog_close, null)
            .create()
        val buttons = mapOf(
            SendApp.WHATSAPP to dialogBinding.whatsAppButton,
            SendApp.WHATSAPP_BUSINESS to dialogBinding.whatsAppBusinessButton,
            SendApp.SMS to dialogBinding.smsButton,
        )
        for ((app, button) in buttons) {
            button.isVisible = app in choices.apps
            button.setOnClickListener {
                dialog.dismiss()
                viewModel.onSendToCustomer(app)
            }
        }
        dialogBinding.contactsButton.isVisible = choices.askContacts
        dialogBinding.contactsButton.setOnClickListener {
            dialog.dismiss()
            appContainer.sendSettings.setContactsAsked()
            openSettingsIfBlocked = true
            contactsPermission.launch(Manifest.permission.READ_CONTACTS)
        }
        dialog.show()
        // The same kind of short message as "ইনভয়েস তৈরি হয়েছে", so it is seen at once.
        if (choices.noWhatsAppMessage) showMessage(R.string.send_toast_no_whatsapp)
    }

    private fun noteText(note: SendNote): Int = when (note) {
        SendNote.HAS_ACCOUNT -> R.string.send_note_has_account
        SendNote.NO_ACCOUNT -> R.string.send_note_no_account
        SendNote.WHATSAPP_READY -> R.string.send_note_whatsapp
        SendNote.NOT_IN_CONTACTS -> R.string.send_note_not_in_contacts
        SendNote.CONTACTS_NOT_ALLOWED -> R.string.send_note_contacts_not_allowed
        SendNote.NO_WHATSAPP_APP -> R.string.send_note_no_whatsapp
        SendNote.NOT_A_MOBILE_NUMBER -> R.string.send_note_number_not_whatsapp
        SendNote.SMS_TEXT_ONLY -> R.string.send_note_sms
        SendNote.USE_SHARE -> R.string.send_note_share
    }

    /** WhatsApp opens the customer's chat with the PDF attached; the owner presses Send there. */
    private fun sendWhatsApp(event: InvoiceDetailEvent.SendWhatsApp) {
        val context = requireContext()
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", event.file)
        open(CustomerSend.whatsApp(event.app, uri, event.title, event.jid))
    }

    private fun open(intent: Intent) {
        try {
            startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            showMessage(R.string.send_error_open_failed)
        } catch (e: SecurityException) {
            showMessage(R.string.send_error_open_failed)
        }
    }

    /** Opens the share sheet (WhatsApp, Gmail, Bluetooth, …) with the PDF, readable only by the chosen app. */
    private fun sharePdf(file: File, title: String) {
        val context = requireContext()
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val send = Intent(Intent.ACTION_SEND)
            .setType(PDF_MIME_TYPE)
            .putExtra(Intent.EXTRA_STREAM, uri)
            .putExtra(Intent.EXTRA_SUBJECT, title)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        // ClipData carries the read permission through the chooser to the app that is picked.
        send.clipData = ClipData.newRawUri(title, uri)
        try {
            startActivity(Intent.createChooser(send, getString(R.string.pdf_share_chooser)))
        } catch (e: ActivityNotFoundException) {
            showMessage(R.string.pdf_error_no_share_app)
        }
    }

    private fun printPdf(file: File, title: String, pageCount: Int) {
        val printManager = requireActivity().getSystemService<PrintManager>()
        if (printManager == null) {
            showMessage(R.string.pdf_error_no_print)
            return
        }
        val attributes = PrintAttributes.Builder()
            .setMediaSize(PrintAttributes.MediaSize.ISO_A4)
            .build()
        try {
            printManager.print(InvoicePrintAdapter.jobName(file.name), InvoicePrintAdapter(file, title, pageCount), attributes)
        } catch (e: RuntimeException) {
            // Some phones ship without a print service; never crash over it.
            showMessage(R.string.pdf_error_no_print)
        }
    }

    private fun showMessage(message: Int) {
        Toast.makeText(requireContext(), message, Toast.LENGTH_LONG).show()
    }

    private fun render(state: InvoiceDetailUiState) {
        val b = binding ?: return
        val content = state.content
        b.messageText.isVisible = state.message != null
        state.message?.let { b.messageText.setText(it) }
        b.detailScroll.isVisible = content != null
        b.payButton.isVisible = content?.payCustomerId != null
        b.cancelButton.isVisible = content?.canCancel == true
        b.pdfButtons.isVisible = content != null
        b.shareButton.isEnabled = !state.isMakingPdf
        b.printButton.isEnabled = !state.isMakingPdf
        b.sendCustomerButton.isVisible = content?.sendPhone != null
        b.sendCustomerButton.isEnabled = !state.isMakingPdf
        b.shareButton.setText(if (state.isMakingPdf) R.string.pdf_making else R.string.pdf_share_button)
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

    private companion object {
        const val PDF_MIME_TYPE = "application/pdf"
    }
}
