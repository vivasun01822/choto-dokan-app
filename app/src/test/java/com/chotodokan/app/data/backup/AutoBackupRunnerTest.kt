package com.chotodokan.app.data.backup

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.chotodokan.app.data.drive.DriveApi
import com.chotodokan.app.data.drive.DriveErrorKind
import com.chotodokan.app.data.drive.DriveException
import com.chotodokan.app.data.drive.DriveToken
import com.chotodokan.app.data.local.AutoBackupProblem
import com.chotodokan.app.data.local.AutoBackupStore
import com.chotodokan.app.data.repository.BackupError
import com.chotodokan.app.data.repository.BackupOperations
import com.chotodokan.app.data.repository.BackupResult
import com.chotodokan.app.data.repository.RestoreApplyResult
import com.chotodokan.app.data.repository.RestoreCheckResult
import com.chotodokan.app.data.repository.StagedRestore
import com.chotodokan.app.domain.backup.AutoBackupKind
import com.chotodokan.app.domain.backup.AutoBackupPlan
import com.chotodokan.app.domain.backup.BackupCounts
import com.chotodokan.app.domain.backup.DriveBackupFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.File
import java.io.IOException
import java.time.LocalDateTime
import java.time.ZoneId

/** One automatic Drive backup run (ADR-19) with a fake Drive, a fake token and a fake zip maker. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [26, 35])
class AutoBackupRunnerTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val dhaka = ZoneId.of("Asia/Dhaka")
    private val store = AutoBackupStore(context)
    private val drive = FakeDrive()
    private val backups = FakeBackups()
    private var token: DriveToken = DriveToken.Ready("t")
    private val tokensAskedFor = mutableListOf<String>()
    private var now = ms("2026-12-19T18:40")
    private val workDirectory get() = File(context.cacheDir, "auto_backup")

    private fun ms(text: String): Long = LocalDateTime.parse(text).atZone(dhaka).toInstant().toEpochMilli()

    private val runner get() = AutoBackupRunner(
        store = store,
        backups = backups,
        authorizer = { account -> tokensAskedFor += account; token },
        driveFor = { t -> drive.tokens += t; drive },
        workDirectory = workDirectory,
        clock = { now },
        zone = { dhaka },
        ioDispatcher = Dispatchers.Unconfined,
    )

    @Before
    fun turnOn() {
        assertTrue(store.turnOn("rahim.store@gmail.com", now))
    }

    private fun run(force: Boolean = false) = runBlocking { runner.run(force) }

    @Test
    fun midnight_uploadsADailyBackup_andRemembersIt() {
        now = ms("2026-12-20T00:00")
        val outcome = run()

        assertEquals(AutoBackupOutcome.Uploaded(AutoBackupKind.DAILY, 0), outcome)
        assertEquals(listOf("rahim.store@gmail.com"), tokensAskedFor)
        assertEquals(listOf("t"), drive.tokens)
        val upload = drive.uploads.single()
        assertEquals("choto-dokan-daily-2026-12-20-0000.zip", upload.name)
        assertEquals("folder-1", upload.folderId)
        assertEquals(AutoBackupKind.DAILY, upload.kind)
        assertEquals("zip bytes", upload.content)
        val saved = store.read()
        assertEquals(now, saved.lastDailyAt)
        assertEquals("folder-1", saved.folderId)
        assertNull(saved.problem)
        assertNull(saved.runningSince)
        // The zip in the cache is gone after the upload.
        assertTrue(workDirectory.listFiles().isNullOrEmpty())

        // An hour later the check finds nothing owed.
        now = ms("2026-12-20T01:00")
        assertEquals(AutoBackupOutcome.NothingDue, run())
        assertEquals(1, drive.uploads.size)
    }

    @Test
    fun theFirst_makesTheMonthlyBackup_thenOldDailiesGoToTheBin() {
        storeWithStart(ms("2026-11-30T10:00"))
        drive.files += DriveBackupFile("d1", "a", AutoBackupKind.DAILY, ms("2026-12-30T00:00"))
        drive.files += DriveBackupFile("d2", "b", AutoBackupKind.DAILY, ms("2026-12-31T00:00"))
        drive.files += DriveBackupFile("m0", "c", AutoBackupKind.MONTHLY, ms("2026-12-01T00:00"))

        now = ms("2027-01-01T00:00")
        val outcome = run()

        assertEquals(AutoBackupOutcome.Uploaded(AutoBackupKind.MONTHLY, 2), outcome)
        assertEquals("choto-dokan-monthly-2027-01-01-0000.zip", drive.uploads.single().name)
        assertEquals(listOf("d1", "d2"), drive.binned)
        assertEquals(now, store.read().lastMonthlyAt)
    }

    @Test
    fun aBinThatFails_doesNotFailTheBackup_andIsDoneAfterTheNextOne() {
        storeWithStart(ms("2026-11-30T10:00"))
        drive.files += DriveBackupFile("d1", "a", AutoBackupKind.DAILY, ms("2026-12-31T00:00"))
        drive.binFails = true
        now = ms("2027-01-01T00:00")
        assertEquals(AutoBackupOutcome.Uploaded(AutoBackupKind.MONTHLY, 0), run())
        assertTrue(drive.binned.isEmpty())

        drive.binFails = false
        now = ms("2027-01-02T00:00")
        assertEquals(AutoBackupOutcome.Uploaded(AutoBackupKind.DAILY, 1), run())
        assertEquals(listOf("d1"), drive.binned)
    }

    @Test
    fun offOrNoAccount_doesNothing() {
        store.turnOff()
        now = ms("2026-12-20T00:00")
        assertEquals(AutoBackupOutcome.Off, run())
        assertTrue(tokensAskedFor.isEmpty())
        assertTrue(backups.targets.isEmpty())
    }

    @Test
    fun tokenProblems_areRecorded_beforeAnyZipIsMade() {
        now = ms("2026-12-20T00:00")
        for ((answer, problem) in listOf(
            DriveToken.NeedsOwner to AutoBackupProblem.NEEDS_OWNER,
            DriveToken.NotSetUp to AutoBackupProblem.NOT_SET_UP,
            DriveToken.NoPlayServices to AutoBackupProblem.NO_PLAY_SERVICES,
            DriveToken.Unreachable to AutoBackupProblem.NO_INTERNET,
        )) {
            token = answer
            assertEquals(AutoBackupOutcome.Failed(problem), run(force = true))
            assertEquals(problem, store.read().problem)
            assertEquals(now, store.read().problemAt)
        }
        assertTrue(backups.targets.isEmpty())
        assertNull(store.read().lastDailyAt)
    }

    @Test
    fun driveAndZipProblems_areRecorded_andTheZipIsDeleted() {
        now = ms("2026-12-20T00:00")
        drive.uploadError = DriveException(DriveErrorKind.STORAGE_FULL, "full")
        assertEquals(AutoBackupOutcome.Failed(AutoBackupProblem.DRIVE_FULL), run(force = true))
        assertTrue(workDirectory.listFiles().isNullOrEmpty())

        drive.uploadError = DriveException(DriveErrorKind.NETWORK, "off")
        assertEquals(AutoBackupOutcome.Failed(AutoBackupProblem.NO_INTERNET), run(force = true))
        drive.uploadError = DriveException(DriveErrorKind.UNAUTHORIZED, "401")
        assertEquals(AutoBackupOutcome.Failed(AutoBackupProblem.NEEDS_OWNER), run(force = true))
        drive.uploadError = null

        backups.result = BackupResult.Failed(BackupError.STORAGE_FULL)
        assertEquals(AutoBackupOutcome.Failed(AutoBackupProblem.PHONE_STORAGE_FULL), run(force = true))
        backups.result = BackupResult.Failed(BackupError.DATABASE_DAMAGED)
        assertEquals(AutoBackupOutcome.Failed(AutoBackupProblem.BACKUP_FAILED), run(force = true))
        assertTrue(drive.uploads.isEmpty())
        assertNull(store.read().runningSince)

        // A later success clears the problem.
        backups.result = BackupResult.Saved(BackupCounts(1, 1, 1, 0), now)
        assertTrue(run(force = true) is AutoBackupOutcome.Uploaded)
        assertNull(store.read().problem)
    }

    @Test
    fun failedNightlyTries_stopAfterTheDailyLimit() {
        now = ms("2026-12-20T00:00")
        token = DriveToken.Unreachable
        repeat(AutoBackupPlan.MAX_ATTEMPTS_PER_DAY) {
            assertEquals(AutoBackupOutcome.Failed(AutoBackupProblem.NO_INTERNET), run())
            now += 60 * 60 * 1000L
        }
        assertEquals(AutoBackupOutcome.TriedEnoughToday, run())
        // The owner's own tap still tries.
        token = DriveToken.Ready("t")
        assertTrue(run(force = true) is AutoBackupOutcome.Uploaded)
    }

    @Test
    fun aChangedAccount_startsAFreshHistoryAndFolder() {
        now = ms("2026-12-20T00:00")
        run()
        assertEquals("folder-1", store.read().folderId)
        store.turnOn("other@gmail.com", ms("2026-12-20T09:00"))
        val s = store.read()
        assertNull(s.lastDailyAt)
        assertNull(s.folderId)
        assertEquals(ms("2026-12-20T09:00"), s.enabledAt)
        assertFalse(s.history.lastMonthlyAt != null)
    }

    /** Makes the store look as if auto backup was turned on at [enabledAt]. */
    private fun storeWithStart(enabledAt: Long) {
        store.turnOff()
        assertTrue(store.turnOn("rahim.store@gmail.com", enabledAt))
    }

    private class Upload(val name: String, val folderId: String, val kind: AutoBackupKind, val content: String)

    private class FakeDrive : DriveApi {
        val tokens = mutableListOf<String>()
        val uploads = mutableListOf<Upload>()
        val files = mutableListOf<DriveBackupFile>()
        val binned = mutableListOf<String>()
        var uploadError: IOException? = null
        var binFails = false

        override fun backupFolder(knownId: String?): String = "folder-1"

        override fun upload(file: File, name: String, folderId: String, kind: AutoBackupKind, createdAt: Long): String {
            uploadError?.let { throw it }
            uploads += Upload(name, folderId, kind, file.readText())
            val id = "up-${uploads.size}"
            files += DriveBackupFile(id, name, kind, createdAt)
            return id
        }

        override fun listBackups(folderId: String): List<DriveBackupFile> = files.toList()

        override fun moveToBin(fileId: String) {
            if (binFails) throw DriveException(DriveErrorKind.DRIVE_ERROR, "no")
            binned += fileId
            files.removeAll { it.id == fileId }
        }
    }

    private class FakeBackups : BackupOperations {
        val targets = mutableListOf<Uri>()
        var result: BackupResult = BackupResult.Saved(BackupCounts(3, 2, 5, 1), 0L)

        override fun lastBackupAt(): Long? = null

        override suspend fun createBackup(target: Uri): BackupResult {
            targets += target
            if (result is BackupResult.Saved) File(target.path!!).writeText("zip bytes")
            return result
        }

        override suspend fun prepareRestore(source: Uri): RestoreCheckResult = error("not used")
        override suspend fun applyRestore(staged: StagedRestore): RestoreApplyResult = error("not used")
        override fun discard(staged: StagedRestore) = Unit
        override suspend fun safetyCopyAt(): Long? = null
        override suspend fun prepareSafetyRestore(): RestoreCheckResult = error("not used")
    }
}
