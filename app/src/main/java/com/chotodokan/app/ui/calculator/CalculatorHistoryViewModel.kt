package com.chotodokan.app.ui.calculator

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chotodokan.app.R
import com.chotodokan.app.data.entity.CalculationEntity
import com.chotodokan.app.data.repository.CalculationRepository
import com.chotodokan.app.data.repository.WriteResult
import com.chotodokan.app.domain.BanglaDates
import com.chotodokan.app.domain.calculator.CalculatorText
import com.chotodokan.app.ui.report.ReportViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.ZoneId

/** One saved calculation, ready to show. */
data class CalculationRow(
    val id: Long,
    /** "১২ × ৩৫ = ৪২০". */
    val text: String,
    /** "১৭/১২/২০২৬, ১৫:০৫". */
    val dateTime: String,
)

data class CalculatorHistoryUiState(
    val isLoading: Boolean = true,
    val failed: Boolean = false,
    /** Newest first. */
    val rows: List<CalculationRow> = emptyList(),
    /** "১২", for "মোট ১২টি হিসাব". */
    val countText: String = "",
) {
    val isEmpty: Boolean get() = !isLoading && !failed && rows.isEmpty()
}

sealed interface CalculatorHistoryEvent {
    data class ShowMessage(@StringRes val messageRes: Int) : CalculatorHistoryEvent
}

/** হিসাবের ইতিহাস (Milestone 9): saved answers, newest first, and "সব মুছুন" after a confirmation. */
class CalculatorHistoryViewModel(
    private val repository: CalculationRepository,
    private val zone: () -> ZoneId = ZoneId::systemDefault,
) : ViewModel() {

    val uiState: StateFlow<CalculatorHistoryUiState> = repository.observeAll()
        .map { list ->
            CalculatorHistoryUiState(
                isLoading = false,
                rows = list.map { it.toRow() },
                countText = ReportViewModel.countText(list.size),
            )
        }
        .catch { emit(CalculatorHistoryUiState(isLoading = false, failed = true)) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), CalculatorHistoryUiState())

    private val _events = Channel<CalculatorHistoryEvent>(Channel.BUFFERED)
    val events: Flow<CalculatorHistoryEvent> = _events.receiveAsFlow()

    /** The owner said "হ্যাঁ, সব মুছুন". Only the calculator history is cleared. */
    fun onClearConfirmed() {
        viewModelScope.launch {
            val message = when (repository.clearAll()) {
                is WriteResult.Success -> R.string.calculator_history_cleared
                is WriteResult.Failure -> R.string.calculator_history_clear_failed
            }
            _events.send(CalculatorHistoryEvent.ShowMessage(message))
        }
    }

    private fun CalculationEntity.toRow() = CalculationRow(
        id = id,
        text = CalculatorText.withResult(expression, resultText),
        dateTime = BanglaDates.dateTime(createdAt, zone()),
    )

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}
