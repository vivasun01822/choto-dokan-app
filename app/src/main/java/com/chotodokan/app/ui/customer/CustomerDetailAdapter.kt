package com.chotodokan.app.ui.customer

import android.util.TypedValue
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.content.res.AppCompatResources
import androidx.core.view.isVisible
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import androidx.viewbinding.ViewBinding
import com.chotodokan.app.R
import com.chotodokan.app.databinding.ItemCustomerHeaderBinding
import com.chotodokan.app.databinding.ItemHistoryRowBinding
import com.chotodokan.app.databinding.ItemNoteTextBinding
import com.chotodokan.app.databinding.ItemSectionTitleBinding
import com.chotodokan.app.domain.customer.DueStatus

/** The কাস্টমার বিস্তারিত list: header with the due, then invoice and payment rows. Invoice rows open the invoice. */
class CustomerDetailAdapter(
    private val onInvoiceClick: (invoiceId: Long) -> Unit,
) : ListAdapter<CustomerDetailItem, CustomerDetailAdapter.Holder>(Diff) {

    override fun getItemViewType(position: Int): Int = when (getItem(position)) {
        is CustomerDetailItem.Header -> TYPE_HEADER
        is CustomerDetailItem.Section -> TYPE_SECTION
        is CustomerDetailItem.Note -> TYPE_NOTE
        is CustomerDetailItem.Invoice, is CustomerDetailItem.Payment -> TYPE_ROW
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val inflater = LayoutInflater.from(parent.context)
        val binding: ViewBinding = when (viewType) {
            TYPE_HEADER -> ItemCustomerHeaderBinding.inflate(inflater, parent, false)
            TYPE_SECTION -> ItemSectionTitleBinding.inflate(inflater, parent, false)
            TYPE_NOTE -> ItemNoteTextBinding.inflate(inflater, parent, false)
            else -> ItemHistoryRowBinding.inflate(inflater, parent, false)
        }
        return Holder(binding)
    }

    override fun onBindViewHolder(holder: Holder, position: Int) = holder.bind(getItem(position))

    inner class Holder(private val binding: ViewBinding) : RecyclerView.ViewHolder(binding.root) {

        fun bind(item: CustomerDetailItem) {
            val context = binding.root.context
            when (item) {
                is CustomerDetailItem.Header -> with(binding as ItemCustomerHeaderBinding) {
                    headerName.text = item.name
                    headerPhone.text = item.phoneText ?: context.getString(R.string.customer_no_phone)
                    headerAddress.isVisible = item.address != null
                    headerAddress.text = item.address
                    headerArchivedNote.isVisible = item.isArchived
                    headerDue.text = context.dueText(item.dueStatus, item.dueAmountText)
                    headerShopOwesNote.isVisible = item.dueStatus == DueStatus.SHOP_OWES
                }
                is CustomerDetailItem.Section -> (binding as ItemSectionTitleBinding).sectionTitle.setText(item.titleRes)
                is CustomerDetailItem.Note -> (binding as ItemNoteTextBinding).noteText.setText(item.textRes)
                is CustomerDetailItem.Invoice -> with(binding as ItemHistoryRowBinding) {
                    rowTitle.text = context.getString(R.string.customer_invoice_row_title, item.numberText, item.dateText)
                    rowAmount.text = context.getString(R.string.customer_invoice_row_amounts, item.totalText, item.unpaidText)
                    rowDetail.isVisible = false
                    rowStatus.isVisible = item.isCancelled
                    rowStatus.setText(R.string.invoice_status_cancelled)
                    root.setOnClickListener { onInvoiceClick(item.id) }
                    root.isClickable = true
                    root.isFocusable = true
                    root.foreground = selectableBackground(root)
                }
                is CustomerDetailItem.Payment -> with(binding as ItemHistoryRowBinding) {
                    rowTitle.text = context.getString(R.string.payment_row_title, item.dateText)
                    rowAmount.text = item.amountText
                    val details = listOfNotNull(
                        item.invoiceNumberText?.let { context.getString(R.string.payment_row_for_invoice, it) },
                        item.note,
                    )
                    rowDetail.isVisible = details.isNotEmpty()
                    rowDetail.text = details.joinToString("\n")
                    rowStatus.isVisible = item.isVoided
                    rowStatus.setText(R.string.payment_row_voided)
                    root.setOnClickListener(null)
                    root.isClickable = false
                    root.isFocusable = false
                    root.foreground = null
                }
            }
        }
    }

    private fun selectableBackground(view: View): android.graphics.drawable.Drawable? {
        val value = TypedValue()
        view.context.theme.resolveAttribute(android.R.attr.selectableItemBackground, value, true)
        return AppCompatResources.getDrawable(view.context, value.resourceId)
    }

    private object Diff : DiffUtil.ItemCallback<CustomerDetailItem>() {
        override fun areItemsTheSame(oldItem: CustomerDetailItem, newItem: CustomerDetailItem) = oldItem.key == newItem.key
        override fun areContentsTheSame(oldItem: CustomerDetailItem, newItem: CustomerDetailItem) = oldItem == newItem
    }

    private companion object {
        const val TYPE_HEADER = 0
        const val TYPE_SECTION = 1
        const val TYPE_NOTE = 2
        const val TYPE_ROW = 3
    }
}
