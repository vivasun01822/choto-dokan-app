package com.chotodokan.app.ui.settings

import androidx.annotation.StringRes
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chotodokan.app.R
import com.chotodokan.app.data.local.PdfSettingsStore
import com.chotodokan.app.domain.pdf.PdfPaperSize
import com.chotodokan.app.domain.pdf.PdfSettings
import com.chotodokan.app.pdf.PdfError
import com.chotodokan.app.pdf.PdfResult
import com.chotodokan.app.pdf.SamplePdfMaker
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

data class PdfSettingsUiState(
    val paperSize: PdfPaperSize = PdfPaperSize.A4,
    val showCustomerPhone: Boolean = true,
    val showPaymentLines: Boolean = true,
    val isSaving: Boolean = false,
    /** True while the sample PDF is being made; the sample button is disabled meanwhile. */
    val isMakingSample: Boolean = false,
)

sealed interface PdfSettingsEvent {
    /** Put the saved closing line into its field (once, when the screen opens). */
    data class FillClosingNote(val text: String) : PdfSettingsEvent

    /** Open the sample PDF in the phone's print preview, on paper of [paperSize]. */
    data class ShowSample(val file: File, val title: String, val pageCount: Int, val paperSize: PdfPaperSize) :
        PdfSettingsEvent

    data class ShowMessage(@StringRes val messageRes: Int) : PdfSettingsEvent

    /** Saved: go back to সেটিংস. */
    data object Saved : PdfSettingsEvent
}

/**
 * ইনভয়েস PDF (M11): paper size, whether the customer's phone and the জমা/বাকি lines are printed,
 * and the closing line. Nothing changes until "সংরক্ষণ করুন"; "নমুনা দেখুন" shows a made-up
 * invoice with the choices on screen. The choices on screen survive rotation and process death.
 */
class PdfSettingsViewModel(
    private val store: PdfSettingsStore,
    private val sampleMaker: SamplePdfMaker,
    /** The app's own closing line, "কেনাকাটার জন্য ধন্যবাদ", from strings.xml. */
    private val defaultClosingNote: String,
    private val savedState: SavedStateHandle,
) : ViewModel() {

    private val _uiState: MutableStateFlow<PdfSettingsUiState>
    val uiState: StateFlow<PdfSettingsUiState>

    private val _events = Channel<PdfSettingsEvent>(Channel.BUFFERED)
    val events: Flow<PdfSettingsEvent> = _events.receiveAsFlow()

    init {
        val restored = savedState.get<String>(KEY_PAPER)
        val initial = if (restored != null) {
            PdfSettingsUiState(
                paperSize = PdfPaperSize.entries.firstOrNull { it.name == restored } ?: PdfPaperSize.A4,
                showCustomerPhone = savedState.get<Boolean>(KEY_PHONE) ?: true,
                showPaymentLines = savedState.get<Boolean>(KEY_PAYMENT) ?: true,
            )
        } else {
            val saved = try {
                store.pdfSettings()
            } catch (e: Exception) {
                PdfSettings()
            }
            // The field shows the line that is printed now, so the owner can see and edit it.
            _events.trySend(PdfSettingsEvent.FillClosingNote(saved.closingNote ?: defaultClosingNote))
            PdfSettingsUiState(saved.paperSize, saved.showCustomerPhone, saved.showPaymentLines)
        }
        _uiState = MutableStateFlow(initial)
        uiState = _uiState.asStateFlow()
        remember(initial)
    }

    fun onPaperSizeChosen(size: PdfPaperSize) = change { it.copy(paperSize = size) }

    fun onCustomerPhoneChanged(show: Boolean) = change { it.copy(showCustomerPhone = show) }

    fun onPaymentLinesChanged(show: Boolean) = change { it.copy(showPaymentLines = show) }

    fun onSampleClicked(closingNote: String) {
        if (_uiState.value.isMakingSample) return
        val settings = settingsFrom(closingNote)
        _uiState.update { it.copy(isMakingSample = true) }
        viewModelScope.launch {
            val result = try {
                sampleMaker.makeSample(settings)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                PdfResult.Failed(PdfError.FAILED)
            }
            _uiState.update { it.copy(isMakingSample = false) }
            _events.send(
                when (result) {
                    is PdfResult.Ready -> PdfSettingsEvent.ShowSample(result.file, result.title, result.pageCount, settings.paperSize)
                    is PdfResult.Failed -> PdfSettingsEvent.ShowMessage(
                        if (result.error == PdfError.STORAGE_FULL) R.string.error_storage_full else R.string.pdf_error_failed,
                    )
                },
            )
        }
    }

    fun onSaveClicked(closingNote: String) {
        if (_uiState.value.isSaving) return
        val settings = settingsFrom(closingNote)
        _uiState.update { it.copy(isSaving = true) }
        viewModelScope.launch {
            val saved = try {
                store.setPdfSettings(settings)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                false
            }
            _uiState.update { it.copy(isSaving = false) }
            if (saved) {
                _events.send(PdfSettingsEvent.ShowMessage(R.string.pdf_settings_saved))
                _events.send(PdfSettingsEvent.Saved)
            } else {
                _events.send(PdfSettingsEvent.ShowMessage(R.string.error_save_failed))
            }
        }
    }

    private fun settingsFrom(closingNote: String): PdfSettings {
        val state = _uiState.value
        return PdfSettings(
            paperSize = state.paperSize,
            showCustomerPhone = state.showCustomerPhone,
            showPaymentLines = state.showPaymentLines,
            // Left as the app's own line: saved as "never changed" (null).
            closingNote = PdfSettings.cleanClosingNote(closingNote).takeIf { it != defaultClosingNote },
        )
    }

    private fun change(transform: (PdfSettingsUiState) -> PdfSettingsUiState) {
        _uiState.update(transform)
        remember(_uiState.value)
    }

    private fun remember(state: PdfSettingsUiState) {
        savedState[KEY_PAPER] = state.paperSize.name
        savedState[KEY_PHONE] = state.showCustomerPhone
        savedState[KEY_PAYMENT] = state.showPaymentLines
    }

    private companion object {
        const val KEY_PAPER = "pdfPaper"
        const val KEY_PHONE = "pdfPhone"
        const val KEY_PAYMENT = "pdfPayment"
    }
}
