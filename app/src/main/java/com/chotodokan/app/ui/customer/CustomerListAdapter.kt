package com.chotodokan.app.ui.customer

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.chotodokan.app.R
import com.chotodokan.app.databinding.ItemCustomerBinding

/** Rows of the customer list: name, phone and due. */
class CustomerListAdapter(
    private val onClick: (CustomerRow) -> Unit,
) : ListAdapter<CustomerRow, CustomerListAdapter.Holder>(Diff) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder =
        Holder(ItemCustomerBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun onBindViewHolder(holder: Holder, position: Int) = holder.bind(getItem(position))

    inner class Holder(private val binding: ItemCustomerBinding) : RecyclerView.ViewHolder(binding.root) {
        fun bind(row: CustomerRow) {
            val context = binding.root.context
            binding.customerName.text = row.name
            binding.customerPhone.text = row.phoneText ?: context.getString(R.string.customer_no_phone)
            binding.customerDue.text = context.dueText(row.dueStatus, row.dueAmountText)
            binding.root.setOnClickListener { onClick(row) }
        }
    }

    private object Diff : DiffUtil.ItemCallback<CustomerRow>() {
        override fun areItemsTheSame(oldItem: CustomerRow, newItem: CustomerRow) = oldItem.id == newItem.id
        override fun areContentsTheSame(oldItem: CustomerRow, newItem: CustomerRow) = oldItem == newItem
    }
}
