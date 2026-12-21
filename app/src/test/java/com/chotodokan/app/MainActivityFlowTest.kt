package com.chotodokan.app

import android.Manifest
import android.content.Context
import android.content.DialogInterface
import android.content.pm.PackageManager
import android.os.Looper
import android.view.View
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.navigation.NavController
import androidx.navigation.fragment.NavHostFragment
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.chotodokan.app.data.local.SettingsStore
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.android.material.textfield.TextInputEditText
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog

/**
 * Milestone 1 acceptance flows on the JVM, on the oldest (26) and newest (35) supported API.
 * These stand in for device checks until the emulator pass; see docs/05-milestones.md.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [26, 35])
class MainActivityFlowTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private var scenario: ActivityScenario<MainActivity>? = null

    @After
    fun tearDown() {
        scenario?.close()
    }

    @Test
    fun withoutSession_opensLoginWithoutTabs() {
        val activity = launch()

        assertEquals(R.id.loginFragment, activity.navController().currentDestination?.id)
        assertEquals(View.GONE, activity.bottomNav().visibility)
    }

    @Test
    fun wrongLogin_showsBengaliError() {
        val activity = launch()

        activity.login(username = "dokan", password = "wrong-password")

        val error = activity.findViewById<TextView>(R.id.loginError)
        waitUntil { error.visibility == View.VISIBLE }
        assertEquals("ইউজারনেম বা পাসওয়ার্ড ভুল হয়েছে", error.text.toString())
        assertEquals(R.id.loginFragment, activity.navController().currentDestination?.id)
        assertFalse(SettingsStore(context).isLoggedIn())
    }

    @Test
    fun correctLogin_opensHome_andSurvivesRestart() {
        val activity = launch()

        activity.login(username = "dokan", password = "123456")

        waitUntil { activity.navController().currentDestination?.id == R.id.homeFragment }
        assertEquals(View.VISIBLE, activity.bottomNav().visibility)
        assertTrue(SettingsStore(context).isLoggedIn())

        // Close and open the app again: it must go straight to হোম.
        scenario?.close()
        val reopened = launch()
        assertEquals(R.id.homeFragment, reopened.navController().currentDestination?.id)
        assertEquals(View.VISIBLE, reopened.bottomNav().visibility)
    }

    @Test
    fun bottomTabs_switchBetweenTheFourSections() {
        setLoggedIn()
        val activity = launch()
        val nav = activity.bottomNav()

        assertEquals(4, nav.menu.size())
        for (tab in listOf(
            R.id.productListFragment,
            R.id.invoiceListFragment,
            R.id.customerListFragment,
            R.id.homeFragment,
        )) {
            nav.selectedItemId = tab
            idle()
            assertEquals(tab, activity.navController().currentDestination?.id)
        }
    }

    @Test
    fun logout_returnsToLogin() {
        setLoggedIn()
        val activity = launch()
        assertEquals(R.id.homeFragment, activity.navController().currentDestination?.id)

        activity.findViewById<View>(R.id.settingsButton).performClick()
        idle()
        assertEquals(R.id.settingsFragment, activity.navController().currentDestination?.id)
        assertEquals(View.VISIBLE, activity.findViewById<View>(R.id.backButton).visibility)

        activity.findViewById<View>(R.id.logoutButton).performClick()
        idle()
        val dialog = ShadowDialog.getLatestDialog() as AlertDialog
        dialog.getButton(DialogInterface.BUTTON_POSITIVE).performClick()

        waitUntil { activity.navController().currentDestination?.id == R.id.loginFragment }
        assertEquals(View.GONE, activity.bottomNav().visibility)
        assertFalse(SettingsStore(context).isLoggedIn())
    }

    @Test
    fun logoutDialog_no_keepsSession() {
        setLoggedIn()
        val activity = launch()
        activity.findViewById<View>(R.id.settingsButton).performClick()
        idle()

        activity.findViewById<View>(R.id.logoutButton).performClick()
        idle()
        val dialog = ShadowDialog.getLatestDialog() as AlertDialog
        dialog.getButton(DialogInterface.BUTTON_NEGATIVE).performClick()
        idle()

        assertEquals(R.id.settingsFragment, activity.navController().currentDestination?.id)
        assertTrue(SettingsStore(context).isLoggedIn())
    }

    /**
     * INTERNET is there only for the automatic Google Drive backup (ADR-19); nothing that reads
     * the camera, microphone, files, contacts, accounts or location.
     */
    @Test
    fun manifest_asksOnlyForTheAllowedPermissions() {
        val info = context.packageManager.getPackageInfo(
            context.packageName,
            PackageManager.GET_PERMISSIONS,
        )
        val requested = info.requestedPermissions.orEmpty().toList()
        assertTrue(Manifest.permission.INTERNET in requested)
        val allowed = setOf(
            Manifest.permission.INTERNET,
            Manifest.permission.ACCESS_NETWORK_STATE,
            Manifest.permission.WAKE_LOCK,
            Manifest.permission.RECEIVE_BOOT_COMPLETED,
            Manifest.permission.FOREGROUND_SERVICE,
            Manifest.permission.READ_CONTACTS, // ADR-21: only to look up a customer's WhatsApp account
            "${context.packageName}.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION",
        )
        assertEquals(emptyList<String>(), requested.filterNot { it in allowed })
    }

    // --- helpers ---

    private fun launch(): MainActivity {
        val newScenario = ActivityScenario.launch(MainActivity::class.java)
        scenario = newScenario
        lateinit var activity: MainActivity
        newScenario.onActivity { activity = it }
        idle()
        return activity
    }

    private fun setLoggedIn() {
        runBlocking { assertTrue(SettingsStore(context).setLoggedIn(true)) }
    }

    private fun MainActivity.login(username: String, password: String) {
        findViewById<TextInputEditText>(R.id.usernameInput).setText(username)
        findViewById<TextInputEditText>(R.id.passwordInput).setText(password)
        findViewById<View>(R.id.loginButton).performClick()
        idle()
    }

    private fun MainActivity.navController(): NavController =
        (supportFragmentManager.findFragmentById(R.id.navHost) as NavHostFragment).navController

    private fun MainActivity.bottomNav(): BottomNavigationView = findViewById(R.id.bottomNav)

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    /** Session writes run on a background dispatcher; keep the main looper moving until done. */
    private fun waitUntil(condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 5_000
        while (!condition()) {
            check(System.currentTimeMillis() < deadline) { "Condition not met within 5 seconds" }
            Thread.sleep(10)
            idle()
        }
    }
}
