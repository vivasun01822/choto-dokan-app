package com.chotodokan.app.ui.invoice

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.recyclerview.widget.RecyclerView
import com.chotodokan.app.R
import com.chotodokan.app.databinding.ItemInvoiceListHeaderBinding
import com.chotodokan.app.domain.invoice.InvoiceDateFilter
import com.chotodokan.app.domain.report.DayRange

/**
 * The one item at the top of the ইনভয়েস list (A21): the শুরু and শেষ buttons for তারিখ বাছুন,
 * the count and sales total of the days shown, and the empty message with "সব ইনভয়েস দেখুন".
 * It scrolls away with the rows, so a small phone at large text keeps room for them. A new
 * state is drawn straight onto the item on screen (no change animation on every filter tap).
 */
class InvoiceListHeaderAdapter(
    private val onStartClick: () -> Unit,
    private val onEndClick: () -> Unit,
    private val onShowAllClick: () -> Unit,
) : RecyclerView.Adapter<InvoiceListHeaderAdapter.Holder>() {

    private var state: InvoiceListUiState? = null
    private var shown: Holder? = null

    fun submit(newState: InvoiceListUiState) {
        val first = state == null
        state = newState
        val holder = shown
        when {
            first -> notifyItemInserted(0)
            holder != null -> holder.bind(newState)
            else -> notifyItemChanged(0)
        }
    }

    override fun getItemCount(): Int = if (state == null) 0 else 1

    override fun getItemViewType(position: Int): Int = R.layout.item_invoice_list_header

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder =
        Holder(ItemInvoiceListHeaderBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun onBindViewHolder(holder: Holder, position: Int) {
        shown = holder
        state?.let(holder::bind)
    }

    override fun onViewRecycled(holder: Holder) {
        if (shown === holder) shown = null
    }

    override fun onDetachedFromRecyclerView(recyclerView: RecyclerView) {
        shown = null
    }

    inner class Holder(private val b: ItemInvoiceListHeaderBinding) : RecyclerView.ViewHolder(b.root) {
        init {
            b.invoiceStartButton.setOnClickListener { onStartClick() }
            b.invoiceEndButton.setOnClickListener { onEndClick() }
            b.showAllButton.setOnClickListener { onShowAllClick() }
        }

        fun bind(state: InvoiceListUiState) = with(b) {
            val context = root.context
            customBox.isVisible = state.filter == InvoiceDateFilter.CUSTOM
            invoiceStartButton.text =
                context.getString(R.string.invoice_start_button, InvoiceListViewModel.dayText(state.customDays.start))
            invoiceEndButton.text =
                context.getString(R.string.invoice_end_button, InvoiceListViewModel.dayText(state.customDays.end))

            rangeText.text = rangeText(state.days)
            val summary = state.summary
            summaryText.text = summary?.let { context.getString(R.string.invoice_summary, it.countText, it.salesText) } ?: ""
            cancelledText.isVisible = summary?.cancelledText != null
            summary?.cancelledText?.let { cancelledText.text = context.getString(R.string.invoice_summary_cancelled, it) }

            val empty = !state.isLoading && state.emptyMessage != null
            emptyBox.isVisible = empty
            emptyText.isVisible = empty
            state.emptyMessage?.let { emptyText.setText(it) }
            showAllButton.isVisible = state.showAllButton
        }

        private fun rangeText(days: DayRange?): String {
            val context = b.root.context
            return when {
                days == null -> context.getString(R.string.invoice_range_all)
                days.isSingleDay -> context.getString(R.string.invoice_range_one_day, InvoiceListViewModel.dayText(days.start))
                else -> context.getString(
                    R.string.invoice_range_days,
                    InvoiceListViewModel.dayText(days.start),
                    InvoiceListViewModel.dayText(days.end),
                )
            }
        }
    }
}
