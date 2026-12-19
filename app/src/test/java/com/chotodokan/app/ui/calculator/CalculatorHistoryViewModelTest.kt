package com.chotodokan.app.ui.calculator

import android.database.sqlite.SQLiteException
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.chotodokan.app.R
import com.chotodokan.app.data.dao.CalculationDao
import com.chotodokan.app.data.db.AppDatabase
import com.chotodokan.app.data.directInMemoryDatabase
import com.chotodokan.app.data.entity.CalculationEntity
import com.chotodokan.app.data.repository.CalculationRepository
import com.chotodokan.app.data.value
import com.chotodokan.app.ui.common.viewModelFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import java.time.ZoneId
import java.time.ZonedDateTime

/** হিসাবের ইতিহাস logic (M9): rows in Bengali, newest first, and "সব মুছুন". */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
@Config(sdk = [26, 35])
class CalculatorHistoryViewModelTest {

    private val dispatcher = UnconfinedTestDispatcher()
    private val collectors = CoroutineScope(dispatcher + Job())
    private val store = ViewModelStore()
    private val zone = ZoneId.of("Asia/Dhaka")
    private var now = millis(15, 5)
    private lateinit var db: AppDatabase
    private lateinit var repository: CalculationRepository

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        db = directInMemoryDatabase()
        repository = CalculationRepository(db.calculationDao(), clock = { now })
    }

    @After
    fun tearDown() {
        collectors.cancel()
        store.clear()
        db.close()
        Dispatchers.resetMain()
    }

    /** 17 December 2026 at [hour]:[minute] in Dhaka. */
    private fun millis(hour: Int, minute: Int) =
        ZonedDateTime.of(2026, 12, 17, hour, minute, 0, 0, zone).toInstant().toEpochMilli()

    private fun open(repo: CalculationRepository = repository): CalculatorHistoryViewModel {
        val viewModel = ViewModelProvider(
            store,
            viewModelFactory { CalculatorHistoryViewModel(repo, zone = { zone }) },
        )["history-${System.nanoTime()}", CalculatorHistoryViewModel::class.java]
        collectors.launch { viewModel.uiState.collect { } }
        return viewModel
    }

    private fun CalculatorHistoryViewModel.waitFor(check: (CalculatorHistoryUiState) -> Boolean): CalculatorHistoryUiState {
        val deadline = System.currentTimeMillis() + 5_000
        while (!check(uiState.value) && System.currentTimeMillis() < deadline) {
            ShadowLooper.idleMainLooper()
            Thread.sleep(5)
        }
        return uiState.value.also { assertTrue("state never matched: $it", check(it)) }
    }

    private fun CalculatorHistoryViewModel.nextEvent(): CalculatorHistoryEvent = runBlocking {
        var event: CalculatorHistoryEvent? = null
        val job = collectors.launch { event = events.first() }
        val deadline = System.currentTimeMillis() + 5_000
        while (event == null && System.currentTimeMillis() < deadline) {
            ShadowLooper.idleMainLooper()
            Thread.sleep(5)
        }
        job.cancel()
        checkNotNull(event) { "no event" }
    }

    private fun add(expression: String, result: String, hour: Int, minute: Int) = runBlocking {
        now = millis(hour, minute)
        repository.add(expression, result).value()
    }

    @Test
    fun empty_saysSo() {
        val state = open().waitFor { !it.isLoading }
        assertTrue(state.isEmpty)
        assertEquals(emptyList<CalculationRow>(), state.rows)
    }

    @Test
    fun rows_newestFirst_inBengali_withDateAndTime() {
        add("12 × 35", "420", 9, 30)
        add("1250.5 + 100000", "101250.5", 15, 5)
        val state = open().waitFor { it.rows.size == 2 }
        assertEquals(
            listOf(
                "১,২৫০.৫ + ১,০০,০০০ = ১,০১,২৫০.৫" to "১৭/১২/২০২৬, ১৫:০৫",
                "১২ × ৩৫ = ৪২০" to "১৭/১২/২০২৬, ০৯:৩০",
            ),
            state.rows.map { it.text to it.dateTime },
        )
        assertEquals("২", state.countText)
        assertFalse(state.isEmpty)
    }

    @Test
    fun newAnswers_showUpWithoutReopening() {
        val viewModel = open()
        viewModel.waitFor { it.isEmpty }
        add("2 + 2", "4", 10, 0)
        assertEquals("২ + ২ = ৪", viewModel.waitFor { it.rows.size == 1 }.rows.single().text)
    }

    @Test
    fun clear_removesEveryRow_andSaysSo() {
        add("2 + 2", "4", 10, 0)
        add("3 × 3", "9", 10, 1)
        val viewModel = open()
        viewModel.waitFor { it.rows.size == 2 }
        viewModel.onClearConfirmed()
        assertEquals(CalculatorHistoryEvent.ShowMessage(R.string.calculator_history_cleared), viewModel.nextEvent())
        assertTrue(viewModel.waitFor { it.isEmpty }.isEmpty)
        assertEquals(0, runBlocking { repository.observeAll().first() }.size)
    }

    @Test
    fun clearFailure_saysSo_andKeepsTheRows() {
        val rows = MutableStateFlow(listOf(CalculationEntity(id = 1, expression = "2 + 2", resultText = "4", createdAt = now)))
        val viewModel = open(CalculationRepository(object : CalculationDao {
            override suspend fun insert(calculation: CalculationEntity): Long = throw SQLiteException("broken")
            override fun observeAll(): Flow<List<CalculationEntity>> = rows
            override suspend fun clearAll(): Int = throw SQLiteException("broken")
        }))
        viewModel.waitFor { it.rows.size == 1 }
        viewModel.onClearConfirmed()
        assertEquals(CalculatorHistoryEvent.ShowMessage(R.string.calculator_history_clear_failed), viewModel.nextEvent())
        assertEquals(1, viewModel.uiState.value.rows.size)
    }

    @Test
    fun loadFailure_isShownAsFailed_notAsEmpty() {
        val viewModel = open(CalculationRepository(object : CalculationDao {
            override suspend fun insert(calculation: CalculationEntity): Long = 0
            override fun observeAll(): Flow<List<CalculationEntity>> = flow { throw SQLiteException("broken") }
            override suspend fun clearAll(): Int = 0
        }))
        val state = viewModel.waitFor { !it.isLoading }
        assertTrue(state.failed)
        assertFalse(state.isEmpty)
    }
}
