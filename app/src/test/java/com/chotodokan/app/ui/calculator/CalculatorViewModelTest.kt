package com.chotodokan.app.ui.calculator

import android.database.sqlite.SQLiteException
import android.database.sqlite.SQLiteFullException
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.chotodokan.app.R
import com.chotodokan.app.data.dao.CalculationDao
import com.chotodokan.app.data.db.AppDatabase
import com.chotodokan.app.data.directInMemoryDatabase
import com.chotodokan.app.data.entity.CalculationEntity
import com.chotodokan.app.data.repository.CalculationRepository
import com.chotodokan.app.domain.calculator.CalcKey
import com.chotodokan.app.domain.calculator.CalcOperator
import com.chotodokan.app.ui.common.viewModelFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

/** হিসাব screen logic (M9): the display, saving each answer once, errors and process death. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
@Config(sdk = [26, 35])
class CalculatorViewModelTest {

    private val dispatcher = UnconfinedTestDispatcher()
    private val collectors = CoroutineScope(dispatcher + Job())
    private val store = ViewModelStore()
    private lateinit var db: AppDatabase
    private lateinit var repository: CalculationRepository

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        db = directInMemoryDatabase()
        repository = CalculationRepository(db.calculationDao(), clock = { 1_000L })
    }

    @After
    fun tearDown() {
        collectors.cancel()
        store.clear()
        db.close()
        Dispatchers.resetMain()
    }

    private fun open(
        handle: SavedStateHandle = SavedStateHandle(),
        repo: CalculationRepository = repository,
    ): CalculatorViewModel {
        val viewModel = ViewModelProvider(
            store,
            viewModelFactory { CalculatorViewModel(repo, handle) },
        )["calculator-${System.nanoTime()}", CalculatorViewModel::class.java]
        collectors.launch { viewModel.uiState.collect { } }
        return viewModel
    }

    /** Presses one key per character: digits, `+ − × ÷ . = C <`. */
    private fun CalculatorViewModel.type(text: String) {
        for (ch in text.filterNot { it == ' ' }) {
            onKey(
                when (ch) {
                    in '0'..'9' -> CalcKey.Digit(ch - '0')
                    '.' -> CalcKey.Point
                    '+' -> CalcKey.Operator(CalcOperator.PLUS)
                    '−' -> CalcKey.Operator(CalcOperator.MINUS)
                    '×' -> CalcKey.Operator(CalcOperator.TIMES)
                    '÷' -> CalcKey.Operator(CalcOperator.DIVIDE)
                    '=' -> CalcKey.Equals
                    'C' -> CalcKey.Clear
                    '<' -> CalcKey.Backspace
                    else -> error("No key for $ch")
                },
            )
        }
    }

    private fun CalculatorViewModel.waitForSave(): CalculatorUiState {
        val deadline = System.currentTimeMillis() + 5_000
        while (uiState.value.saved == null && System.currentTimeMillis() < deadline) {
            ShadowLooper.idleMainLooper()
            Thread.sleep(5)
        }
        return uiState.value
    }

    private fun history(): List<CalculationEntity> = runBlocking { repository.observeAll().first() }

    @Test
    fun startsAtZero() {
        val state = open().uiState.value
        assertEquals("", state.expressionLine)
        assertEquals("০", state.mainLine)
        assertNull(state.errorMessage)
        assertNull(state.saveMessage)
    }

    @Test
    fun typing_showsBengaliDigits_andGrouping() {
        val viewModel = open()
        viewModel.type("12345 × 3")
        assertEquals("১২,৩৪৫ × ৩", viewModel.uiState.value.mainLine)
        assertEquals("", viewModel.uiState.value.expressionLine)
    }

    @Test
    fun equals_showsTheAnswer_andSavesItOnce() {
        val viewModel = open()
        viewModel.type("12 × 35 =")
        val state = viewModel.waitForSave()
        assertEquals("১২ × ৩৫ =", state.expressionLine)
        assertEquals("৪২০", state.mainLine)
        assertEquals(SaveStatus.SAVED, state.saved)
        assertEquals(R.string.calculator_saved, state.saveMessage)
        assertEquals(listOf("12 × 35" to "420"), history().map { it.expression to it.resultText })

        // "=" again saves nothing more.
        viewModel.type("=")
        assertEquals(1, history().size)
        assertEquals(SaveStatus.SAVED, viewModel.uiState.value.saved)
    }

    @Test
    fun anOperatorContinuesFromTheAnswer_andTheNextAnswerIsSavedToo() {
        val viewModel = open()
        viewModel.type("10 ÷ 4 =")
        viewModel.waitForSave()
        viewModel.type("×")
        assertEquals("২.৫ ×", viewModel.uiState.value.mainLine)
        assertNull("the saved line goes once a key is pressed", viewModel.uiState.value.saveMessage)
        viewModel.type("2 =")
        assertEquals("৫", viewModel.waitForSave().mainLine)
        assertEquals(listOf("2.5 × 2" to "5", "10 ÷ 4" to "2.5"), history().map { it.expression to it.resultText })
    }

    @Test
    fun divideByZero_showsAMessage_andSavesNothing() {
        val viewModel = open()
        viewModel.type("5 ÷ 0 =")
        val state = viewModel.uiState.value
        assertEquals("৫ ÷ ০ =", state.expressionLine)
        assertEquals(R.string.calculator_error_divide_by_zero, state.errorMessage)
        assertNull(state.saveMessage)
        assertEquals(0, history().size)

        viewModel.type("7")
        assertNull(viewModel.uiState.value.errorMessage)
        assertEquals("৭", viewModel.uiState.value.mainLine)
    }

    @Test
    fun tooLarge_showsAMessage_andSavesNothing() {
        val viewModel = open()
        viewModel.type("999999999999 × 999999999999 =")
        assertEquals(R.string.calculator_error_too_large, viewModel.uiState.value.errorMessage)
        assertEquals(0, history().size)
    }

    @Test
    fun clearAndBackspace() {
        val viewModel = open()
        viewModel.type("12 + 34 <")
        assertEquals("১২ + ৩", viewModel.uiState.value.mainLine)
        viewModel.type("C")
        assertEquals("০", viewModel.uiState.value.mainLine)
    }

    @Test
    fun processDeath_keepsTheCalculationBeingTyped() {
        val handle = SavedStateHandle()
        open(handle).type("12 + 3.5 ×")
        val restored = open(SavedStateHandle(handle.keys().associateWith { handle.get<Any>(it) }))
        assertEquals("১২ + ৩.৫ ×", restored.uiState.value.mainLine)
        restored.type("2 =")
        assertEquals("১৯", restored.waitForSave().mainLine)
    }

    @Test
    fun processDeath_keepsTheAnswerAndItsSavedLine_withoutSavingAgain() {
        val handle = SavedStateHandle()
        open(handle).apply {
            type("7 × 6 =")
            waitForSave()
        }
        val restored = open(SavedStateHandle(handle.keys().associateWith { handle.get<Any>(it) }))
        val state = restored.uiState.value
        assertEquals("৭ × ৬ =", state.expressionLine)
        assertEquals("৪২", state.mainLine)
        assertEquals(SaveStatus.SAVED, state.saved)
        restored.type("=")
        assertEquals(1, history().size)
    }

    @Test
    fun storageFull_saysSo_butKeepsTheAnswer() {
        val viewModel = open(repo = CalculationRepository(FailingDao(SQLiteFullException("full"))))
        viewModel.type("2 + 2 =")
        val state = viewModel.waitForSave()
        assertEquals("৪", state.mainLine)
        assertEquals(SaveStatus.STORAGE_FULL, state.saved)
        assertEquals(R.string.error_storage_full, state.saveMessage)
    }

    @Test
    fun otherDatabaseFailure_saysTheAnswerWasNotSaved() {
        val viewModel = open(repo = CalculationRepository(FailingDao(SQLiteException("broken"))))
        viewModel.type("2 + 2 =")
        assertEquals(R.string.calculator_save_failed, viewModel.waitForSave().saveMessage)
    }

    /** A history table that cannot be written. */
    private class FailingDao(private val error: SQLiteException) : CalculationDao {
        override suspend fun insert(calculation: CalculationEntity): Long = throw error
        override fun observeAll(): Flow<List<CalculationEntity>> = flowOf(emptyList())
        override suspend fun clearAll(): Int = throw error
    }
}
