package com.chotodokan.app.ui.calculator

import androidx.annotation.StringRes
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chotodokan.app.R
import com.chotodokan.app.data.repository.CalculationRepository
import com.chotodokan.app.data.repository.WriteError
import com.chotodokan.app.data.repository.WriteResult
import com.chotodokan.app.domain.calculator.CalcAnswer
import com.chotodokan.app.domain.calculator.CalcError
import com.chotodokan.app.domain.calculator.CalcKey
import com.chotodokan.app.domain.calculator.CalculatorEngine
import com.chotodokan.app.domain.calculator.CalculatorState
import com.chotodokan.app.domain.calculator.CalculatorText
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** What the হিসাব display shows. */
data class CalculatorUiState(
    /** The small line above: "১২ × ৩৫ =" after "=", empty while typing. */
    val expressionLine: String = "",
    /** The big line: the calculation being typed, the answer, or empty when [errorMessage] is set. */
    val mainLine: String = CalculatorText.typing(CalculatorState()),
    /** Divide by zero or an answer too large, in words. */
    @StringRes val errorMessage: Int? = null,
    /** Whether the answer on screen went into the history; null before "=" and while it is written. */
    val saved: SaveStatus? = null,
) {
    /** "উত্তর ইতিহাসে জমা হয়েছে", or why it was not. */
    @get:StringRes
    val saveMessage: Int?
        get() = when (saved) {
            SaveStatus.SAVED -> R.string.calculator_saved
            SaveStatus.FAILED -> R.string.calculator_save_failed
            SaveStatus.STORAGE_FULL -> R.string.error_storage_full
            null -> null
        }
}

enum class SaveStatus { SAVED, FAILED, STORAGE_FULL }

/**
 * হিসাব screen (Milestone 9). The keys go through [CalculatorEngine]; each "=" with an answer
 * is saved once to the history ([CalculationRepository]). What is on the display survives
 * process death through the [SavedStateHandle]; a calculation that failed is never saved.
 */
class CalculatorViewModel(
    private val repository: CalculationRepository,
    private val savedState: SavedStateHandle,
) : ViewModel() {

    private var state: CalculatorState = CalculatorEngine.restore(savedState[KEY_STATE])
    private var saved: SaveStatus? = savedState.get<String>(KEY_SAVED)?.let { name ->
        SaveStatus.entries.firstOrNull { it.name == name }
    }

    private val _uiState = MutableStateFlow(render())
    val uiState: StateFlow<CalculatorUiState> = _uiState.asStateFlow()

    fun onKey(key: CalcKey) {
        val before = state
        val after = CalculatorEngine.press(before, key)
        if (after == before) return
        state = after
        savedState[KEY_STATE] = CalculatorEngine.save(after)
        val answer = after.answer
        setSaved(null)
        // The answer is shown at once; the line under it follows once it is in the history.
        if (answer is CalcAnswer.Value && before.answer == null) save(answer, after)
        publish()
    }

    private fun save(answer: CalcAnswer.Value, shown: CalculatorState) {
        viewModelScope.launch {
            val status = when (val result = repository.add(answer.expression, answer.result)) {
                is WriteResult.Success -> SaveStatus.SAVED
                is WriteResult.Failure ->
                    if (result.error == WriteError.StorageFull) SaveStatus.STORAGE_FULL else SaveStatus.FAILED
            }
            // Only for the answer it belongs to: the owner may already have pressed another key.
            if (state == shown) {
                setSaved(status)
                publish()
            }
        }
    }

    private fun setSaved(status: SaveStatus?) {
        saved = status
        savedState[KEY_SAVED] = status?.name
    }

    private fun publish() {
        _uiState.value = render()
    }

    private fun render(): CalculatorUiState = when (val answer = state.answer) {
        is CalcAnswer.Value -> CalculatorUiState(
            expressionLine = CalculatorText.display(answer.expression) + " =",
            mainLine = CalculatorText.display(answer.result),
            saved = saved,
        )
        is CalcAnswer.Failed -> CalculatorUiState(
            expressionLine = CalculatorText.display(answer.expression) + " =",
            mainLine = "",
            errorMessage = when (answer.error) {
                CalcError.DIVIDE_BY_ZERO -> R.string.calculator_error_divide_by_zero
                CalcError.TOO_LARGE -> R.string.calculator_error_too_large
            },
        )
        null -> CalculatorUiState(mainLine = CalculatorText.typing(state))
    }

    private companion object {
        const val KEY_STATE = "calculatorState"
        const val KEY_SAVED = "calculatorSaved"
    }
}
