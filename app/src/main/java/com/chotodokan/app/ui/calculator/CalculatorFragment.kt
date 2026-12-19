package com.chotodokan.app.ui.calculator

import android.os.Bundle
import android.view.View
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import com.chotodokan.app.R
import com.chotodokan.app.databinding.FragmentCalculatorBinding
import com.chotodokan.app.domain.calculator.CalcKey
import com.chotodokan.app.domain.calculator.CalcOperator
import com.chotodokan.app.ui.common.appContainer
import com.chotodokan.app.ui.common.savedStateViewModelFactory
import kotlinx.coroutines.launch

/** হিসাব (Milestone 9): the display, the link to the history and the big keys. */
class CalculatorFragment : Fragment(R.layout.fragment_calculator) {

    private val viewModel: CalculatorViewModel by viewModels {
        savedStateViewModelFactory { handle -> CalculatorViewModel(appContainer.calculationRepository, handle) }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val b = FragmentCalculatorBinding.bind(view)

        val keys = mapOf(
            b.key0 to CalcKey.Digit(0),
            b.key1 to CalcKey.Digit(1),
            b.key2 to CalcKey.Digit(2),
            b.key3 to CalcKey.Digit(3),
            b.key4 to CalcKey.Digit(4),
            b.key5 to CalcKey.Digit(5),
            b.key6 to CalcKey.Digit(6),
            b.key7 to CalcKey.Digit(7),
            b.key8 to CalcKey.Digit(8),
            b.key9 to CalcKey.Digit(9),
            b.key00 to CalcKey.DoubleZero,
            b.keyPoint to CalcKey.Point,
            b.keyPlus to CalcKey.Operator(CalcOperator.PLUS),
            b.keyMinus to CalcKey.Operator(CalcOperator.MINUS),
            b.keyTimes to CalcKey.Operator(CalcOperator.TIMES),
            b.keyDivide to CalcKey.Operator(CalcOperator.DIVIDE),
            b.keyEquals to CalcKey.Equals,
            b.keyClear to CalcKey.Clear,
            b.keyBackspace to CalcKey.Backspace,
        )
        for ((button, key) in keys) button.setOnClickListener { viewModel.onKey(key) }

        b.historyButton.setOnClickListener {
            findNavController().navigate(R.id.action_calculator_to_history)
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.uiState.collect { render(b, it) }
            }
        }
    }

    private fun render(b: FragmentCalculatorBinding, state: CalculatorUiState) {
        b.calcExpression.text = state.expressionLine
        b.calcMain.text = state.mainLine
        b.calcMain.isVisible = state.errorMessage == null
        b.calcError.isVisible = state.errorMessage != null
        state.errorMessage?.let(b.calcError::setText)
        // Invisible rather than gone, so the display does not jump when the line appears.
        val saveMessage = state.saveMessage
        b.calcSaved.visibility = if (saveMessage != null) View.VISIBLE else View.INVISIBLE
        if (saveMessage != null) b.calcSaved.setText(saveMessage)
        val failed = state.saved != null && state.saved != SaveStatus.SAVED
        b.calcSaved.setTextColor(requireContext().getColor(if (failed) R.color.error_red else R.color.text_secondary))
    }
}
