package com.chotodokan.app

import android.content.Context
import android.content.DialogInterface
import android.os.Looper
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.navigation.fragment.NavHostFragment
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.chotodokan.app.data.local.RestoreNotice
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog

/**
 * Milestone 10: after a restore the app restarts and tells the owner once what happened.
 *
 * Kept apart from [BackupFlowTest] on purpose. These tests open a dialog as soon as the app
 * starts. When such a test was the very first one in the test run, on API 26, Robolectric could
 * no longer load its native runtime for API 35 afterwards (FileSystemAlreadyExistsException),
 * and every API 35 test after it failed. In its own class it runs after other tests.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [26, 35])
class RestoreNoticeFlowTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val container get() = (context as ChotoDokanApp).container
    private var scenario: ActivityScenario<MainActivity>? = null

    @Before
    fun setUp() {
        runBlocking { assertTrue(container.settingsStore.setLoggedIn(true)) }
        container.appRestarter = AppRestarter { }
    }

    @After
    fun tearDown() {
        scenario?.close()
        container.database.close()
    }

    @Test
    fun afterTheRestart_theOwnerIsToldOnce() {
        assertTrue(container.settingsStore.setRestoreNotice(RestoreNotice.RESTORED))

        launch()
        val dialog = ShadowDialog.getLatestDialog() as AlertDialog
        assertTrue(dialog.isShowing)
        assertEquals(
            context.getString(R.string.restore_notice_done),
            dialog.findViewById<TextView>(android.R.id.message)!!.text.toString(),
        )
        dialog.getButton(DialogInterface.BUTTON_POSITIVE).performClick()
        idle()
        assertFalse(dialog.isShowing)

        scenario?.close()
        launch()
        assertTrue(ShadowDialog.getShownDialogs().none { it.isShowing })
    }

    @Test
    fun aRolledBackRestore_saysTheOldDataIsBack() {
        assertTrue(container.settingsStore.setRestoreNotice(RestoreNotice.ROLLED_BACK))

        launch()

        val dialog = ShadowDialog.getLatestDialog() as AlertDialog
        assertEquals(
            context.getString(R.string.restore_notice_rolled_back),
            dialog.findViewById<TextView>(android.R.id.message)!!.text.toString(),
        )
    }

    @Test
    fun broughtBackTheSafetyCopy_saysTheEarlierDataIsBack() {
        assertTrue(container.settingsStore.setRestoreNotice(RestoreNotice.SAFETY_RESTORED))

        launch()

        val dialog = ShadowDialog.getLatestDialog() as AlertDialog
        assertEquals(
            context.getString(R.string.safety_notice_done),
            dialog.findViewById<TextView>(android.R.id.message)!!.text.toString(),
        )
    }

    private fun launch() {
        val newScenario = ActivityScenario.launch(MainActivity::class.java)
        scenario = newScenario
        lateinit var activity: MainActivity
        newScenario.onActivity { activity = it }
        idle()
        val host = activity.supportFragmentManager.findFragmentById(R.id.navHost) as NavHostFragment
        assertEquals(R.id.homeFragment, host.navController.currentDestination?.id)
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()
}
