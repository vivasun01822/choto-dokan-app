package com.chotodokan.app.ui.calculator

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.chotodokan.app.R
import com.chotodokan.app.databinding.FragmentCalculatorHistoryBinding
import com.chotodokan.app.databinding.ItemCalculationBinding
import com.chotodokan.app.ui.common.appContainer
import com.chotodokan.app.ui.common.viewModelFactory
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.launch

/** হিসাবের ইতিহাস (Milestone 9): saved answers, newest first, and "সব মুছুন" with a confirmation. */
class CalculatorHistoryFragment : Fragment(R.layout.fragment_calculator_history) {

    private val viewModel: CalculatorHistoryViewModel by viewModels {
        viewModelFactory { CalculatorHistoryViewModel(appContainer.calculationRepository) }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val b = FragmentCalculatorHistoryBinding.bind(view)
        val adapter = CalculationAdapter()
        b.historyList.adapter = adapter
        b.clearButton.setOnClickListener { confirmClear() }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { viewModel.uiState.collect { render(b, adapter, it) } }
                viewModel.events.collect { event ->
                    when (event) {
                        is CalculatorHistoryEvent.ShowMessage ->
                            Toast.makeText(requireContext(), event.messageRes, Toast.LENGTH_LONG).show()
                    }
                }
            }
        }
    }

    private fun render(b: FragmentCalculatorHistoryBinding, adapter: CalculationAdapter, state: CalculatorHistoryUiState) {
        adapter.submitList(state.rows)
        b.historyList.isVisible = state.rows.isNotEmpty()
        b.countText.isVisible = state.rows.isNotEmpty()
        b.countText.text = getString(R.string.calculator_history_count, state.countText)
        b.clearButton.isVisible = state.rows.isNotEmpty()
        b.emptyText.isVisible = state.isEmpty || state.failed
        b.emptyText.setText(if (state.failed) R.string.calculator_history_load_failed else R.string.calculator_history_empty)
    }

    private fun confirmClear() {
        MaterialAlertDialogBuilder(requireContext())
            .setMessage(R.string.calculator_history_clear_confirm)
            .setPositiveButton(R.string.calculator_history_clear_yes) { _, _ -> viewModel.onClearConfirmed() }
            .setNegativeButton(R.string.dialog_no, null)
            .show()
    }
}

/** Rows of হিসাবের ইতিহাস: "১২ × ৩৫ = ৪২০" and the date and time. Not tappable. */
private class CalculationAdapter : ListAdapter<CalculationRow, CalculationAdapter.Holder>(Diff) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder =
        Holder(ItemCalculationBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun onBindViewHolder(holder: Holder, position: Int) = holder.bind(getItem(position))

    class Holder(private val binding: ItemCalculationBinding) : RecyclerView.ViewHolder(binding.root) {
        fun bind(row: CalculationRow) {
            binding.calculationText.text = row.text
            binding.calculationTime.text = row.dateTime
        }
    }

    private object Diff : DiffUtil.ItemCallback<CalculationRow>() {
        override fun areItemsTheSame(oldItem: CalculationRow, newItem: CalculationRow) = oldItem.id == newItem.id
        override fun areContentsTheSame(oldItem: CalculationRow, newItem: CalculationRow) = oldItem == newItem
    }
}
