package com.chotodokan.app

import android.app.Dialog
import android.content.Context
import android.os.Looper
import android.view.View
import android.widget.TextView
import androidx.navigation.fragment.NavHostFragment
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.chotodokan.app.ui.guide.GuideTours
import com.google.android.material.materialswitch.MaterialSwitch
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
import java.time.Duration

/**
 * ধাপে ধাপে টিপ (A20) on the JVM, on API 26 and 35: the home screen's tips one by one, not again
 * once seen, "টিপ আর দেখাবেন না" turning them off everywhere (and the সেটিংস switch following),
 * and the switch turning them back on.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [26, 35])
class GuideFlowTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val container get() = (context as ChotoDokanApp).container
    private val guide get() = container.guideStore
    private var scenario: ActivityScenario<MainActivity>? = null

    @Before
    fun setUp() {
        runBlocking { assertTrue(container.settingsStore.setLoggedIn(true)) }
        guide.setEnabled(true) // TestChotoDokanApp starts with the tips off.
    }

    @After
    fun tearDown() {
        scenario?.close()
        container.database.close()
    }

    @Test
    fun home_showsItsTipsOneByOne_thenNotAgain() {
        launch()
        val tip = waitForTip()
        val steps = GuideTours.HOME.steps
        val count = "৬"
        assertEquals(6, steps.size)
        steps.forEachIndexed { i, step ->
            val number = "১২৩৪৫৬"[i]
            assertEquals("টিপ $number / $count", tip.text(R.id.guideStepText))
            assertEquals(context.getString(step.text), tip.text(R.id.guideText))
            val last = i == steps.lastIndex
            assertEquals(if (last) "বুঝেছি" else "পরের টিপ", tip.text(R.id.guideNextButton))
            tip.findViewById<View>(R.id.guideNextButton).performClick()
            settle()
        }
        assertFalse(tip.isShowing)
        assertTrue(guide.isSeen("home"))
        assertTrue(guide.enabled.value)

        // Back on হোম later: no tips.
        scenario!!.recreate()
        settle(1_500)
        assertNoTip()
    }

    @Test
    fun back_closesTheTips_andCountsThemAsSeen() {
        launch()
        val tip = waitForTip()
        tip.onBackPressed()
        settle()
        assertFalse(tip.isShowing)
        assertTrue(guide.isSeen("home"))
    }

    @Test
    fun offButton_turnsTheTipsOffEverywhere_andTheSettingsSwitchShowsIt() {
        val activity = launch()
        val tip = waitForTip()
        tip.findViewById<View>(R.id.guideOffButton).performClick()
        settle()
        assertFalse(tip.isShowing)
        assertFalse(guide.enabled.value)

        activity.findViewById<View>(R.id.settingsButton).performClick()
        settle(1_500)
        assertEquals(R.id.settingsFragment, activity.destination())
        assertNoTip()
        assertFalse(activity.findViewById<MaterialSwitch>(R.id.guideSwitch).isChecked)
    }

    @Test
    fun settingsSwitch_turnsTheTipsBackOn_andHomeShowsThemAgain() {
        guide.markSeen("home")
        guide.setEnabled(false)
        val activity = launch()
        activity.findViewById<View>(R.id.settingsButton).performClick()
        settle()
        val switch = activity.findViewById<MaterialSwitch>(R.id.guideSwitch)
        assertFalse(switch.isChecked)

        switch.performClick()
        settle()
        assertTrue(switch.isChecked)
        assertTrue(guide.enabled.value)
        assertFalse(guide.isSeen("home"))

        activity.onBackPressedDispatcher.onBackPressed()
        settle()
        assertEquals(R.id.homeFragment, activity.destination())
        val tip = waitForTip()
        assertEquals(context.getString(R.string.guide_home_new_invoice), tip.text(R.id.guideText))
    }

    @Test
    fun everyTour_hasTipsWithText() {
        for (tour in GuideTours.ALL) {
            assertTrue(tour.key, tour.steps.isNotEmpty())
            for (step in tour.steps) assertTrue(tour.key, context.getString(step.text).isNotBlank())
        }
        assertEquals(GuideTours.ALL.size, GuideTours.ALL.map { it.key }.toSet().size)
    }

    private fun launch(): MainActivity {
        val newScenario = ActivityScenario.launch(MainActivity::class.java)
        scenario = newScenario
        lateinit var activity: MainActivity
        newScenario.onActivity { activity = it }
        settle()
        assertEquals(R.id.homeFragment, activity.destination())
        return activity
    }

    /** The tips start after a short wait and once the screen has loaded; let time pass for them. */
    private fun waitForTip(): Dialog {
        val deadline = System.currentTimeMillis() + 10_000
        while (true) {
            settle(100)
            val dialog = ShadowDialog.getLatestDialog()
            if (dialog != null && dialog.isShowing && dialog.findViewById<View>(R.id.guideText) != null) return dialog
            check(System.currentTimeMillis() < deadline) { "No tip shown within 10 seconds" }
            Thread.sleep(10)
        }
    }

    private fun assertNoTip() {
        val dialog = ShadowDialog.getLatestDialog()
        assertFalse("a tip is showing", dialog != null && dialog.isShowing && dialog.findViewById<View>(R.id.guideText) != null)
    }

    private fun Dialog.text(id: Int): String = findViewById<TextView>(id).text.toString()

    private fun MainActivity.destination(): Int? =
        (supportFragmentManager.findFragmentById(R.id.navHost) as NavHostFragment).navController.currentDestination?.id

    private fun settle(millis: Long = 400) {
        val looper = shadowOf(Looper.getMainLooper())
        var left = millis
        while (left > 0) {
            looper.idleFor(Duration.ofMillis(50))
            Thread.sleep(5) // database work runs on background threads
            left -= 50
        }
        looper.idle()
    }
}
