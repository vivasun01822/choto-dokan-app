package com.chotodokan.app

import android.accounts.AccountManager
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Looper
import android.view.View
import android.widget.TextView
import androidx.navigation.fragment.NavHostFragment
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.chotodokan.app.data.backup.AutoBackupScheduler
import com.chotodokan.app.domain.backup.AutoBackupKind
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Drive-এ অটো ব্যাকআপ (ADR-19) through the screens, on API 26 and 35: ব্যাকআপ → the auto backup
 * screen, the account chooser, and the answer on a phone without Google Play services (as on
 * Robolectric and the API 26 test phone). The Google sign-in itself needs a real phone.
 *
 * Named so it does not sort first in the test run: as with [RestoreNoticeFlowTest], when a new
 * class became the JVM's first test, Robolectric 4.14 sometimes failed to load its API 35 native
 * runtime after the API 26 run (FileSystemAlreadyExistsException in maybeCopyFonts), and every
 * later API 35 test failed. [BackupFlowTest] has run first without this problem since M10.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [26, 35])
class DriveBackupFlowTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val container get() = (context as ChotoDokanApp).container
    private var scenario: ActivityScenario<MainActivity>? = null
    private val scheduler = RecordingScheduler()

    @Before
    fun setUp() {
        runBlocking { assertTrue(container.settingsStore.setLoggedIn(true)) }
        container.autoBackupScheduler = scheduler
    }

    @After
    fun tearDown() {
        scenario?.close()
    }

    @Test
    fun turnOn_withoutPlayServices_saysWhy_andStaysOff() {
        val activity = launch()
        activity.click(R.id.backupButton)
        assertEquals(context.getString(R.string.auto_backup_summary_off), activity.text(R.id.autoBackupSummaryText))
        activity.click(R.id.autoBackupButton)
        assertEquals(R.id.autoBackupFragment, activity.destination())
        assertEquals(context.getString(R.string.auto_backup_status_off), activity.text(R.id.autoStatusText))
        assertEquals(context.getString(R.string.auto_backup_no_account), activity.text(R.id.autoAccountText))
        assertEquals(View.VISIBLE, activity.findViewById<View>(R.id.autoTurnOnButton).visibility)
        assertEquals(View.GONE, activity.findViewById<View>(R.id.autoBackupNowButton).visibility)
        // The one-time Google Cloud steps, with this app's package name and the copy button.
        assertEquals(context.getString(R.string.auto_backup_setup_title), activity.text(R.id.autoSetupTitle))
        assertEquals("প্যাকেজ নাম: com.chotodokan.app", activity.text(R.id.autoSetupPackageText))
        assertTrue(activity.text(R.id.autoSetupSha1Text).startsWith("SHA-1: "))
        assertEquals(context.getString(R.string.auto_backup_copy_sha1_button), activity.text(R.id.autoCopySha1Button))

        // Android's own account chooser opens, for Google accounts.
        activity.click(R.id.autoTurnOnButton)
        val chooser = shadowOf(activity).nextStartedActivityForResult
        assertTrue(chooser.intent.getStringArrayExtra("allowableAccountTypes")!!.contains("com.google"))
        shadowOf(activity).receiveResult(
            chooser.intent,
            Activity.RESULT_OK,
            Intent().putExtra(AccountManager.KEY_ACCOUNT_NAME, "rahim.store@gmail.com").putExtra(AccountManager.KEY_ACCOUNT_TYPE, "com.google"),
        )
        idle()

        assertEquals(context.getString(R.string.auto_backup_problem_no_play_services), activity.text(R.id.autoMessageText))
        assertEquals(context.getString(R.string.auto_backup_status_off), activity.text(R.id.autoStatusText))
        assertEquals(0, scheduler.ensured)
    }

    @Test
    fun whenOn_theScreenShowsTheAccount_andTheLastBackups_andCanBeTurnedOff() {
        val store = container.autoBackupStore
        assertTrue(store.turnOn("rahim.store@gmail.com", 1_766_000_000_000))
        assertTrue(store.recordSuccess(AutoBackupKind.DAILY, 1_766_169_600_000))
        val activity = launch()
        activity.click(R.id.backupButton)
        assertEquals("অটো ব্যাকআপ চালু: প্রতিদিন রাত ১২টায় Google Drive-এ (rahim.store@gmail.com)", activity.text(R.id.autoBackupSummaryText))
        activity.click(R.id.autoBackupButton)

        assertEquals(context.getString(R.string.auto_backup_status_on), activity.text(R.id.autoStatusText))
        assertEquals("Google অ্যাকাউন্ট: rahim.store@gmail.com", activity.text(R.id.autoAccountText))
        assertTrue(activity.text(R.id.autoLastDailyText).startsWith("শেষ দৈনিক ব্যাকআপ: "))
        assertEquals(View.GONE, activity.findViewById<View>(R.id.autoTurnOnButton).visibility)

        activity.click(R.id.autoBackupNowButton)
        assertEquals(1, scheduler.now)
        assertEquals(context.getString(R.string.auto_backup_queued), activity.text(R.id.autoMessageText))

        activity.click(R.id.autoTurnOffButton)
        activity.waitUntil { activity.text(R.id.autoStatusText) == context.getString(R.string.auto_backup_status_off) }
        assertEquals(1, scheduler.cancelled)
        assertEquals(View.VISIBLE, activity.findViewById<View>(R.id.autoTurnOnButton).visibility)
    }

    private fun launch(): MainActivity {
        val newScenario = ActivityScenario.launch(MainActivity::class.java)
        scenario = newScenario
        lateinit var activity: MainActivity
        newScenario.onActivity { activity = it }
        idle()
        assertEquals(R.id.homeFragment, activity.destination())
        return activity
    }

    private fun MainActivity.click(id: Int) {
        findViewById<View>(id).performClick()
        idle()
    }

    private fun MainActivity.text(id: Int): String = findViewById<TextView>(id).text.toString()

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun MainActivity.waitUntil(condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 10_000
        while (!condition()) {
            check(System.currentTimeMillis() < deadline) { "Condition not met within 10 seconds" }
            Thread.sleep(10)
            idle()
        }
    }

    private fun MainActivity.destination(): Int? =
        (supportFragmentManager.findFragmentById(R.id.navHost) as NavHostFragment).navController.currentDestination?.id

    private class RecordingScheduler : AutoBackupScheduler {
        var ensured = 0
        var now = 0
        var cancelled = 0
        override fun ensureScheduled() { ensured++ }
        override fun backupNow() { now++ }
        override fun cancelAll() { cancelled++ }
    }
}
