package com.chotodokan.app

import android.app.DatePickerDialog
import android.content.Context
import android.content.DialogInterface
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.widget.TextView
import androidx.navigation.NavController
import androidx.navigation.fragment.NavHostFragment
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.chotodokan.app.data.repository.NewInvoice
import com.chotodokan.app.data.repository.NewInvoiceLine
import com.chotodokan.app.data.value
import com.chotodokan.app.domain.BanglaDates
import com.chotodokan.app.domain.report.SalesChart
import com.chotodokan.app.ui.home.SalesChartView
import com.google.android.material.chip.Chip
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
import java.time.LocalDate
import java.time.ZoneId

/**
 * Milestone 8 on the JVM, on API 26 and 35, with the app's real file database: the home cards,
 * the রিপোর্ট screen's three periods, a cancelled invoice left out and a picked day.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [26, 35])
class ReportFlowTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val container get() = (context as ChotoDokanApp).container
    private var scenario: ActivityScenario<MainActivity>? = null
    private val now = System.currentTimeMillis()
    private val today = LocalDate.now(ZoneId.systemDefault())
    private val twoDaysAgo = today.minusDays(2)

    @Before
    fun setUp() {
        runBlocking { assertTrue(container.settingsStore.setLoggedIn(true)) }
    }

    @After
    fun tearDown() {
        scenario?.close()
        container.database.close()
    }

    /**
     * Today: রহিম buys 1 × ৳300 (cost ৳200) and pays ৳100; a walk-in ৳50 sale is cancelled.
     * Two days ago: a walk-in buys 1 × ৳80 (cost ৳30).
     */
    private fun fixture() {
        val rahim = runBlocking { container.customerRepository.add("রহিম").value() }
        sale(rahim, price = 30_000, cost = 20_000, paid = 10_000)
        val cancelled = sale(null, price = 5_000, cost = 1_000, paid = 5_000)
        runBlocking { container.invoiceRepository.cancelInvoice(cancelled, "ভুল").value() }
        sale(null, price = 8_000, cost = 3_000, paid = 8_000, date = now - 2 * DAY_MILLIS)
    }

    @Test
    fun home_showsTodaysSalesProfitAndTotalDue() {
        fixture()
        val activity = launch()
        activity.waitForCards()
        assertEquals("৳৩০০", activity.text(R.id.todaySalesValue))
        assertEquals("আজ ১টি ইনভয়েস", activity.text(R.id.todayInvoicesText))
        assertEquals("আজকের লাভ", activity.text(R.id.todayProfitLabel))
        assertEquals("৳১০০", activity.text(R.id.todayProfitValue))
        assertEquals("৳২০০", activity.text(R.id.totalDueValue))
    }

    @Test
    fun home_saysLossInWords_whenTodaysSalesAreBelowCost() {
        sale(null, price = 10_000, cost = 12_500, paid = 10_000)
        val activity = launch()
        activity.waitForCards()
        assertEquals("আজকের লোকসান", activity.text(R.id.todayProfitLabel))
        assertEquals("৳২৫", activity.text(R.id.todayProfitValue))
        assertEquals("৳০", activity.text(R.id.totalDueValue))
    }

    @Test
    fun home_graph_showsTodayFirst_andAnotherDayWhenTapped() {
        fixture()
        val activity = launch()
        activity.waitForCards()
        assertEquals("বিক্রির গ্রাফ", activity.text(R.id.chartTitle))
        assertTrue(activity.findViewById<Chip>(R.id.chartWeek).isChecked)
        assertEquals(SalesChart.dayTitle(today, today), activity.text(R.id.chartBarTitle))
        assertEquals("৳৩০০", activity.text(R.id.chartBarValue))
        // ৳300 today and ৳80 two days ago; the cancelled ৳50 is left out.
        assertEquals("৭ দিনে মোট বিক্রি ৳৩৮০", activity.text(R.id.chartTotalText))
        val chart = activity.findViewById<SalesChartView>(R.id.chartView)
        assertTrue(chart.contentDescription.toString().contains("${SalesChart.dayTitle(twoDaysAgo, today)}: ৳৮০"))

        // The fifth of seven bars is two days ago.
        chart.tapAt(chart.width * 4.5f / 7)
        activity.waitForText(R.id.chartBarValue, "৳৮০")
        assertEquals(SalesChart.dayTitle(twoDaysAgo, today), activity.text(R.id.chartBarTitle))
        chart.tapAt(chart.width - 1f)
        activity.waitForText(R.id.chartBarValue, "৳৩০০")
    }

    @Test
    fun home_graph_thisMonth_andPickedDates() {
        fixture()
        val activity = launch()
        activity.waitForCards()

        activity.click(R.id.chartMonth)
        val sameMonth = twoDaysAgo.month == today.month
        activity.waitForText(R.id.chartTotalText, "এই মাসে মোট বিক্রি ${if (sameMonth) "৳৩৮০" else "৳৩০০"}")
        assertEquals(View.GONE, activity.findViewById<View>(R.id.chartCustomBox).visibility)
        assertEquals("৳৩০০", activity.text(R.id.chartBarValue))
        assertTrue(activity.findViewById<Chip>(R.id.chartMonth).isChecked)

        // তারিখ বাছুন: just the day two days ago.
        activity.click(R.id.chartCustom)
        waitUntil { activity.findViewById<View>(R.id.chartCustomBox).visibility == View.VISIBLE }
        activity.pickDay(R.id.chartStartButton, twoDaysAgo)
        activity.pickDay(R.id.chartEndButton, twoDaysAgo)
        activity.waitForText(R.id.chartEndButton, "শেষ: ${BanglaDates.day(twoDaysAgo)}")
        assertEquals("শুরু: ${BanglaDates.day(twoDaysAgo)}", activity.text(R.id.chartStartButton))
        activity.waitForText(R.id.chartBarValue, "৳৮০")
        assertEquals("${SalesChart.dayTitle(twoDaysAgo, today)}: মোট বিক্রি ৳৮০", activity.text(R.id.chartTotalText))

        // Back to ৭ দিন.
        activity.click(R.id.chartWeek)
        activity.waitForText(R.id.chartTotalText, "৭ দিনে মোট বিক্রি ৳৩৮০")
        assertEquals(View.GONE, activity.findViewById<View>(R.id.chartCustomBox).visibility)
    }

    @Test
    fun home_graph_withNoSales_saysSo_andFitsTheScreen() {
        val activity = launch()
        activity.waitForCards()
        assertEquals("এই সময়ে কোনো বিক্রি নেই।", activity.text(R.id.chartTotalText))
        assertEquals("৳০", activity.text(R.id.chartBarValue))
        val chart = activity.findViewById<SalesChartView>(R.id.chartView)
        val screen = activity.resources.displayMetrics
        assertTrue("graph is ${chart.width}px wide", chart.width in 1..screen.widthPixels)
        assertTrue("graph is ${chart.height}px high", chart.height in 1..(screen.heightPixels * 0.3).toInt())
    }

    @Test
    fun report_today_leavesTheCancelledInvoiceOut() {
        fixture()
        val activity = launch().openReport()
        assertEquals("${BanglaDates.day(today)} তারিখের হিসাব", activity.text(R.id.periodText))
        assertEquals("১টি", activity.text(R.id.invoiceCountValue))
        assertEquals("৳৩০০", activity.text(R.id.salesValue))
        assertEquals("৳০", activity.text(R.id.discountValue))
        assertEquals("৳২০০", activity.text(R.id.costValue))
        assertEquals("লাভ", activity.text(R.id.profitLabel))
        assertEquals("৳১০০", activity.text(R.id.profitValue))
        assertEquals("৳২০০", activity.text(R.id.duesCreatedValue))
        assertEquals("৳০", activity.text(R.id.duesCollectedValue))
        assertEquals(View.VISIBLE, activity.findViewById<View>(R.id.cancelledNote).visibility)
        assertEquals("বাতিল ১টি ইনভয়েস এই হিসাবে ধরা হয়নি।", activity.text(R.id.cancelledNote))
        assertEquals(View.GONE, activity.findViewById<View>(R.id.customBox).visibility)
    }

    @Test
    fun report_thisMonth_andAPickedDay() {
        fixture()
        val activity = launch().openReport()

        activity.click(R.id.periodMonth)
        val sameMonth = twoDaysAgo.month == today.month
        activity.waitForText(R.id.invoiceCountValue, if (sameMonth) "২টি" else "১টি")
        assertEquals(if (sameMonth) "৳৩৮০" else "৳৩০০", activity.text(R.id.salesValue))

        // তারিখ বাছুন: pick the end and then the start, both two days ago.
        // A new period or day is shown once the screen's previous query has stopped, which can
        // take a moment on a background thread, so these wait rather than read right away.
        activity.click(R.id.periodCustom)
        // The date buttons hold their words before the period changes, so wait for the box too.
        waitUntil { activity.findViewById<View>(R.id.customBox).visibility == View.VISIBLE }
        activity.waitForText(R.id.startDateButton, "শুরু: ${BanglaDates.day(today.withDayOfMonth(1))}")
        assertEquals("শেষ: ${BanglaDates.day(today)}", activity.text(R.id.endDateButton))
        activity.pickDay(R.id.endDateButton, twoDaysAgo)
        activity.waitForText(R.id.endDateButton, "শেষ: ${BanglaDates.day(twoDaysAgo)}")
        activity.pickDay(R.id.startDateButton, twoDaysAgo)
        activity.waitForText(R.id.startDateButton, "শুরু: ${BanglaDates.day(twoDaysAgo)}")
        assertEquals("শেষ: ${BanglaDates.day(twoDaysAgo)}", activity.text(R.id.endDateButton))
        activity.waitForText(R.id.salesValue, "৳৮০")
        assertEquals("১টি", activity.text(R.id.invoiceCountValue))
        assertEquals("৳৩০", activity.text(R.id.costValue))
        assertEquals("৳৫০", activity.text(R.id.profitValue))
        assertEquals(View.GONE, activity.findViewById<View>(R.id.cancelledNote).visibility)

        // Back to আজ, and back home.
        activity.click(R.id.periodToday)
        activity.waitForText(R.id.salesValue, "৳৩০০")
        activity.onBackPressedDispatcher.onBackPressed()
        idle()
        assertEquals(R.id.homeFragment, activity.destination())
    }

    @Test
    fun report_withNoSales_saysSo() {
        val activity = launch().openReport()
        activity.waitForText(R.id.statusText, context.getString(R.string.report_empty))
        assertEquals("০টি", activity.text(R.id.invoiceCountValue))
        assertEquals("৳০", activity.text(R.id.profitValue))
    }

    private fun sale(customerId: Long?, price: Long, cost: Long, paid: Long, date: Long? = null): Long = runBlocking {
        container.invoiceRepository.createInvoice(
            NewInvoice(
                customerId = customerId,
                lines = listOf(NewInvoiceLine(null, "বালতি", "পিস", 1, price, cost)),
                paidPaisa = paid,
                invoiceDate = date,
            ),
        ).value().id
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

    private fun SalesChartView.tapAt(x: Float) {
        val time = SystemClock.uptimeMillis()
        val y = height / 2f
        dispatchTouchEvent(MotionEvent.obtain(time, time, MotionEvent.ACTION_DOWN, x, y, 0))
        dispatchTouchEvent(MotionEvent.obtain(time, time + 50, MotionEvent.ACTION_UP, x, y, 0))
        idle()
    }

    private fun MainActivity.waitForCards() =
        waitUntil { findViewById<View>(R.id.cards).visibility == View.VISIBLE }

    private fun MainActivity.openReport(): MainActivity {
        click(R.id.reportButton)
        assertEquals(R.id.reportFragment, destination())
        waitUntil { findViewById<View>(R.id.totalsTable).visibility == View.VISIBLE }
        return this
    }

    private fun MainActivity.pickDay(buttonId: Int, day: LocalDate) {
        click(buttonId)
        val dialog = ShadowDialog.getLatestDialog() as DatePickerDialog
        dialog.updateDate(day.year, day.monthValue - 1, day.dayOfMonth)
        dialog.getButton(DialogInterface.BUTTON_POSITIVE).performClick()
        idle()
    }

    private fun MainActivity.navController(): NavController =
        (supportFragmentManager.findFragmentById(R.id.navHost) as NavHostFragment).navController

    private fun MainActivity.destination(): Int? = navController().currentDestination?.id

    private fun MainActivity.click(id: Int) {
        findViewById<View>(id).performClick()
        idle()
    }

    private fun MainActivity.text(id: Int): String = findViewById<TextView>(id).text.toString()

    private fun MainActivity.waitForText(id: Int, expected: String) = waitUntil {
        findViewById<View>(id).visibility == View.VISIBLE && text(id) == expected
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    /** Database work runs on background threads; keep the main looper moving until done. */
    private fun waitUntil(condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 5_000
        while (!condition()) {
            check(System.currentTimeMillis() < deadline) { "Condition not met within 5 seconds" }
            Thread.sleep(10)
            idle()
        }
    }

    private companion object {
        const val DAY_MILLIS = 24L * 60 * 60 * 1000
    }
}
