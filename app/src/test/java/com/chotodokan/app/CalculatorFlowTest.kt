package com.chotodokan.app

import android.content.Context
import android.content.DialogInterface
import android.os.Looper
import android.view.View
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.navigation.NavController
import androidx.navigation.fragment.NavHostFragment
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowToast

/**
 * Milestone 9 on the JVM, on API 26 and 35, with the app's real file database: হিসাব from the
 * home screen, the keys, the saved answer, the history after a restart, and "সব মুছুন".
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [26, 35])
class CalculatorFlowTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val container get() = (context as ChotoDokanApp).container
    private var scenario: ActivityScenario<MainActivity>? = null

    @Before
    fun setUp() {
        runBlocking { assertTrue(container.settingsStore.setLoggedIn(true)) }
    }

    @After
    fun tearDown() {
        scenario?.close()
        container.database.close()
    }

    @Test
    fun calculate_saveOnEquals_andSeeItInTheHistory_afterARestart() {
        val activity = launch().openCalculator()
        assertEquals("০", activity.text(R.id.calcMain))

        activity.press(R.id.key1, R.id.key2, R.id.keyTimes, R.id.key3, R.id.key5)
        assertEquals("১২ × ৩৫", activity.text(R.id.calcMain))
        assertEquals(View.INVISIBLE, activity.findViewById<View>(R.id.calcSaved).visibility)

        activity.press(R.id.keyEquals)
        assertEquals("১২ × ৩৫ =", activity.text(R.id.calcExpression))
        assertEquals("৪২০", activity.text(R.id.calcMain))
        activity.waitUntil { activity.findViewById<View>(R.id.calcSaved).visibility == View.VISIBLE }
        assertEquals(context.getString(R.string.calculator_saved), activity.text(R.id.calcSaved))
        assertEquals(listOf("12 × 35" to "420"), saved())

        // "=" again does not save a second copy.
        activity.press(R.id.keyEquals)
        assertEquals(1, saved().size)

        // ইতিহাস shows it; so does a fresh start of the app.
        activity.openHistory()
        assertEquals(listOf("১২ × ৩৫ = ৪২০"), activity.historyTexts())
        assertEquals("মোট ১টি হিসাব, নতুনটি উপরে", activity.text(R.id.countText))

        scenario?.close()
        val again = launch().openCalculator().openHistory()
        assertEquals(listOf("১২ × ৩৫ = ৪২০"), again.historyTexts())
    }

    @Test
    fun keys_decimal_backspace_clear_andNewestFirst() {
        val activity = launch().openCalculator()
        // 2 + 3 × 4 = 14: × before +.
        activity.press(R.id.key2, R.id.keyPlus, R.id.key3, R.id.keyTimes, R.id.key4, R.id.keyEquals)
        assertEquals("১৪", activity.text(R.id.calcMain))
        activity.waitUntil { saved().size == 1 }

        // A digit after "=" starts again; ⌫ and মুছুন.
        activity.press(R.id.key1, R.id.key00, R.id.keyPoint, R.id.key5, R.id.keyBackspace)
        assertEquals("১০০.", activity.text(R.id.calcMain))
        activity.press(R.id.keyClear)
        assertEquals("০", activity.text(R.id.calcMain))
        assertEquals("", activity.text(R.id.calcExpression))

        // 1000.5 ÷ 2 = 500.25, then × 2 continues from the answer.
        activity.press(R.id.key1, R.id.key0, R.id.key00, R.id.keyPoint, R.id.key5, R.id.keyDivide, R.id.key2, R.id.keyEquals)
        assertEquals("৫০০.২৫", activity.text(R.id.calcMain))
        activity.waitUntil { saved().size == 2 }
        activity.press(R.id.keyTimes, R.id.key2, R.id.keyEquals)
        assertEquals("৫০০.২৫ × ২ =", activity.text(R.id.calcExpression))
        assertEquals("১,০০০.৫", activity.text(R.id.calcMain))
        activity.waitUntil { saved().size == 3 }

        activity.openHistory()
        assertEquals(
            listOf("৫০০.২৫ × ২ = ১,০০০.৫", "১,০০০.৫ ÷ ২ = ৫০০.২৫", "২ + ৩ × ৪ = ১৪"),
            activity.historyTexts(),
        )
    }

    @Test
    fun divideByZero_showsAMessage_andIsNotSaved() {
        val activity = launch().openCalculator()
        activity.press(R.id.key5, R.id.keyDivide, R.id.key0, R.id.keyEquals)
        assertEquals("৫ ÷ ০ =", activity.text(R.id.calcExpression))
        assertEquals(View.VISIBLE, activity.findViewById<View>(R.id.calcError).visibility)
        assertEquals(context.getString(R.string.calculator_error_divide_by_zero), activity.text(R.id.calcError))
        assertEquals(View.GONE, activity.findViewById<View>(R.id.calcMain).visibility)
        assertEquals(View.INVISIBLE, activity.findViewById<View>(R.id.calcSaved).visibility)
        assertEquals(0, saved().size)

        activity.openHistory()
        activity.waitUntil { activity.findViewById<View>(R.id.emptyText).visibility == View.VISIBLE }
        assertEquals(context.getString(R.string.calculator_history_empty), activity.text(R.id.emptyText))
        assertEquals(View.GONE, activity.findViewById<View>(R.id.clearButton).visibility)
    }

    @Test
    fun clearHistory_asksFirst_andNoKeepsIt() {
        runBlocking {
            container.calculationRepository.add("2 + 2", "4")
            container.calculationRepository.add("3 × 3", "9")
        }
        val activity = launch().openCalculator().openHistory()
        assertEquals(2, activity.historyTexts().size)

        activity.click(R.id.clearButton)
        var dialog = ShadowDialog.getLatestDialog() as AlertDialog
        assertEquals(context.getString(R.string.dialog_no), dialog.getButton(DialogInterface.BUTTON_NEGATIVE).text.toString())
        dialog.getButton(DialogInterface.BUTTON_NEGATIVE).performClick()
        idle()
        assertEquals(2, saved().size)
        assertEquals(2, activity.historyTexts().size)

        activity.click(R.id.clearButton)
        dialog = ShadowDialog.getLatestDialog() as AlertDialog
        assertEquals(
            context.getString(R.string.calculator_history_clear_yes),
            dialog.getButton(DialogInterface.BUTTON_POSITIVE).text.toString(),
        )
        dialog.getButton(DialogInterface.BUTTON_POSITIVE).performClick()
        activity.waitUntil { activity.findViewById<View>(R.id.emptyText).visibility == View.VISIBLE }
        assertEquals(0, saved().size)
        assertEquals(context.getString(R.string.calculator_history_cleared), ShadowToast.getTextOfLatestToast())
        assertEquals(View.GONE, activity.findViewById<View>(R.id.clearButton).visibility)

        // Back to হিসাব, then home.
        activity.onBackPressedDispatcher.onBackPressed()
        idle()
        assertEquals(R.id.calculatorFragment, activity.destination())
        activity.onBackPressedDispatcher.onBackPressed()
        idle()
        assertEquals(R.id.homeFragment, activity.destination())
    }

    private fun saved(): List<Pair<String, String>> = runBlocking {
        container.calculationRepository.observeAll().first().map { it.expression to it.resultText }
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

    private fun MainActivity.openCalculator(): MainActivity {
        assertEquals(context.getString(R.string.home_calculator_button), text(R.id.calculatorButton))
        click(R.id.calculatorButton)
        assertEquals(R.id.calculatorFragment, destination())
        return this
    }

    private fun MainActivity.openHistory(): MainActivity {
        click(R.id.historyButton)
        assertEquals(R.id.calculatorHistoryFragment, destination())
        waitUntil {
            findViewById<View>(R.id.emptyText).visibility == View.VISIBLE || historyTexts().isNotEmpty()
        }
        return this
    }

    private fun MainActivity.historyTexts(): List<String> {
        val list = findViewById<RecyclerView>(R.id.historyList) ?: return emptyList()
        if (list.visibility != View.VISIBLE) return emptyList()
        list.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(4000, View.MeasureSpec.EXACTLY),
        )
        list.layout(0, 0, 1080, 4000)
        return (0 until list.childCount).map { list.getChildAt(it).findViewById<TextView>(R.id.calculationText).text.toString() }
    }

    private fun MainActivity.press(vararg ids: Int) = ids.forEach { click(it) }

    private fun MainActivity.navController(): NavController =
        (supportFragmentManager.findFragmentById(R.id.navHost) as NavHostFragment).navController

    private fun MainActivity.destination(): Int? = navController().currentDestination?.id

    private fun MainActivity.click(id: Int) {
        findViewById<View>(id).performClick()
        idle()
    }

    private fun MainActivity.text(id: Int): String = findViewById<TextView>(id).text.toString()

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    /** Database work runs on background threads; keep the main looper moving until done. */
    private fun MainActivity.waitUntil(condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 5_000
        while (!condition()) {
            check(System.currentTimeMillis() < deadline) { "Condition not met within 5 seconds" }
            Thread.sleep(10)
            idle()
        }
    }
}
