package com.chotodokan.app.ui.invoice

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.chotodokan.app.R
import com.chotodokan.app.databinding.ItemInvoiceLineBinding

/** Actions on one line of a new invoice, by its position in the draft. */
interface DraftLineActions {
    fun onDecrement(index: Int)
    fun onIncrement(index: Int)
    fun onEditQuantity(index: Int)
    fun onEditPrice(index: Int)
    fun onRemove(index: Int)
}

/** Lines of নতুন ইনভয়েস. Every action is a labelled button of at least 56dp. */
class DraftLineAdapter(
    private val actions: DraftLineActions,
) : ListAdapter<DraftLineRow, DraftLineAdapter.Holder>(Diff) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder =
        Holder(ItemInvoiceLineBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun onBindViewHolder(holder: Holder, position: Int) = holder.bind(getItem(position))

    inner class Holder(private val binding: ItemInvoiceLineBinding) : RecyclerView.ViewHolder(binding.root) {
        fun bind(row: DraftLineRow) = with(binding) {
            val context = root.context
            lineName.text = row.name
            linePrice.text = context.getString(R.string.invoice_line_unit_price, row.unitPriceText, row.unit)
            quantityButton.text = row.quantityText
            quantityButton.contentDescription = context.getString(R.string.invoice_line_quantity_description, row.quantityText)
            lineUnit.text = row.unit
            lineTotal.text = context.getString(R.string.invoice_line_total, row.lineTotalText)
            belowCostWarning.isVisible = row.belowCostText != null
            row.belowCostText?.let { belowCostWarning.text = context.getString(R.string.invoice_line_below_cost, it) }
            minusButton.isEnabled = row.canDecrement

            minusButton.setOnClickListener { actions.onDecrement(row.index) }
            plusButton.setOnClickListener { actions.onIncrement(row.index) }
            quantityButton.setOnClickListener { actions.onEditQuantity(row.index) }
            changePriceButton.setOnClickListener { actions.onEditPrice(row.index) }
            removeButton.setOnClickListener { actions.onRemove(row.index) }
        }
    }

    private object Diff : DiffUtil.ItemCallback<DraftLineRow>() {
        override fun areItemsTheSame(oldItem: DraftLineRow, newItem: DraftLineRow) = oldItem.index == newItem.index
        override fun areContentsTheSame(oldItem: DraftLineRow, newItem: DraftLineRow) = oldItem == newItem
    }
}
