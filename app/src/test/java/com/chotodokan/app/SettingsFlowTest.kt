package com.chotodokan.app

import android.content.Context
import android.content.Intent
import android.os.Looper
import android.provider.Settings
import android.view.View
import android.widget.TextView
import androidx.navigation.NavController
import androidx.navigation.fragment.NavHostFragment
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.chotodokan.app.data.local.SettingsStore
import com.chotodokan.app.data.local.ShopInfo
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast

/** সেটিংস through the real screens (M11): shop details for the PDF, the voice note, the version. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [26, 35])
class SettingsFlowTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private var scenario: ActivityScenario<MainActivity>? = null

    @Before
    fun setUp() {
        runBlocking { assertTrue(SettingsStore(context).setLoggedIn(true)) }
    }

    @After
    fun tearDown() {
        scenario?.close()
    }

    @Test
    fun shopDetails_areSaved_shownAgain_andUsedForThePdf() {
        val activity = openSettings()
        assertEquals("", activity.text(R.id.shopNameInput))

        activity.type(R.id.shopNameInput, "  রহমান প্লাস্টিক ")
        activity.type(R.id.shopAddressInput, "১২ স্টেশন রোড, গাজীপুর")
        activity.type(R.id.shopPhoneInput, "০১৭১১-২২৩৩৪৪")
        activity.findViewById<View>(R.id.saveShopButton).performClick()
        // The message comes after the write has finished, so wait for it rather than the write.
        waitUntil { ShadowToast.getTextOfLatestToast() != null }

        assertEquals(
            ShopInfo("রহমান প্লাস্টিক", "১২ স্টেশন রোড, গাজীপুর", "01711223344"),
            SettingsStore(context).shopInfo(),
        )
        assertEquals("দোকানের তথ্য সংরক্ষণ হয়েছে", ShadowToast.getTextOfLatestToast())
        assertEquals("রহমান প্লাস্টিক", activity.text(R.id.shopNameInput))
        assertEquals("০১৭১১২২৩৩৪৪", activity.text(R.id.shopPhoneInput))
        assertEquals(R.id.settingsFragment, activity.navController().currentDestination?.id)

        // Close the app and open সেটিংস again: the saved details are there.
        scenario?.close()
        val reopened = openSettings()
        assertEquals("রহমান প্লাস্টিক", reopened.text(R.id.shopNameInput))
        assertEquals("১২ স্টেশন রোড, গাজীপুর", reopened.text(R.id.shopAddressInput))
        assertEquals("০১৭১১২২৩৩৪৪", reopened.text(R.id.shopPhoneInput))
    }

    @Test
    fun clearingTheName_goesBackToTheAppName() {
        runBlocking { SettingsStore(context).setShopInfo(ShopInfo("পুরনো নাম", "ঠিকানা", "01700000000")) }
        val activity = openSettings()
        assertEquals("পুরনো নাম", activity.text(R.id.shopNameInput))

        activity.type(R.id.shopNameInput, "")
        activity.type(R.id.shopAddressInput, "")
        activity.type(R.id.shopPhoneInput, "")
        activity.findViewById<View>(R.id.saveShopButton).performClick()
        waitUntil { SettingsStore(context).shopInfo().name == null }

        assertEquals(ShopInfo(null, null, null), SettingsStore(context).shopInfo())
    }

    @Test
    fun wrongFields_showBengaliErrors_andKeepTheOldDetails() {
        runBlocking { SettingsStore(context).setShopInfo(ShopInfo("পুরনো নাম", null, null)) }
        val activity = openSettings()

        activity.type(R.id.shopNameInput, "ক".repeat(101))
        activity.type(R.id.shopPhoneInput, "call me")
        activity.findViewById<View>(R.id.saveShopButton).performClick()
        idle()

        assertEquals("দোকানের নাম ১০০ অক্ষরের মধ্যে লিখুন", activity.error(R.id.shopNameLayout))
        assertEquals("সঠিক মোবাইল নম্বর লিখুন, যেমন ০১৭১১২২৩৩৪৪", activity.error(R.id.shopPhoneLayout))
        assertNull(activity.error(R.id.shopAddressLayout))
        assertEquals(ShopInfo("পুরনো নাম", null, null), SettingsStore(context).shopInfo())

        activity.type(R.id.shopPhoneInput, "01711223344")
        assertNull(activity.error(R.id.shopPhoneLayout))
    }

    @Test
    fun version_andVoiceNote_areShown() {
        val activity = openSettings()
        assertEquals("সংস্করণ: ১.০ (১)", activity.findViewById<TextView>(R.id.versionText).text.toString())
        assertTrue(activity.findViewById<TextView>(R.id.voiceNote).text.contains("অফলাইন"))
    }

    @Test
    fun voiceButton_opensThePhoneLanguageAndInputSettings() {
        val activity = openSettings()
        activity.findViewById<View>(R.id.voiceSettingsButton).performClick()
        idle()

        val started: Intent? = shadowOf(activity).nextStartedActivity
        assertEquals(Settings.ACTION_INPUT_METHOD_SETTINGS, started?.action)
        assertEquals(R.id.settingsFragment, activity.navController().currentDestination?.id)
    }

    // --- helpers ---

    private fun openSettings(): MainActivity {
        val newScenario = ActivityScenario.launch(MainActivity::class.java)
        scenario = newScenario
        lateinit var activity: MainActivity
        newScenario.onActivity { activity = it }
        idle()
        activity.findViewById<View>(R.id.settingsButton).performClick()
        idle()
        assertEquals(R.id.settingsFragment, activity.navController().currentDestination?.id)
        return activity
    }

    private fun MainActivity.type(id: Int, text: String) {
        findViewById<TextInputEditText>(id).setText(text)
        idle()
    }

    private fun MainActivity.text(id: Int): String = findViewById<TextInputEditText>(id).text.toString()

    private fun MainActivity.error(id: Int): String? = findViewById<TextInputLayout>(id).error?.toString()

    private fun MainActivity.navController(): NavController =
        (supportFragmentManager.findFragmentById(R.id.navHost) as NavHostFragment).navController

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun waitUntil(condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 5_000
        while (!condition()) {
            check(System.currentTimeMillis() < deadline) { "Condition not met within 5 seconds" }
            Thread.sleep(10)
            idle()
        }
    }
}
