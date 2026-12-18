package com.chotodokan.app.ui.backup

import android.net.Uri
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.chotodokan.app.AppRestarter
import com.chotodokan.app.R
import com.chotodokan.app.data.repository.BackupError
import com.chotodokan.app.data.repository.BackupOperations
import com.chotodokan.app.data.repository.BackupResult
import com.chotodokan.app.data.repository.RestoreApplyResult
import com.chotodokan.app.data.repository.RestoreCheckResult
import com.chotodokan.app.data.repository.RestoreError
import com.chotodokan.app.data.repository.StagedRestore
import com.chotodokan.app.domain.backup.BackupCounts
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.ZoneId
import java.time.ZonedDateTime

/** ব্যাকআপ screen logic (M10), with a fake in place of the real backup code. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class BackupViewModelTest {

    private val dispatcher = UnconfinedTestDispatcher()
    private val collectors = CoroutineScope(dispatcher + Job())
    private val store = ViewModelStore()
    private val zone = ZoneId.of("Asia/Dhaka")
    private val now = ZonedDateTime.of(2026, 12, 17, 21, 5, 0, 0, zone).toInstant().toEpochMilli()
    private val backupTime = ZonedDateTime.of(2026, 12, 10, 9, 30, 0, 0, zone).toInstant().toEpochMilli()
    private val target: Uri = Uri.parse("content://documents/backup.zip")
    private val staged = StagedRestore(File("staged"), backupTime, 1, BackupCounts(1200, 35, 5001, 98), shop = null)

    private val fake = FakeOperations()
    private var restarts = 0
    private val events = mutableListOf<BackupEvent>()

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

    private fun viewModel(): BackupViewModel {
        val viewModel = ViewModelProvider(
            store,
            viewModelFactory { BackupViewModel(fake, AppRestarter { restarts++ }, clock = { now }, zone = { zone }) },
        )[BackupViewModel::class.java]
        collectors.launch { viewModel.events.collect { events.add(it) } }
        return viewModel
    }

    @Test
    fun lastBackup_isShownOrNull() {
        assertNull(viewModel().uiState.value.lastBackup)

        store.clear()
        fake.lastBackup = backupTime
        assertEquals("১০/১২/২০২৬, ০৯:৩০", viewModel().uiState.value.lastBackup)
    }

    @Test
    fun backup_suggestsADatedFileName_thenSavesAndShowsCounts() {
        val viewModel = viewModel()

        viewModel.onBackupClicked()
        assertEquals(listOf(BackupEvent.PickSaveLocation("choto-dokan-backup-2026-12-17-2105.zip")), events)

        viewModel.onSaveLocationPicked(target)
        assertEquals(BackupBusy.BACKING_UP, viewModel.uiState.value.busy)

        fake.lastBackup = now
        fake.backup.complete(BackupResult.Saved(BackupCounts(1200, 35, 5001, 98), now))

        val state = viewModel.uiState.value
        assertNull(state.busy)
        assertEquals(BackupMessage.BackedUp(CountsText("১,২০০", "৩৫", "৫,০০১", "৯৮")), state.message)
        assertEquals("১৭/১২/২০২৬, ২১:০৫", state.lastBackup)
        assertEquals(listOf(target), fake.backupTargets)
    }

    @Test
    fun backingOutOfTheSaveScreen_doesNothing() {
        val viewModel = viewModel()
        viewModel.onBackupClicked()

        viewModel.onSaveLocationPicked(null)

        assertNull(viewModel.uiState.value.busy)
        assertTrue(fake.backupTargets.isEmpty())
    }

    @Test
    fun backupErrors_haveTheirOwnMessages() {
        val cases = mapOf(
            BackupError.STORAGE_FULL to R.string.backup_error_storage_full,
            BackupError.WRITE_FAILED to R.string.backup_error_write,
            BackupError.DATABASE_DAMAGED to R.string.backup_error_damaged,
        )
        for ((error, text) in cases) {
            store.clear()
            fake.backup = CompletableDeferred(BackupResult.Failed(error))
            val viewModel = viewModel()

            viewModel.onSaveLocationPicked(target)

            assertEquals(BackupMessage.Error(text), viewModel.uiState.value.message)
            assertNull(viewModel.uiState.value.lastBackup)
        }
    }

    @Test
    fun whileBusy_buttonsDoNothing() {
        val viewModel = viewModel()
        viewModel.onSaveLocationPicked(target)

        viewModel.onBackupClicked()
        viewModel.onRestoreClicked()
        viewModel.onSaveLocationPicked(target)
        viewModel.onBackupFilePicked(target)

        assertTrue(events.isEmpty())
        assertEquals(1, fake.backupTargets.size)
        assertTrue(fake.restoreSources.isEmpty())
    }

    @Test
    fun restore_checksTheFileFirst_thenAsksWithDateAndCounts() {
        val viewModel = viewModel()

        viewModel.onRestoreClicked()
        assertEquals(listOf(BackupEvent.PickBackupFile), events)
        viewModel.onBackupFilePicked(target)
        assertEquals(BackupBusy.CHECKING, viewModel.uiState.value.busy)

        fake.check.complete(RestoreCheckResult.Ready(staged))

        val state = viewModel.uiState.value
        assertNull(state.busy)
        assertEquals(RestoreQuestion("১০/১২/২০২৬, ০৯:৩০", CountsText("১,২০০", "৩৫", "৫,০০১", "৯৮")), state.question)
        assertEquals(0, restarts)
        assertTrue(fake.applied.isEmpty())
    }

    @Test
    fun sayingNo_dropsTheCheckedFile_andChangesNothing() {
        fake.check.complete(RestoreCheckResult.Ready(staged))
        val viewModel = viewModel()
        viewModel.onBackupFilePicked(target)

        viewModel.onRestoreCancelled()

        assertNull(viewModel.uiState.value.question)
        assertEquals(listOf(staged), fake.discarded)
        assertTrue(fake.applied.isEmpty())
        // A late "yes" after "no" does nothing.
        viewModel.onRestoreConfirmed()
        assertTrue(fake.applied.isEmpty())
    }

    @Test
    fun sayingYes_restoresAndRestartsTheApp() {
        fake.check.complete(RestoreCheckResult.Ready(staged))
        val viewModel = viewModel()
        viewModel.onBackupFilePicked(target)

        viewModel.onRestoreConfirmed()
        assertEquals(BackupBusy.RESTORING, viewModel.uiState.value.busy)
        assertNull(viewModel.uiState.value.question)
        assertEquals(0, restarts)

        fake.apply.complete(RestoreApplyResult.Restored)

        assertEquals(listOf(staged), fake.applied)
        assertEquals(1, restarts)
        assertTrue(fake.discarded.isEmpty())
    }

    @Test
    fun aFailedSwap_alsoRestarts_soTheNoticeCanTellWhatHappened() {
        for (result in listOf(RestoreApplyResult.RolledBack, RestoreApplyResult.Failed)) {
            store.clear()
            restarts = 0
            fake.check = CompletableDeferred(RestoreCheckResult.Ready(staged))
            fake.apply = CompletableDeferred(result)
            val viewModel = viewModel()
            viewModel.onBackupFilePicked(target)

            viewModel.onRestoreConfirmed()

            assertEquals(1, restarts)
        }
    }

    @Test
    fun aRestoreThatNeverStarted_showsTheReason_andKeepsTheAppRunning() {
        fake.check.complete(RestoreCheckResult.Ready(staged))
        fake.apply.complete(RestoreApplyResult.NotStarted(RestoreError.STORAGE_FULL))
        val viewModel = viewModel()
        viewModel.onBackupFilePicked(target)

        viewModel.onRestoreConfirmed()

        assertEquals(BackupMessage.Error(R.string.restore_error_storage_full), viewModel.uiState.value.message)
        assertNull(viewModel.uiState.value.busy)
        assertEquals(0, restarts)
    }

    @Test
    fun rejectedFiles_haveTheirOwnMessages_andAskNothing() {
        val cases = mapOf(
            RestoreError.CANNOT_OPEN to R.string.restore_error_open,
            RestoreError.NOT_A_BACKUP to R.string.restore_error_not_backup,
            RestoreError.NEWER_VERSION to R.string.restore_error_newer,
            RestoreError.STORAGE_FULL to R.string.restore_error_storage_full,
            RestoreError.FAILED to R.string.restore_error_failed,
        )
        for ((error, text) in cases) {
            store.clear()
            fake.check = CompletableDeferred(RestoreCheckResult.Rejected(error))
            val viewModel = viewModel()

            viewModel.onBackupFilePicked(target)

            assertEquals(BackupMessage.Error(text), viewModel.uiState.value.message)
            assertNull(viewModel.uiState.value.question)
        }
    }

    @Test
    fun leavingTheScreenWithAnUnansweredQuestion_dropsTheCheckedFile() {
        fake.check.complete(RestoreCheckResult.Ready(staged))
        viewModel().onBackupFilePicked(target)

        store.clear()

        assertEquals(listOf(staged), fake.discarded)
    }

    @Test
    fun pickingAnotherFile_dropsTheFirstOne() {
        fake.check.complete(RestoreCheckResult.Ready(staged))
        val viewModel = viewModel()
        viewModel.onBackupFilePicked(target)

        viewModel.onBackupFilePicked(Uri.parse("content://documents/other.zip"))

        assertEquals(listOf(staged), fake.discarded)
    }

    // ------------------------------------------------------------------ the safety copy

    private val safetyStaged = staged.copy(createdAt = now, counts = BackupCounts(3, 2, 1, 2), fromSafetyCopy = true)

    @Test
    fun safetyCopy_isShownOnlyWhenThereIsOne_andIgnoredWithout() {
        val none = viewModel()
        assertNull(none.uiState.value.safetyCopy)
        none.onSafetyRestoreClicked()
        assertEquals(0, fake.safetyChecks)

        store.clear()
        fake.safetyAt = now
        assertEquals("১৭/১২/২০২৬, ২১:০৫", viewModel().uiState.value.safetyCopy)
    }

    @Test
    fun safetyCopy_isCheckedThenAsked_andYesRestoresAndRestarts() {
        fake.safetyAt = now
        val viewModel = viewModel()

        viewModel.onSafetyRestoreClicked()
        assertEquals(BackupBusy.CHECKING_SAFETY_COPY, viewModel.uiState.value.busy)
        fake.safetyCheck.complete(RestoreCheckResult.Ready(safetyStaged))

        assertEquals(
            RestoreQuestion("১৭/১২/২০২৬, ২১:০৫", CountsText("৩", "২", "১", "২"), fromSafetyCopy = true),
            viewModel.uiState.value.question,
        )
        viewModel.onRestoreConfirmed()
        assertEquals(BackupBusy.RESTORING, viewModel.uiState.value.busy)
        fake.apply.complete(RestoreApplyResult.Restored)

        assertEquals(listOf(safetyStaged), fake.applied)
        assertEquals(1, restarts)
    }

    @Test
    fun safetyCopy_no_keepsEverything() {
        fake.safetyAt = now
        val viewModel = viewModel()
        viewModel.onSafetyRestoreClicked()
        fake.safetyCheck.complete(RestoreCheckResult.Ready(safetyStaged))

        viewModel.onRestoreCancelled()

        assertNull(viewModel.uiState.value.question)
        assertEquals(listOf(safetyStaged), fake.discarded)
        assertTrue(fake.applied.isEmpty())
        assertEquals(0, restarts)
    }

    @Test
    fun safetyCopyErrors_doNotTalkAboutAPickedFile() {
        val cases = mapOf(
            RestoreError.CANNOT_OPEN to R.string.safety_error_unusable,
            RestoreError.NOT_A_BACKUP to R.string.safety_error_unusable,
            RestoreError.STORAGE_FULL to R.string.restore_error_storage_full,
        )
        for ((error, text) in cases) {
            store.clear()
            fake.safetyAt = now
            fake.safetyCheck = CompletableDeferred(RestoreCheckResult.Rejected(error))
            val viewModel = viewModel()

            viewModel.onSafetyRestoreClicked()

            assertEquals(BackupMessage.Error(text), viewModel.uiState.value.message)
            assertNull(viewModel.uiState.value.question)
        }

        // The copy was fine, but it could not be put in place: still nothing changed.
        store.clear()
        fake.safetyCheck = CompletableDeferred(RestoreCheckResult.Ready(safetyStaged))
        fake.apply = CompletableDeferred(RestoreApplyResult.NotStarted(RestoreError.NOT_A_BACKUP))
        val viewModel = viewModel()
        viewModel.onSafetyRestoreClicked()
        viewModel.onRestoreConfirmed()
        assertEquals(BackupMessage.Error(R.string.safety_error_unusable), viewModel.uiState.value.message)
        assertEquals(0, restarts)
    }

    private class FakeOperations : BackupOperations {
        var lastBackup: Long? = null
        var backup = CompletableDeferred<BackupResult>()
        var check = CompletableDeferred<RestoreCheckResult>()
        var apply = CompletableDeferred<RestoreApplyResult>()
        val backupTargets = mutableListOf<Uri>()
        val restoreSources = mutableListOf<Uri>()
        val applied = mutableListOf<StagedRestore>()
        val discarded = mutableListOf<StagedRestore>()

        override fun lastBackupAt(): Long? = lastBackup

        override suspend fun createBackup(target: Uri): BackupResult {
            backupTargets += target
            return backup.await()
        }

        override suspend fun prepareRestore(source: Uri): RestoreCheckResult {
            restoreSources += source
            return check.await()
        }

        override suspend fun applyRestore(staged: StagedRestore): RestoreApplyResult {
            applied += staged
            return apply.await()
        }

        override fun discard(staged: StagedRestore) {
            discarded += staged
        }

        var safetyAt: Long? = null
        var safetyCheck = CompletableDeferred<RestoreCheckResult>()
        var safetyChecks = 0

        override suspend fun safetyCopyAt(): Long? = safetyAt

        override suspend fun prepareSafetyRestore(): RestoreCheckResult {
            safetyChecks++
            return safetyCheck.await()
        }
    }
}
