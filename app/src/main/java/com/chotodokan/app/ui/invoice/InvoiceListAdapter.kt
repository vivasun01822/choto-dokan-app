package com.chotodokan.app.ui.invoice

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.chotodokan.app.R
import com.chotodokan.app.databinding.ItemInvoiceBinding

/** Rows of the ইনভয়েস list: number and date, customer, total and "বাতিল" in words. */
class InvoiceListAdapter(
    private val onClick: (InvoiceRow) -> Unit,
) : ListAdapter<InvoiceRow, InvoiceListAdapter.Holder>(Diff) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder =
        Holder(ItemInvoiceBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun onBindViewHolder(holder: Holder, position: Int) = holder.bind(getItem(position))

    inner class Holder(private val binding: ItemInvoiceBinding) : RecyclerView.ViewHolder(binding.root) {
        fun bind(row: InvoiceRow) = with(binding) {
            val context = root.context
            invoiceTitle.text = context.getString(R.string.customer_invoice_row_title, row.numberText, row.dateText)
            invoiceCustomer.text = row.customerName
            invoiceTotal.text = context.getString(R.string.invoice_row_total, row.totalText)
            invoiceStatus.isVisible = row.isCancelled
            root.setOnClickListener { onClick(row) }
        }
    }

    private object Diff : DiffUtil.ItemCallback<InvoiceRow>() {
        override fun areItemsTheSame(oldItem: InvoiceRow, newItem: InvoiceRow) = oldItem.id == newItem.id
        override fun areContentsTheSame(oldItem: InvoiceRow, newItem: InvoiceRow) = oldItem == newItem
    }
}
