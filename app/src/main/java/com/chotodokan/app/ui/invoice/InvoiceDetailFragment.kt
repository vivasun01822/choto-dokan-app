package com.chotodokan.app.ui.invoice

import android.content.ActivityNotFoundException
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
        b.sendCustomerButton.setOnClickListener { showSendChoices() }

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

    /**
     * The ways this phone can send to the customer's number (ADR-20), from [SendChoiceRules]:
     * WhatsApp when the phone has it and the number is a mobile number, SMS only when the owner
     * turned it on in সেটিংস. The list always opens, so a note can say why WhatsApp is missing.
     */
    private fun showSendChoices() {
        val content = viewModel.uiState.value.content ?: return
        val phone = content.sendPhone ?: return
        val choices = SendChoiceRules.choose(
            installed = CustomerSend.installed(requireContext().packageManager, phone),
            whatsAppNumber = content.whatsAppNumber,
            smsEnabled = appContainer.sendSettings.smsEnabled.value,
        )

        val dialogBinding = DialogSendInvoiceBinding.inflate(LayoutInflater.from(requireContext()))
        dialogBinding.sendNumberText.text = getString(R.string.send_dialog_number, content.sendPhoneText)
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
        dialog.show()
    }

    private fun noteText(note: SendNote): Int = when (note) {
        SendNote.WHATSAPP_READY -> R.string.send_note_whatsapp
        SendNote.WHATSAPP_ACCOUNT_UNKNOWN -> R.string.send_note_whatsapp_account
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
