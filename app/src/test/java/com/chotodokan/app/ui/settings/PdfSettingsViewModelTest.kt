package com.chotodokan.app.ui.settings

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import com.chotodokan.app.R
import com.chotodokan.app.data.local.PdfSettingsStore
import com.chotodokan.app.domain.pdf.PdfPaperSize
import com.chotodokan.app.domain.pdf.PdfSettings
import com.chotodokan.app.pdf.PdfError
import com.chotodokan.app.pdf.PdfResult
import com.chotodokan.app.pdf.SamplePdfMaker
import com.chotodokan.app.ui.common.viewModelFactory
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File

/** ইনভয়েস PDF screen logic (M11): loading, the choices, the sample and saving. Plain JVM. */
@OptIn(ExperimentalCoroutinesApi::class)
class PdfSettingsViewModelTest {

    private val dispatcher = UnconfinedTestDispatcher()
    private val collectors = CoroutineScope(dispatcher + Job())
    private val store = ViewModelStore()
    private val settings = FakePdfStore()
    private val samples = FakeSampleMaker()
    private val events = mutableListOf<PdfSettingsEvent>()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        collectors.cancel()
        store.clear()
        Dispatchers.resetMain()
    }

    private fun viewModel(handle: SavedStateHandle = SavedStateHandle()): PdfSettingsViewModel {
        val viewModel = ViewModelProvider(
            store,
            viewModelFactory { PdfSettingsViewModel(settings, samples, DEFAULT, handle) },
        )[PdfSettingsViewModel::class.java]
        collectors.launch { viewModel.events.collect { events.add(it) } }
        return viewModel
    }

    @Test
    fun opening_withNothingSaved_showsTheDefaults_andTheAppsOwnClosingLine() {
        val vm = viewModel()
        assertEquals(PdfSettingsUiState(), vm.uiState.value)
        assertEquals(listOf(PdfSettingsEvent.FillClosingNote(DEFAULT)), events)
    }

    @Test
    fun opening_showsWhatWasSaved() {
        settings.saved = PdfSettings(PdfPaperSize.A5, showCustomerPhone = false, showPaymentLines = false, closingNote = "")
        val vm = viewModel()
        assertEquals(PdfSettingsUiState(PdfPaperSize.A5, showCustomerPhone = false, showPaymentLines = false), vm.uiState.value)
        assertEquals(listOf(PdfSettingsEvent.FillClosingNote("")), events)
    }

    @Test
    fun choicesOnScreen_surviveProcessDeath_andTheFieldIsNotFilledAgain() {
        val handle = SavedStateHandle()
        val first = viewModel(handle)
        first.onPaperSizeChosen(PdfPaperSize.A5)
        first.onCustomerPhoneChanged(false)
        store.clear()
        events.clear()

        val again = viewModel(SavedStateHandle(handle.keys().associateWith { handle.get<Any>(it) }))
        assertEquals(PdfSettingsUiState(PdfPaperSize.A5, showCustomerPhone = false, showPaymentLines = true), again.uiState.value)
        assertTrue(events.isEmpty())
        assertEquals(0, settings.saves)   // nothing is saved until সংরক্ষণ করুন
    }

    @Test
    fun save_writesTheChoices_cleansTheClosingLine_andGoesBack() {
        val vm = viewModel()
        events.clear()
        vm.onPaperSizeChosen(PdfPaperSize.A5)
        vm.onPaymentLinesChanged(false)
        vm.onSaveClicked("  আবার\n আসবেন  ")

        assertEquals(PdfSettings(PdfPaperSize.A5, showCustomerPhone = true, showPaymentLines = false, closingNote = "আবার আসবেন"), settings.saved)
        assertEquals(
            listOf(PdfSettingsEvent.ShowMessage(R.string.pdf_settings_saved), PdfSettingsEvent.Saved),
            events,
        )
    }

    @Test
    fun save_keepsTheAppsOwnLine_asNeverChanged_andABlankLine_asNone() {
        val vm = viewModel()
        vm.onSaveClicked(" $DEFAULT ")
        assertEquals(null, settings.saved.closingNote)
        vm.onSaveClicked("   ")
        assertEquals("", settings.saved.closingNote)
    }

    @Test
    fun save_thatFails_saysSo_andStaysOnTheScreen() {
        settings.result = false
        val vm = viewModel()
        events.clear()
        vm.onSaveClicked(DEFAULT)
        assertEquals(listOf(PdfSettingsEvent.ShowMessage(R.string.error_save_failed)), events)
        assertFalse(vm.uiState.value.isSaving)

        settings.throwOnSave = true
        events.clear()
        vm.onSaveClicked(DEFAULT)
        assertEquals(listOf(PdfSettingsEvent.ShowMessage(R.string.error_save_failed)), events)
    }

    @Test
    fun aSecondTapWhileSaving_isIgnored() {
        settings.gate = CompletableDeferred()
        val vm = viewModel()
        vm.onSaveClicked(DEFAULT)
        assertTrue(vm.uiState.value.isSaving)
        vm.onSaveClicked(DEFAULT)
        settings.gate!!.complete(Unit)
        assertEquals(1, settings.saves)
        assertFalse(vm.uiState.value.isSaving)
    }

    @Test
    fun sample_usesTheChoicesOnScreen_withoutSavingThem() {
        val vm = viewModel()
        events.clear()
        vm.onPaperSizeChosen(PdfPaperSize.A5)
        vm.onCustomerPhoneChanged(false)
        vm.onSampleClicked("আবার আসবেন")

        assertEquals(listOf(PdfSettings(PdfPaperSize.A5, showCustomerPhone = false, showPaymentLines = true, closingNote = "আবার আসবেন")), samples.asked)
        assertEquals(listOf(PdfSettingsEvent.ShowSample(samples.file, "নমুনা", 1, PdfPaperSize.A5)), events)
        assertEquals(0, settings.saves)
        assertFalse(vm.uiState.value.isMakingSample)
    }

    @Test
    fun sample_thatFails_saysSo() {
        val vm = viewModel()
        events.clear()
        samples.result = PdfResult.Failed(PdfError.STORAGE_FULL)
        vm.onSampleClicked(DEFAULT)
        samples.result = PdfResult.Failed(PdfError.FAILED)
        vm.onSampleClicked(DEFAULT)
        samples.throwOnMake = true
        vm.onSampleClicked(DEFAULT)
        assertEquals(
            listOf(
                PdfSettingsEvent.ShowMessage(R.string.error_storage_full),
                PdfSettingsEvent.ShowMessage(R.string.pdf_error_failed),
                PdfSettingsEvent.ShowMessage(R.string.pdf_error_failed),
            ),
            events,
        )
    }

    private class FakePdfStore : PdfSettingsStore {
        var saved = PdfSettings()
        var result = true
        var throwOnSave = false
        var saves = 0
        var gate: CompletableDeferred<Unit>? = null

        override fun pdfSettings(): PdfSettings = saved

        override suspend fun setPdfSettings(settings: PdfSettings): Boolean {
            saves++
            gate?.await()
            if (throwOnSave) throw IllegalStateException("disk")
            if (result) saved = settings
            return result
        }
    }

    private class FakeSampleMaker : SamplePdfMaker {
        val file = File("invoice-sample.pdf")
        val asked = mutableListOf<PdfSettings>()
        var result: PdfResult = PdfResult.Ready(file, 1, "নমুনা")
        var throwOnMake = false

        override suspend fun makeSample(settings: PdfSettings): PdfResult {
            asked += settings
            if (throwOnMake) throw IllegalStateException("render")
            return result
        }
    }

    private companion object {
        const val DEFAULT = "কেনাকাটার জন্য ধন্যবাদ"
    }
}
