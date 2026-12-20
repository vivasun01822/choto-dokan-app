package com.chotodokan.app.ui.backup

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.chotodokan.app.R
import com.chotodokan.app.data.backup.AutoBackupScheduler
import com.chotodokan.app.data.drive.DriveToken
import com.chotodokan.app.data.local.AutoBackupProblem
import com.chotodokan.app.data.local.AutoBackupStore
import com.chotodokan.app.domain.backup.AutoBackupKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.time.ZoneId

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class AutoBackupViewModelTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val store = AutoBackupStore(context)
    private val scheduler = FakeScheduler()
    private val dispatcher = UnconfinedTestDispatcher()
    private val now = 1_766_169_600_000L // 2026-12-19 18:40 in Dhaka is near this
    private val dhaka = ZoneId.of("Asia/Dhaka")

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun viewModel(handle: SavedStateHandle = SavedStateHandle()) =
        AutoBackupViewModel(store, scheduler, handle, clock = { now }, zone = { dhaka }, ioDispatcher = dispatcher)

    @Test
    fun turningOn_picksAnAccount_asksGoogle_thenPlansTheMidnightRun() = runTest(dispatcher) {
        val vm = viewModel()
        val events = mutableListOf<AutoBackupEvent>()
        backgroundScope.launch { vm.events.collect { events += it } }
        backgroundScope.launch { vm.uiState.collect {} }
        assertFalse(vm.uiState.value.enabled)

        vm.onChooseAccountClicked()
        assertEquals(AutoBackupEvent.PickAccount(null), events.last())
        vm.onAccountPicked(null) // chooser closed: nothing happens
        assertEquals(1, events.size)

        vm.onAccountPicked("rahim.store@gmail.com")
        assertEquals(AutoBackupEvent.Authorize("rahim.store@gmail.com"), events.last())
        assertTrue(vm.uiState.value.connecting)

        vm.onAuthorizationResult(DriveToken.Ready("token"))
        val state = vm.uiState.value
        assertTrue(state.enabled)
        assertFalse(state.connecting)
        assertEquals("rahim.store@gmail.com", state.account)
        assertEquals(R.string.auto_backup_turned_on, state.message)
        assertEquals(1, scheduler.ensured)
        assertTrue(store.read().enabled)
        assertEquals(now, store.read().enabledAt)
    }

    @Test
    fun saidNoOrNotSetUp_staysOff_withTheReason() = runTest(dispatcher) {
        val vm = viewModel()
        backgroundScope.launch { vm.uiState.collect {} }
        for ((answer, text) in listOf(
            DriveToken.NeedsOwner to R.string.auto_backup_declined,
            DriveToken.NotSetUp to R.string.auto_backup_problem_not_set_up,
            DriveToken.NoPlayServices to R.string.auto_backup_problem_no_play_services,
            DriveToken.Unreachable to R.string.auto_backup_problem_no_internet,
        )) {
            vm.onAccountPicked("rahim.store@gmail.com")
            vm.onAuthorizationResult(answer)
            assertFalse(vm.uiState.value.enabled)
            assertFalse(vm.uiState.value.connecting)
            assertEquals(text, vm.uiState.value.message)
            assertTrue(vm.uiState.value.messageIsError)
        }
        assertEquals(0, scheduler.ensured)

        // Another refusal keeps Google's code for the owner, and is not called "no internet".
        vm.onAccountPicked("rahim.store@gmail.com")
        vm.onAuthorizationResult(DriveToken.Failed(8))
        assertEquals(R.string.auto_backup_auth_failed, vm.uiState.value.message)
        assertEquals(8, vm.uiState.value.googleCode)
        vm.onAccountPicked("rahim.store@gmail.com")
        vm.onAuthorizationResult(DriveToken.NotSetUp, googleCode = 10)
        assertEquals(10, vm.uiState.value.googleCode)
    }

    @Test
    fun thePickedAccount_survivesTheScreenBeingRebuilt() = runTest(dispatcher) {
        val handle = SavedStateHandle()
        viewModel(handle).onAccountPicked("rahim.store@gmail.com")
        val rebuilt = viewModel(handle)
        backgroundScope.launch { rebuilt.uiState.collect {} }
        rebuilt.onAuthorizationResult(DriveToken.Ready("token"))
        assertEquals("rahim.store@gmail.com", rebuilt.uiState.value.account)
        assertTrue(rebuilt.uiState.value.enabled)
    }

    @Test
    fun backupNow_andTurnOff() = runTest(dispatcher) {
        store.turnOn("rahim.store@gmail.com", now)
        val vm = viewModel()
        backgroundScope.launch { vm.uiState.collect {} }
        vm.onBackupNowClicked()
        assertEquals(1, scheduler.now)
        assertEquals(R.string.auto_backup_queued, vm.uiState.value.message)

        vm.onTurnOffClicked()
        assertFalse(vm.uiState.value.enabled)
        assertEquals(1, scheduler.cancelled)
        assertEquals(R.string.auto_backup_turned_off, vm.uiState.value.message)
        // The account is remembered for turning it on again.
        assertEquals("rahim.store@gmail.com", vm.uiState.value.account)
        vm.onBackupNowClicked()
        assertEquals(1, scheduler.now)
    }

    @Test
    fun theScreenShows_whatTheNightlyRunsWrote() = runTest(dispatcher) {
        store.turnOn("rahim.store@gmail.com", now - 100_000)
        val vm = viewModel()
        backgroundScope.launch { vm.uiState.collect {} }
        assertNull(vm.uiState.value.lastDaily)

        store.recordProblem(AutoBackupProblem.NO_INTERNET, now - 50_000)
        assertEquals(R.string.auto_backup_problem_no_internet, vm.uiState.first { it.problem != null }.problem)
        assertTrue(vm.uiState.value.problemAt!!.isNotBlank())

        store.recordSuccess(AutoBackupKind.DAILY, now - 10_000)
        val afterSuccess = vm.uiState.first { it.lastDaily != null }
        assertNull(afterSuccess.problem)
        assertNull(afterSuccess.lastMonthly)

        store.recordSuccess(AutoBackupKind.MONTHLY, now)
        assertTrue(vm.uiState.first { it.lastMonthly != null }.lastMonthly!!.isNotBlank())
    }

    private class FakeScheduler : AutoBackupScheduler {
        var ensured = 0
        var now = 0
        var cancelled = 0
        override fun ensureScheduled() { ensured++ }
        override fun backupNow() { now++ }
        override fun cancelAll() { cancelled++ }
    }
}
